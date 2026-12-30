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

import io.modelcontextprotocol.json.McpJsonMapper;
import io.modelcontextprotocol.json.TypeRef;
import io.modelcontextprotocol.spec.McpSchema;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import toniarts.openkeeper.game.controller.LevelWorld;
import toniarts.openkeeper.utils.Point;

/**
 * The tools that set a game up for a test. The server only has them when it is started with them; the tests on a
 * level need the Dungeon Keeper II data and are skipped without it.
 */
@ExtendWith(Dk2SettingGuard.class)
class LevelSetupToolsTest {

    private static final List<String> SETUP_TOOLS = List.of("setup_spawn", "setup_set", "setup_unlock", "setup_terrain", "setup_room", "setup_save", "setup_load");

    private final McpJsonMapper json = McpWorldServer.jsonMapper();
    private WorldTools tools;

    @AfterEach
    void tearDown() {
        if (tools != null) {
            tools.close();
        }
    }

    private void withLevels() {
        LevelConfig config = LevelConfig.fromEnvironment();
        try {
            config.resolve("1");
        } catch (ToolException e) {
            assumeTrue(false, "SKIPPED, no Dungeon Keeper II data: " + e.getMessage());
        }
        tools = new WorldTools(json, () -> config, true);
    }

    private McpSchema.CallToolResult raw(String name, Object... keysAndValues) {
        Map<String, Object> arguments = new HashMap<>();
        for (int i = 0; i < keysAndValues.length; i += 2) {
            arguments.put((String) keysAndValues[i], keysAndValues[i + 1]);
        }
        return tools.call(name, arguments);
    }

    private static String text(McpSchema.CallToolResult result) {
        return ((McpSchema.TextContent) result.content().get(0)).text();
    }

