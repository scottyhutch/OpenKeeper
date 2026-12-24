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
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import toniarts.openkeeper.game.component.Mobile;
import toniarts.openkeeper.game.controller.LevelWorld;
import toniarts.openkeeper.game.controller.room.IRoomController;
import toniarts.openkeeper.tools.convert.map.Room;
import toniarts.openkeeper.utils.Point;

/**
 * The home of the keeper and the enemies on their way to it. Home is what is worth a fight: the Dungeon Heart and the
 * rooms with {@value #HOME} tiles round them, but not a bridge or a tunnel far out. An enemy is near when it can walk (or
 * fly) over ground the keeper sees to the Heart in at most {@value #HEART_STEPS} steps, or to another room in at most
 * {@value #ROOM_STEPS}: a creature behind rock is not, however close it is. That is some ten seconds before the first
 * blow. The log gets an {@code enemies_near} event for it. To be read inside {@link WorldSource#read}.
 */
final class Approach {

    /** How far from a room it is still home, in tiles */
    static final int HOME = 4;
    static final int HEART_STEPS = 24;
    static final int ROOM_STEPS = 10;
    /** On the land of its own keeper an enemy only counts this close to the Heart: neighbours stand near each other always */
    static final int NEIGHBOUR_STEPS = 10;
    /** An enemy that was told counts as new when it was away for this long, in game seconds */
    static final int AWAY_SECONDS = 60;
    /** The least game seconds between two events, unless {@link #MANY} new ones come */
    static final int BETWEEN_SECONDS = 30;
    static final int MANY = 3;

    /**
     * The enemies near home
     *
     * @param enemies who they are, the nearest first
     * @param tile where the nearest is
     * @param steps how many steps it has to the place it is nearest to
     * @param to that place: the Dungeon Heart or the name of the room
     */
    record Near(List<EntityId> enemies, Point tile, int steps, String to) {
    }

    private final WorldSource w;
    private final Vigil vigil;
    /** The enemies that were told, with the game time they were last near */
    private final Map<EntityId, Double> told = new HashMap<>();
    private double lastEvent = Double.NEGATIVE_INFINITY;

    Approach(WorldSource w, Vigil vigil) {
        this.w = w;
        this.vigil = vigil;
    }

    private static boolean bridge(Room room) {
        return !room.getFlags().contains(Room.RoomFlag.PLACEABLE_ON_LAND) && (room.getFlags().contains(Room.RoomFlag.PLACEABLE_ON_WATER)
                || room.getFlags().contains(Room.RoomFlag.PLACEABLE_ON_LAVA));
    }

    /** The keeper's rooms but for the bridges */
    private List<IRoomController> rooms() {
        List<IRoomController> result = new ArrayList<>();
        for (IRoomController room : w.map().getRoomControllers()) {
            if (room.getRoomInstance().getOwnerId() == LevelWorld.KEEPER && !room.getRoomInstance().isDestroyed() && !bridge(room.getRoom())) {
                result.add(room);
            }
        }
        return result;
    }

    /** Whether the tile is one of the keeper's home, see the class */
    boolean home(Point p) {
        return p != null && rooms().stream().anyMatch(room -> room.getRoomInstance().getCoordinates().stream()
                .anyMatch(q -> Vigil.distance(p, q) <= HOME));
    }

    /** The keeper's fighters at home that can fight */
    List<EntityId> fightersAtHome() {
        List<IRoomController> rooms = rooms();
        return w.creatures().stream().filter(id -> w.ownerOf(id) == LevelWorld.KEEPER && w.tileOf(id) != null && Vigil.active(w, id)
                && Vigil.fighter(w, id) && rooms.stream().anyMatch(room -> room.getRoomInstance().getCoordinates().stream()
                .anyMatch(q -> Vigil.distance(w.tileOf(id), q) <= HOME))).toList();
    }

    /** The enemies that are near home now, {@code null} if there are none */
    Near now() {
        List<EntityId> enemies = w.creatures().stream().filter(id -> Vigil.enemy(w.ownerOf(id)) && vigil.sees(w.tileOf(id))
                && Vigil.active(w, id) && Vigil.fighter(w, id)).toList();
        if (enemies.isEmpty()) {
            return null;
        }
        Ways walking = null;
        Ways flying = null;
        Map<EntityId, Integer> steps = new LinkedHashMap<>();
        Map<EntityId, String> places = new HashMap<>();
        for (EntityId id : enemies) {
            Mobile mobile = w.entityData().getComponent(id, Mobile.class);
            Ways ways;
            if (mobile != null && (mobile.canFly || mobile.canWalkOnWater || mobile.canWalkOnLava)) {
                ways = flying = flying == null ? new Ways(Steps.FLIER) : flying;
            } else {
                ways = walking = walking == null ? new Ways(Steps.WALKER) : walking;
            }
            Point at = w.tileOf(id);
            int toHeart = ways.heart == null ? -1 : ways.heart.to(at);
            boolean neighbour = Vigil.enemy(w.map().getMapData().getTile(at).getOwnerId());
            if (toHeart >= 0 && (!neighbour || toHeart <= NEIGHBOUR_STEPS)) {
                steps.put(id, toHeart);
                places.put(id, "Dungeon Heart");
            }
            for (Map.Entry<String, Steps> room : ways.rooms.entrySet()) {
                int there = neighbour ? -1 : room.getValue().to(at);
                if (there >= 0 && !steps.containsKey(id)) {
                    steps.put(id, there);
                    places.put(id, room.getKey());
                }
            }
        }
        if (steps.isEmpty()) {
            return null;
        }
        // Who goes for the Heart comes before who is near another room
        List<EntityId> order = steps.keySet().stream().sorted(java.util.Comparator
                .comparing((EntityId id) -> !places.get(id).equals("Dungeon Heart")).thenComparingInt(steps::get).thenComparingLong(EntityId::getId)).toList();
        EntityId first = order.get(0);
        return new Near(order, w.tileOf(first), steps.get(first), places.get(first));
    }

