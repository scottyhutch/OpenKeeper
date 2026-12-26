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

import com.jme3.math.Vector2f;
import com.simsilica.es.EntityId;
import io.modelcontextprotocol.json.McpJsonMapper;
import io.modelcontextprotocol.spec.McpSchema;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import toniarts.openkeeper.game.component.AttackTarget;
import toniarts.openkeeper.game.component.DoorComponent;
import toniarts.openkeeper.game.component.TrapComponent;
import toniarts.openkeeper.game.controller.LevelWorld;
import toniarts.openkeeper.game.controller.ObjectsController;
import toniarts.openkeeper.game.logic.IGameLogicUpdatable;
import toniarts.openkeeper.tools.convert.map.Room;
import toniarts.openkeeper.utils.Point;

/**
 * Test mode tells the keeper no more than a player sees: what another keeper does where the keeper has not looked
 * changes no answer of any tool. Two games of the skirmish map Small are run the same way; in one of them things are
 * put where keeper 3 does not see (creatures, a room, gold, mana, a trap, a door, loose gold, tagged tiles, an attack,
 * dug out rock), then every tool of the headless server is called in both with the same arguments and the answers
 * must be the same, letter by letter. Nothing ticks between the planting and the calls, so the games themselves can
 * not have parted. The games need the Dungeon Keeper II data and are skipped without it; that no tool is left out,
 * and who is served the referee's tools, is checked without.
 */
@ExtendWith(Dk2SettingGuard.class)
class TestModeLeakTest {

    /** The synthetic world is another world than the level: it has nothing of a game to tell */
    private static final Set<String> SYNTHETIC = Set.of("new_world", "reset", "step", "world_summary", "list_creatures",
            "creature_info", "tile_info", "spawn_creature", "drop_creature", "build_room");
    private static final short ENEMY = 4;
    /** Rock west of keeper 4's Dungeon Heart that is made its land, and the rock in the middle that is dug out */
    private static final int[] LAND = {27, 33, 31, 36};
    private static final int[] HOLE = {22, 22, 24, 24};
    private static final String EVERY_KIND = "message,mentor,speech,flag,end,widescreen,flash,attack,fighters_left,defeated,enemies_near,spell_ready,reaper_left,push_ended,army_coming,floor_ready,room_built,room_incomplete,sound,sound_missing";

    private final McpJsonMapper json = McpWorldServer.jsonMapper();
    private WorldTools tools;

    @AfterEach
    void tearDown() {
        if (tools != null) {
            tools.close();
        }
        System.clearProperty(Sight.MODE_PROPERTY);
        System.clearProperty(Sight.REFEREE_PROPERTY);
        System.clearProperty(WorldTools.CALL_COST_PROPERTY);
    }

    private static List<String> names(WorldTools tools) {
        return tools.definitions().stream().map(McpSchema.Tool::name).toList();
    }

    @Test
    void theModeComesFromTheStartOfTheServer() {
        assertEquals(Sight.Mode.OPEN, Sight.mode(null, null));
        assertEquals(Sight.Mode.OPEN, Sight.mode("open", "true"));
        assertEquals(Sight.Mode.OPEN, Sight.mode("something", null));
        assertEquals(Sight.Mode.FOG, Sight.mode(null, "true"));
        assertEquals(Sight.Mode.FOG, Sight.mode(null, ""), "-PmcpFog has an empty value");
        assertEquals(Sight.Mode.OPEN, Sight.mode(null, "false"));
        assertEquals(Sight.Mode.FOG, Sight.mode("fog", null));
        assertEquals(Sight.Mode.TEST, Sight.mode(" Test ", "false"));
        assertEquals(Sight.Mode.OPEN, Sight.mode());
        assertFalse(Sight.fog());
        System.setProperty(Sight.MODE_PROPERTY, "test");
        assertTrue(Sight.testMode());
        assertTrue(Sight.fog(), "test mode has the fog of the map tools too");
    }

