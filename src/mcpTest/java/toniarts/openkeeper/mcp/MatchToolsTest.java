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

import com.simsilica.es.EntityId;
import io.modelcontextprotocol.json.McpJsonMapper;
import io.modelcontextprotocol.json.TypeRef;
import io.modelcontextprotocol.spec.McpSchema;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import toniarts.openkeeper.game.component.Death;
import toniarts.openkeeper.game.component.Health;
import toniarts.openkeeper.game.component.Objective;
import toniarts.openkeeper.game.controller.LevelWorld;
import toniarts.openkeeper.tools.convert.map.Thing;
import toniarts.openkeeper.utils.Point;

/**
 * What the players of the first matches asked of the tools, on the skirmish map Small: which tiles a room order left
 * out and why, the same owner words in level_map and level_creatures, no dead in the creature list, what to do next in
 * level_summary. Needs the Dungeon Keeper II data and is skipped without it.
 */
@ExtendWith(Dk2SettingGuard.class)
class MatchToolsTest {

    private final McpJsonMapper json = McpWorldServer.jsonMapper();
    private WorldTools tools;

    @AfterEach
    void tearDown() {
        if (tools != null) {
            tools.close();
        }
        System.clearProperty(Sight.MODE_PROPERTY);
        System.clearProperty(WorldTools.CALL_COST_PROPERTY);
        System.clearProperty(Sight.REFEREE_PROPERTY);
    }

