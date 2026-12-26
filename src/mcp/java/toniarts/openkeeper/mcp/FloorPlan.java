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
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import toniarts.openkeeper.game.component.DoorComponent;
import toniarts.openkeeper.game.component.TrapComponent;
import toniarts.openkeeper.game.controller.LevelWorld;
import toniarts.openkeeper.game.map.IMapTileInformation;
import toniarts.openkeeper.utils.Point;

/**
 * Floor for rooms: which free block the keeper has, which one to dig for the next room, and a {@code floor_ready} event
 * when a block that was ordered can be built on. A room that works needs a block of 3 x 3 at least, and players run out
 * of floor long before they run out of gold. To be read inside {@link WorldSource#read}.
 */
final class FloorPlan {

    private static final double FAR = 0.6;
    /** The cost of a tile that needs no order any more: it is dug, or tagged */
    private static final double UNDER_WAY = 0.3;
    private static final double EARTH = 1;
    private static final double GOLD = 1.5;
    private static final double DARK = 1.3;
    private static final double NEVER = 10000;
    /** What a tile near the enemy's land costs more: a room there is the first that is lost */
    private static final double EXPOSED = 3;
    private static final int EXPOSED_NEAR = 4;
    /** No room is advised within so many tiles of an enemy fighter that the keeper sees, or of what is attacked now */
    private static final int DANGER = 6;
    /** So many tiles that a room would cut off are an area of the keeper: fewer are a niche or the end of a tunnel */
    private static final int AREA = 5;
    /** A block that is not ready after this many game seconds is forgotten */
    static final int FORGET_SECONDS = 600;

    /**
     * Floor that the keeper waits for
     *
     * @param room the room that was ordered there, {@code null} for ground that was only tagged
     * @param tiles the tiles that were not ready
     * @param rect the rectangle of the order
     * @param since the game time of the order
     */
    private record Wanted(String room, List<Point> tiles, List<Integer> rect, double since) {
    }

    private final WorldSource w;
    private final Vigil vigil;
    private final List<Wanted> wanted = new ArrayList<>();

    FloorPlan(WorldSource w, Vigil vigil) {
        this.w = w;
        this.vigil = vigil;
    }

    /** Whether a room can go on the tile: the keeper's claimed floor without a room, door or trap */
    static boolean free(WorldSource w, Point p) {
        return w.map().getMapData().getTile(p).getOwnerId() == LevelWorld.KEEPER && !w.map().isSolid(p)
                && w.map().getRoomControllerByCoordinates(p) == null && w.game().getEntityLookupService().getEntitiesInLocation(p).stream()
                .noneMatch(id -> w.entityData().getComponent(id, DoorComponent.class) != null || w.entityData().getComponent(id, TrapComponent.class) != null);
    }

    /** Notes the tiles of an order that could not be built on yet */
    void want(String room, List<Point> tiles, List<Integer> rect) {
        // Ground that is ordered again is told once: a room on it takes the place of the tag, a larger block that of the smaller
        wanted.removeIf(old -> old.rect().equals(rect) || old.room() == null && (room == null ? inside(old.rect(), rect) : RoomOrders.overlap(old.rect(), rect)));
        if (!tiles.isEmpty()) {
            wanted.add(new Wanted(room, List.copyOf(tiles), rect, w.time()));
        }
    }

    static boolean inside(List<Integer> a, List<Integer> b) {
        return a.get(0) >= b.get(0) && a.get(1) >= b.get(1) && a.get(2) <= b.get(2) && a.get(3) <= b.get(3);
    }

    /** Logs the blocks that have become ready */
    void look() {
        for (Wanted block : List.copyOf(wanted)) {
            if (w.time() - block.since() > FORGET_SECONDS || block.tiles().stream().anyMatch(p -> vigil.sees(p) && w.map().getRoomControllerByCoordinates(p) != null)) {
                wanted.remove(block);
            } else if (block.tiles().stream().allMatch(p -> free(w, p))) {
                List<Integer> r = block.rect();
                wanted.removeIf(other -> other.equals(block) || other.room() == null && inside(other.rect(), r));
                Map<String, Object> fields = new LinkedHashMap<>();
                fields.put("tick", w.ticks());
                fields.put("rect", r);
                fields.put("room", block.room());
                w.logEvent("floor_ready", block.room() == null
                        ? "The block " + r + " is dug and claimed: " + (r.get(2) - r.get(0) + 1) + " x " + (r.get(3) - r.get(1) + 1) + " tiles for a room"
                        : "The " + block.tiles().size() + " tiles that your " + block.room() + " at " + r + " still missed are claimed: order it again there (level_build_room)", fields);
            }
        }
    }