    @Test
    void theRefereesToolsAreOnlyServedToARefereeInTestMode() {
        tools = new WorldTools(json, () -> new LevelConfig(null, null), true);
        List<String> open = names(tools);
        assertTrue(open.containsAll(Sight.REFEREE_TOOLS) && open.contains("setup_spawn"), open.toString());
        tools.close();

        System.setProperty(Sight.MODE_PROPERTY, "test");
        tools = new WorldTools(json, () -> new LevelConfig(null, null), true);
        List<String> served = names(tools);
        for (String tool : open) {
            boolean referees = Sight.REFEREE_TOOLS.contains(tool) || tool.startsWith("setup_");
            assertEquals(!referees, served.contains(tool), tool);
            if (referees) {
                assertTrue(text(tools.call(tool, Map.of())).contains("unknown tool"), tool);
            }
        }
        tools.close();

        System.setProperty(Sight.REFEREE_PROPERTY, "true");
        tools = new WorldTools(json, () -> new LevelConfig(null, null), true);
        assertEquals(open, names(tools));
    }

    @Test
    void theFlagsOfTheLevelAndTheSoundsForOthersAreNotLoggedInTestMode() {
        Vigil vigil = new Vigil(null);
        assertTrue(vigil.shows("flag", null));
        assertTrue(vigil.shows("sound", Map.of("player", 4)));
        System.setProperty(Sight.MODE_PROPERTY, "test");
        assertFalse(vigil.shows("flag", null));
        assertFalse(vigil.shows("sound", Map.of("player", 4)));
        assertFalse(vigil.shows("sound_missing", new HashMap<>()), "a sound for everybody without a place");
        assertTrue(vigil.shows("sound", Map.of("player", 3)));
        assertTrue(vigil.shows("message", null));
        assertTrue(vigil.shows("attack", Map.of("tick", 1)));
    }

    @Test
    void everyToolOfTheHeadlessServerIsAskedOrIsTheReferees() {
        Set<String> asked = new LinkedHashSet<>();
        for (Object[] call : calls(List.of(1L, 2L))) {
            asked.add((String) call[0]);
        }
        asked.add("load_level");
        asked.add("level_step");
        for (String tool : ToolRegistry.standard().names(ToolRegistry.Surface.HEADLESS)) {
            assertTrue(asked.contains(tool) || SYNTHETIC.contains(tool) || Sight.REFEREE_TOOLS.contains(tool),
                    tool + " is neither asked by the leak test nor a tool of the referee");
        }
    }

    @Test
    void whatAnotherKeeperHidesChangesNoAnswer() {
        LevelConfig config = LevelConfig.fromEnvironment();
        try {
            config.resolve("Small");
        } catch (ToolException e) {
            assumeTrue(false, "SKIPPED, no Dungeon Keeper II data: " + e.getMessage());
        }
        System.setProperty(Sight.MODE_PROPERTY, "test");
        System.setProperty(Sight.REFEREE_PROPERTY, "true");
        // No call lets the game run on: the two games must not part between the planting and the answers
        System.setProperty(WorldTools.CALL_COST_PROPERTY, "0");
        Map<String, String> leaks = leaks(config);
        assertTrue(leaks.isEmpty(), () -> leaks.size() + " answers tell what keeper 3 does not see:\n" + String.join("\n", leaks.values()));
    }

    /** The test has teeth: without test mode the same calls do tell the hidden things, through every kind of tool */
    @Test
    void theSameCallsTellTheHiddenThingsWithoutTestMode() {
        LevelConfig config = LevelConfig.fromEnvironment();
        try {
            config.resolve("Small");
        } catch (ToolException e) {
            assumeTrue(false, "SKIPPED, no Dungeon Keeper II data: " + e.getMessage());
        }
        Set<String> tools = new LinkedHashSet<>();
        for (String call : leaks(config).keySet()) {
            tools.add(call.substring(0, call.indexOf(' ')));
        }
        for (String tool : List.of("level_status", "level_creatures", "level_map", "level_tile", "level_attacks", "level_tasks",
                "level_dig_path", "level_pick_up", "level_slap", "level_drop", "level_cast_spell", "level_call_to_arms", "level_lock_door", "level_open_box",
                "level_tag_tiles", "level_summary", "level_events")) {
            assertTrue(tools.contains(tool), tool + " does not tell the hidden things in open mode, so the test proves nothing for it: " + tools);
        }
    }