    private void small() {
        LevelConfig config = LevelConfig.fromEnvironment();
        try {
            config.resolve("Small");
        } catch (ToolException e) {
            assumeTrue(false, "SKIPPED, no Dungeon Keeper II data: " + e.getMessage());
        }
        tools = new WorldTools(json, () -> config, true);
        ok("load_level", "level", "Small", "players", List.of(3, 4));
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

    @Test
    void aRoomOrderSaysWhichTilesItLeftOutAndWhy() {
        small();
        ok("setup_unlock");
        assertEquals(9, ok("setup_terrain", "x1", 16, "y1", 10, "x2", 18, "y2", 12, "to", "claimed").get("changed"));
        Map<String, Object> built = ok("level_build_room", "type", "Lair", "x1", 16, "y1", 10, "x2", 19, "y2", 12);
        assertEquals(9, built.get("tilesOrdered"));
        assertEquals(3, built.get("tilesLeftOut"));
        assertEquals(Map.of("notDug", List.of(List.of(19, 10), List.of(19, 11), List.of(19, 12))), built.get("leftOut"));
        ok("level_step", "ticks", 40);
        assertEquals("nothing to build: the whole rectangle is Lair of yours already",
                error("level_build_room", "type", "Lair", "x1", 16, "y1", 10, "x2", 18, "y2", 12));
        String mixed = error("level_build_room", "type", "Hatchery", "x1", 18, "y1", 12, "x2", 19, "y2", 12);
        assertTrue(mixed.contains("1 another room") && mixed.contains("1 not dug out"), mixed);
    }

    @Test
    void theOwnerWordsOfTheMapWorkForCreaturesAndTheNumbersForTheMap() {
        small();
        Map<String, Object> goblin = ok("setup_spawn", "creature", "Goblin", "owner", 4, "x", 12, "y", 15);
        assertEquals(ok("level_creatures", "owner", 3), ok("level_creatures", "owner", "me"));
        assertEquals(ok("level_creatures", "owner", 4), ok("level_creatures", "owner", "enemy"));
        assertEquals(5, ok("level_creatures", "owner", "enemy").get("count"), "the four imps of keeper 4 and the Goblin");
        assertEquals(0, ok("level_creatures", "owner", "neutral").get("count"));
        assertTrue(error("level_creatures", "owner", "them").contains("me, enemy or neutral"));
        assertEquals(ok("level_map", "owner", "me").get("hits"), ok("level_map", "owner", 3).get("hits"));
        assertEquals(ok("level_map", "owner", "enemy").get("hits"), ok("level_map", "owner", "4").get("hits"));

        // The dead are no creatures to count
        EntityId id = new EntityId(((Number) goblin.get("entity")).longValue());
        tools.level().entityData().removeComponent(id, Health.class);
        tools.level().entityData().setComponent(id, new Death(tools.level().time()));
        assertEquals(4, ok("level_creatures", "owner", 4).get("count"));
        List<Map<String, Object>> withDead = get(ok("level_creatures", "owner", 4, "dead", true), "creatures");
        assertEquals(5, withDead.size());
        assertEquals(0, withDead.stream().filter(c -> c.get("id").equals(goblin.get("entity"))).findFirst().orElseThrow().get("health"));
    }

    @Test
    void theSummarySaysWhatToDoNextInAFewLines() {
        small();
        ok("level_step", "ticks", 40);
        Map<String, Object> start = ok("level_summary");
        assertEquals(16000, start.get("goldCapacity"));
        List<String> todo = get(start, "todo");
        assertEquals(4, todo.size(), todo.toString());
        assertTrue(todo.get(0).startsWith("You have no Portal"), todo.toString());
        assertTrue(todo.get(1).startsWith("Order the next room now, ahead of the gold: level_build_room type=\"Lair\" x1="), todo.toString());
        assertTrue(todo.get(2).startsWith("No gold is tagged, so none comes in: tag ["), todo.toString());
        assertTrue(todo.get(3).startsWith("4 imps are idle and nothing is ordered"), todo.toString());
        assertFalse(start.containsKey("nextCreatureIn"), "no Portal yet");

        ok("setup_set", "gold", 16000, "mana", 9999999);
        ok("level_tag_tiles", "x1", 30, "y1", 20, "x2", 31, "y2", 21);
        ok("level_step", "ticks", 8);
        todo = get(ok("level_summary"), "todo");
        assertEquals(LevelSummary.MAX_TODO, todo.size(), todo.toString());
        assertTrue(todo.get(0).startsWith("You have no Portal"), todo.toString());
        assertTrue(todo.get(1).startsWith("16000 gold lies unspent. Order the next room now"), todo.toString());
        assertTrue(todo.get(3).startsWith("Your Treasuries are full (16000 gold)"), todo.toString());
        assertFalse(todo.get(3).contains("Create Imp "), "those there are stand idle: " + todo);
        List<Object> imps = ((List<Map<String, Object>>) ok("level_creatures", "owner", "me", "type", "Imp").get("creatures")).stream().limit(3).map(c -> c.get("id")).toList();
        ok("level_pick_up", "ids", imps);
        assertTrue(todo().get(3).contains("Mana is at its maximum (") && todo().get(3).contains("Create Imp "), todo().toString());
        ok("level_drop", "ids", imps, "x", 12, "y", 15);
        assertFalse(todo().toString().contains("Treasuries are full"), "told once, not on every look");
        ok("level_step", "seconds", 130);
        assertTrue(todo().get(3).startsWith("Your Treasuries are full (16000 gold, for 2 minutes now)"), todo().toString());

        ok("setup_set", "gold", 6000, "mana", 0);
        ok("level_tag_tiles", "x1", 30, "y1", 20, "x2", 31, "y2", 21, "tag", false);
        ok("level_tag_tiles", "x1", 15, "y1", 12, "x2", 15, "y2", 12);
        ok("level_step", "ticks", 4);
        todo = get(ok("level_summary"), "todo");
        assertTrue(todo.get(1).startsWith("6000 gold lies unspent. Order the next room now"), todo.toString());

        ok("setup_room", "type", "Treasury", "x1", 16, "y1", 10, "x2", 18, "y2", 12);
        ok("setup_set", "gold", 25000);
        ok("level_step", "ticks", 4);
        todo = get(ok("level_summary"), "todo");
        assertEquals(1, todo.stream().filter(l -> l.contains("gold lies unspent")).count(), "told once: " + todo);
    }

    @Test
    void theResearchTellsItsShelvesAndASpellItsRecharge() {
        small();
        Map<String, Object> research = ok("level_research");
        assertEquals("0/0", research.get("shelves"), "no Library yet");
        assertTrue(((String) research.get("blocked")).startsWith("you have no Library: it needs a Book Case"), research.toString());
        ok("setup_unlock");
        List<Map<String, Object>> spells = get(ok("level_available"), "spells");
        assertFalse(spells.isEmpty());
        assertTrue(spells.stream().noneMatch(s -> s.containsKey("rechargeLeft")), "nothing was cast: " + spells);
    }

    @Test
    void gatheredFightersThatLeaveAreAnEventAndTheAnswerSaysWhatHoldsThem() {
        small();
        assertEquals(9, ok("setup_terrain", "x1", 16, "y1", 10, "x2", 18, "y2", 12, "to", "claimed").get("changed"));
        Map<String, Object> first = ok("setup_spawn", "creature", "Goblin", "x", 16, "y", 10);
        Map<String, Object> second = ok("setup_spawn", "creature", "Goblin", "x", 16, "y", 11);
        ok("level_step", "ticks", 2);
        Map<String, Object> gathered = ok("level_gather_fighters", "x", 18, "y", 12);
        List<Object> moved = get(gathered, "moved");
        assertEquals(2, moved.size(), gathered.toString());
        String hold = get(gathered, "hold");
        assertTrue(hold.contains("Only Call to Arms holds them at a place, and you do not have it yet: "), hold);
        ok("level_step", "ticks", 2);
        assertEquals(List.of(), ok("level_events", "kind", "fighters_left").get("events"));

        // Both are gone from the place: they walk off, or the hand takes them once they have got up from the drop
        ok("level_step", "ticks", 40);
        raw("level_pick_up", "id", first.get("entity"));
        raw("level_pick_up", "id", second.get("entity"));
        ok("level_step", "ticks", 2);
        List<Map<String, Object>> events = get(ok("level_events", "kind", "fighters_left"), "events");
        assertEquals(1, events.size(), events.toString());
        assertEquals(0, events.get(0).get("stayed"));
        assertEquals(2, events.get(0).get("gathered"));
        assertEquals(List.of(18, 12), events.get(0).get("tile"));
        ok("level_step", "ticks", 8);
        assertEquals(1, ((List<?>) ok("level_events", "kind", "fighters_left").get("events")).size(), "told once");

        ok("setup_unlock", "what", "spells");
        hold = LevelActionTools.callToArmsHint(tools.level());
        assertTrue(hold.contains("Only Call to Arms holds them at a place: ") && hold.contains("a second while it stands"), hold);
    }

    @Test
    void aGatherLeavesTheResearchersAtTheirBooksUnlessAsked() {
        small();
        ok("setup_terrain", "x1", 16, "y1", 10, "x2", 18, "y2", 12, "to", "claimed");
        Number reader = (Number) ok("setup_spawn", "creature", "Goblin", "x", 16, "y", 10).get("entity");
        ok("setup_spawn", "creature", "Goblin", "x", 16, "y", 11);
        ok("level_step", "ticks", 2);
        com.simsilica.es.EntityId id = new com.simsilica.es.EntityId(reader.longValue());
        toniarts.openkeeper.game.component.TaskComponent research = new toniarts.openkeeper.game.component.TaskComponent(
                1, null, new toniarts.openkeeper.utils.Point(16, 10), toniarts.openkeeper.game.task.TaskType.RESEARCH, 0, true);
        tools.level().entityData().setComponent(id, research);

        Map<String, Object> gathered = ok("level_gather_fighters", "x", 18, "y", 12);
        assertEquals(1, ((List<?>) gathered.get("moved")).size(), gathered.toString());
        Map<String, List<Object>> leftOut = get(gathered, "leftOut");
        assertEquals(List.of(reader.intValue()), leftOut.get("researching").stream().map(n -> ((Number) n).intValue()).toList());
        assertNull(gathered.get("heart"), "no enemy Heart is near");

        tools.level().entityData().setComponent(id, research);
        ok("level_step", "ticks", 40);
        tools.level().entityData().setComponent(id, research);
        gathered = ok("level_gather_fighters", "x", 18, "y", 11, "researchers", true);
        assertNull(((Map<?, ?>) gathered.get("leftOut")).get("researching"), gathered.toString());
    }

    @Test
    void theResearchersAreCountedInTheirLibraryAndComeWhenTheHomeIsAttacked() {
        small();
        ok("setup_room", "type", "Library", "x1", 16, "y1", 10, "x2", 18, "y2", 12);
        ok("setup_terrain", "x1", 19, "y1", 10, "x2", 20, "y2", 12, "to", "claimed");
        Number reader = (Number) ok("setup_spawn", "creature", "Goblin", "x", 19, "y", 10).get("entity");
        ok("level_step", "ticks", 2);
        com.simsilica.es.EntityId id = new com.simsilica.es.EntityId(reader.longValue());
        toniarts.openkeeper.game.component.TaskComponent research = new toniarts.openkeeper.game.component.TaskComponent(
                1, null, new Point(16, 10), toniarts.openkeeper.game.task.TaskType.RESEARCH, 0, true);
        tools.level().entityData().setComponent(id, research);
        Map<String, String> use = get(ok("level_summary"), "roomUse");
        assertTrue(use.get("Library researcher").startsWith("1/"), use.toString());

        // Nobody else is there to go
        Map<String, Object> gathered = ok("level_gather_fighters", "x", 20, "y", 12);
        assertEquals(List.of(), gathered.get("moved"));
        assertTrue(((String) gathered.get("researchers")).startsWith("1 fighter stays at its research"), gathered.toString());

        ok("setup_spawn", "creature", "Troll", "owner", 4, "x", 13, "y", 15);
        ok("setup_terrain", "x1", 11, "y1", 15, "x2", 13, "y2", 15, "to", "claimed");
        LevelWorld w = tools.level();
        EntityId heart = Attacks.heartOf(w, LevelWorld.KEEPER);
        toniarts.openkeeper.game.component.Health health = w.entityData().getComponent(heart, toniarts.openkeeper.game.component.Health.class);
        w.entityData().setComponent(heart, new toniarts.openkeeper.game.component.Health(health.health - 100, health.maxHealth));
        ok("level_step", "seconds", 1);
        Vigil vigil = w.vigil();
        assertTrue(vigil.current().stream().anyMatch(t -> t.what() == Vigil.What.HEART), "the Dungeon Heart is attacked");
        tools.level().entityData().setComponent(id, research);
        gathered = ok("level_gather_fighters", "x", 20, "y", 12);
        Map<String, List<Object>> leftOut = get(gathered, "leftOut");
        assertEquals(1, leftOut.get("researching").size(), "the only one stays: " + gathered);
        assertTrue(((String) gathered.get("nobodyMoved")).contains("1 at research (researchers=true)"), gathered.toString());

        // Of two one comes
        EntityId other = new EntityId(((Number) ok("setup_spawn", "creature", "Goblin", "level", 3, "x", 19, "y", 11).get("entity")).longValue());
        ok("level_step", "ticks", 2);
        w.entityData().setComponent(id, research);
        w.entityData().setComponent(other, research);
        gathered = ok("level_gather_fighters", "x", 20, "y", 12);
        leftOut = get(gathered, "leftOut");
        assertEquals(List.of(other.getId()), leftOut.get("researching").stream().map(n -> ((Number) n).longValue()).toList(), "the better one goes on: " + gathered);
        assertTrue(((String) gathered.get("researchers")).contains("The others came"), gathered.toString());
    }

    @Test
    void aGatherThatMovesNobodySaysWhy() {
        small();
        assertTrue(((String) ok("level_gather_fighters", "x", 12, "y", 15).get("nobodyMoved")).startsWith("you have no fighter"));
        ok("setup_spawn", "creature", "Goblin", "x", 12, "y", 15);
        ok("level_step", "ticks", 2);
        String why = get(ok("level_gather_fighters", "x", 12, "y", 15, "guard", 1), "nobodyMoved");
        assertEquals("nobody was moved, all your fighters are busy: 1 kept as the guard you asked for (guard=0)", why);
        assertFalse(ok("level_gather_fighters", "x", 12, "y", 15).containsKey("nobodyMoved"));
    }

    @Test
    void aDropInTheMiddleOfTheHeartGoesToTheRing() {
        small();
        Object goblin = ok("setup_spawn", "creature", "Goblin", "x", 12, "y", 15).get("entity");
        ok("level_step", "ticks", 2);
        ok("level_pick_up", "id", goblin);
        Map<String, Object> dropped = ok("level_drop", "id", goblin, "x", 12, "y", 13);
        assertTrue(((String) dropped.get("moved")).contains("it is in the middle 3x3 of the Dungeon Heart"), dropped.toString());
        ok("level_step", "ticks", 40);
        ok("level_pick_up", "id", goblin);
        assertFalse(error("level_drop", "id", goblin, "x", 40, "y", 40).isEmpty(), "nothing near takes it");
        assertFalse(ok("level_drop", "id", goblin, "x", 12, "y", 14).containsKey("moved"));
    }

    @Test
    void aTagThatLeadsToTheEnemyWarnsWhileFewCanMeetIt() {
        small();
        ok("setup_terrain", "x1", 13, "y1", 15, "x2", 20, "y2", 15, "to", "claimed");
        ok("setup_terrain", "x1", 24, "y1", 15, "x2", 26, "y2", 15, "to", "claimed", "player", 4);
        assertFalse(ok("level_tag_tiles", "x1", 22, "y1", 15, "x2", 23, "y2", 15).containsKey("warning"), "the keeper has not seen it, so nothing is said");
        tools.level().vigil().revealed(List.of(new Point(24, 15)), true);
        assertFalse(ok("level_tag_tiles", "x1", 17, "y1", 16, "x2", 18, "y2", 18).containsKey("warning"), "six tiles away");
        Map<String, Object> tagged = ok("level_tag_tiles", "x1", 21, "y1", 15, "x2", 23, "y2", 15);
        assertTrue(((String) tagged.get("warning")).startsWith("this leads to the enemy's land at [24, 15], 1 tiles from it, and you have 0 fit fighters"), tagged.toString());
        assertFalse(ok("level_tag_tiles", "x1", 21, "y1", 15, "x2", 23, "y2", 15, "tag", false).containsKey("warning"));
        goblins(LevelSummary.HOLD_FIGHTERS, 13);
        assertFalse(ok("level_tag_tiles", "x1", 21, "y1", 15, "x2", 23, "y2", 15).containsKey("warning"), "enough to meet them");
    }

    @Test
    void noRoomIsAdvisedWhereTheEnemyStands() {
        small();
        ok("setup_terrain", "x1", 16, "y1", 6, "x2", 18, "y2", 8, "to", "claimed");
        ok("setup_terrain", "x1", 27, "y1", 6, "x2", 29, "y2", 8, "to", "claimed");
        LevelWorld w = tools.level();
        assertEquals(List.of(16, 6, 18, 8), FloorPlan.free(w, w.vigil()));
        ok("setup_spawn", "creature", "Goblin", "owner", 4, "x", 16, "y", 7);
        assertEquals(List.of(27, 6, 29, 8), FloorPlan.free(w, w.vigil()));
    }

    @Test
    void whoStandsBesideTheAttackersDefends() {
        small();
        LevelWorld w = tools.level();
        ok("setup_spawn", "creature", "Black Knight", "level", 8, "x", 12, "y", 15);
        EntityId enemy = new EntityId(((Number) ok("setup_spawn", "creature", "Goblin", "owner", 4, "x", 14, "y", 15).get("entity")).longValue());
        w.entityData().setComponent(enemy, new toniarts.openkeeper.game.component.AttackTarget(Attacks.heartOf(w, LevelWorld.KEEPER)));
        assertTrue(ok("level_summary").containsKey("attack"));
        assertTrue(todo().stream().noneMatch(line -> line.contains("fighters at home fights")), "it is between two blows: " + todo());
    }

    @Test
    void theHornedReaperSaysHowLongHeStaysAndWhenHeGoes() {
        small();
        ok("setup_unlock", "what", "spells");
        ok("setup_set", "mana", 110000);
        ok("setup_terrain", "x1", 16, "y1", 10, "x2", 18, "y2", 12, "to", "claimed");
        ok("level_step", "ticks", 2);
        Map<String, Object> cast = ok("level_cast_spell", "spell", "Summon Horny", "x", 17, "y", 11);
        String stays = get(cast, "stays");
        assertTrue(stays.startsWith("the first 50 game seconds are free, then he costs 2000 mana a second"), stays);
        // No enemy that he can get to
        assertTrue(stays.contains("at once"), stays);
        ok("level_step", "seconds", 30);
        List<Map<String, Object>> events = get(ok("level_events", "kind", "reaper_left"), "events");
        assertEquals(1, events.size(), events.toString());
        assertTrue(((String) events.get(0).get("text")).startsWith("Your Horned Reaper goes back: "), events.toString());
    }

    @Test
    void landThatTheEnemyTookIsTold() {
        small();
        ok("setup_terrain", "x1", 15, "y1", 12, "x2", 26, "y2", 12, "to", "claimed");
        ok("level_step", "seconds", 2);
        assertTrue(todo().stream().noneMatch(line -> line.contains("has claimed")), todo().toString());
        for (int x = 23; x <= 26; x++) {
            tools.level().map().getMapData().getTile(x, 12).setOwnerId((short) 4);
        }
        ok("level_step", "seconds", 2);
        String line = todo().stream().filter(l -> l.startsWith("The enemy has claimed 4 tiles of your land")).findFirst().orElse(null);
        assertTrue(line != null && line.contains("at [22, 12]") && line.contains("Untag"), todo().toString());
        ok("setup_unlock", "what", "spells");
        ok("level_step", "seconds", 2);
        assertTrue(todo().stream().anyMatch(l -> l.contains("level_call_to_arms, the banner stands on any land")), todo().toString());
    }

    @Test
    void aGatherBehindTheWallOfAnEnemyHeartSaysThatTheHeartIsNotInSight() {
        small();
        ok("setup_terrain", "x1", 27, "y1", 33, "x2", 31, "y2", 36, "to", "claimed");
        ok("setup_spawn", "creature", "Goblin", "x", 28, "y", 34);
        ok("level_step", "ticks", 2);
        Map<String, Object> gathered = ok("level_gather_fighters", "x", 28, "y", 35);
        assertEquals(1, ((List<?>) gathered.get("moved")).size(), gathered.toString());
        String heart = get(gathered, "heart");
        assertTrue(heart.startsWith("they do not notice the enemy Dungeon Heart at [35, 35] from here (7 tiles"), heart);
    }

    @Test
    void theSummarySaysWhereToLookForAPortal() {
        System.setProperty(Sight.MODE_PROPERTY, "test");
        System.setProperty(Sight.REFEREE_PROPERTY, "true");
        System.setProperty(WorldTools.CALL_COST_PROPERTY, "0");
        small();
        LevelWorld w = tools.level();
        List<Point> portals = w.map().getRoomControllers().stream().filter(room -> PortalAdvice.isEntrance(w, room.getRoom()))
                .map(room -> room.getRoomInstance().getCoordinates().get(0)).toList();
        assertTrue(portals.size() > 0, "the test needs a Portal");
        assertTrue(portals.stream().noneMatch(p -> w.vigil().sees(p)), "none is seen at the start");

        Map<String, Object> search = get(ok("level_summary"), "portalSearch");
        assertEquals(0, search.get("yours"));
        assertFalse(search.containsKey("seen"), search.toString());
        List<Map<String, Object>> tunnels = get(search, "tunnels");
        assertEquals(3, tunnels.size(), search.toString());
        Point heart = w.tileOf(Attacks.heartOf(w, (short) 3));
        Set<Point> planned = new HashSet<>();
        for (Map<String, Object> tunnel : tunnels) {
            Set<Point> tiles = tiles(tunnel);
            assertTrue(tiles.stream().allMatch(p -> Vigil.distance(p, heart) <= 12), "near the Heart first: " + tunnel);
            planned.addAll(tiles);
        }
        assertTrue(planned.stream().anyMatch(p -> java.util.stream.Stream.of(new Point(p.x + 1, p.y), new Point(p.x - 1, p.y), new Point(p.x, p.y + 1),
                new Point(p.x, p.y - 1)).anyMatch(q -> !w.map().isSolid(q) && w.vigil().sees(q))), "the imps get to it: " + search);
        assertTrue(todo().stream().anyMatch(line -> line.contains("tag " + tunnels.get(0).get("tag"))), todo().toString());

        // What is tagged counts as searched, the plan goes on from there
        tag(tunnels, true);
        search = get(ok("level_summary"), "portalSearch");
        assertTrue(((Number) search.get("ordered")).intValue() > 0, search.toString());
        List<Map<String, Object>> more = get(search, "tunnels");
        assertTrue(more.stream().allMatch(tunnel -> tiles(tunnel).stream().noneMatch(planned::contains)), search.toString());
        tag(tunnels, false);

        // A tunnel straight away to the far side
        ok("level_tag_tiles", "x1", 12, "y1", 15, "x2", 12, "y2", 44);
        search = get(ok("level_summary"), "portalSearch");
        assertTrue(((Number) search.get("far")).intValue() > 5, search.toString());
        assertTrue(todo().stream().anyMatch(line -> line.contains("lead far away")), todo().toString());
        ok("level_tag_tiles", "x1", 12, "y1", 15, "x2", 12, "y2", 44, "tag", false);

        // Dug free and seen, but still nobody's
        Point portal = portals.get(0);
        ok("setup_terrain", "x1", portal.x - 2, "y1", portal.y - 2, "x2", portal.x + 4, "y2", portal.y + 4, "to", "dug");
        w.vigil().revealed(List.of(portal), true);
        Map<String, Object> summary = ok("level_summary");
        search = get(summary, "portalSearch");
        List<Map<String, Object>> seen = get(search, "seen");
        assertTrue(((Number) seen.get(0).get("distance")).intValue() > 10 && search.containsKey("tunnels"), "a far one is no reason to stop searching: " + search);
        List<Integer> tile = get(seen.get(0), "tile");
        assertTrue(PortalAdvice.isEntrance(w, w.map().getRoomControllerByCoordinates(new Point(tile.get(0), tile.get(1))).getRoom()), seen.toString());
        assertTrue(todo().stream().anyMatch(line -> line.contains("there is an unclaimed one at " + tile)), todo().toString());

        // Its own, and no other one is seen
        ok("setup_room", "x1", tile.get(0), "y1", tile.get(1));
        search = get(ok("level_summary"), "portalSearch");
        assertEquals(1, search.get("yours"));
        assertFalse(search.containsKey("seen") || search.containsKey("tunnels"), search.toString());
        // The map is laid out alike on both sides, so a second one lies where the mirror image of the first is
        List<Map<String, Object>> mirrored = get(search, "mirrored");
        for (Map<String, Object> place : mirrored) {
            List<Integer> at = get(place, "tile");
            assertTrue(portals.stream().anyMatch(p -> Vigil.distance(p, new Point(at.get(0), at.get(1))) <= 2), "a Portal lies there: " + place + ", " + portals);
        }
        assertTrue(todo().stream().anyMatch(line -> line.startsWith("One Portal is too few for an army") && line.contains("one may lie at " + mirrored.get(0).get("tile"))), todo().toString());
        for (Map<String, Object> place : mirrored) {
            tag(((List<?>) place.get("tag")).stream().map(r -> Map.<String, Object>of("tag", r)).toList(), true);
        }
        assertTrue(todo().stream().noneMatch(line -> line.contains("Portal is too few")), "it is on its way: " + todo());
    }

    @Test
    void onALevelWithoutAPortalOrAnEnemyHeartNobodyIsSentToLookForThem() {
        System.setProperty(Sight.MODE_PROPERTY, "test");
        System.setProperty(Sight.REFEREE_PROPERTY, "true");
        System.setProperty(WorldTools.CALL_COST_PROPERTY, "0");
        small();
        LevelWorld w = tools.level();
        ok("setup_unlock", "what", "spells");
        ok("setup_set", "mana", 60000);
        assertTrue(ok("level_summary").containsKey("portalSearch"));
        w.map().getRoomControllers().stream().filter(room -> PortalAdvice.isEntrance(w, room.getRoom())).forEach(room -> room.getRoomInstance().setDestroyed(true));
        assertFalse(ok("level_summary").containsKey("portalSearch"));
        assertTrue(todo().stream().noneMatch(line -> line.contains("You have no Portal")), todo().toString());

        // Nor for the Dungeon Heart of another keeper on a level that has none
        assertTrue(LevelSummary.bestSpell(w, w.vigil(), 60000).startsWith("Sight Of Evil"));
        w.map().getRoomControllers().stream().filter(room -> room.isDungeonHeart() && Vigil.enemy(room.getRoomInstance().getOwnerId())).forEach(room -> room.getRoomInstance().setDestroyed(true));
        String spell = LevelSummary.bestSpell(w, w.vigil(), 60000);
        assertFalse(String.valueOf(spell).contains("Sight Of Evil"), spell);
    }

    /** The way of the todo lines: whoever digs what portalSearch names finds a Portal, on Small the one behind the corner of the Heart */
    @Test
    void theTunnelsOfThePortalSearchLeadToAPortal() {
        System.setProperty(Sight.MODE_PROPERTY, "test");
        System.setProperty(Sight.REFEREE_PROPERTY, "true");
        System.setProperty(WorldTools.CALL_COST_PROPERTY, "0");
        small();
        int dug = 0;
        StringBuilder log = new StringBuilder();
        for (int round = 0; round < 12; round++) {
            Map<String, Object> search = get(ok("level_summary"), "portalSearch");
            if (search.containsKey("seen")) {
                List<Map<String, Object>> seen = get(search, "seen");
                assertTrue(((Number) seen.get(0).get("distance")).intValue() < 12, "the nearest one: " + search);
                assertTrue(dug <= 70, "tiles dug: " + dug);
                return;
            }
            log.append(search).append("\n");
            // An imp digs from tile to tile and sees what is around it, so the setup does it in the same steps
            for (Map<String, Object> tunnel : this.<List<Map<String, Object>>>get(search, "tunnels")) {
                for (Point p : tiles(tunnel)) {
                    dug += tools.level().map().isSolid(p) ? 1 : 0;
                    ok("setup_terrain", "x1", p.x, "y1", p.y, "x2", p.x, "y2", p.y, "to", "claimed");
                    List<Point> around = new ArrayList<>();
                    for (int i = 0; i < 9; i++) {
                        around.add(new Point(p.x - 1 + i % 3, p.y - 1 + i / 3));
                    }
                    tools.level().vigil().revealed(around, true);
                }
            }
            ok("level_step", "ticks", 2);
        }
        org.junit.jupiter.api.Assertions.fail("no Portal after " + dug + " tiles:\n" + log);
    }

    @SuppressWarnings("unchecked")
    private static Set<Point> tiles(Map<String, Object> tunnel) {
        List<Integer> tag = (List<Integer>) tunnel.get("tag");
        Set<Point> result = new HashSet<>();
        for (int y = tag.get(1); y <= tag.get(3); y++) {
            for (int x = tag.get(0); x <= tag.get(2); x++) {
                result.add(new Point(x, y));
            }
        }
        return result;
    }

    @SuppressWarnings("unchecked")
    private void tag(List<Map<String, Object>> tunnels, boolean tag) {
        for (Map<String, Object> tunnel : tunnels) {
            List<Integer> r = (List<Integer>) tunnel.get("tag");
            ok("level_tag_tiles", "x1", r.get(0), "y1", r.get(1), "x2", r.get(2), "y2", r.get(3), "tag", tag);
        }
    }

    private void goblins(int n, int x) {
        for (int i = 0; i < n; i++) {
            ok("setup_spawn", "creature", "Goblin", "x", x + i, "y", 15);
        }
        ok("level_step", "ticks", 2);
    }

    @Test
    void aPushKeepsTheGroupAtTheFrontAndMovesOnWithTheLand() {
        small();
        corridor();
        goblins(4, 16);
        assertTrue(error("level_push").startsWith("you have seen no enemy Dungeon Heart yet"));
        assertTrue(error("level_push", "stop", true).startsWith("no push is on"));
        Map<String, Object> push = ok("level_push", "x", 44, "y", 15, "guard", 1, "imps", 0);
        assertEquals(List.of(38, 15), push.get("front"));
        assertEquals("no open way seen", push.get("stepsToTarget"));
        assertEquals(List.of(List.of(39, 15, 44, 15)), push.get("way"));
        assertEquals(3, push.get("fighters"));
        assertFalse(push.containsKey("began"), push.toString());
        assertEquals(Map.of("guard", 1, "researchers", 0), push.get("stay"));
        assertTrue(((String) push.get("warning")).startsWith("only 3 of your fighters go"), push.toString());
        ok("level_step", "seconds", 6);
        push = get(ok("level_summary"), "push");
        assertEquals(3, ((Number) push.get("atFront")).intValue(), push.toString());
        // Nothing holds them there, so they go and are brought back
        ok("level_step", "seconds", 60);
        push = get(ok("level_summary"), "push");
        assertTrue(((Number) push.get("regathers")).intValue() > 1, push.toString());
        assertTrue(((Number) push.get("regathers")).intValue() <= 66 / Push.BETWEEN_SECONDS + 1, "no faster than a player: " + push);

        ok("setup_terrain", "x1", 39, "y1", 15, "x2", 43, "y2", 15, "to", "claimed");
        ok("level_step", "seconds", 20);
        push = get(ok("level_summary"), "push");
        assertEquals(List.of(43, 15), push.get("front"));
        assertEquals(true, ok("level_push", "stop", true).get("stopped"));
        assertFalse(ok("level_summary").containsKey("push"));
        assertEquals(List.of(), ok("level_events", "kind", "push_ended").get("events"), "the player ended it");
    }

    @Test
    void aPushPutsDownWhatIsForgottenInTheHand() {
        small();
        corridor();
        goblins(4, 16);
        ok("setup_spawn", "creature", "Imp", "x", 16, "y", 15);
        ok("level_step", "ticks", 2);
        Object imp = ((List<Map<String, Object>>) ok("level_creatures", "owner", 3).get("creatures")).stream().filter(c -> "Imp".equals(c.get("type"))).findFirst().orElseThrow().get("id");
        ok("level_pick_up", "id", imp);
        ok("level_push", "x", 44, "y", 15, "guard", 1, "imps", 0);
        ok("level_step", "seconds", 5);
        Map<String, Object> push = get(ok("level_summary"), "push");
        assertTrue(push.containsKey("waits") && !push.containsKey("putDown"), "the player's to drop at first: " + push);
        ok("level_step", "seconds", 20);
        push = get(ok("level_summary"), "push");
        assertFalse(push.containsKey("waits"), push.toString());
        assertEquals(1, push.get("putDown"));
        assertTrue(((Number) push.get("regathers")).intValue() > 0, "and it goes on: " + push);
    }

    @Test
    void aPushLeadsThemWithTheBannerOnceItCan() {
        small();
        ok("setup_terrain", "x1", 13, "y1", 15, "x2", 32, "y2", 15, "to", "claimed");
        ok("setup_terrain", "x1", 33, "y1", 15, "x2", 44, "y2", 15, "to", "dug");
        tools.level().vigil().revealed(java.util.stream.IntStream.rangeClosed(33, 44).mapToObj(x -> new Point(x, 15)).toList(), true);
        goblins(4, 28);
        ok("setup_unlock", "what", "spells");
        ok("setup_set", "mana", 190000);
        Map<String, Object> push = ok("level_push", "x", 44, "y", 15, "guard", 0, "imps", 0);
        assertEquals(12, push.get("stepsToTarget"));
        Set<Object> banners = new java.util.LinkedHashSet<>();
        for (int i = 0; i < 60; i++) {
            ok("level_step", "seconds", 1);
            push = get(ok("level_summary"), "push");
            banners.add(push.get("banner"));
        }
        assertTrue(banners.contains(List.of(37, 15)) && banners.contains(List.of(42, 15)), "five steps at a time, the target is near: " + banners);
        assertTrue(banners.contains(List.of(43, 15)), "and on, up to the target: " + banners);
        assertTrue(todo().stream().noneMatch(line -> line.startsWith("Call to Arms stands")), "the push knows: " + todo());
        ok("level_push", "stop", true);
        ok("level_step", "seconds", 6);
        assertFalse(ok("level_status").containsKey("callToArms") && ok("level_status").get("callToArms") != null, "the push takes its banner down");
    }

    @Test
    void aPushSaysWhoIsStillOnTheWayToItsBanner() {
        small();
        ok("setup_terrain", "x1", 13, "y1", 15, "x2", 32, "y2", 15, "to", "claimed");
        goblins(2, 30);
        goblins(2, 14);
        ok("setup_unlock", "what", "spells");
        ok("setup_set", "mana", 190000);
        ok("level_call_to_arms", "x", 32, "y", 15);
        ok("level_step", "ticks", 1);
        Map<String, Object> push = ok("level_push", "x", 32, "y", 15, "guard", 0, "imps", 0);
        assertEquals(2, ((Number) push.get("atBanner")).intValue(), push.toString());
        assertEquals(Map.of("n", 2, "last", List.of(14, 15)), push.get("onTheWay"));
        assertFalse(push.containsKey("atFront"), "near the front is not at the fight: " + push);
    }

    @Test
    void theBannerCallTakesTheBannerDownToo() {
        small();
        ok("setup_unlock", "what", "spells");
        ok("setup_set", "mana", 190000);
        ok("setup_terrain", "x1", 13, "y1", 15, "x2", 20, "y2", 15, "to", "claimed");
        assertTrue(error("level_call_to_arms").contains("missing argument 'x'"));
        ok("level_call_to_arms", "x", 20, "y", 15);
        ok("level_step", "seconds", 6);
        assertEquals(List.of(20, 15), ok("level_call_to_arms", "cancel", true).get("tile"));
        assertNull(ok("level_status").get("callToArms"));
    }

    @Test
    void aVolleyHitsWhoCanBeHitAndSaysOnceWhyTheOthersCanNot() {
        small();
        ok("setup_unlock", "what", "spells");
        ok("setup_set", "mana", 190000);
        ok("setup_terrain", "x1", 13, "y1", 15, "x2", 20, "y2", 15, "to", "claimed");
        ok("setup_terrain", "x1", 21, "y1", 15, "x2", 24, "y2", 15, "to", "dug");
        List<Long> enemies = new ArrayList<>();
        for (int x : List.of(18, 22, 23, 19)) {
            enemies.add(((Number) ok("setup_spawn", "creature", "Troll", "owner", 4, "x", x, "y", 15).get("entity")).longValue());
        }
        ok("level_step", "ticks", 1);
        List<Object> ids = new ArrayList<>(enemies);
        ids.add(999999L);
        Map<String, Object> volley = ok("level_cast_spell", "spell", "Thunderbolt", "ids", ids);
        assertEquals(List.of(enemies.get(0), enemies.get(3)), ((List<?>) volley.get("cast")).stream().map(n -> ((Number) n).longValue()).toList(), volley.toString());
        Map<String, List<Object>> refused = get(volley, "refused");
        assertEquals(2, refused.size(), "one line for a reason: " + refused);
        assertTrue(refused.keySet().stream().anyMatch(why -> why.contains("its tile is not your land")), refused.toString());
        assertTrue(error("level_cast_spell", "spell", "Thunderbolt", "ids", List.of(enemies.get(1))).startsWith("no Thunderbolt was cast"));
        assertTrue(error("level_cast_spell", "spell", "Thunderbolt", "ids", List.of(enemies.get(1)), "x", 1, "y", 1).contains("not both"));
    }

    @Test
    void theMiddleOfTheOwnPortalSwallowsNobody() {
        small();
        LevelWorld w = tools.level();
        List<Point> tiles = w.map().getRoomControllers().stream().filter(room -> PortalAdvice.isEntrance(w, room.getRoom())).findFirst().orElseThrow()
                .getRoomInstance().getCoordinates();
        Point middle = tiles.stream().filter(p -> tiles.stream().allMatch(q -> Vigil.distance(p, q) <= 1)).findFirst().orElseThrow();
        ok("setup_room", "x1", middle.x, "y1", middle.y);
        ok("setup_terrain", "x1", 13, "y1", 15, "x2", 20, "y2", 15, "to", "claimed");
        goblins(3, 14);
        ok("level_gather_fighters", "x", middle.x, "y", middle.y);
        ok("level_step", "seconds", 5);
        assertEquals(3, ok("level_creatures", "type", "Goblin", "owner", "me").get("count"), "beside it, not on it");

        Object id = ((List<Map<String, Object>>) ok("level_creatures", "type", "Goblin", "owner", "me").get("creatures")).get(0).get("id");
        ok("level_pick_up", "id", id);
        String refusal = error("level_drop", "id", id, "x", middle.x, "y", middle.y);
        assertTrue(refusal.contains("leave your dungeon for good") && refusal.contains("level_dismiss"), refusal);
        int[] beside = Rejections.nearestTile(refusal);
        ok("level_drop", "id", id, "x", beside[0], "y", beside[1]);
        ok("level_step", "seconds", 5);
        assertEquals(3, ok("level_creatures", "type", "Goblin", "owner", "me").get("count"));
    }

    @Test
    void aPushLeadsTheBannerIntoTheEnemiesInItsWay() {
        small();
        ok("setup_terrain", "x1", 13, "y1", 15, "x2", 32, "y2", 15, "to", "claimed");
        ok("setup_terrain", "x1", 33, "y1", 15, "x2", 44, "y2", 15, "to", "dug");
        tools.level().vigil().revealed(java.util.stream.IntStream.rangeClosed(33, 44).mapToObj(x -> new Point(x, 15)).toList(), true);
        goblins(4, 28);
        ok("setup_unlock", "what", "spells");
        ok("setup_set", "mana", 190000);
        ok("level_call_to_arms", "x", 32, "y", 15);
        ok("level_step", "seconds", 1);
        for (int x = 35; x < 37; x++) {
            ok("setup_spawn", "creature", "Bile Demon", "level", 10, "owner", 4, "x", x, "y", 15);
        }
        ok("level_push", "x", 44, "y", 15, "guard", 0, "imps", 0);
        ok("level_step", "seconds", 6);
        assertEquals(List.of(37, 15), get(get(ok("level_summary"), "push"), "banner"), "they are still in reach there");
        ok("level_step", "seconds", 6);
        assertEquals(List.of(37, 15), get(get(ok("level_summary"), "push"), "banner"), "and are not left behind");
    }

    @Test
    void anEnemyBehindAWallDoesNotKeepTheBannerWhereItStands() {
        small();
        ok("setup_terrain", "x1", 13, "y1", 15, "x2", 32, "y2", 15, "to", "claimed");
        ok("setup_terrain", "x1", 33, "y1", 15, "x2", 44, "y2", 15, "to", "dug");
        ok("setup_terrain", "x1", 29, "y1", 18, "x2", 30, "y2", 19, "to", "claimed", "player", 4);
        tools.level().vigil().revealed(java.util.stream.IntStream.rangeClosed(33, 44).mapToObj(x -> new Point(x, 15)).toList(), true);
        goblins(4, 28);
        ok("setup_unlock", "what", "spells");
        ok("setup_set", "mana", 190000);
        ok("level_call_to_arms", "x", 31, "y", 15);
        ok("level_step", "seconds", 1);
        ok("setup_spawn", "creature", "Goblin", "owner", 4, "x", 30, "y", 18);
        ok("level_push", "x", 44, "y", 15, "guard", 0, "imps", 0);
        ok("level_step", "seconds", 6);
        assertNotEquals(List.of(31, 15), get(get(ok("level_summary"), "push"), "banner"), "it can't come through the wall");
    }

    @Test
    void aPushLeadsThePlayersBannerOnAsFarAsTheWayIsSeen() {
        small();
        ok("setup_terrain", "x1", 13, "y1", 15, "x2", 30, "y2", 15, "to", "claimed");
        // A corridor of the enemy that ends before a wall, and own land beside the way, nearer to the target as the crow flies
        ok("setup_terrain", "x1", 31, "y1", 15, "x2", 42, "y2", 15, "to", "claimed", "player", 4);
        ok("setup_terrain", "x1", 26, "y1", 16, "x2", 26, "y2", 24, "to", "claimed");
        tools.level().vigil().revealed(java.util.stream.IntStream.rangeClosed(31, 42).mapToObj(x -> new Point(x, 15)).toList(), true);
        goblins(4, 26);
        ok("setup_unlock", "what", "spells");
        ok("setup_set", "mana", 190000);
        ok("level_call_to_arms", "x", 30, "y", 15);
        Map<String, Object> push = ok("level_push", "x", 42, "y", 24, "guard", 0, "imps", 0);
        assertEquals("no open way seen", push.get("stepsToTarget"));
        assertEquals(List.of(42, 15), push.get("leadsTo"), push.toString());
        assertEquals(List.of(30, 15), push.get("front"), "where the corridor begins, not the dead end: " + push);
        assertFalse(push.containsKey("way"), "there is a way to go on first: " + push);
        for (int i = 0; i < 80; i++) {
            ok("level_step", "seconds", 1);
            push = get(ok("level_summary"), "push");
        }
        assertEquals(List.of(42, 15), push.get("banner"), push.toString());
        assertFalse(((List<?>) push.get("way")).isEmpty(), "now it must be dug: " + push);
        assertFalse(push.containsKey("impsMade"), "imps=0 makes none: " + push);
        ok("level_push", "stop", true);
        ok("level_step", "seconds", 6);
        assertFalse(ok("level_status").containsKey("callToArms") && ok("level_status").get("callToArms") != null, "it takes the banner down");
    }

    @Test
    void aPushDoesNotSpendAllOnImps() {
        small();
        corridor();
        goblins(3, 36);
        ok("setup_set", "mana", 190000);
        ok("level_push", "x", 44, "y", 15, "guard", 0, "imps", 10);
        ok("level_step", "seconds", 50);
        Map<String, Object> push = get(ok("level_summary"), "push");
        int made = ((Number) push.get("impsMade")).intValue();
        assertTrue(made >= 1 && made <= 50 / Push.IMP_SECONDS + 1, "one in 20 seconds at most: " + push);
        assertTrue(((Number) push.get("impMana")).intValue() > 0, push.toString());
        ok("level_push", "stop", true);

        // Dear ones are not worth it: some of the others are carried there
        for (int i = 0; i < 12; i++) {
            ok("setup_spawn", "creature", "Imp", "x", 14 + i, "y", 15);
        }
        ok("setup_set", "mana", 40000);
        ok("level_push", "x", 44, "y", 15, "guard", 0, "imps", 10);
        ok("level_step", "seconds", 30);
        push = get(ok("level_summary"), "push");
        assertFalse(push.containsKey("impsMade"), push.toString());
    }

    @Test
    void tooFewBedsAreToldBeforeThePortalStops() {
        small();
        assertNull(LevelSummary.beds(tools.level(), tools.level().vigil()), "no Portal, nobody comes");
        LevelWorld w = tools.level();
        Point portal = w.map().getRoomControllers().stream().filter(room -> PortalAdvice.isEntrance(w, room.getRoom())).findFirst().orElseThrow()
                .getRoomInstance().getCoordinates().get(0);
        ok("setup_terrain", "x1", portal.x - 1, "y1", portal.y - 1, "x2", portal.x + 3, "y2", portal.y + 3, "to", "dug");
        ok("setup_room", "x1", portal.x, "y1", portal.y);
        ok("setup_terrain", "x1", 16, "y1", 10, "x2", 24, "y2", 12, "to", "claimed");
        ok("setup_room", "type", "Lair", "x1", 16, "y1", 10, "x2", 18, "y2", 12);
        for (int i = 0; i < 400 && (Integer) LevelReadTools.portal(w).get("attracted") == 0; i++) {
            ok("level_step", "ticks", 4);
        }
        assertTrue((Integer) LevelReadTools.portal(w).get("attracted") > 0, "one has come");
        assertNull(LevelSummary.beds(w, w.vigil()), "eight beds are free");
        for (int i = 0; i < 6; i++) {
            ok("setup_spawn", "creature", "Goblin", "x", 20 + i % 3, "y", 10 + i / 3);
        }
        String line = LevelSummary.beds(w, w.vigil());
        assertTrue(line.startsWith("Only 2 beds are free") && line.contains("build more Lair now") && line.contains("level_build_room type=Lair x1="), line);
        for (int i = 0; i < 4; i++) {
            ok("setup_spawn", "creature", "Goblin", "x", 20 + i % 3, "y", 12);
        }
        line = LevelSummary.beds(w, w.vigil());
        assertTrue(line.startsWith("2 of your creatures have no bed, and nobody comes through the Portal"), line);
        assertTrue(todo().stream().anyMatch(l -> l.contains("have no bed")) , todo().toString());
    }

    @Test
    void aPushTakesTheTimeOfThePlayersHand() {
        System.setProperty(Sight.MODE_PROPERTY, "test");
        System.setProperty(Sight.REFEREE_PROPERTY, "true");
        small();
        corridor();
        goblins(3, 16);
        ok("level_push", "x", 38, "y", 15, "guard", 0, "imps", 0);
        LevelWorld w = tools.level();
        for (int i = 0; i < 80 && w.vigil().push().busySeconds() < Push.ACTION_SECONDS; i++) {
            ok("level_step", "ticks", 1, "_referee", true);
        }
        assertEquals(Push.ACTION_SECONDS, w.vigil().push().busySeconds(), 0.01, "it has just dropped them");
        double before = w.time();
        ok("level_summary");
        assertTrue(w.time() - before >= Push.ACTION_SECONDS + 1 - 0.01, "a look waits for the hand: " + (w.time() - before));
        before = w.time();
        ok("level_summary", "_referee", true);
        assertEquals(before, w.time(), "the referee's look is free");
    }

    @Test
    void aPushEndsWhenTheHeartIsAttackedAndNobodyIsThere() {
        small();
        corridor();
        goblins(3, 30);
        ok("level_push", "x", 38, "y", 15, "guard", 0, "imps", 0);
        ok("setup_spawn", "creature", "Troll", "owner", 4, "level", 10, "x", 13, "y", 15);
        for (int i = 0; i < 40 && ok("level_summary").containsKey("push"); i++) {
            ok("level_step", "ticks", 4);
        }
        List<Map<String, Object>> events = get(ok("level_events", "kind", "push_ended"), "events");
        assertEquals(1, events.size(), events.toString());
        assertTrue(((String) events.get(0).get("text")).contains("your Dungeon Heart is attacked"), events.toString());
    }

    @Test
    void aPushWithKeepGoingDoesNotEndForTheOwnHeart() {
        small();
        corridor();
        goblins(3, 30);
        assertEquals(true, ok("level_push", "x", 38, "y", 15, "guard", 0, "imps", 0, "keepGoing", true).get("keepGoing"));
        ok("setup_spawn", "creature", "Troll", "owner", 4, "level", 10, "x", 13, "y", 15);
        boolean attacked = false;
        for (int i = 0; i < 40; i++) {
            ok("level_step", "ticks", 4);
            attacked |= tools.level().vigil().current().stream().anyMatch(t -> t.what() == Vigil.What.HEART);
        }
        assertTrue(attacked, "the Troll is at the Heart");
        assertTrue(ok("level_summary").containsKey("push"));
        assertEquals(List.of(), ok("level_events", "kind", "push_ended").get("events"));
    }

    @Test
    void aGatherLeavesTheTypesThatAreExcepted() {
        small();
        corridor();
        goblins(2, 16);
        Object troll = ok("setup_spawn", "creature", "Troll", "x", 18, "y", 15).get("entity");
        ok("level_step", "ticks", 2);
        assertTrue(error("level_gather_fighters", "x", 30, "y", 15, "except", List.of("Trol")).contains("no creature type 'Trol'"));
        Map<String, Object> gathered = ok("level_gather_fighters", "x", 30, "y", 15, "except", List.of("troll"));
        assertEquals(2, ((List<?>) gathered.get("moved")).size(), gathered.toString());
        assertEquals(List.of(((Number) troll).longValue()), ((List<?>) MatchToolsTest.<Map<String, Object>>get(gathered, "leftOut").get("except")).stream().map(id -> ((Number) id).longValue()).toList());
    }

    @Test
    void noRoomIsAdvisedOnTheOnlyWayBetweenTwoAreas() {
        small();
        corridor();
        LevelWorld w = tools.level();
        assertTrue(FloorPlan.onlyWay(w, w.vigil(), List.of(24, 14, 26, 16)), "the corridor goes on behind it");
        assertFalse(FloorPlan.onlyWay(w, w.vigil(), List.of(36, 14, 38, 16)), "its end, two tiles are no area");
        assertFalse(FloorPlan.onlyWay(w, w.vigil(), List.of(24, 16, 26, 18)), "beside it");
        ok("setup_terrain", "x1", 22, "y1", 16, "x2", 28, "y2", 17, "to", "claimed");
        assertFalse(FloorPlan.onlyWay(w, w.vigil(), List.of(24, 14, 26, 16)), "there is a way round now");
    }

    @Test
    void whyTheWorkshopStandsStillIsTold() {
        small();
        ok("setup_unlock");
        ok("setup_set", "gold", 50000);
        ok("setup_terrain", "x1", 16, "y1", 8, "x2", 22, "y2", 12, "to", "claimed");
        ok("setup_room", "type", "Work Shop", "x1", 16, "y1", 9, "x2", 18, "y2", 11);
        ok("level_step", "ticks", 4);
        assertFalse(ok("level_summary").containsKey("workshop"), "nothing waits");
        ok("level_place_trap", "trap", "Sentry Trap", "x", 21, "y", 11);
        ok("level_step", "ticks", 4);
        assertTrue(MatchToolsTest.<String>get(ok("level_summary"), "workshop").contains("no creature that likes to work there (Bile Demon, Troll)"), ok("level_summary").toString());
        Object troll = ok("setup_spawn", "creature", "Troll", "x", 20, "y", 9).get("entity");
        ok("level_step", "ticks", 2);
        ok("level_pick_up", "id", troll);
        assertTrue(MatchToolsTest.<String>get(ok("level_summary"), "workshop").endsWith("Troll " + troll + " is in your hand"), ok("level_summary").toString());
        ok("level_drop", "id", troll, "x", 17, "y", 10);
        for (int i = 0; i < 40 && ok("level_summary").containsKey("workshop"); i++) {
            ok("level_step", "ticks", 4);
        }
        assertFalse(ok("level_summary").containsKey("workshop"), "it is at the bench: " + ok("level_creatures", "type", "Troll"));
    }

    @Test
    void severalAreCarriedInOneCall() {
        small();
        corridor();
        List<Object> ids = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            ids.add(ok("setup_spawn", "creature", "Goblin", "x", 16 + i, "y", 15).get("entity"));
        }
        Object enemy = ok("setup_spawn", "creature", "Goblin", "owner", 4, "x", 36, "y", 15).get("entity");
        ok("level_step", "ticks", 2);
        assertTrue(error("level_pick_up", "id", ids.get(0), "ids", ids).contains("not both"));
        assertTrue(error("level_pick_up").contains("missing argument 'id'"));
        assertTrue(error("level_pick_up", "ids", List.of(enemy)).startsWith("picked none of them: "));
        List<Object> all = new ArrayList<>(ids);
        all.add(enemy);
        Map<String, Object> picked = ok("level_pick_up", "ids", all);
        assertEquals(3, ((List<?>) picked.get("picked")).size(), picked.toString());
        assertEquals(1, ((List<?>) picked.get("refused")).size(), picked.toString());
        assertEquals(3, ((List<?>) picked.get("hand")).size(), picked.toString());

        // The one below the others can't be dropped alone, the two upper ones in any order
        assertTrue(error("level_drop", "ids", List.of(ids.get(0)), "x", 30, "y", 15).startsWith("dropped none of them: "));
        Map<String, Object> dropped = ok("level_drop", "ids", List.of(ids.get(1), ids.get(2)), "x", 30, "y", 15);
        assertEquals(2, ((List<?>) dropped.get("dropped")).size(), dropped.toString());
        assertFalse(dropped.containsKey("refused"), dropped.toString());
        assertEquals(1, ((List<?>) dropped.get("hand")).size(), dropped.toString());
    }