    /** The ways to the keeper's home for one kind of enemy, over what the keeper sees */
    private final class Ways {

        final Steps heart;
        final Map<String, Steps> rooms = new TreeMap<>();

        Ways(Mobile who) {
            EntityId object = Attacks.heartOf(w, LevelWorld.KEEPER);
            Point at = object == null ? null : w.tileOf(object);
            heart = at == null ? null : Steps.from(w, vigil::sees, at, who, HEART_STEPS);
            Map<String, List<Point>> tiles = new TreeMap<>();
            for (IRoomController room : rooms()) {
                if (!room.isDungeonHeart()) {
                    tiles.computeIfAbsent(room.getRoom().getName(), k -> new ArrayList<>()).addAll(room.getRoomInstance().getCoordinates());
                }
            }
            tiles.forEach((name, all) -> rooms.put(name, Steps.from(w, vigil::sees, all, who, ROOM_STEPS)));
        }
    }

    /** The types of creatures with how many there are: {@code {"Goblin (p4)": 3}} */
    Map<String, Integer> types(Collection<EntityId> creatures) {
        Map<String, Integer> types = new TreeMap<>();
        for (EntityId id : creatures) {
            Map<String, Object> type = new HashMap<>();
            Attacks.kindAndType(w, id, type);
            types.merge(type.get("type") + " (p" + w.ownerOf(id) + ")", 1, Integer::sum);
        }
        return types;
    }

    /** The sums of a group */
    LevelSummary.Strength strength(Collection<EntityId> creatures) {
        LevelSummary.Strength strength = new LevelSummary.Strength();
        creatures.forEach(id -> strength.add(w, id));
        return strength;
    }

    /** What the summary and the event tell of the enemies near home, and how the fighters at home compare to them */
    Map<String, Object> describe(Near near) {
        List<EntityId> guard = fightersAtHome();
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("count", near.enemies().size());
        result.put("types", types(near.enemies()));
        result.put("tile", List.of(near.tile().x, near.tile().y));
        result.put("steps", near.steps());
        result.put("to", near.to());
        result.put("fightersAtHome", guard.size());
        // stronger, unclear, weaker or noFighter, as level_compare_strength says it
        result.put("home", LevelAdviceTools.verdict(strength(guard), strength(near.enemies()), true));
        return result;
    }

    /** Logs the enemies that came near since the last look */
    void look() {
        Near near = now();
        double time = w.time();
        told.values().removeIf(last -> time - last >= AWAY_SECONDS);
        if (near == null) {
            return;
        }
        long fresh = near.enemies().stream().filter(id -> !told.containsKey(id)).count();
        near.enemies().forEach(id -> told.computeIfPresent(id, (k, last) -> time));
        if (fresh == 0 || fresh < MANY && time - lastEvent < BETWEEN_SECONDS) {
            return;
        }
        lastEvent = time;
        near.enemies().forEach(id -> told.put(id, time));
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("tick", w.ticks());
        fields.putAll(describe(near));
        // One scout that meets a guard is no reason to stop what one does
        fields.put("serious", near.enemies().size() > 1 || !"stronger".equals(fields.get("home")));
        w.logEvent("enemies_near", text(fields), fields);
    }

    /** {@code 3 enemies come near: Goblin (p4) 2, Troll (p4) 1, the first at [20, 14], 12 steps from your Dungeon Heart} */
    static String text(Map<String, Object> described) {
        return described.get("count") + ((Integer) described.get("count") == 1 ? " enemy" : " enemies") + " near your home: "
                + String.join(", ", ((Map<?, ?>) described.get("types")).entrySet().stream().map(e -> e.getKey() + " " + e.getValue()).toList())
                + ", the first at " + described.get("tile") + ", " + described.get("steps") + " steps from your " + described.get("to") + ". Fighters at home: "
                + described.get("fightersAtHome") + ("weaker".equals(described.get("home")) ? ", weaker than they are" : "");
    }
}
