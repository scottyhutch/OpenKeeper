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

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import toniarts.openkeeper.game.controller.KeeperActions;
import toniarts.openkeeper.game.controller.LevelWorld;
import toniarts.openkeeper.game.controller.room.IRoomController;
import toniarts.openkeeper.tools.convert.map.Room;
import toniarts.openkeeper.utils.Point;

/**
 * The rooms that the keeper has ordered on ground that is still to be dug (level_build_room with {@code dig}): the
 * imps dig and claim it as they do any tagged ground, and once the whole block is the keeper's and there is gold for it the room is
 * built there through the game's own build, as a player does who comes back to the place. A room that costs more than
 * the Treasuries hold is built row by row. Each order to the game costs the same time as one of the player.
 */
final class RoomOrders {

    /** So many rooms can be ordered ahead */
    static final int MOST = 4;
    /** The least game seconds between two orders to the game, a player looks round before it clicks */
    private static final double BETWEEN_SECONDS = 4;
    /** When nothing more of the block has become the keeper's for so long, what is ready is built on */
    static final double STUCK_SECONDS = 60;
    /** The most tiles of a way to a room order that are tagged with it: a longer one is the player's to decide */
    static final int MOST_WAY = 20;
    /** The part of what the Treasuries hold that is saved for a room that costs more, in percent: they are never quite full */
    private static final int SAVED_PERCENT = 90;
    /** An order that is not done after this many game seconds is forgotten */
    private static final int FORGET_SECONDS = 900;
    /** So often the game is asked to build on tiles that stay bare */
    private static final int TRIES = 5;
    private static final String LAIR = "Lair";

    private static final class Order {

        private final Room room;
        private final List<Integer> rect;
        private final double since;
        /** How many tiles were not the keeper's at the last look, and since when it is so many */
        private int missing = Integer.MAX_VALUE;
        private double changed;
        /** How often the game was asked to build on so many free tiles */
        private int tries;
        private int tried;
        /** The ways to the block that were tagged for it, as rectangles */
        private final List<List<Integer>> ways = new ArrayList<>();

        private Order(Room room, List<Integer> rect, double since) {
            this.room = room;
            this.rect = rect;
            this.since = since;
            changed = since;
        }
    }

    /**
     * How far the ground of an order is
     *
     * @param built the tiles that have the room
     * @param free the tiles that can be built on now
     * @param rock the tiles that are to be dug
     * @param open the tiles that are dug and not claimed
     * @param lost the tiles that never take the room as far as the keeper sees: rock no imp digs, another room, water
     */
    private record Ground(List<Point> built, List<Point> free, List<Point> rock, List<Point> open, List<Point> lost) {
    }

    private final WorldSource w;
    private final Vigil vigil;
    private final List<Order> orders = new ArrayList<>();
    private double acted = Double.NEGATIVE_INFINITY;

    RoomOrders(WorldSource w, Vigil vigil) {
        this.w = w;
        this.vigil = vigil;
    }

    private static boolean in(List<Integer> r, Point p) {
        return p.x >= r.get(0) && p.x <= r.get(2) && p.y >= r.get(1) && p.y <= r.get(3);
    }

    static boolean overlap(List<Integer> a, List<Integer> b) {
        return a.get(0) <= b.get(2) && b.get(0) <= a.get(2) && a.get(1) <= b.get(3) && b.get(1) <= a.get(3);
    }

    static List<Point> tiles(List<Integer> r) {
        List<Point> result = new ArrayList<>();
        for (int y = r.get(1); y <= r.get(3); y++) {
            for (int x = r.get(0); x <= r.get(2); x++) {
                result.add(new Point(x, y));
            }
        }
        return result;
    }

    /** Whether a room is ordered on the tile */
    boolean has(Point p) {
        return orders.stream().anyMatch(o -> in(o.rect, p));
    }

    int size() {
        return orders.size();
    }

    /** How many tiles are ordered of a type of room */
    int ordered(String room) {
        return orders.stream().filter(o -> o.room.getName().equals(room)).mapToInt(o -> tiles(o.rect).size()).sum();
    }

    /** For how many game seconds the hand is still busy with the last order */
    double busySeconds() {
        return Math.max(0, acted + Push.ACTION_SECONDS - w.time());
    }

    /** Notes the order. Its ground is tagged by the caller, who has asked {@link #possible} */
    void begin(Room room, List<Integer> rect) {
        cancel(rect);
        orders.add(new Order(room, rect, w.time()));
    }