    /** The largest free block of the keeper that takes a working room, {@code null} if it has none of 3 x 3 */
    static List<Integer> free(WorldSource w, Vigil vigil) {
        return free(w, vigil, new int[][]{{5, 5}, {5, 4}, {4, 5}, {4, 4}, {4, 3}, {3, 4}, {3, 3}});
    }

    /** Where a room is not to be built now: the enemy fighters that the keeper sees, and what is attacked */
    static List<Point> danger(WorldSource w, Vigil vigil) {
        List<Point> result = new ArrayList<>(vigil.current().stream().map(Vigil.Threat::tile).toList());
        w.creatures().stream().filter(id -> Vigil.enemy(w.ownerOf(id)) && w.tileOf(id) != null && vigil.sees(w.tileOf(id)) && Vigil.active(w, id) && Vigil.fighter(w, id))
                .map(w::tileOf).forEach(result::add);
        return result;
    }

    static boolean safe(List<Point> danger, Point p) {
        return danger.stream().noneMatch(q -> Vigil.distance(p, q) <= DANGER);
    }

    /** The first free block of the keeper of one of these sizes where no enemy is, {@code null} if it has none */
    static List<Integer> free(WorldSource w, Vigil vigil, int[][] sizes) {
        boolean[] free = new boolean[w.width() * w.height()];
        List<Point> danger = danger(w, vigil);
        LevelSummary.ownLand(w).stream().filter(p -> free(w, p) && safe(danger, p) && !vigil.rooms().has(p)).forEach(p -> free[p.y * w.width() + p.x] = true);
        for (int[] size : sizes) {
            for (int y = 0; y + size[1] <= w.height(); y++) {
                for (int x = 0; x + size[0] <= w.width(); x++) {
                    boolean all = true;
                    for (int i = 0; all && i < size[0] * size[1]; i++) {
                        all = free[(y + i / size[0]) * w.width() + x + i % size[0]];
                    }
                    List<Integer> rect = List.of(x, y, x + size[0] - 1, y + size[1] - 1);
                    if (all && !onlyWay(w, vigil, rect)) {
                        return rect;
                    }
                }
            }
        }
        return null;
    }

    /**
     * Whether a room on the rectangle would lie on the only way between two areas of the keeper: a tunnel to a Portal, say,
     * that everybody walks through and where the enemy comes in. What is tagged for digging is part of its ways already
     */
    static boolean onlyWay(WorldSource w, Vigil vigil, List<Integer> rect) {
        Set<Point> left = new HashSet<>();
        for (int x = rect.get(0) - 1; x <= rect.get(2) + 1; x++) {
            for (int y = rect.get(1) - 1; y <= rect.get(3) + 1; y++) {
                boolean column = x >= rect.get(0) && x <= rect.get(2);
                boolean row = y >= rect.get(1) && y <= rect.get(3);
                if (column != row && way(w, vigil, x, y)) {
                    left.add(new Point(x, y));
                }
            }
        }
        int areas = 0;
        while (!left.isEmpty()) {
            Point first = left.iterator().next();
            Set<Point> area = new HashSet<>(Set.of(first));
            Deque<Point> open = new ArrayDeque<>(area);
            while (!open.isEmpty()) {
                Point p = open.poll();
                for (Point q : List.of(new Point(p.x + 1, p.y), new Point(p.x - 1, p.y), new Point(p.x, p.y + 1), new Point(p.x, p.y - 1))) {
                    if ((q.x < rect.get(0) || q.x > rect.get(2) || q.y < rect.get(1) || q.y > rect.get(3)) && way(w, vigil, q.x, q.y) && area.add(q)) {
                        open.add(q);
                    }
                }
            }
            left.removeAll(area);
            areas += area.size() >= AREA ? 1 : 0;
        }
        return areas > 1;
    }

    /** Whether a way of the keeper leads over the tile, now or when the imps have dug what is tagged */
    private static boolean way(WorldSource w, Vigil vigil, int x, int y) {
        if (x < 0 || y < 0 || x >= w.width() || y >= w.height()) {
            return false;
        }
        Point p = new Point(x, y);
        IMapTileInformation tile = w.map().getMapData().getTile(p);
        return vigil.sees(p) && w.map().isSolid(p) ? tile.isSelected(LevelWorld.KEEPER) : tile.getOwnerId() == LevelWorld.KEEPER || vigil.taggedBlind(p);
    }

