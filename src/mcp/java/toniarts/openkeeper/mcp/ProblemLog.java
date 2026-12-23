/*
 * Copyright (C) 2014-2026 OpenKeeper
 *
 * OpenKeeper is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * OpenKeeper is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with OpenKeeper.  If not, see <http://www.gnu.org/licenses/>.
 */
package toniarts.openkeeper.mcp;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.DoubleSupplier;
import java.util.logging.Formatter;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import java.util.logging.SimpleFormatter;

/**
 * What went wrong while a game ran: the exceptions, each with its stack and how often it came, and the warnings and
 * errors that were written to the log. The game logs and swallows what its systems throw and goes on, so a run can
 * look fine and still be broken; this keeps it for the caller.
 * <p>
 * The same problem is kept once and counted: an exception by its class and the top of its stack, a log line by its
 * logger and its text without the numbers in it.
 */
public final class ProblemLog extends Handler {

    /** How many different problems are kept, further ones are only counted */
    public static final int MAX_PROBLEMS = 200;
    /** The stack frames that make two exceptions the same problem */
    private static final int KEY_FRAMES = 4;
    /** How many of the last exceptions are remembered, to know the one that is both logged and reported */
    private static final int RECENT = 16;

    /**
     * One problem
     *
     * @param kind {@code exception}, {@code error} or {@code warning}
     * @param source the system that threw, or the logger that wrote, without its package
     * @param text the exception or the log line of the first time
     * @param at the top frame of an exception's stack, {@code null} for a log line
     * @param stack the stack of the first time, {@code null} for a log line
     * @param count how often it came
     * @param first the game time of the first time, in seconds
     * @param last the game time of the last time, in seconds
     */
    public record Problem(String kind, String source, String text, String at, String stack, long count, double first, double last) {
    }

    /** How often something went wrong, by kind */
    public record Counts(long exceptions, long errors, long warnings) {

        /** What came since an earlier count */
        public Counts since(Counts before) {
            return new Counts(exceptions - before.exceptions, errors - before.errors, warnings - before.warnings);
        }

        public boolean isEmpty() {
            return exceptions == 0 && errors == 0 && warnings == 0;
        }
    }

    private static final class Entry {

        private final String kind;
        private String source;
        private final String text;
        private final String at;
        private final String stack;
        private final double first;
        private double last;
        private long count;

        Entry(String kind, String source, String text, String at, String stack, double time) {
            this.kind = kind;
            this.source = source;
            this.text = text;
            this.at = at;
            this.stack = stack;
            this.first = time;
        }
    }

    private final DoubleSupplier time;
    private final Formatter formatter = new SimpleFormatter();
    private final Map<String, Entry> problems = new LinkedHashMap<>();
    private final Map<Throwable, Entry> recent = new IdentityHashMap<>();
    private long exceptions;
    private long errors;
    private long warnings;
    private long dropped;

    /**
     * @param time the game time in seconds, asked when a problem comes
     */
    public ProblemLog(DoubleSupplier time) {
        this.time = time;
        setLevel(Level.WARNING);
    }

    /** Starts to listen to the log of this process */
    public void install() {
        Logger.getLogger("").addHandler(this);
    }

    /** Stops to listen to the log */
    public void uninstall() {
        Logger.getLogger("").removeHandler(this);
    }

    /**
     * An exception that the game threw
     *
     * @param source who threw it, a system of the game for example
     * @param e the exception
     */
    public synchronized void exception(String source, Throwable e) {
        Entry known = recent.get(e);
        if (known != null) {
            // Logged first and now reported by the system that caught it, which knows the source better
            known.source = source;
            return;
        }
        StackTraceElement[] frames = e.getStackTrace();
        StringBuilder key = new StringBuilder("exception ").append(e.getClass().getName());
        for (int i = 0; i < Math.min(KEY_FRAMES, frames.length); i++) {
            key.append('|').append(frames[i]);
        }
        exceptions++;
        Entry entry = problems.get(key.toString());
        if (entry == null) {
            StringWriter stack = new StringWriter();
            e.printStackTrace(new PrintWriter(stack, true));
            entry = add(key.toString(), new Entry("exception", source, String.valueOf(e), frames.length > 0 ? frames[0].toString() : null,
                    stack.toString().replace("\r\n", "\n").replace("\t", "  ").strip(), time.getAsDouble()));
        }
        if (entry != null) {
            count(entry);
            if (recent.size() >= RECENT) {
                recent.clear();
            }
            recent.put(e, entry);
        }
    }

    private Entry add(String key, Entry entry) {
        if (problems.size() >= MAX_PROBLEMS) {
            dropped++;
            return null;
        }
        problems.put(key, entry);
        return entry;
    }

    private void count(Entry entry) {
        entry.count++;
        entry.last = time.getAsDouble();
    }

    @Override
    public void publish(LogRecord record) {
        if (!isLoggable(record)) {
            return;
        }
        String name = record.getLoggerName() == null ? "" : record.getLoggerName();
        String source = name.substring(name.lastIndexOf('.') + 1);
        if (record.getThrown() != null) {
            exception(source, record.getThrown());
            return;
        }
        String text;
        try {
            text = formatter.formatMessage(record);
        } catch (RuntimeException e) {
            text = String.valueOf(record.getMessage());
        }
        boolean error = record.getLevel().intValue() >= Level.SEVERE.intValue();
        synchronized (this) {
            if (error) {
                errors++;
            } else {
                warnings++;
            }
            String key = (error ? "error " : "warning ") + name + '|' + text.replaceAll("\\d+", "#");
            Entry entry = problems.get(key);
            if (entry == null) {
                entry = add(key, new Entry(error ? "error" : "warning", source, text, null, null, time.getAsDouble()));
            }
            if (entry != null) {
                count(entry);
            }
        }
    }

    @Override
    public void flush() {
    }

    @Override
    public void close() {
        uninstall();
    }

    /** The problems, in the order they first came */
    public synchronized List<Problem> problems() {
        List<Problem> result = new ArrayList<>();
        for (Entry e : problems.values()) {
            result.add(new Problem(e.kind, e.source, e.text, e.at, e.stack, e.count, e.first, e.last));
        }
        return Collections.unmodifiableList(result);
    }

    /** How often something went wrong so far, also what was not kept */
    public synchronized Counts counts() {
        return new Counts(exceptions, errors, warnings);
    }

    /** How many different problems were not kept, the log was full */
    public synchronized long dropped() {
        return dropped;
    }

    /** Forgets everything */
    public synchronized void clear() {
        problems.clear();
        recent.clear();
        exceptions = 0;
        errors = 0;
        warnings = 0;
        dropped = 0;
    }
}
