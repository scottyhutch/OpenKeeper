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

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Supplier;
import toniarts.openkeeper.game.controller.LevelWorld;
import toniarts.openkeeper.game.data.Settings;
import toniarts.openkeeper.tools.convert.map.AI;
import toniarts.openkeeper.tools.convert.map.Room;

/**
 * The tools that play a real campaign level, loaded from the user's Dungeon Keeper II files, as the keeper
 * (player id {@value LevelWorld#KEEPER}). They are separate from the tools of the synthetic world, which keeps
 * running next to it. A tool that needs a level says so when none is loaded.
 */
final class LevelTools {

    /** The most game minutes of one level_run call */
    static final int MAX_RUN_MINUTES = 600;
    /** The computer player types by name */
    private static final List<String> PERSONALITIES = Arrays.stream(AI.AIType.values()).map(Enum::name).toList();
    /** The tick of the first sample of level_run, as the recordings of the original game have it */
    private static final int FIRST_SAMPLE_TICK = 3;
    /** How many lines of a part level_hash returns unless more are asked for */
    static final int MAX_HASH_LINES = 100;
    /** How many problems level_errors lists unless all are asked for */
    static final int MAX_PROBLEMS = 20;

    private final Supplier<LevelConfig> config;
    private LevelWorld level;
    private RunRecorder recorder;
    /** The ticks between two samples of the recorder, as the last level_run asked */
    private long recorderEvery = 240;

    LevelTools(Supplier<LevelConfig> config) {
        this.config = config;
    }