    /**
     * Forgets the orders that a rectangle touches
     *
     * @return what was ordered there
     */
    List<Object> cancel(List<Integer> rect) {
        List<Object> result = new ArrayList<>();
        orders.removeIf(o -> {
            if (overlap(o.rect, rect)) {
                result.add(Map.of("room", o.room.getName(), "rect", o.rect));
                return true;
            }
            return false;
        });
        return result;
    }

    /** How many tiles of a rectangle can take the room, now or once they are dug, as far as the keeper sees before it has tagged them */
    int possible(Room room, List<Integer> rect) {
        vigil.explored().look();
        return (int) tiles(rect).stream().filter(p -> !vigil.sees(p) || (w.map().isSolid(p) ? vigil.explored().passable(p.x, p.y)
                : FloorPlan.free(w, p) || own(room, p) || w.map().getRoomControllerByCoordinates(p) == null)).count();
    }

    private boolean own(Room room, Point p) {
        IRoomController there = w.map().getRoomControllerByCoordinates(p);
        return there != null && there.getRoom().getRoomId() == room.getRoomId() && w.map().getMapData().getTile(p).getOwnerId() == LevelWorld.KEEPER;
    }

    private Ground ground(Order o) {
        Ground g = new Ground(new ArrayList<>(), new ArrayList<>(), new ArrayList<>(), new ArrayList<>(), new ArrayList<>());
        for (Point p : tiles(o.rect)) {
            boolean sees = vigil.sees(p);
            boolean solid = !sees || w.map().isSolid(p);
            if (solid) {
                // The game tags what can be dug, so what carries no tag is rock for good
                (!sees || w.map().getMapData().getTile(p).isSelected(LevelWorld.KEEPER) ? g.rock : g.lost).add(p);
            } else if (own(o.room, p)) {
                g.built.add(p);
            } else if (w.map().getRoomControllerByCoordinates(p) != null) {
                g.lost.add(p);
            } else if (w.map().getMapData().getTile(p).getOwnerId() == LevelWorld.KEEPER) {
                (FloorPlan.free(w, p) ? g.free : g.lost).add(p);
            } else {
                (vigil.explored().passable(p.x, p.y) ? g.open : g.lost).add(p);
            }
        }
        return g;
    }

    /** Builds what has become ready, at most one order a time. Called while time runs, outside of {@link WorldSource#read} */
    void act() {
        if (orders.isEmpty() || w.time() - acted < BETWEEN_SECONDS || vigil.push().busySeconds() > 0) {
            return;
        }
        List<List<Integer>> way = w.read(this::way);
        for (List<Integer> r : way) {
            w.tagTiles(r.get(0), r.get(1), r.get(2), r.get(3), true);
            acted = w.time();
        }
        if (!way.isEmpty()) {
            return;
        }
        Order[] due = {null};
        List<Integer> rect = w.read(() -> due(due));
        if (rect != null) {
            w.buildRoom(due[0].room.getRoomId(), rect.get(0), rect.get(1), rect.get(2), rect.get(3));
            acted = w.time();
        }
    }

    /** The tile of a rectangle that lies nearest to the keeper's land */
    static Point nearest(WorldSource w, List<Integer> rect) {
        Point own = LevelActionTools.nearestOwn(w, rect);
        return own == null ? new Point(rect.get(0), rect.get(1))
                : new Point(Math.clamp(own.x, rect.get(0), rect.get(2)), Math.clamp(own.y, rect.get(1), rect.get(3)));
    }

    /**
     * What to tag so that the imps get to a new block, and so that they can claim one that has stood still: they claim
     * only what lies beside the keeper's land, and they can have waded to it or dug in through a corner that is none of it
     */
    private List<List<Integer>> way() {
        for (Order o : orders) {
            boolean first = o.missing == Integer.MAX_VALUE;
            if (!first && w.time() - o.changed < STUCK_SECONDS * (o.ways.size() + 1)) {
                continue;
            }
            Ground g = ground(o);
            if (g.rock.isEmpty() && (first || g.open.isEmpty())) {
                continue;
            }
            List<List<Integer>> way = LevelPathTools.tags(w, vigil, g.rock.isEmpty() ? g.open.get(0) : nearest(w, o.rect)).stream()
                    .filter(r -> tiles(r).stream().anyMatch(p -> !w.map().getMapData().getTile(p).isSelected(LevelWorld.KEEPER))).toList();
            if (!way.isEmpty() && way.stream().mapToInt(r -> tiles(r).size()).sum() <= MOST_WAY) {
                o.ways.addAll(way);
                return way;
            }
        }
        return List.of();
    }