    /**
     * A game that runs, with the computer as keeper 4: after five game minutes the read tools still answer, and name
     * no creature and no room of another player that keeper 3 does not see
     */
    @Test
    @SuppressWarnings("unchecked")
    void aRunningGameShowsOnlyWhatIsSeen() throws java.io.IOException {
        LevelConfig config = LevelConfig.fromEnvironment();
        try {
            config.resolve("Small");
        } catch (ToolException e) {
            assumeTrue(false, "SKIPPED, no Dungeon Keeper II data: " + e.getMessage());
        }
        System.setProperty(Sight.MODE_PROPERTY, "test");
        System.setProperty(Sight.REFEREE_PROPERTY, "true");
        tools = new WorldTools(json, () -> config, true);
        answer("load_level", Map.of("level", "Small", "seed", 1, "players", List.of(3, 4), "computer", List.of(4)));
        for (int i = 0; i < 3; i++) {
            assertFalse(answer("level_step", Map.of("ticks", 400)).startsWith("ERROR"));
        }
        LevelWorld w = tools.level();
        Vigil vigil = w.vigil();
        long hidden = w.creatures().stream().filter(id -> w.ownerOf(id) != LevelWorld.KEEPER && !vigil.sees(w.tileOf(id))).count();
        assertTrue(hidden > 4, "keeper 4 has creatures that keeper 3 does not see: " + hidden);
        for (Object[] call : calls(List.of(1L))) {
            String tool = (String) call[0];
            if (tool.startsWith("level_map") || List.of("level_summary", "level_tasks", "level_research", "level_available",
                    "level_portal_creatures", "level_events", "level_attacks").contains(tool)) {
                String answer = answer(tool, (Map<String, Object>) call[1]);
                assertFalse(answer.startsWith("ERROR") && !answer.contains("not yours to see"), tool + " " + call[1] + ": " + answer);
            }
        }
        Map<String, Object> creatures = json.readValue(answer("level_creatures", Map.of()), Map.class);
        for (Map<String, Object> creature : (List<Map<String, Object>>) creatures.get("creatures")) {
            if (((Number) creature.get("owner")).shortValue() != LevelWorld.KEEPER) {
                List<Integer> tile = (List<Integer>) creature.get("tile");
                assertTrue(vigil.sees(new Point(tile.get(0), tile.get(1))), creature.toString());
                assertFalse(creature.containsKey("gold") || creature.containsKey("task"), creature.toString());
            }
        }
        Map<String, Object> status = json.readValue(answer("level_status", Map.of()), Map.class);
        for (Map<String, Object> player : (List<Map<String, Object>>) status.get("players")) {
            assertEquals(((Number) player.get("id")).shortValue() == LevelWorld.KEEPER, player.containsKey("gold"), player.toString());
        }
        assertEquals(Map.of(), status.get("flags"));
        for (Map<String, Object> room : (List<Map<String, Object>>) status.get("rooms")) {
            if (((Number) room.get("owner")).shortValue() != LevelWorld.KEEPER) {
                List<Integer> bounds = (List<Integer>) room.get("bounds");
                assertTrue(vigil.sees(new Point(bounds.get(0), bounds.get(1))) || Boolean.TRUE.equals(room.get("partly")), room.toString());
                assertEquals(Map.of(), room.get("use"), room.toString());
            }
        }
        assertTrue(answer("level_tile", Map.of("x", 35, "y", 35)).contains("\"seen\":false"), "the Dungeon Heart of keeper 4");
        assertFalse(answer("level_summary", Map.of()).contains("enemyHearts"), "its health is not told");
        assertTrue(answer("level_push", Map.of()).contains("you have seen no enemy Dungeon Heart yet"));

        // One imp that stands beside it sees it, as in the game: it is told as long as it is seen, the room by its seen tiles only
        String spawned = answer("setup_spawn", Map.of("creature", "Imp", "x", 34, "y", 36));
        assertFalse(spawned.startsWith("ERROR"), spawned);
        assertFalse(answer("level_step", Map.of("ticks", 1)).startsWith("ERROR"));
        assertTrue(vigil.sees(new Point(34, 36)));
        status = json.readValue(answer("level_status", Map.of()), Map.class);
        int seen = 0;
        for (Map<String, Object> room : (List<Map<String, Object>>) status.get("rooms")) {
            if (((Number) room.get("owner")).shortValue() != LevelWorld.KEEPER) {
                List<Integer> b = (List<Integer>) room.get("bounds");
                boolean inSight = false;
                for (int x = b.get(0); x <= b.get(2); x++) {
                    for (int y = b.get(1); y <= b.get(3); y++) {
                        inSight |= vigil.sees(new Point(x, y));
                    }
                }
                assertTrue(inSight, "no tile of it is seen: " + room);
                seen++;
            }
        }
        assertTrue(seen > 0, "the imp sees the Dungeon Heart");
    }