    /** Registers load_level and level_step, the tools of the headless server that make and run the level */
    static void register(ToolRegistry r) {
        r.tool("load_level", "Loads a real campaign level, with its map, scripts and triggers, from your Dungeon Keeper II "
                + "files, and makes it the current level (the synthetic world stays as it is). You play the keeper, player id "
                + LevelWorld.KEEPER + ". Needs the DK2 folder (system property " + LevelConfig.DK2_PROPERTY + ", environment "
                + LevelConfig.DK2_ENVIRONMENT + " or the game's openkeeper.properties) and the converted assets ("
                + LevelConfig.ASSETS_PROPERTY + " or " + LevelConfig.ASSETS_ENVIRONMENT + ", default " + LevelConfig.DEFAULT_ASSETS
                + "); says what is missing if they are not there. Without players and computer the level is played as in the campaign: "
                + "all its players, and the computer plays the keepers that the level gives it. Returns the level, the map size, the "
                + "players (computer: the type of the computer player, or level for the level's own settings), the settings of this "
                + "machine that change the rules, and the room types",
                Map.of("level", Map.of("type", "string", "description", "A level number such as 1 or 6a, or the name of a map file such as level1"),
                        "seed", Map.of("type", "integer", "description", "Seed of all the randoms of the game logic, default "
                                + WorldTools.DEFAULT_SEED + ". The same level, seed and calls at the same ticks give the same run, "
                                + "level_hash proves it"),
                        "players", Map.of("type", "array", "items", Map.of("type", "integer"), "description", "The keepers that play, such "
                                + "as [3, 4], as in a skirmish game: the last keeper standing wins and the other keepers of the map are left "
                                + "out. Default: all players of the level, without that rule"),
                        "computer", Map.of("type", "array", "items", Map.of("type", "integer"), "description", "The keepers that the computer "
                                + "plays, such as [3, 4]. Keeper " + LevelWorld.KEEPER + ", yours, can be one of them: then you watch"),
                        "personality", Map.of("type", "string", "enum", PERSONALITIES, "description", "The computer player type of the "
                                + "keepers in computer, as the skirmish lobby offers them. Default: the settings that the level itself has "
                                + "for each keeper"),
                        "computerPlayer", Map.of("type", "boolean", "description", "The game setting that lets the computer play at all, "
                                + "for this server. Default: the setting of this machine, true when computer is given"),
                        "unfinishedExtras", Map.of("type", "boolean", "description", "The game setting that turns on what Dungeon Keeper II "
                                + "has but never uses, for this server. Default: the setting of this machine"),
                        "substeps", Map.of("type", "integer", "minimum", 1, "maximum", 8, "description",
                                "EXPERIMENTAL, leave it at the default 1: the game moves the creatures in its logic tick, once a tick. More runs "
                                + "the whole logic manager this many times per logic tick, with a smaller time step each. Systems that count "
                                + "their calls (movement, triggers, AI) then run that many times faster, so what you see is an artifact")),
                List.of("level"), ToolRegistry.HEADLESS_ONLY, env -> env.level()::load);
        r.tool("level_step", "Lets the game time of the loaded level run, and with it the level's scripts. Give ticks or seconds, at most "
                + WorldTools.MAX_STEP_TICKS + " ticks a call, more is capped. Returns the game time, the new events (messages, speech, "
                + "flag changes, the end of the game; the first " + LevelReadTools.MAX_STEP_EVENTS + ", see level_events for all), the errors of the game logic and, "
                + "as problems, how many exceptions, errors and warnings the game logged in this step (see level_errors)",
                Map.of("ticks", Map.of("type", "integer", "minimum", 1, "description", "Logic ticks to run"),
                        "seconds", Map.of("type", "number", "exclusiveMinimum", 0, "description", "Game seconds to run")),
                List.of(), ToolRegistry.HEADLESS_ONLY, env -> env.level()::step);
        r.tool("level_run", "Lets the loaded level run for game minutes in one call, for a run without an agent in between, and writes "
                + "what happened as numbers to two files: samples.csv (tick,player,metric,value: gold, mana, creatures by type, tiles "
                + "by terrain, heart health, gold and mana flow, arrivals, creature time by state, for each player) and events.csv "
                + "(tick,player,event,id,detail: creatures that come and go, gold and mana drops, a keeper's defeat). A further call "
                + "with the same folder goes on with the same files. Returns only the game time, the speed, the folder, each player's "
                + "last numbers, the result and how many problems the game logged (see level_errors)",
                Map.of("minutes", Map.of("type", "number", "exclusiveMinimum", 0, "maximum", MAX_RUN_MINUTES, "description", "Game minutes to run"),
                        "out", Map.of("type", "string", "description", "The folder for the two files, made if it is not there; files in it "
                                + "are replaced. Default: mcp-runs/<level>-seed<seed> in the working directory of the server"),
                        "every", Map.of("type", "integer", "minimum", 1, "description", "Ticks between two samples, default a game minute")),
                List.of("minutes"), ToolRegistry.HEADLESS_ONLY, env -> env.level()::run);
        r.tool("level_errors", "What went wrong in the loaded level since load_level: every exception of the game logic (the game logs and "
                + "swallows them and goes on) and every WARNING and ERROR line of the game's log. The same problem is listed once with its "
                + "count and the game time of the first and the last time. Short by default: the first " + MAX_PROBLEMS + " problems, an "
                + "exception with the top frame of its stack. Returns the totals by kind and the problems",
                Map.of("full", Map.of("type", "boolean", "description", "true: all problems, the exceptions with their whole stack. Default false"),
                        "kind", Map.of("type", "string", "enum", List.of("exception", "error", "warning"), "description", "Only the problems of this kind"),
                        "clear", Map.of("type", "boolean", "description", "true: forget the problems after this answer. Default false")),
                List.of(), ToolRegistry.HEADLESS_ONLY, env -> env.level()::errors);
        r.tool("level_hash", "A fingerprint of the whole state of the loaded level: every component of every entity, the players and the "
                + "flags. Two runs of a level with the same seed and the same calls have the same hash at the same tick, so it proves that "
                + "a run was repeated, and a hash that differs shows that something changed the game. Returns the game time, the seed and "
                + "the hash",
                Map.of("detail", Map.of("type", "boolean", "description", "true: also the hash of each part of the state (time, players, flags "
                        + "and each component type), to find where two runs part. Default false"),
                        "part", Map.of("type", "string", "description", "The name of a part as detail lists them, such as Position: also its "
                                + "content, one line an entity (the id, then the component)"),
                        "limit", Map.of("type", "integer", "minimum", 1, "description", "The most lines of the part to return, default " + MAX_HASH_LINES)),
                List.of(), ToolRegistry.HEADLESS_ONLY, env -> env.level()::hash);
    }