    private Map<String, Object> ok(String name, Object... keysAndValues) {
        McpSchema.CallToolResult result = raw(name, keysAndValues);
        assertFalse(result.isError(), () -> name + " failed: " + text(result));
        try {
            return json.readValue(text(result), new TypeRef<Map<String, Object>>() {
            });
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private String error(String name, Object... keysAndValues) {
        McpSchema.CallToolResult result = raw(name, keysAndValues);
        assertTrue(result.isError(), () -> name + " should fail: " + text(result));
        return text(result);
    }

    @SuppressWarnings("unchecked")
    private static <T> T get(Object map, String key) {
        return (T) ((Map<String, Object>) map).get(key);
    }

    private Map<String, Object> player(int id) {
        List<Map<String, Object>> players = get(ok("level_status"), "players");
        return players.stream().filter(p -> p.get("id").equals(id)).findFirst().orElseThrow();
    }

    @Test
    void theServerHasTheSetupToolsOnlyWhenItIsStartedWithThem() {
        tools = new WorldTools(json, () -> new LevelConfig(null, null));
        List<String> names = tools.definitions().stream().map(McpSchema.Tool::name).toList();
        for (String tool : SETUP_TOOLS) {
            assertFalse(names.contains(tool), tool);
            assertTrue(error(tool).contains("unknown tool"), tool);
        }
        tools.close();

        tools = new WorldTools(json, () -> new LevelConfig(null, null), true);
        List<String> withSetup = tools.definitions().stream().map(McpSchema.Tool::name).toList();
        assertEquals(names.size() + SETUP_TOOLS.size(), withSetup.size());
        assertEquals(SETUP_TOOLS, withSetup.subList(names.size(), withSetup.size()));
        assertEquals(withSetup.size(), tools.specifications().size());
        assertTrue(error("setup_spawn", "creature", "Goblin", "x", 1, "y", 1).contains("no level is loaded"));
        assertTrue(error("setup_set", "gold", 1).contains("no level is loaded"));
    }

    @Test
    void aCreatureIsSpawnedAndItsHealthSet() {
        withLevels();
        ok("load_level", "level", "Small");
        Map<String, Object> spawned = ok("setup_spawn", "creature", "goblin", "level", 4, "owner", 4, "x", 12, "y", 16);
        assertEquals("Goblin", spawned.get("creature"));
        ok("level_step", "ticks", 1);
        List<Map<String, Object>> creatures = get(ok("level_creatures", "owner", 4), "creatures");
        Map<String, Object> goblin = creatures.stream().filter(c -> c.get("id").equals(spawned.get("entity"))).findFirst().orElseThrow();
        assertEquals("Goblin", goblin.get("type"));
        assertEquals(4, goblin.get("level"));

        Map<String, Object> hurt = ok("setup_set", "entity", spawned.get("entity"), "health", 7);
        assertEquals(7, hurt.get("health"));
        assertEquals(goblin.get("maxHealth"), hurt.get("maxHealth"));

        assertTrue(error("setup_spawn", "creature", "Gobbo", "x", 12, "y", 16).contains("no creature 'Gobbo'"));
        assertTrue(error("setup_spawn", "creature", "Goblin", "x", 99, "y", 16).contains("outside the map"));
        assertTrue(error("setup_spawn", "creature", "Goblin", "owner", 9, "x", 12, "y", 16).contains("no player 9"));
        assertTrue(error("setup_set", "health", 7).contains("'entity'"));
        assertTrue(error("setup_set", "entity", 1, "health", 7).contains("no entity 1 with health"));
        assertTrue(error("setup_set").contains("gold, mana or health"));
    }

    @Test
    void goldManaAndWhatCanBeBuiltAreSet() {
        withLevels();
        ok("load_level", "level", "Small");
        assertEquals(3000, player(3).get("gold"));
        Map<String, Object> set = ok("setup_set", "gold", 1234, "mana", 5000);
        assertEquals(1234, set.get("gold"));
        assertEquals(5000, set.get("mana"));
        assertEquals(1234, player(3).get("gold"));
        assertEquals(5000, player(3).get("mana"));
        assertEquals(3000, player(4).get("gold"));
        assertEquals(9000, ok("setup_set", "player", 4, "gold", 9000).get("gold"));

        ok("load_level", "level", "1");
        List<?> before = get(ok("level_available"), "rooms");
        assertEquals(List.of("rooms"), ok("setup_unlock", "what", "rooms").get("unlocked"));
        List<?> after = get(ok("level_available"), "rooms");
        assertTrue(after.size() > before.size(), () -> before + " -> " + after);
        assertEquals(List.of("rooms", "spells", "doors_traps"), ok("setup_unlock").get("unlocked"));
        assertTrue(error("setup_unlock", "what", "creatures").contains("'what' must be"));
    }

    @Test
    void tilesAreDugAndClaimedAtOnce() {
        withLevels();
        ok("load_level", "level", "Small");
        assertEquals(true, ok("level_tile", "x", 20, "y", 12).get("solid"));
        Map<String, Object> dug = ok("setup_terrain", "x1", 20, "y1", 12, "x2", 21, "y2", 12, "to", "dug");
        assertEquals(2, dug.get("changed"));
        Map<String, Object> tile = ok("level_tile", "x", 20, "y", 12);
        assertEquals(false, tile.get("solid"));
        assertEquals(2, tile.get("owner"));

        Map<String, Object> claimed = ok("setup_terrain", "x1", 20, "y1", 12, "x2", 22, "y2", 12, "to", "claimed");
        assertEquals(3, claimed.get("changed"));
        for (int x = 20; x <= 22; x++) {
            Map<String, Object> mine = ok("level_tile", "x", x, "y", 12);
            assertEquals(false, mine.get("solid"), mine.toString());
            assertEquals(3, mine.get("owner"), mine.toString());
        }
        assertEquals(0, ok("setup_terrain", "x1", 20, "y1", 12, "x2", 22, "y2", 12, "to", "claimed").get("changed"));
        assertTrue(error("setup_terrain", "x1", 20, "y1", 12, "x2", 99, "y2", 12, "to", "dug").contains("outside the map"));
    }

    @Test
    void aReinforcedWallIsDugOutInOneCall() {
        withLevels();
        ok("load_level", "level", "Small");
        // A wall next to the first claimed land of the keeper, which imps reinforce
        LevelWorld w = tools.level();
        short wall = w.level().getTerrain(w.map().getMapData().getTile(20, 12).getTerrainId()).getMaxHealthTypeTerrainId();
        w.world().alterTerrain(new Point(20, 12), wall, LevelWorld.KEEPER);
        assertEquals("Reinforced Wall", get(ok("level_tile", "x", 20, "y", 12), "terrain"), "the test needs one");
        assertEquals(1, ok("setup_terrain", "x1", 20, "y1", 12, "x2", 20, "y2", 12, "to", "claimed").get("changed"));
        assertEquals(false, ok("level_tile", "x", 20, "y", 12).get("solid"));
        assertEquals(3, ok("level_tile", "x", 20, "y", 12).get("owner"));
    }

    @Test
    void aKeeperGetsARoomForNothing() {
        withLevels();
        ok("load_level", "level", "Small", "players", List.of(3, 4));
        int gold = tools.level().gold((short) 4);
        Map<String, Object> built = ok("setup_room", "type", "training room", "x1", 20, "y1", 12, "x2", 22, "y2", 14, "player", 4);
        assertEquals("Training Room", built.get("room"));
        assertEquals(9, built.get("built"));
        assertEquals(0, built.get("notBuilt"));
        assertEquals(9, built.get("tiles"), "one room, not nine");
        assertEquals(gold, tools.level().gold((short) 4), "it costs nothing");
        assertEquals("Training Room", get(get(ok("level_tile", "x", 21, "y", 13), "room"), "type"));
        assertEquals(4, ok("level_tile", "x", 21, "y", 13).get("owner"));
        assertTrue(tools.level().map().getRoomControllerByCoordinates(new Point(21, 13)).getFloorFurnitureCount() > 0, "with its furniture");
        assertTrue(error("setup_room", "type", "Lair", "x1", 20, "y1", 12, "x2", 22, "y2", 14).contains("9 have a room already"));

        // Without a type the room that is there changes its owner
        Map<String, Object> taken = ok("setup_room", "x1", 20, "y1", 12);
        assertEquals(4, taken.get("ownerBefore"));
        assertEquals(9, taken.get("tiles"));
        assertEquals(3, ok("level_tile", "x", 22, "y", 14).get("owner"));
        assertTrue(error("setup_room", "x1", 25, "y1", 12).contains("no room on 25, 12"));
        assertTrue(error("setup_room", "x1", 20, "y1", 12, "player", 5).contains("has no player 5"));
        ok("level_step", "seconds", 5);
    }

    @Test
    void aRoomTheKeeperDoesNotHaveIsLaidAndStaysLocked() {
        withLevels();
        ok("load_level", "level", "level1");
        assertFalse(ok("level_available").toString().contains("Temple"), "the test needs a room that level 1 doesn't have");
        assertEquals(9, ok("setup_room", "type", "Temple", "x1", 13, "y1", 32, "x2", 15, "y2", 34).get("built"));
        assertFalse(ok("level_available").toString().contains("Temple"), "the keeper can't build one himself");
    }

    @Test
    void aGameIsSavedAndLoadedAgain(@TempDir Path folder) {
        withLevels();
        ok("load_level", "level", "Small", "computer", List.of(4));
        ok("setup_set", "gold", 1234);
        ok("level_step", "seconds", 60);
        Map<String, Object> parts = get(ok("level_hash", "detail", true), "parts");
        Map<String, Object> creatures = ok("level_creatures");
        Path file = folder.resolve("saves").resolve("small.sav");
        Map<String, Object> saved = ok("setup_save", "file", file.toString());
        assertEquals(60.0, saved.get("time"));
        assertTrue(Files.isRegularFile(file));

        // Another level in between, the save brings the first one back as it was
        ok("load_level", "level", "1");
        Map<String, Object> loaded = ok("setup_load", "file", file.toString(), "computer", List.of(4));
        assertEquals("Small", loaded.get("level"));
        Map<String, Object> status = ok("level_status");
        assertEquals(60.0, status.get("time"));
        assertEquals(1234, player(3).get("gold"));
        // A save leaves out what only the picture needs and the tasks that were handed out, a loaded game numbers
        // the moves anew and makes two entities for its keepers; all the rest is the same. The game also makes a
        // second GameSpeed, and notes the creature types that a Portal can attract by now when the systems start
        Map<String, Object> loadedParts = get(ok("level_hash", "detail", true), "parts");
        for (String part : List.of("CreatureMotion", "SimulationTime", "TaskComponent", "Position", "Owner", "GameSpeed", "CreatureTypeAttraction")) {
            parts.remove(part);
            loadedParts.remove(part);
        }
        assertEquals(parts, loadedParts);
        assertEquals(get(creatures, "count"), (Integer) get(ok("level_creatures"), "count"));
        ok("level_step", "seconds", 30);
        assertEquals(90.0, ok("level_status").get("time"));
        assertEquals(0, ok("level_errors").get("exceptions"));

        assertTrue(error("setup_load", "file", folder.resolve("none.sav").toString()).contains("can't be read"));
    }
}