    /** The calls whose answers differ between the game with the hidden things and the one without, with both answers */
    private Map<String, String> leaks(LevelConfig config) {
        List<Long> planted = new ArrayList<>();
        Map<String, String> with = play(config, planted, true);
        Map<String, String> without = play(config, planted, false);
        assertEquals(without.keySet(), with.keySet());
        Map<String, String> leaks = new LinkedHashMap<>();
        for (Map.Entry<String, String> answer : without.entrySet()) {
            if (!answer.getValue().equals(with.get(answer.getKey()))) {
                leaks.put(answer.getKey() + " ", answer.getKey() + "\n   without: " + answer.getValue() + "\n   with:    " + with.get(answer.getKey()));
            }
        }
        return leaks;
    }

    /**
     * One game: the level, two game seconds, the hidden things in one of the two games, then every call
     *
     * @param planted the ids of the hidden creatures: filled by the game that has them, asked for in both
     * @param plant whether this is the game with the hidden things
     * @return the answers by call
     */
    private Map<String, String> play(LevelConfig config, List<Long> planted, boolean plant) {
        tools = new WorldTools(json, () -> config, true);
        Map<String, String> answers = new LinkedHashMap<>();
        answers.put("load_level", answer("load_level", Map.of("level", "Small", "seed", 1, "players", List.of(3, 4))));
        answers.put("level_step", answer("level_step", Map.of("ticks", 80)));
        LevelWorld w = tools.level();
        // With everything at hand, so that an action is refused for what is at its place and for nothing else
        call("setup_unlock", Map.of());
        call("setup_set", Map.of("gold", 16000, "mana", 200000));
        if (plant) {
            plant(w, planted);
        }
        // The game's lookup of what stands on a tile takes new things in when a tick starts; no time passes here
        ((IGameLogicUpdatable) w.game().getEntityLookupService()).processTick(0);
        for (Object[] call : calls(planted)) {
            @SuppressWarnings("unchecked")
            Map<String, Object> arguments = (Map<String, Object>) call[1];
            String key = call[0] + " " + arguments;
            String answer = answer((String) call[0], arguments);
            assertFalse(answer.startsWith("internal error"), key + ": " + answer);
            answers.put(answers.containsKey(key) ? key + " (again)" : key, answer);
        }
        // Two game seconds on: what the hidden things do is not heard either
        answers.put("level_step after", answer("level_step", Map.of("ticks", 8)));
        answers.put("level_events after", answer("level_events", Map.of("kind", EVERY_KIND, "limit", 2000)));
        tools.close();
        tools = null;
        String dump = System.getenv("LEAK_TEST_DUMP");
        if (dump != null) {
            StringBuilder text = new StringBuilder();
            answers.forEach((call, answer) -> text.append(call).append("\n   ").append(answer).append("\n"));
            try {
                java.nio.file.Files.writeString(java.nio.file.Path.of(dump + "-" + Sight.mode() + (plant ? "-with" : "-without") + ".txt"), text);
            } catch (java.io.IOException e) {
                throw new java.io.UncheckedIOException(e);
            }
        }
        return answers;
    }

    private String answer(String tool, Map<String, Object> arguments) {
        // The age of a task is wall clock time
        return text(tools.call(tool, arguments)).replaceAll("\"ageSeconds\":[0-9.E-]+", "\"ageSeconds\":0");
    }

    private static String text(McpSchema.CallToolResult result) {
        return (Boolean.TRUE.equals(result.isError()) ? "ERROR " : "") + ((McpSchema.TextContent) result.content().get(0)).text();
    }