    @Test
    void aRoomOrderAcrossLavaGetsAWayOrAWarning() {
        small();
        ok("load_level", "level", "level11C");
        ok("level_step", "seconds", 1);
        ok("setup_terrain", "x1", 62, "y1", 41, "x2", 66, "y2", 45, "to", "claimed");
        assertFalse(ok("level_build_room", "type", "Lair", "x1", 69, "y1", 41, "x2", 71, "y2", 42, "dig", true).containsKey("warning"));
        String warning = get(ok("level_build_room", "type", "Hatchery", "x1", 65, "y1", 36, "x2", 67, "y2", 38, "dig", true), "warning");
        assertTrue(warning.contains("none of it is tagged for you") && warning.contains("Stone Bridge"), warning);
        ok("level_step", "seconds", 5);
        List<Map<String, Object>> orders = get(ok("level_summary"), "roomOrders");
        assertEquals(List.of(List.of(67, 43, 69, 43)), orders.get(0).get("way"), orders.toString());
        assertFalse(orders.get(1).containsKey("way"), orders.toString());
    }

    @Test
    void inOpenModeAPushKnowsTheWayBehindTheFog() {
        small();
        ok("load_level", "level", "level11C");
        ok("level_step", "seconds", 1);
        ok("setup_terrain", "x1", 40, "y1", 40, "x2", 41, "y2", 40, "to", "claimed");
        Map<String, Object> push = ok("level_push", "x", 38, "y", 34, "guard", 0);
        assertEquals(List.of(40, 40), push.get("front"), push.toString());
        assertTrue(push.get("stepsToTarget") instanceof Integer steps && steps < 12, push.toString());
    }