    /** Stops the loaded level, if any */
    void close() {
        if (recorder != null) {
            recorder.close();
            recorder = null;
        }
        if (level != null) {
            level.close();
            level = null;
        }
    }

    /**
     * Lets the loaded level run on for the cost of a call, see {@link WorldTools#CALL_COST_PROPERTY}. Nothing happens
     * without a level or once the keeper's game has ended. The files of level_run are kept up as in level_run itself
     *
     * @param seconds the game seconds
     */
    void charge(double seconds) {
        if (level == null || level.won() != null) {
            return;
        }
        // The hand is still busy with what a standing order (level_push, level_build_room with dig) has just done: the player's own call waits for it
        long ticks = Math.max(1, Math.round((seconds + level.vigil().busySeconds()) * level.ticksPerSecond()));
        for (long i = 0; i < ticks; i++) {
            if (recorder != null) {
                recorder.observe();
                if (level.ticks() > 0 && level.ticks() % recorderEvery == 0) {
                    recorder.sample();
                }
            }
            level.step(1);
        }
    }

    /** The loaded level, the game of the level tools of the headless server */
    LevelWorld level() {
        if (level == null) {
            throw new ToolException("no level is loaded, call load_level first");
        }
        return level;
    }

    // ---------------------------------------------------------------- the tools
    private Object load(ToolArgs args) {
        String name = args.string("level");
        long seed = args.integer("seed", Long.MIN_VALUE, Long.MAX_VALUE, WorldTools.DEFAULT_SEED);
        int substeps = (int) args.integer("substeps", 1, 8, 1);
        List<Short> players = args.has("players") ? seats(args, "players") : null;
        List<Short> computer = args.has("computer") ? seats(args, "computer") : List.of();
        AI.AIType personality = null;
        if (args.has("personality")) {
            String type = args.string("personality").toUpperCase(Locale.ROOT).replace(' ', '_');
            if (!PERSONALITIES.contains(type)) {
                throw new ToolException("'personality' must be one of " + PERSONALITIES + ", was " + args.string("personality"));
            }
            if (computer.isEmpty()) {
                throw new ToolException("'personality' is the type of the keepers in 'computer', give those as well");
            }
            personality = AI.AIType.valueOf(type);
        }
        LevelConfig.Source source = config.get().resolve(name);
        // The settings are the process's, a level that is loaded later keeps what was set here
        Settings settings = Settings.getInstance();
        if (args.has("computerPlayer") || !computer.isEmpty()) {
            settings.setSetting(Settings.Setting.COMPUTER_PLAYER, !args.has("computerPlayer") || args.bool("computerPlayer"));
        }
        if (args.has("unfinishedExtras")) {
            settings.setSetting(Settings.Setting.UNFINISHED_EXTRAS, args.bool("unfinishedExtras"));
        }
        AI.AIType type = personality;
        return open(seed, substeps, () -> new LevelWorld(source.dk2(), source.mapFile(), source.name(), source.textsFolder(), source.textsName(),
                seed, substeps, players, computer, type));
    }

    /** Where the levels are loaded from */
    LevelConfig config() {
        return config.get();
    }