    /** The next rectangle to build, {@code null} for none */
    private List<Integer> due(Order[] due) {
        int gold = w.gold(LevelWorld.KEEPER);
        int most = w.game().getPlayerController(LevelWorld.KEEPER).getGoldControl().getGoldMax();
        boolean saving = false;
        for (Order o : List.copyOf(orders)) {
            Ground g = ground(o);
            int missing = g.rock.size() + g.open.size();
            if (missing < o.missing) {
                o.missing = missing;
                o.changed = w.time();
            }
            // A tile that is just dug has lost its tag a moment before it is open
            boolean over = missing == 0 && (g.free.isEmpty() || o.tries > TRIES) && (g.lost.isEmpty() || w.time() - o.changed > BETWEEN_SECONDS * 2);
            if (over || missing > 0 && w.time() - o.since > FORGET_SECONDS) {
                orders.remove(o);
                done(o, g, missing);
                continue;
            }
            if (g.free.isEmpty() || missing > 0 && w.time() - o.changed < STUCK_SECONDS) {
                continue;
            }
            if (saving && !o.room.getName().equals(LAIR)) {
                // The gold is for the room that was ordered first, but beds never wait
                continue;
            }
            List<Integer> rect = affordable(o, g, gold, most);
            if (rect != null) {
                due[0] = o;
                o.tries = g.free.size() == o.tried ? o.tries + 1 : 0;
                o.tried = g.free.size();
                return rect;
            }
            saving = true;
        }
        return null;
    }

    /** What of the free tiles is built now: all of them, or of a room dearer than the Treasuries hold as many rows as the gold is for */
    private static List<Integer> affordable(Order o, Ground g, int gold, int most) {
        int price = o.room.getCost();
        if (g.free.size() * price <= gold) {
            return o.rect;
        }
        int save = (int) (most * (long) SAVED_PERCENT / 100);
        if (g.free.size() * price <= save) {
            return null;
        }
        int from = g.free.stream().mapToInt(p -> p.y).min().orElseThrow();
        int to = from - 1;
        int sum = 0;
        boolean full = false;
        for (int y = from; y <= o.rect.get(3) && !full; y++) {
            int row = y;
            int cost = price * (int) g.free.stream().filter(p -> p.y == row).count();
            if (sum + cost > gold) {
                full = sum + cost > save;
                if (!full) {
                    return null;
                }
            } else {
                sum += cost;
                to = y;
            }
        }
        return to < from ? null : List.of(o.rect.get(0), from, o.rect.get(2), to);
    }

    private void done(Order o, Ground g, int missing) {
        int all = tiles(o.rect).size();
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("tick", w.ticks());
        fields.put("room", o.room.getName());
        fields.put("rect", o.rect);
        fields.put("built", g.built.size());
        boolean whole = g.built.size() == all;
        String rest = missing > 0 ? "no imp has got to the other " + missing + " tiles, the order is off: order it again or elsewhere"
                : all - g.built.size() + " tiles of it can't take the room";
        w.logEvent(whole ? "room_built" : "room_incomplete", "Your " + o.room.getName() + " at " + o.rect + (whole ? " is built"
                : " has " + g.built.size() + " of " + all + " tiles: " + rest), fields);
    }

    /** The orders for the answers. To be read inside {@link WorldSource#read} */
    List<Map<String, Object>> describe() {
        List<Map<String, Object>> result = new ArrayList<>();
        for (Order o : orders) {
            Ground g = ground(o);
            Map<String, Object> order = new LinkedHashMap<>();
            order.put("room", o.room.getName());
            order.put("rect", o.rect);
            order.put("toDig", g.rock.size());
            if (!g.open.isEmpty()) {
                order.put("toClaim", g.open.size());
            }
            if (!g.built.isEmpty()) {
                order.put("built", g.built.size());
            }
            if (!g.lost.isEmpty()) {
                order.put("lost", g.lost.size());
            }
            order.put("costs", o.room.getCost() * (g.free.size() + g.rock.size() + g.open.size()));
            if (!o.ways.isEmpty()) {
                order.put("way", o.ways);
            }
            order.put("waitsFor", g.rock.isEmpty() && g.open.isEmpty() ? "gold" : "imps");
            result.add(order);
        }
        return result;
    }

    /** The rooms that the keeper may build now, by name */
    static Room available(WorldSource w, String name) {
        return KeeperActions.availableRooms(w).stream().filter(room -> room.getName().equals(name)).findFirst().orElse(null);
    }
}