    @Test
    void aPushEndsWithTheHeartItWentForAndItsRuinIsClaimed() {
        small();
        ok("load_level", "level", "level11C");
        ok("level_step", "seconds", 1);
        ok("setup_terrain", "x1", 62, "y1", 41, "x2", 66, "y2", 45, "to", "claimed");
        ok("level_build_room", "type", "Stone Bridge", "x1", 64, "y1", 39, "x2", 64, "y2", 40);
        ok("setup_terrain", "x1", 64, "y1", 38, "x2", 64, "y2", 38, "to", "claimed");
        ok("setup_spawn", "creature", "Salamander", "level", 5, "x", 64, "y", 38);
        assertTrue(((String) ok("level_compare_strength", "x", 14, "y", 24).get("text")).endsWith("level_creatures with owner shows you all."));
        ok("setup_set", "mana", 12000);
        ok("level_call_to_arms", "x", 64, "y", 38);
        ok("level_push", "x", 65, "y", 35, "guard", 0);
        List<Map<String, Object>> there = get(ok("level_tile", "x", 65, "y", 35), "entities");
        ok("setup_set", "entity", there.stream().filter(e -> e.get("maxHealth") instanceof Integer health && health > 50000).findFirst().orElseThrow().get("id"), "health", 1);
        for (int i = 0; i < 30 && ok("level_summary").containsKey("push"); i++) {
            ok("level_step", "seconds", 2);
        }
        List<Map<String, Object>> events = get(ok("level_events", "kind", "push_ended"), "events");
        assertEquals(1, events.size(), events.toString());
        assertTrue(((String) events.get(0).get("text")).contains("the Dungeon Heart there has fallen"), events.toString());
        assertTrue(((String) events.get(0).get("text")).contains("The banner that you put up at [64, 38] still holds"), events.toString());
        assertTrue(((String) MatchToolsTest.<Map<String, Object>>get(ok("level_tile", "x", 64, "y", 37), "room").get("note")).contains("the ruin of a Dungeon Heart"));
        assertFalse(ok("level_tag_tiles", "x1", 67, "y1", 32, "x2", 67, "y2", 32).containsKey("warning"), "nobody comes out of a ruin");
        ok("level_step", "seconds", 200);
        assertEquals(3, ok("level_tile", "x", 64, "y", 37).get("owner"), "imps on the land beside it claim it");
    }