    /**
     * Stops the loaded level and makes another one the current level
     *
     * @param seed the seed the level is made with
     * @param substeps the substeps the level is made with
     * @param maker makes the level
     * @return the answer of load_level
     */
    Object open(long seed, int substeps, Supplier<LevelWorld> maker) {
        Settings settings = Settings.getInstance();
        close();
        try {
            level = maker.get();
        } catch (LevelWorld.LevelException e) {
            throw new ToolException(e.getMessage());
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("level", level.name());
        result.put("seed", seed);
        result.put("substeps", substeps);
        result.put("map", Map.of("width", level.width(), "height", level.height()));
        result.put("ticksPerSecond", level.ticksPerSecond());
        result.put("keeper", LevelWorld.KEEPER);
        result.put("campaign", level.campaign());
        List<Object> described = LevelReadTools.players(level);
        for (Object player : described) {
            @SuppressWarnings("unchecked")
            Map<String, Object> fields = (Map<String, Object>) player;
            String computerPlayer = settings.getBoolean(Settings.Setting.COMPUTER_PLAYER) ? level.computerPlayer((Short) fields.get("id")) : null;
            if (computerPlayer != null) {
                fields.put("computer", computerPlayer);
            }
        }
        result.put("players", described);
        Map<String, Object> rules = new LinkedHashMap<>();
        rules.put("computerPlayer", settings.getBoolean(Settings.Setting.COMPUTER_PLAYER));
        rules.put("unfinishedExtras", settings.getBoolean(Settings.Setting.UNFINISHED_EXTRAS));
        rules.put("animationInterpolation", settings.getBoolean(Settings.Setting.ANIMATION_INTERPOLATION));
        result.put("settings", rules);
        result.put("roomTypes", level.buildableRooms().stream().map(Room::getName).toList());
        return result;
    }

    static List<Short> seats(ToolArgs args, String name) {
        return args.integers(name).stream().map(id -> (short) Math.clamp(id, Short.MIN_VALUE, Short.MAX_VALUE)).toList();
    }

    private Object step(ToolArgs args) {
        if (args.has("ticks") && args.has("seconds")) {
            throw new ToolException("give either 'ticks' or 'seconds', not both");
        }
        LevelWorld w = level();
        long ticks;
        if (args.has("seconds")) {
            ticks = Math.max(1, Math.round(args.number("seconds", 0, Double.MAX_VALUE) * w.ticksPerSecond()));
        } else {
            ticks = args.integer("ticks", 1, Long.MAX_VALUE, 1);
        }
        boolean capped = ticks > WorldTools.MAX_STEP_TICKS;
        ticks = Math.min(ticks, WorldTools.MAX_STEP_TICKS);
        Map<String, String> errorsBefore = new LinkedHashMap<>(w.errors());
        ProblemLog.Counts problemsBefore = w.problems().counts();
        long lastEvent = w.lastEvent();
        w.step((int) ticks);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("ticks", ticks);
        if (capped) {
            result.put("capped", true);
        }
        result.put("elapsed", ticks / (double) w.ticksPerSecond());
        result.put("time", w.time());
        List<LevelWorld.Event> events = w.events(lastEvent);
        result.put("newEvents", events.size());
        result.put("events", events.stream().limit(LevelReadTools.MAX_STEP_EVENTS).map(LevelReadTools::describe).toList());
        Map<String, String> errors = new LinkedHashMap<>(w.errors());
        errors.keySet().removeAll(errorsBefore.keySet());
        // What goes wrong inside the game is the referee's to read, a player sees the game only
        if (!errors.isEmpty() && !Sight.testMode()) {
            result.put("errors", errors);
        }
        ProblemLog.Counts problems = w.problems().counts().since(problemsBefore);
        if (!problems.isEmpty() && !Sight.testMode()) {
            result.put("problems", counts(problems));
        }
        return result;
    }

    private static Map<String, Object> counts(ProblemLog.Counts counts) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("exceptions", counts.exceptions());
        result.put("errors", counts.errors());
        result.put("warnings", counts.warnings());
        return result;
    }

