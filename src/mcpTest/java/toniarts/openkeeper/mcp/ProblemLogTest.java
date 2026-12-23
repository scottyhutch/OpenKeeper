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

import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/**
 * The log of what went wrong in a game: the exceptions with their stack and how often they came, and the warnings and
 * errors that the game wrote to its log. No game is needed.
 */
class ProblemLogTest {

    private double time;
    private final ProblemLog log = new ProblemLog(() -> time);

    @AfterEach
    void tearDown() {
        log.uninstall();
    }

    private static void fail(String message) {
        throw new IllegalStateException(message);
    }

    @Test
    void anExceptionFromOnePlaceIsOneProblemWithItsStackAndCount() {
        for (int i = 0; i < 3; i++) {
            time = 10 + i;
            try {
                fail("creature " + i + " is gone");
            } catch (IllegalStateException e) {
                log.exception("CreatureSystem", e);
            }
        }
        log.exception("OtherSystem", new IllegalArgumentException("another one"));

        List<ProblemLog.Problem> problems = log.problems();
        assertEquals(2, problems.size(), () -> String.valueOf(problems));
        ProblemLog.Problem first = problems.get(0);
        assertEquals("exception", first.kind());
        assertEquals("CreatureSystem", first.source());
        assertEquals("java.lang.IllegalStateException: creature 0 is gone", first.text());
        assertEquals(3, first.count());
        assertEquals(10, first.first());
        assertEquals(12, first.last());
        assertTrue(first.at().startsWith("toniarts.openkeeper.mcp.ProblemLogTest.fail(ProblemLogTest.java:"), first.at());
        assertTrue(first.stack().contains("anExceptionFromOnePlaceIsOneProblemWithItsStackAndCount"), first.stack());
        assertEquals(1, problems.get(1).count());
        assertEquals(new ProblemLog.Counts(4, 0, 0), log.counts());
    }

    @Test
    void theCauseOfAnExceptionIsInItsStack() {
        log.exception("System", new IllegalStateException("outer", new ArithmeticException("the cause")));
        assertTrue(log.problems().get(0).stack().contains("Caused by: java.lang.ArithmeticException: the cause"), log.problems().get(0).stack());
    }

    @Test
    void anExceptionThatIsLoggedAndReportedIsCountedOnce() {
        log.install();
        IllegalStateException e = new IllegalStateException("broken");
        Logger.getLogger("toniarts.openkeeper.game.logic.GameLogicManager").log(Level.SEVERE, "Error in game logic tick!", e);
        log.exception("FailingSystem", e);

        assertEquals(1, log.problems().size(), () -> String.valueOf(log.problems()));
        assertEquals("FailingSystem", log.problems().get(0).source());
        assertEquals(1, log.problems().get(0).count());
        assertEquals(new ProblemLog.Counts(1, 0, 0), log.counts());
    }

    @Test
    void theWarningsAndErrorsOfTheGameLogAreCounted() {
        log.install();
        Logger logger = Logger.getLogger("toniarts.openkeeper.game.controller.CreaturesController");
        logger.info("nothing wrong");
        time = 5;
        logger.warning("Creature 12 has no lair");
        time = 9;
        logger.warning("Creature 345 has no lair");
        logger.severe("The map is broken");
        // The game's own loggers are System.Loggers, they arrive here as well
        System.getLogger("toniarts.openkeeper.game.task.TaskManager").log(System.Logger.Level.WARNING, "No task for {0}", "imp");

        List<ProblemLog.Problem> problems = log.problems();
        assertEquals(3, problems.size(), () -> String.valueOf(problems));
        ProblemLog.Problem warning = problems.get(0);
        assertEquals("warning", warning.kind());
        assertEquals("CreaturesController", warning.source());
        assertEquals("Creature 12 has no lair", warning.text());
        assertEquals(2, warning.count());
        assertEquals(5, warning.first());
        assertEquals(9, warning.last());
        assertNull(warning.stack());
        assertEquals("error", problems.get(1).kind());
        assertEquals("No task for imp", problems.get(2).text());
        assertEquals("TaskManager", problems.get(2).source());
        assertEquals(new ProblemLog.Counts(0, 1, 3), log.counts());

        // Taken off the log, nothing more arrives
        log.uninstall();
        logger.severe("after the game");
        assertEquals(new ProblemLog.Counts(0, 1, 3), log.counts());
    }

    @Test
    void theLogIsCappedButKeepsCounting() {
        for (int i = 0; i < ProblemLog.MAX_PROBLEMS + 10; i++) {
            log.exception("System" + i, new StackTraceFree("problem " + i, i));
        }
        assertEquals(ProblemLog.MAX_PROBLEMS, log.problems().size());
        assertEquals(10, log.dropped());
        assertEquals(new ProblemLog.Counts(ProblemLog.MAX_PROBLEMS + 10, 0, 0), log.counts());

        log.clear();
        assertTrue(log.problems().isEmpty());
        assertEquals(new ProblemLog.Counts(0, 0, 0), log.counts());
    }

    /** An exception from a place of its own, so that each is a problem of its own */
    private static final class StackTraceFree extends RuntimeException {

        StackTraceFree(String message, int line) {
            super(message);
            setStackTrace(new StackTraceElement[]{new StackTraceElement("Somewhere", "method", "Somewhere.java", line)});
        }
    }
}