    /**
     * The block to dig for the next room
     *
     * @param rect the rectangle to tag
     * @param dig how many of its tiles are to be dug
     */
    record Block(List<Integer> rect, int dig) {
    }

    /**
     * The best block for a room of a size beside the keeper's land, as far as it knows the ground: near the Heart, with little to dig
     *
     * @return {@code null} when none fits
     */
    Block place(int sizeX, int sizeY) {
        EntityId object = Attacks.heartOf(w, LevelWorld.KEEPER);
        Point heart = object == null ? null : w.tileOf(object);
        if (heart == null) {
            return null;
        }
        int width = w.width();
        double[] costs = new double[width * w.height()];
        List<Point> danger = danger(w, vigil);
        for (int y = 0; y < w.height(); y++) {
            for (int x = 0; x < width; x++) {
                Point p = new Point(x, y);
                costs[y * width + x] = safe(danger, p) ? cost(p) : NEVER;
            }
        }
        for (int y = 0; y < w.height(); y++) {
            for (int x = 0; x < width; x++) {
                Point p = new Point(x, y);
                if (!vigil.sees(p) || w.map().isSolid(p) || !Vigil.enemy(w.map().getMapData().getTile(p).getOwnerId())) {
                    continue;
                }
                for (int ty = Math.max(0, y - EXPOSED_NEAR); ty <= Math.min(w.height() - 1, y + EXPOSED_NEAR); ty++) {
                    for (int tx = Math.max(0, x - EXPOSED_NEAR); tx <= Math.min(width - 1, x + EXPOSED_NEAR); tx++) {
                        // Once for a tile, however much of the enemy's land is near it
                        costs[ty * width + tx] += costs[ty * width + tx] > UNDER_WAY && costs[ty * width + tx] < EXPOSED ? EXPOSED : 0;
                    }
                }
            }
        }
        List<Integer> best = null;
        double least = NEVER;
        for (int[] size : new int[][]{{sizeX, sizeY}, {sizeY, sizeX}}) {
            for (int y = 1; y + size[1] < w.height(); y++) {
                for (int x = 1; x + size[0] < width; x++) {
                    double sum = 0;
                    boolean beside = false;
                    for (int i = 0; i < size[0] * size[1] && sum < NEVER; i++) {
                        int tx = x + i % size[0];
                        int ty = y + i / size[0];
                        sum += costs[ty * width + tx];
                        beside |= own(tx, ty) || own(tx - 1, ty) || own(tx + 1, ty) || own(tx, ty - 1) || own(tx, ty + 1);
                    }
                    if (!beside || sum >= NEVER) {
                        continue;
                    }
                    double value = sum + FAR * Math.hypot(x + size[0] / 2.0 - heart.x, y + size[1] / 2.0 - heart.y);
                    if (value < least && !onlyWay(w, vigil, List.of(x, y, x + size[0] - 1, y + size[1] - 1))) {
                        least = value;
                        best = List.of(x, y, x + size[0] - 1, y + size[1] - 1);
                    }
                }
            }
        }
        if (best == null) {
            return null;
        }
        int dig = 0;
        for (int y = best.get(1); y <= best.get(3); y++) {
            for (int x = best.get(0); x <= best.get(2); x++) {
                dig += costs[y * width + x] > UNDER_WAY ? 1 : 0;
            }
        }
        return new Block(best, dig);
    }

    private boolean own(int x, int y) {
        Point p = new Point(x, y);
        return w.map().getMapData().getTile(p).getOwnerId() == LevelWorld.KEEPER && !w.map().isSolid(p);
    }

    private double cost(Point p) {
        Explored explored = vigil.explored();
        if (!explored.passable(p.x, p.y) || vigil.rooms().has(p)) {
            return NEVER;
        }
        if (explored.solid(p.x, p.y)) {
            if (!vigil.sees(p)) {
                return vigil.taggedBlind(p) ? UNDER_WAY : DARK;
            }
            IMapTileInformation tile = w.map().getMapData().getTile(p);
            return tile.isSelected(LevelWorld.KEEPER) ? UNDER_WAY : tile.getGold() > 0 ? GOLD : EARTH;
        }
        if (!vigil.sees(p) || w.map().getRoomControllerByCoordinates(p) != null || Vigil.enemy(w.map().getMapData().getTile(p).getOwnerId())) {
            return NEVER;
        }
        return free(w, p) ? 0 : own(p.x, p.y) ? NEVER : UNDER_WAY;
    }
}