    @Test
    void aRoomOrderWithoutAllItsFloorSaysSoAndIsToldWhenTheRestIsReady() {
        small();
        ok("setup_unlock");
        ok("setup_terrain", "x1", 16, "y1", 10, "x2", 18, "y2", 12, "to", "claimed");
        ok("setup_set", "gold", 20000);
        Map<String, Object> built = ok("level_build_room", "type", "Lair", "x1", 16, "y1", 10, "x2", 19, "y2", 12);
        String incomplete = get(built, "incomplete");
        assertTrue(incomplete.startsWith("only 9 of 12 tiles are ordered, 3 are not your floor yet"), incomplete);
        ok("level_step", "seconds", 4);
        assertEquals(List.of(), ok("level_events", "kind", "floor_ready").get("events"));
        ok("level_tag_tiles", "x1", 17, "y1", 10, "x2", 19, "y2", 12);
        ok("setup_terrain", "x1", 19, "y1", 10, "x2", 19, "y2", 12, "to", "claimed");
        ok("level_step", "seconds", 2);
        List<Map<String, Object>> events = get(ok("level_events", "kind", "floor_ready"), "events");
        assertEquals(1, events.size(), events.toString());
        assertTrue(((String) events.get(0).get("text")).startsWith("The 3 tiles that your Lair at [16, 10, 19, 12] still missed are claimed"), events.toString());
        built = ok("level_build_room", "type", "Lair", "x1", 16, "y1", 10, "x2", 19, "y2", 12);
        assertEquals(3, built.get("tilesOrdered"));
        assertFalse(built.containsKey("incomplete"));
    }