    private Object run(ToolArgs args) {
        LevelWorld w = level();
        long ticks = Math.max(1, Math.round(args.number("minutes", Double.MIN_VALUE, MAX_RUN_MINUTES) * 60 * w.ticksPerSecond()));
        long every = args.integer("every", 1, Integer.MAX_VALUE, Math.round(60 * w.ticksPerSecond()));
        Path folder = (args.has("out") ? Path.of(args.string("out")) : Path.of("mcp-runs", w.name() + "-seed" + w.seed())).toAbsolutePath().normalize();
        if (recorder == null || !recorder.folder().equals(folder)) {
            if (recorder != null) {
                recorder.close();
            }
            try {
                recorder = new RunRecorder(w, folder);
            } catch (IOException | RuntimeException e) {
                recorder = null;
                throw new ToolException("can't write to " + folder + ": " + e);
            }
        }
        recorderEvery = every;
        ProblemLog.Counts problemsBefore = w.problems().counts();
        long from = w.ticks();
        long started = System.nanoTime();
        Map<Short, Map<String, Long>> sample;
        for (long i = 0;; i++) {
            recorder.observe();
            if (i == ticks) {
                sample = recorder.sample();
                break;
            }
            // The first sample is after the level has placed its things, then one every so many ticks
            if (w.ticks() == FIRST_SAMPLE_TICK || (w.ticks() > 0 && w.ticks() % every == 0)) {
                recorder.sample();
            }
            w.step(1);
        }
        double seconds = (System.nanoTime() - started) / 1e9;
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("level", w.name());
        result.put("seed", w.seed());
        result.put("fromTick", from);
        result.put("ticks", w.ticks());
        result.put("time", w.time());
        result.put("realSeconds", Math.round(seconds * 10) / 10.0);
        result.put("speed", Math.round(ticks / w.ticksPerSecond() / Math.max(seconds, 0.001)));
        result.put("folder", folder.toString());
        result.put("rows", Map.of("samples", recorder.sampleRows(), "events", recorder.eventRows()));
        List<Map<String, Object>> players = new ArrayList<>();
        sample.forEach((id, metrics) -> {
            Map<String, Object> player = new LinkedHashMap<>();
            player.put("id", id);
            for (String metric : List.of("gold", "mana", "cr_total", "tiles_owned", "heart_hp")) {
                if (metrics.containsKey(metric)) {
                    player.put(metric, metrics.get(metric));
                }
            }
            players.add(player);
        });
        result.put("players", players);
        Boolean won = w.won();
        result.put("result", Map.of("ended", won != null, "won", Boolean.TRUE.equals(won)));
        ProblemLog.Counts problems = w.problems().counts().since(problemsBefore);
        if (!problems.isEmpty()) {
            result.put("problems", counts(problems));
        }
        return result;
    }

    private Object hash(ToolArgs args) {
        LevelWorld w = level();
        Map<String, List<String>> state = StateHash.state(w);
        Map<String, String> hashes = StateHash.hashes(state);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("level", w.name());
        result.put("seed", w.seed());
        result.put("ticks", w.ticks());
        result.put("time", w.time());
        result.put("hash", StateHash.total(hashes));
        if (args.has("detail") && args.bool("detail")) {
            result.put("parts", hashes);
        }
        if (args.has("part")) {
            String part = args.string("part");
            List<String> lines = state.get(part);
            if (lines == null) {
                throw new ToolException("no part '" + part + "', the state has " + state.keySet());
            }
            result.put("part", part);
            result.put("count", lines.size());
            result.put("lines", lines.subList(0, (int) Math.min(lines.size(), args.integer("limit", 1, Integer.MAX_VALUE, MAX_HASH_LINES))));
        }
        return result;
    }

    private Object errors(ToolArgs args) {
        LevelWorld w = level();
        boolean full = args.has("full") && args.bool("full");
        String kind = args.has("kind") ? args.string("kind") : null;
        if (kind != null && !List.of("exception", "error", "warning").contains(kind)) {
            throw new ToolException("'kind' must be exception, error or warning, was " + kind);
        }
        ProblemLog log = w.problems();
        Map<String, Object> result = counts(log.counts());
        List<ProblemLog.Problem> problems = log.problems().stream().filter(p -> kind == null || p.kind().equals(kind)).toList();
        List<Map<String, Object>> listed = new ArrayList<>();
        for (ProblemLog.Problem p : full ? problems : problems.subList(0, Math.min(MAX_PROBLEMS, problems.size()))) {
            Map<String, Object> entry = new LinkedHashMap<>();
            entry.put("kind", p.kind());
            entry.put("source", p.source());
            entry.put("text", p.text());
            entry.put("count", p.count());
            entry.put("first", p.first());
            entry.put("last", p.last());
            if (p.at() != null) {
                entry.put("at", p.at());
            }
            if (full && p.stack() != null) {
                entry.put("stack", p.stack());
            }
            listed.add(entry);
        }
        result.put("different", problems.size());
        if (listed.size() < problems.size()) {
            result.put("more", problems.size() - listed.size());
        }
        if (log.dropped() > 0) {
            result.put("notKept", log.dropped());
        }
        result.put("problems", listed);
        if (args.has("clear") && args.bool("clear")) {
            log.clear();
        }
        return result;
    }
}