    /** Puts things where keeper 3 does not see, each is checked to be there and to be unseen */
    private void plant(LevelWorld w, List<Long> planted) {
        Vigil vigil = w.vigil();
        for (int[] area : new int[][]{LAND, HOLE}) {
            for (int y = area[1] - 1; y <= area[3] + 1; y++) {
                for (int x = area[0] - 1; x <= area[2] + 1; x++) {
                    assertFalse(vigil.sees(new Point(x, y)), "keeper 3 sees " + x + ", " + y + " at the start");
                }
            }
        }
        // Dug out rock, land, gold and mana of keeper 4
        assertTrue(changed(tools.call("setup_terrain", Map.of("x1", HOLE[0], "y1", HOLE[1], "x2", HOLE[2], "y2", HOLE[3], "to", "dug"))) > 0);
        assertTrue(changed(tools.call("setup_terrain", Map.of("x1", LAND[0], "y1", LAND[1], "x2", LAND[2], "y2", LAND[3], "to", "claimed",
                "player", (int) ENEMY))) >= 12);
        call("setup_set", Map.of("player", (int) ENEMY, "gold", 9000, "mana", 4321));
        // A room, tagged rock, a trap, a door and loose gold
        int rooms = w.map().getRoomControllers().size();
        Room lair = w.level().getRooms().stream().filter(r -> r.getName().equals("Lair")).findFirst().orElseThrow();
        w.world().build(new Vector2f(LAND[0], LAND[1]), new Vector2f(LAND[0] + 1, LAND[1] + 1), ENEMY, lair.getRoomId());
        // The game builds a room tile by tile as its ticks go by: only that part of a tick is run here
        try {
            Method build = w.world().getClass().getDeclaredMethod("processRoomActions");
            build.setAccessible(true);
            for (int i = 0; i < 40; i++) {
                build.invoke(w.world());
            }
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
        assertEquals(rooms + 1, w.map().getRoomControllers().size(), "the Lair of keeper 4");
        w.map().selectTiles(new Vector2f(LAND[0] - 3, LAND[1]), new Vector2f(LAND[0] - 2, LAND[3]), true, ENEMY);
        assertTrue(w.map().getMapData().getTile(new Point(LAND[0] - 2, LAND[1])).isSelected(ENEMY), "the tag of keeper 4");
        EntityId trap = w.world().getTrapsController().addTrap(w.level().getTraps().get(0).getTrapId(), new Point(LAND[2], LAND[1]), ENEMY);
        assertTrue(w.entityData().getComponent(trap, TrapComponent.class) != null);
        EntityId door = w.world().getDoorsController().addDoorBlueprint(w.level().getDoors().get(0).getDoorId(), new Point(LAND[2] - 1, LAND[1]), ENEMY);
        assertTrue(w.entityData().getComponent(door, DoorComponent.class) != null);
        EntityId gold = w.world().getObjectsController().addLooseGold(LAND[2], LAND[3], 777, 2000);
        // Creatures of keeper 4 and of the heroes, one attacks another
        long goblin = spawn("Goblin", ENEMY, LAND[2], LAND[1] + 2);
        long second = spawn("Goblin", ENEMY, LAND[2] - 1, LAND[1] + 2);
        long hero = spawn("Goblin", (short) 1, HOLE[0] + 1, HOLE[1] + 1);
        w.entityData().setComponent(new EntityId(goblin), new AttackTarget(new EntityId(second)));
        assertTrue(Attacks.current(w).stream().anyMatch(pair -> pair.attacker().getId() == goblin), "the attack of the Goblin");
        EntityId box = w.world().getObjectsController().loadObject(ObjectsController.OBJECT_SPECIAL_HEAL_ALL_ID, (short) 0, HOLE[0] + 1, HOLE[1] + 1);
        planted.addAll(List.of(goblin, second, hero, trap.getId(), door.getId(), gold.getId(), box.getId()));
    }

    private long spawn(String creature, short owner, int x, int y) {
        McpSchema.CallToolResult result = tools.call("setup_spawn", Map.of("creature", creature, "owner", (int) owner, "level", 3, "x", x, "y", y));
        assertFalse(Boolean.TRUE.equals(result.isError()), text(result));
        return Long.parseLong(text(result).replaceAll("(?s).*\"entity\":(\\d+).*", "$1"));
    }

    private void call(String tool, Map<String, Object> arguments) {
        McpSchema.CallToolResult result = tools.call(tool, arguments);
        assertFalse(Boolean.TRUE.equals(result.isError()), tool + ": " + text(result));
    }

    private static int changed(McpSchema.CallToolResult result) {
        assertFalse(Boolean.TRUE.equals(result.isError()), text(result));
        return Integer.parseInt(text(result).replaceAll("(?s).*\"changed\":(\\d+).*", "$1"));
    }

    private static Object[] ask(String tool, Object... keysAndValues) {
        Map<String, Object> arguments = new LinkedHashMap<>();
        for (int i = 0; i < keysAndValues.length; i += 2) {
            arguments.put((String) keysAndValues[i], keysAndValues[i + 1]);
        }
        return new Object[]{tool, arguments};
    }

    /** Every call of the test, the reads first: the things an agent would ask to find out what it is not shown */
    private static List<Object[]> calls(List<Long> ids) {
        int lx = LAND[2];
        int ly = LAND[1] + 2;
        List<Object[]> calls = new ArrayList<>();
        calls.add(ask("level_status"));
        calls.add(ask("level_summary"));
        calls.add(ask("level_creatures"));
        calls.add(ask("level_creatures", "owner", 4));
        calls.add(ask("level_creatures", "owner", 1, "short", true));
        calls.add(ask("level_creatures", "state", "fighting"));
        calls.add(ask("level_creatures", "x1", 20, "y1", 20, "x2", 40, "y2", 40));
        calls.add(ask("level_map"));
        calls.add(ask("level_map", "x1", 20, "y1", 20, "x2", 40, "y2", 40));
        calls.add(ask("level_map", "x1", LAND[0], "y1", LAND[1], "x2", LAND[2], "y2", LAND[3], "details", true));
        calls.add(ask("level_map", "x1", HOLE[0], "y1", HOLE[1], "x2", HOLE[2], "y2", HOLE[3], "details", true));
        for (String has : List.of("gold", "gems", "trap", "door", "room")) {
            calls.add(ask("level_map", "has", has));
        }
        for (String owner : List.of("me", "enemy", "neutral")) {
            calls.add(ask("level_map", "owner", owner));
            calls.add(ask("level_map", "owner", owner, "countOnly", true));
        }
        calls.add(ask("level_map", "room", "lair"));
        calls.add(ask("level_map", "terrain", "dirt path"));
        for (String filter : List.of("tagged", "flashed", "damaged", "diggable", "buildable", "claimable")) {
            calls.add(ask("level_map", filter, true));
        }
        calls.add(ask("level_map", "diggable", true, "near", List.of(HOLE[0], HOLE[1]), "radius", 6));
        for (int[] area : new int[][]{LAND, HOLE}) {
            for (int y = area[1] - 3; y <= area[3]; y++) {
                for (int x = area[0] - 3; x <= area[2]; x++) {
                    calls.add(ask("level_tile", "x", x, "y", y));
                }
            }
        }
        calls.add(ask("level_tile", "x", 12, "y", 12));
        calls.add(ask("level_attacks"));
        calls.add(ask("level_attacks", "targetOwner", 4));
        calls.add(ask("level_research"));
        calls.add(ask("level_tasks"));
        calls.add(ask("level_tasks", "player", 4));
        calls.add(ask("level_available"));
        calls.add(ask("level_portal_creatures"));
        calls.add(ask("level_events"));
        calls.add(ask("level_events", "kind", EVERY_KIND, "limit", 2000));
        calls.add(ask("level_compare_strength", "x", lx, "y", ly));
        calls.add(ask("level_compare_strength", "x", lx, "y", ly, "radius", 12));
        calls.add(ask("level_compare_strength", "x", HOLE[0] + 1, "y", HOLE[1] + 1, "ids", List.of(ids.get(0))));
        calls.add(ask("level_can_dig", "x1", LAND[0] - 3, "y1", LAND[1], "x2", LAND[2], "y2", LAND[3]));
        calls.add(ask("level_can_dig", "x1", HOLE[0] - 1, "y1", HOLE[1] - 1, "x2", HOLE[2] + 1, "y2", HOLE[3] + 1));
        calls.add(ask("level_dig_path", "toX", lx, "toY", ly));
        calls.add(ask("level_dig_path", "x", 12, "y", 15, "toX", HOLE[0] + 1, "toY", HOLE[1] + 1));
        calls.add(ask("level_line_of_sight", "x", 12, "y", 15, "toX", lx, "toY", ly));
        calls.add(ask("level_line_of_sight", "x", HOLE[0], "y", HOLE[1], "toX", HOLE[2], "toY", HOLE[3]));
        for (long id : ids) {
            calls.add(ask("level_line_of_sight", "x", 12, "y", 15, "id", id));
            calls.add(ask("level_pick_up", "id", id));
            calls.add(ask("level_slap", "id", id));
            calls.add(ask("level_drop", "id", id, "x", 12, "y", 15));
            calls.add(ask("level_cast_spell", "spell", "Thunderbolt", "id", id));
            calls.add(ask("level_cast_spell", "spell", "Heal", "id", id));
            calls.add(ask("level_cast_spell", "spell", "Possession", "id", id));
            calls.add(ask("level_camera", "follow", id));
            calls.add(ask("level_drop_gold", "id", id));
            calls.add(ask("level_drop_chicken", "id", id));
            calls.add(ask("level_dismiss", "id", id));
            calls.add(ask("level_possess", "id", id, "waitSeconds", 0));
            calls.add(ask("level_possessed_attack", "target", id, "waitSeconds", 0));
            calls.add(ask("level_possessed_cast", "spell", 1, "target", id, "waitSeconds", 0));
        }
        // The actions, where keeper 3 does not see
        for (int[] at : new int[][]{{lx, ly}, {LAND[0], LAND[1]}, {LAND[2] - 1, LAND[1]}, {HOLE[0] + 1, HOLE[1] + 1}, {LAND[0] - 2, LAND[1]}}) {
            calls.add(ask("level_call_to_arms", "x", at[0], "y", at[1]));
            calls.add(ask("level_cast_spell", "spell", "Thunderbolt", "x", at[0], "y", at[1]));
            calls.add(ask("level_cast_spell", "spell", "Create Imp", "x", at[0], "y", at[1]));
            calls.add(ask("level_place_door", "door", "Wooden Door", "x", at[0], "y", at[1]));
            calls.add(ask("level_place_trap", "trap", "Sentry Trap", "x", at[0], "y", at[1]));
            calls.add(ask("level_sell", "x1", at[0], "y1", at[1]));
            calls.add(ask("level_lock_door", "x", at[0], "y", at[1], "locked", true));
            calls.add(ask("level_open_box", "x", at[0], "y", at[1]));
            calls.add(ask("level_drop_all", "x", at[0], "y", at[1]));
            calls.add(ask("level_gather_fighters", "x", at[0], "y", at[1]));
            calls.add(ask("level_drop_gold", "x", at[0], "y", at[1], "amount", 10));
            calls.add(ask("level_drop_chicken", "x", at[0], "y", at[1]));
            calls.add(ask("level_possessed_walk", "x", at[0], "y", at[1], "waitSeconds", 0));
            calls.add(ask("level_push", "x", at[0], "y", at[1], "guard", 0, "imps", 0));
            calls.add(ask("level_push", "stop", true));
            calls.add(ask("level_build_room", "type", "Lair", "x1", at[0], "y1", at[1], "x2", at[0] + 1, "y2", at[1] + 1));
            calls.add(ask("level_camera", "x", at[0], "y", at[1]));
        }
        calls.add(ask("level_sell", "x1", LAND[0] - 3, "y1", LAND[1] - 1, "x2", LAND[2] + 1, "y2", LAND[3] + 1));
        calls.add(ask("level_cast_spell", "spell", "Sight of Evil", "x", 40, "y", 10));
        calls.add(ask("level_cancel_call_to_arms"));
        calls.add(ask("level_possessed"));
        calls.add(ask("level_release"));
        calls.add(ask("level_pause"));
        calls.add(ask("level_resume"));
        // Tagging in the dark, and what the keeper is told of it afterwards
        calls.add(ask("level_tag_tiles", "x1", LAND[0] - 3, "y1", LAND[1], "x2", LAND[2], "y2", LAND[3]));
        calls.add(ask("level_tag_tiles", "x1", HOLE[0] - 1, "y1", HOLE[1] - 1, "x2", HOLE[2] + 1, "y2", HOLE[3] + 1));
        calls.add(ask("level_tag_tiles", "x1", 14, "y1", 14, "x2", HOLE[0], "y2", HOLE[1]));
        calls.add(ask("level_map", "tagged", true));
        calls.add(ask("level_map"));
        calls.add(ask("level_tile", "x", HOLE[0] + 1, "y", HOLE[1] + 1));
        calls.add(ask("level_tile", "x", LAND[0] - 2, "y", LAND[1]));
        calls.add(ask("level_tasks"));
        calls.add(ask("level_tag_tiles", "x1", HOLE[0] - 1, "y1", HOLE[1] - 1, "x2", HOLE[2] + 1, "y2", HOLE[3] + 1, "tag", false));
        calls.add(ask("level_status"));
        calls.add(ask("level_summary"));
        return calls;
    }
}