    @Test
    void theNextRoomIsNamedAndBuiltByItselfWhenItsGroundIsReady() {
        System.setProperty(Sight.MODE_PROPERTY, "test");
        System.setProperty(Sight.REFEREE_PROPERTY, "true");
        System.setProperty(WorldTools.CALL_COST_PROPERTY, "0");
        small();
        LevelWorld w = tools.level();
        Point portal = w.map().getRoomControllers().stream().filter(room -> PortalAdvice.isEntrance(w, room.getRoom())).findFirst().orElseThrow()
                .getRoomInstance().getCoordinates().get(0);
        ok("setup_terrain", "x1", portal.x - 1, "y1", portal.y - 1, "x2", portal.x + 3, "y2", portal.y + 3, "to", "dug");
        ok("setup_room", "x1", portal.x, "y1", portal.y);
        ok("setup_set", "gold", 3000);
        String line = todo().stream().filter(l -> l.startsWith("Order the next room now")).findFirst().orElse(null);
        assertTrue(line != null && line.contains("type=\"Lair\"") && line.contains("dig=true (2700 gold, 9 tiles to dig)"), todo().toString());
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("x1=(\\d+) y1=(\\d+) x2=(\\d+) y2=(\\d+)").matcher(line);
        assertTrue(m.find(), line);
        int[] r = java.util.stream.IntStream.rangeClosed(1, 4).map(i -> Integer.parseInt(m.group(i))).toArray();
        assertTrue(r[2] - r[0] == 2 && r[3] - r[1] == 2, line);
        Point heart = w.tileOf(Attacks.heartOf(w, (short) 3));
        assertTrue(Vigil.distance(heart, new Point(r[0], r[1])) <= 12, line);
        Map<String, Object> order = ok("level_build_room", "type", "Lair", "x1", r[0], "y1", r[1], "x2", r[2], "y2", r[3], "dig", true);
        assertEquals("imps", order.get("waitsFor"));
        assertEquals(9, order.get("toDig"));
        assertEquals(3000, order.get("gold"), "nothing is paid yet");
        assertTrue(todo().stream().noneMatch(l -> l.contains("type=\"Lair\"")), "it is ordered: " + todo());
        List<Map<String, Object>> orders = get(ok("level_summary"), "roomOrders");
        assertEquals("Lair", orders.get(0).get("room"));
        ok("setup_terrain", "x1", r[0], "y1", r[1], "x2", r[2], "y2", r[3], "to", "claimed");
        ok("level_step", "seconds", 20);
        List<Map<String, Object>> events = get(ok("level_events", "kind", "room_built"), "events");
        assertEquals(1, events.size(), events.toString());
        assertEquals(java.util.Arrays.stream(r).boxed().toList(), events.get(0).get("rect"));
        assertEquals(List.of(9), get(get(ok("level_summary"), "rooms"), "Lair"));
        assertFalse(ok("level_summary").containsKey("roomOrders"));
        assertEquals(List.of(), ok("level_events", "kind", "floor_ready").get("events"), "nothing is left to do for the player");
    }

    @Test
    void aRoomDearerThanTheTreasuriesHoldIsBuiltRowByRow() {
        small();
        ok("setup_unlock");
        ok("setup_terrain", "x1", 16, "y1", 8, "x2", 20, "y2", 12, "to", "claimed");
        ok("setup_set", "gold", 16000);
        String refused = error("level_build_room", "type", "Combat Pit", "x1", 16, "y1", 8, "x2", 20, "y2", 12);
        assertTrue(refused.contains("25 tiles of Combat Pit cost 18750 and your Treasuries hold only 16000") && refused.contains("Treasury"), refused);
        assertTrue(((String) ok("level_build_room", "type", "Combat Pit", "x1", 16, "y1", 8, "x2", 20, "y2", 12, "dig", true).get("note")).contains("row by row"));
        ok("level_step", "seconds", 10);
        assertEquals(List.of(20), get(get(ok("level_summary"), "rooms"), "Combat Pit"), "what the gold was for");
        ok("setup_set", "gold", 5000);
        ok("level_step", "seconds", 20);
        assertEquals(List.of(25), get(get(ok("level_summary"), "rooms"), "Combat Pit"));
    }

    @Test
    void aBlockThatTouchesNoLandOfTheKeeperGetsAWay() {
        small();
        ok("setup_unlock");
        ok("setup_set", "gold", 5000);
        ok("level_build_room", "type", "Lair", "x1", 16, "y1", 8, "x2", 18, "y2", 10, "dig", true);
        ok("setup_terrain", "x1", 16, "y1", 8, "x2", 18, "y2", 10, "to", "dug");
        ok("setup_spawn", "creature", "Goblin", "x", 17, "y", 9);
        ok("level_step", "seconds", 40);
        List<Map<String, Object>> orders = get(ok("level_summary"), "roomOrders");
        assertEquals(9, orders.get(0).get("toClaim"), orders.toString());
        assertFalse(orders.get(0).containsKey("way"), "it may still be on its way");
        ok("level_step", "seconds", 40);
        orders = get(ok("level_summary"), "roomOrders");
        assertTrue(orders.get(0).containsKey("way"), orders.toString());
        ok("level_step", "seconds", 120);
        assertEquals(List.of(9), get(get(ok("level_summary"), "rooms"), "Lair"), ok("level_events").toString());
    }

    @Test
    void anUntaggedRoomOrderIsOffAndABetterOneTakesItsPlace() {
        small();
        ok("setup_unlock");
        ok("level_build_room", "type", "Lair", "x1", 16, "y1", 8, "x2", 18, "y2", 10, "dig", true);
        ok("level_build_room", "type", "Hatchery", "x1", 17, "y1", 8, "x2", 19, "y2", 10, "dig", true);
        List<Map<String, Object>> orders = get(ok("level_summary"), "roomOrders");
        assertEquals(List.of("Hatchery"), orders.stream().map(o -> o.get("room")).toList());
        Map<String, Object> untagged = ok("level_tag_tiles", "x1", 16, "y1", 8, "x2", 19, "y2", 10, "tag", false);
        assertEquals(1, ((List<?>) untagged.get("roomOrdersCancelled")).size(), untagged.toString());
        assertFalse(ok("level_summary").containsKey("roomOrders"));
        assertTrue(error("level_build_room", "type", "Lair", "x1", 10, "y1", 10, "x2", 11, "y2", 11, "dig", true).startsWith("no tile of "), "the Heart is there");
    }

    @Test
    void anArmyOnItsWayIsToldEarly() {
        small();
        corridor();
        LevelWorld w = tools.level();
        List<EntityId> army = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            army.add(new EntityId(((Number) ok("setup_spawn", "creature", "Goblin", "owner", 4, "x", 38 - i, "y", 15).get("entity")).longValue()));
        }
        March march = new March(w, w.vigil());
        place(w, army, 38);
        march.look();
        ok("level_step", "seconds", March.LOOK_SECONDS);
        long before = w.lastEvent();
        place(w, army, 38);
        march.look();
        assertEquals(List.of(), w.events(before, Set.of("army_coming")), "they stand");
        ok("level_step", "seconds", March.LOOK_SECONDS);
        before = w.lastEvent();
        place(w, army, 30);
        march.look();
        List<LevelWorld.Event> events = w.events(before, Set.of("army_coming"));
        assertEquals(1, events.size());
        assertTrue(events.get(0).text().startsWith("4 enemies march on your Dungeon Heart: Goblin (p4) 4, the first at [27, 15]"), events.get(0).text());
        assertTrue(events.get(0).text().contains("one tile wide on your land at ["), events.get(0).text());
    }

    @Test
    void aPatrolOfTheLevelIsNoArmyOnItsWay() {
        small();
        ok("load_level", "level", "level10");
        LevelWorld w = tools.level();
        Point heart = w.tileOf(Attacks.heartOf(w, LevelWorld.KEEPER));
        March march = new March(w, w.vigil());
        EntityId one = new EntityId(((Number) ok("setup_spawn", "creature", "Giant", "owner", 1, "x", 40, "y", 44).get("entity")).longValue());
        assertTrue(march.comes(one, heart), "nobody knows where it goes");
        // Points 1, 2 and 3 are a round on the bridge of the heroes, 47 leads to point 4 beside the Heart
        for (int point : new int[]{1, 2, 3, 28}) {
            w.entityData().setComponent(one, new Objective(Thing.HeroParty.Objective.SEND_TO_ACTION_POINT, (short) 0, point));
            assertFalse(march.comes(one, heart), "point " + point);
        }
        w.entityData().setComponent(one, new Objective(Thing.HeroParty.Objective.SEND_TO_ACTION_POINT, (short) 0, 47));
        assertTrue(march.comes(one, heart));
        w.entityData().setComponent(one, new Objective(Thing.HeroParty.Objective.KILL_PLAYER, (short) 3, 0));
        assertTrue(march.comes(one, heart));
    }

    private static void place(LevelWorld w, List<EntityId> creatures, int x) {
        for (int i = 0; i < creatures.size(); i++) {
            toniarts.openkeeper.game.component.Position at = w.entityData().getComponent(creatures.get(i), toniarts.openkeeper.game.component.Position.class);
            w.entityData().setComponent(creatures.get(i), new toniarts.openkeeper.game.component.Position(at.rotation,
                    toniarts.openkeeper.utils.WorldUtils.pointToVector3f(x - i, 15)));
        }
    }

    @Test
    void theFallenTheirRescueAndTheBannerAreTold() {
        small();
        corridor();
        goblins(2, 30);
        LevelWorld w = tools.level();
        EntityId down = w.creatures().stream().filter(id -> w.ownerOf(id) == 3 && Vigil.fighter(w, id)).findFirst().orElseThrow();
        w.entityData().setComponent(down, new toniarts.openkeeper.game.component.Unconscious(w.time()));
        String line = todo().stream().filter(l -> l.startsWith("1 of your fighters lies knocked out")).findFirst().orElse(null);
        assertTrue(line != null && line.contains("on your own land (1)") && line.contains("drop two imps beside them"), todo().toString());

        Map<String, Object> banner = get(ok("level_available"), "callToArms");
        assertEquals(false, banner.get("have"));
        assertTrue(((Number) banner.get("before")).intValue() > 0 && ((Number) banner.get("researcherMinutes")).intValue() > 1, banner.toString());
        ok("setup_unlock", "what", "spells");
        banner = get(ok("level_available"), "callToArms");
        assertEquals(true, banner.get("have"));
    }

    /** Level 4 has the spell in its research order but doesn't offer it to the keeper */
    @Test
    void callToArmsIsNotNamedWhereTheLevelDoesNotOfferIt() {
        small();
        ok("load_level", "level", "level4");
        assertNull(ok("level_available").get("callToArms"));
        ok("level_step", "seconds", LevelSummary.CALL_TO_ARMS_SECONDS + 5);
        assertTrue(todo().stream().noneMatch(line -> line.contains("Call to Arms")), () -> todo().toString());
    }

    @Test
    void fightersThatTheBannerLeadsPastTheEnemyAreTold() {
        small();
        corridor();
        goblins(4, 18);
        for (int x = 25; x < 28; x++) {
            ok("setup_spawn", "creature", "Goblin", "level", 5, "owner", 4, "x", x, "y", 15);
        }
        ok("setup_unlock", "what", "spells");
        ok("setup_set", "mana", 190000);
        ok("level_call_to_arms", "x", 37, "y", 15);
        ok("level_step", "ticks", 1);
        Map<String, Object> banner = get(ok("level_status"), "callToArms");
        assertEquals(5, banner.get("fightsWithin"));
        for (int i = 0; i < 60 && !banner.containsKey("heldBack"); i++) {
            ok("level_step", "ticks", 1);
            banner = get(ok("level_status"), "callToArms");
        }
        assertTrue(banner.containsKey("heldBack"), banner.toString());
        assertTrue(todo().stream().anyMatch(l -> l.contains("of your fighters have an enemy beside them") && l.contains("the banner [37, 15]")), todo().toString());

        // On the enemy, as the line says, they fight
        ok("level_call_to_arms", "x", 26, "y", 15);
        ok("level_step", "seconds", 4);
        LevelWorld w = tools.level();
        assertTrue(w.creatures().stream().anyMatch(id -> w.ownerOf(id) == 3 && w.entityData().getComponent(id, toniarts.openkeeper.game.component.CreatureAi.class)
                .getCreatureState() == toniarts.openkeeper.game.controller.creature.CreatureState.FIGHT));
        assertTrue(todo().stream().noneMatch(l -> l.contains("an enemy beside them")), todo().toString());
    }

    @Test
    void theBestSpellForUnspentManaIsNamedWithItsPriceAndThenTheAttack() {
        System.setProperty(Sight.MODE_PROPERTY, "test");
        System.setProperty(Sight.REFEREE_PROPERTY, "true");
        System.setProperty(WorldTools.CALL_COST_PROPERTY, "0");
        small();
        LevelWorld w = tools.level();
        corridor();
        ok("setup_unlock", "what", "spells");
        ok("setup_set", "mana", 60000);
        String line = LevelSummary.bestSpell(w, w.vigil(), 60000);
        assertTrue(line.startsWith("Sight Of Evil (5000) at [35, 35]"), line);

        // In open mode the map tools show the enemy Heart from the start
        System.setProperty(Sight.MODE_PROPERTY, "open");
        line = LevelSummary.bestSpell(w, w.vigil(), 60000);
        assertFalse(line.contains("Sight Of Evil"), line);
        System.setProperty(Sight.MODE_PROPERTY, "test");

        // It is found: the imps are what brings the fighters there
        w.vigil().revealed(List.of(new Point(35, 35)), true);
        assertEquals(new Point(35, 35), LevelSummary.enemyHeart(w, w.vigil()));
        w.vigil().revealed(List.of(new Point(35, 35)), false);
        assertEquals(new Point(35, 35), LevelSummary.enemyHeart(w, w.vigil()), "a player remembers");
        goblins(LevelSummary.ATTACKERS, 20);
        line = LevelSummary.bestSpell(w, w.vigil(), 60000);
        assertTrue(line.startsWith("Create Imp (") && line.contains("at your foremost tile ["), line);
        assertTrue(todo().stream().anyMatch(l -> l.startsWith("You have 6 fit fighters and know the enemy Dungeon Heart at [35, 35], but no open way there: tag [")), todo().toString());
    }

    /** A corridor from the first land of keeper 3 to the east: x 13 to 38, y 15, dug out and seen */
    private void corridor() {
        ok("setup_terrain", "x1", 13, "y1", 15, "x2", 38, "y2", 15, "to", "claimed");
        ok("level_step", "ticks", 2);
    }

    @SuppressWarnings("unchecked")
    private List<String> todo() {
        return (List<String>) ok("level_summary").getOrDefault("todo", List.of());
    }

    private List<Map<String, Object>> near() {
        return get(ok("level_events", "kind", "enemies_near"), "events");
    }

    @Test
    void enemiesOnTheirWayAreToldBeforeTheyArrive() {
        small();
        corridor();
        Point heart = tools.level().tileOf(Attacks.heartOf(tools.level(), (short) 3));
        // Behind rock a creature is no danger, however close it is
        ok("setup_terrain", "x1", heart.x, "y1", heart.y + 8, "x2", heart.x, "y2", heart.y + 8, "to", "claimed");
        ok("setup_spawn", "creature", "Goblin", "owner", 4, "x", heart.x, "y", heart.y + 8);
        // Too far away yet
        long far = ((Number) ok("setup_spawn", "creature", "Troll", "owner", 4, "x", heart.x + 27, "y", 15).get("entity")).longValue();
        ok("level_step", "ticks", 4);
        assertFalse(ok("level_summary").containsKey("approaching"), ok("level_summary").toString());
        assertEquals(List.of(), near());

        for (int i = 0; i < 3; i++) {
            ok("setup_spawn", "creature", "Goblin", "owner", 4, "level", 3, "x", heart.x + 18 + i, "y", 15);
        }
        ok("level_step", "ticks", 5);
        List<Map<String, Object>> events = near();
        assertEquals(1, events.size(), events.toString());
        Map<String, Object> event = events.get(0);
        assertTrue(((Number) event.get("count")).intValue() >= 3, event.toString());
        assertEquals("Dungeon Heart", event.get("to"));
        assertTrue(((Number) event.get("steps")).intValue() <= Approach.HEART_STEPS, event.toString());
        assertEquals(0, event.get("fightersAtHome"));
        assertEquals(true, event.get("serious"));
        assertTrue(((String) event.get("text")).contains(" near your home: Goblin (p4) "), event.toString());
        Map<String, Object> summary = ok("level_summary");
        Map<String, Object> approaching = get(summary, "approaching");
        assertEquals("noFighter", approaching.get("home"));
        List<String> todo = get(summary, "todo");
        assertTrue(todo.get(0).contains("ou have no fighter"), todo.toString());
        assertTrue(todo.get(0).contains("near your home") || todo.get(0).contains("attacked") || todo.get(0).startsWith("Enemies stand on your land"), todo.toString());
        ok("level_step", "ticks", 12);
        assertEquals(1, near().size(), "the same ones are told once");
        assertTrue(far > 0);
    }

    @Test
    void aLoneScoutThatMeetsAGuardIsNotSerious() {
        small();
        corridor();
        Point heart = tools.level().tileOf(Attacks.heartOf(tools.level(), (short) 3));
        for (int i = 0; i < 4; i++) {
            ok("setup_spawn", "creature", "Goblin", "level", 5, "x", heart.x + 4, "y", 15);
        }
        ok("setup_spawn", "creature", "Goblin", "owner", 4, "x", heart.x + 19, "y", 15);
        ok("level_step", "ticks", 5);
        List<Map<String, Object>> events = near();
        assertEquals(1, events.size(), events.toString());
        assertEquals(4, events.get(0).get("fightersAtHome"));
        assertEquals("stronger", events.get(0).get("home"));
        assertEquals(false, events.get(0).get("serious"));
        assertTrue(todo().stream().noneMatch(line -> line.contains("near your home")), todo().toString());
    }

    @Test
    void onlyAnAttackOnTheRoomsIsAnAttackAtHome() {
        small();
        corridor();
        LevelWorld w = tools.level();
        List<Map<String, Object>> imps = get(ok("level_creatures", "owner", 3, "type", "Imp"), "creatures");
        EntityId imp = new EntityId(((Number) imps.get(0).get("id")).longValue());
        EntityId enemy = new EntityId(((Number) ok("setup_spawn", "creature", "Goblin", "owner", 4, "x", 36, "y", 15).get("entity")).longValue());
        ok("setup_spawn", "creature", "Goblin", "x", 12, "y", 15);

        // At the end of the tunnel: not at home, so no alarm, but it is said
        ok("level_pick_up", "id", imp.getId());
        ok("level_drop", "id", imp.getId(), "x", 35, "y", 15);
        w.entityData().setComponent(enemy, new toniarts.openkeeper.game.component.AttackTarget(imp));
        Map<String, Object> summary = ok("level_summary");
        assertEquals(false, get(get(summary, "attack"), "home"), summary.toString());
        List<String> todo = get(summary, "todo");
        assertTrue(todo.stream().anyMatch(line -> line.startsWith("Your Imp is attacked at [35, 15], away from your rooms")), todo.toString());
        assertTrue(todo.stream().noneMatch(line -> line.contains("fighters at home fights")), todo.toString());

        // The same at the Heart is one, whatever the fighters elsewhere do
        EntityId heart = Attacks.heartOf(w, (short) 3);
        w.entityData().setComponent(enemy, new toniarts.openkeeper.game.component.AttackTarget(heart));
        summary = ok("level_summary");
        assertEquals(true, get(get(summary, "attack"), "home"), summary.toString());
        todo = get(summary, "todo");
        assertTrue(todo.get(0).startsWith("Your Dungeon Heart is attacked at [") && todo.get(0).contains("by Goblin (p4) 1, and none of your 1 fighters at home fights"),
                todo.toString());
    }

    @Test
    void aGatherThatLeavesNobodyAtHomeSaysSo() {
        small();
        corridor();
        for (int i = 0; i < 3; i++) {
            ok("setup_spawn", "creature", "Goblin", "x", 12, "y", 15);
        }
        ok("level_step", "ticks", 8);
        Map<String, Object> gathered = ok("level_gather_fighters", "x", 34, "y", 15);
        assertEquals(0, gathered.get("fightersAtHome"));
        assertTrue(((String) gathered.get("warning")).contains("'guard'"), gathered.toString());
        assertTrue(todo().stream().anyMatch(line -> line.startsWith("None of your 3 fighters is at home")), todo().toString());

        // They lie stunned for a while after a drop
        ok("level_step", "ticks", 24);
        gathered = ok("level_gather_fighters", "x", 12, "y", 15);
        assertEquals(3, gathered.get("fightersAtHome"), gathered.toString());
        assertFalse(gathered.containsKey("warning"));
    }

    @Test
    void theLogTellsWhenASpellCanBeCastAgain() {
        small();
        ok("level_step", "ticks", 4);
        assertEquals(List.of(), ok("level_events", "kind", "spell_ready").get("events"), "what the keeper has at the start is no news");
        ok("setup_unlock", "what", "spells");
        ok("level_step", "ticks", 8);
        List<Map<String, Object>> events = get(ok("level_events", "kind", "spell_ready"), "events");
        assertEquals(1, events.size(), "one event for all: " + events);
        assertEquals(true, events.get(0).get("new"));
        List<String> names = get(events.get(0), "spells");
        assertTrue(names.contains("Inferno") && names.contains("Thunderbolt"), names.toString());

        // Inferno has a recharge time of a minute, Create Imp none
        ok("setup_set", "mana", 100000);
        ok("setup_terrain", "x1", 16, "y1", 10, "x2", 18, "y2", 12, "to", "claimed");
        long after = ((Number) ok("level_events", "limit", 1).get("last")).longValue();
        Map<String, Object> cast = ok("level_cast_spell", "spell", "Inferno", "x", 17, "y", 11);
        assertEquals(60, cast.get("rechargeSeconds"));
        assertFalse(ok("level_cast_spell", "spell", "Create Imp", "x", 17, "y", 11).containsKey("rechargeSeconds"));
        ok("level_step", "seconds", 30);
        Map<String, Object> recharging = get(ok("level_summary"), "recharging");
        assertEquals(java.util.Set.of("Inferno"), recharging.keySet());
        assertEquals(30, ((Number) recharging.get("Inferno")).intValue(), 1);
        assertEquals(List.of(), ok("level_events", "kind", "spell_ready", "after", after).get("events"));

        ok("level_step", "seconds", 32);
        events = get(ok("level_events", "kind", "spell_ready", "after", after), "events");
        assertEquals(1, events.size(), "told once, and nothing about the spell that was never away: " + events);
        assertEquals(List.of("Inferno"), events.get(0).get("spells"));
        assertEquals(false, events.get(0).get("new"));
        assertFalse(ok("level_summary").containsKey("recharging"));
    }

    @Test
    void aSpellThatWaitsForManaIsToldWhenThereIsEnough() {
        small();
        ok("setup_unlock", "what", "spells");
        ok("setup_terrain", "x1", 16, "y1", 10, "x2", 18, "y2", 12, "to", "claimed");
        ok("setup_set", "mana", 100000);
        ok("level_step", "ticks", 8);
        long after = ((Number) ok("level_events", "limit", 1).get("last")).longValue();
        ok("level_cast_spell", "spell", "Create Imp", "x", 17, "y", 11);
        ok("setup_set", "mana", 0);
        ok("level_step", "ticks", 8);
        assertEquals(List.of(), ok("level_events", "kind", "spell_ready", "after", after).get("events"));
        ok("setup_set", "mana", 100000);
        ok("level_step", "ticks", 8);
        List<Map<String, Object>> events = get(ok("level_events", "kind", "spell_ready", "after", after), "events");
        assertEquals(1, events.size(), events.toString());
        assertTrue(((String) events.get(0).get("text")).startsWith("Create Imp can be cast again: it costs "), events.toString());
    }

    @Test
    void aRoomTooSmallForItsFurnitureIsSaid() {
        small();
        ok("setup_unlock", "what", "rooms");
        ok("setup_terrain", "x1", 15, "y1", 9, "x2", 24, "y2", 13, "to", "claimed");
        for (String[] room : new String[][]{{"Library", "Book Case"}, {"Training Room", "Training Dummy"}, {"Work Shop", ""}}) {
            ok("setup_set", "gold", 16000);
            Map<String, Object> small = ok("level_build_room", "type", room[0], "x1", 16, "y1", 10, "x2", 17, "y2", 12);
            assertTrue(((String) small.get("warning")).startsWith("no " + room[1]) && ((String) small.get("warning")).contains("3 x 3 " + room[0]),
                    small.toString());
            ok("level_step", "ticks", 20);
            List<String> todo = get(ok("level_summary"), "todo");
            assertTrue(todo.stream().anyMatch(line -> line.startsWith("Your " + room[0] + " at [16, 10] (6 tiles) has no " + room[1])), todo.toString());
            if (room[0].equals("Library")) {
                String blocked = get(ok("level_research"), "blocked");
                assertTrue(blocked.startsWith("no Book Case: ") && blocked.contains("3 x 3"), blocked);
            }

            // One more column makes the block that the furniture needs
            assertFalse(ok("level_build_room", "type", room[0], "x1", 18, "y1", 10, "x2", 18, "y2", 12).containsKey("warning"), room[0]);
            ok("level_step", "ticks", 20);
            Map<String, Object> summary = ok("level_summary");
            assertTrue(((List<?>) summary.getOrDefault("todo", List.of())).stream().noneMatch(line -> ((String) line).startsWith("Your " + room[0])), summary.toString());
            if (room[0].equals("Library")) {
                Map<String, Object> research = ok("level_research");
                assertEquals("0/2", research.get("shelves"));
                assertEquals(0, research.get("researchers"));
                assertTrue(((String) research.get("blocked")).startsWith("nobody researches now: you have no creature that likes to (Warlock"), research.toString());
            }
            ok("level_sell", "x1", 16, "y1", 10, "x2", 18, "y2", 12);
            ok("level_step", "ticks", 4);
        }

        // Furniture against a wall is as good, but it holds no books
        LevelWorld w = tools.level();
        short wall = w.level().getTerrainList().stream().filter(t -> t.getName().equals("Reinforced Wall")).findFirst().orElseThrow().getTerrainId();
        for (int x = 18; x <= 20; x++) {
            w.world().alterTerrain(new Point(x, 9), wall, LevelWorld.KEEPER);
        }
        assertTrue(ok("level_build_room", "type", "Library", "x1", 18, "y1", 10, "x2", 20, "y2", 10).containsKey("warning"));
        ok("level_step", "ticks", 4);
        ok("level_sell", "x1", 18, "y1", 10, "x2", 20, "y2", 10);
        ok("level_step", "ticks", 4);
        assertFalse(ok("level_build_room", "type", "Training Room", "x1", 18, "y1", 10, "x2", 20, "y2", 10).containsKey("warning"));
        ok("level_step", "ticks", 20);
        assertTrue(todo().stream().noneMatch(line -> line.startsWith("Your Training Room")), todo().toString());
        assertFalse(ok("level_build_room", "type", "Lair", "x1", 16, "y1", 10, "x2", 16, "y2", 10).containsKey("warning"), "a Lair needs none");
    }

    @Test
    void theHintAboutTheEnemyHeartIsTheRuleOfTheCreatures() {
        small();
        // A corridor along the west side of the Heart room that opens to it two tiles from the line of the centre
        LevelWorld w = tools.level();
        int hints = 0;
        int silent = 0;
        for (int y = 32; y <= 35; y++) {
            for (int x = 31; x <= 35; x++) {
                if (w.map().getRoomControllerByCoordinates(new Point(x, y)) != null) {
                    continue;
                }
                ok("setup_terrain", "x1", x, "y1", y, "x2", x, "y2", y, "to", "claimed");
                // A new one each time, the one before is stunned or goes for the Heart
                EntityId goblin = new EntityId(((Number) ok("setup_spawn", "creature", "Goblin", "x", 12, "y", 15).get("entity")).longValue());
                Map<String, Object> gathered = ok("level_gather_fighters", "x", x, "y", y);
                assertEquals(1, ((List<?>) gathered.get("moved")).size(), gathered.toString());
                // What it senses is worked out once a tick, and it falls for a moment: before it can walk away
                ok("level_step", "ticks", 1);
                boolean notices = w.game().getEntityLookupService().getSensedEntities(goblin).stream()
                        .anyMatch(e -> Attacks.isHeart(w, e) && w.ownerOf(e) == 4);
                assertEquals(!notices, gathered.containsKey("heart"), x + ", " + y + " at " + w.tileOf(goblin) + ": " + gathered);
                hints += notices ? 0 : 1;
                silent += notices ? 1 : 0;
                ok("setup_set", "entity", goblin.getId(), "health", 1);
            }
        }
        assertTrue(hints > 0 && silent > 0, hints + " places with a hint, " + silent + " without");
    }

    @Test
    void anEnemyHeartShowsHowItLooksInTestMode() {
        System.setProperty(Sight.MODE_PROPERTY, "test");
        System.setProperty(Sight.REFEREE_PROPERTY, "true");
        System.setProperty(WorldTools.CALL_COST_PROPERTY, "0");
        small();
        assertFalse(ok("level_summary").containsKey("enemyHearts"), "it is not seen yet");
        LevelWorld w = tools.level();
        w.vigil().revealed(List.of(new Point(35, 35)), true);
        EntityId heart = Attacks.heartOf(w, (short) 4);
        int max = w.entityData().getComponent(heart, Health.class).maxHealth;
        for (Object[] step : new Object[][]{{max, "81-100%"}, {max / 10 * 7, "61-80%"}, {max / 2, "41-60%"}, {1, "0-20%"}}) {
            ok("setup_set", "entity", heart.getId(), "health", step[0]);
            assertEquals(List.of(Map.of("owner", 4, "tile", List.of(35, 35), "looks", step[1])), ok("level_summary").get("enemyHearts"));
            List<Map<String, Object>> things = get(ok("level_tile", "x", 35, "y", 35), "entities");
            Map<String, Object> there = things.stream().filter(t -> t.containsKey("heart")).findFirst().orElseThrow();
            assertEquals(step[1], there.get("looks"));
            assertFalse(there.containsKey("health") || there.containsKey("maxHealth"), there.toString());
        }
        assertFalse(ok("level_tile", "x", 35, "y", 35).containsKey("health"), "nor how far its floor is worn");

        System.setProperty(Sight.MODE_PROPERTY, "open");
        assertEquals(List.of(Map.of("owner", 4, "tile", List.of(35, 35), "health", "1/" + max)), ok("level_summary").get("enemyHearts"));
    }

    @Test
    void aTagInTestModeSaysWhatThePlayerSeesMarked() {
        System.setProperty(Sight.MODE_PROPERTY, "test");
        System.setProperty(WorldTools.CALL_COST_PROPERTY, "0");
        small();
        Map<String, Object> first = ok("level_tag_tiles", "x1", 15, "y1", 12, "x2", 40, "y2", 12);
        int tagged = ((Number) first.get("tagged")).intValue();
        int blind = ((Number) first.get("blind")).intValue();
        assertTrue(tagged > 0 && blind > 0, first.toString());
        assertNull(first.get("alreadyTagged"), first.toString());
        assertEquals(Map.of("open", tagged + blind, "imps", 4), first.get("digOrders"));

        Map<String, Object> again = ok("level_tag_tiles", "x1", 15, "y1", 12, "x2", 40, "y2", 12);
        assertEquals(0, again.get("tagged"));
        assertEquals(tagged + blind, ((Number) again.get("alreadyTagged")).intValue(), again.toString());
        assertTrue(((String) again.get("note")).contains("nothing new: every tile of this rectangle that takes a tag had it already"), again.toString());

        Map<String, Object> block = ok("level_tag_tiles", "x1", 20, "y1", 20, "x2", 30, "y2", 30);
        assertTrue(((String) block.get("note")).contains("tiles wait to be dug and you have 4 imps"), block.toString());
        assertNull(ok("level_tag_tiles", "x1", 20, "y1", 20, "x2", 30, "y2", 30, "tag", false).get("digOrders"));
    }

    @Test
    void aCallCostsGameTimeInTestModeAndNothingElsewhere() {
        assertEquals(List.of(0.0, 0.0), java.util.Arrays.stream(WorldTools.callCost(null, false)).boxed().toList());
        assertEquals(List.of(1.0, 2.0), java.util.Arrays.stream(WorldTools.callCost(" ", true)).boxed().toList());
        assertEquals(List.of(0.5, 0.5), java.util.Arrays.stream(WorldTools.callCost("0.5", true)).boxed().toList());
        assertEquals(List.of(2.0, 3.0), java.util.Arrays.stream(WorldTools.callCost("2, 3", false)).boxed().toList());

        small();
        ok("level_step", "ticks", 4);
        ok("level_status");
        ok("level_tag_tiles", "x1", 15, "y1", 12, "x2", 15, "y2", 12);
        assertEquals(4, tools.level().ticks(), "open mode: only level_step lets the game run");
        tools.close();

        System.setProperty(Sight.MODE_PROPERTY, "test");
        small();
        assertEquals("test", ok("load_level", "level", "Small", "players", List.of(3, 4)).get("mode"));
        assertEquals(0, tools.level().ticks(), "loading costs nothing");
        Map<String, Object> status = ok("level_status");
        assertEquals("test", status.get("mode"));
        assertEquals(4, status.get("ticks"), "a look is a game second, taken before the look");
        ok("level_tag_tiles", "x1", 15, "y1", 12, "x2", 15, "y2", 12);
        assertEquals(12, tools.level().ticks(), "an action is two");
        ok("level_step", "ticks", 4);
        assertEquals(16, tools.level().ticks(), "level_step is the game's own time");
        error("level_tile", "x", -1, "y", 0);
        assertEquals(20, tools.level().ticks(), "a call that fails costs too");
        assertTrue(text(raw("level_status", "_referee", true)).contains("unknown argument '_referee'"), "only a referee's server knows it");
        assertEquals(24, tools.level().ticks());
        System.setProperty(Sight.REFEREE_PROPERTY, "true");
        ok("level_events", "_referee", true);
        assertEquals(24, tools.level().ticks(), "the referee's looks cost nothing");
        ok("level_events", "_referee", false);
        assertEquals(28, tools.level().ticks());
    }

    @Test
    void aRefereesServerTakesItsArgumentWithEveryToolInEveryMode() {
        for (String mode : List.of("open", "fog", "test")) {
            System.setProperty(Sight.MODE_PROPERTY, mode);
            System.clearProperty(Sight.REFEREE_PROPERTY);
            try (WorldServer player = new WorldServer(json)) {
                assertTrue(player.schemas().stream().noneMatch(p -> p.containsKey("_referee")), mode + ": a player's server does not list it");
            }
            System.setProperty(Sight.REFEREE_PROPERTY, "true");
            try (WorldServer referee = new WorldServer(json)) {
                assertTrue(referee.schemas().stream().allMatch(p -> p.containsKey("_referee")), mode + ": the schema of every tool has it");
            }
        }
        System.setProperty(Sight.MODE_PROPERTY, "open");
        small();
        assertEquals(ok("level_status"), ok("level_status", "_referee", true));
        assertEquals(1, ok("level_step", "ticks", 1, "_referee", true).get("ticks"), "a tool that costs nothing takes it too");
        assertEquals(3, ok("setup_set", "gold", 10, "_referee", true).get("player"), "and a set-up tool");
    }

    /** A server without a game, for what it lists */
    private record WorldServer(WorldTools tools) implements AutoCloseable {

        WorldServer(McpJsonMapper json) {
            this(new WorldTools(json, () -> new LevelConfig(null, null), true));
        }

        List<Map<String, Object>> schemas() {
            return tools.definitions().stream().map(tool -> MatchToolsTest.<Map<String, Object>>get(tool.inputSchema(), "properties")).toList();
        }

        @Override
        public void close() {
            tools.close();
        }
    }

    @Test
    void theHashIsOfTheWholeGameInEveryMode() {
        small();
        ok("level_step", "ticks", 20);
        Object open = ok("level_hash").get("hash");
        tools.close();

        System.setProperty(Sight.MODE_PROPERTY, "test");
        System.setProperty(Sight.REFEREE_PROPERTY, "true");
        System.setProperty(WorldTools.CALL_COST_PROPERTY, "0");
        small();
        ok("level_step", "ticks", 20);
        assertEquals(open, ok("level_hash").get("hash"), "the same game has the same hash in test mode");
        ok("setup_set", "player", 4, "gold", 1234);
        Map<String, Object> changed = ok("level_hash", "part", "players");
        assertFalse(open.equals(changed.get("hash")), "the gold of keeper 4 is part of the hash");
        assertTrue(changed.get("lines").toString().contains("1234"), changed.toString());
    }

    @Test
    void aKeeperThatPlaysIsNotDefeated() {
        small();
        List<Map<String, Object>> players = get(ok("level_status"), "players");
        assertTrue(players.stream().noneMatch(p -> p.containsKey("defeated")), players.toString());
        assertNull(ok("level_status").get("defeated"));
    }
}
