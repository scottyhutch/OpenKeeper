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
import java.util.Arrays;
import java.util.Comparator;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import toniarts.openkeeper.game.controller.LevelWorld;
import toniarts.openkeeper.game.controller.room.IRoomController;
import toniarts.openkeeper.tools.convert.map.Player;
import toniarts.openkeeper.tools.convert.map.Terrain;
import toniarts.openkeeper.utils.Point;

/**
 * Where to look for a Portal, from what the keeper's own map shows: the unclaimed Portals on tiles that it sees, and in
 * which directions imps can dig on to the most ground that is still dark. What lies in the dark is never read, only that
 * it is dark. To be read inside {@link WorldSource#read}.
 */
final class PortalSearch {

    private static final String[] DIRECTIONS = {"east", "south-east", "south", "south-west", "west", "north-west", "north", "north-east"};
    /** The most dark directions that are told */
    private static final int MAX_DARK = 3;
    /** A direction with fewer dark tiles than this has no room for a Portal */
    private static final int LEAST_DARK = 25;
    /** Dark ground is worth this many steps less of a tunnel */
    private static final int NEAR = 10;
    /** With this many Portals of its own the keeper is told no more dark directions */
    private static final int ENOUGH = 2;

    private PortalSearch() {
    }

    /**
     * @return {@code yours}, {@code seen [{tile, distance}]} and {@code dark [{direction, from, steps, unexplored}]},
     * {@code null} when there is nothing to look for
     */
    static Map<String, Object> of(WorldSource w, Vigil vigil) {
        EntityId object = Attacks.heartOf(w, LevelWorld.KEEPER);
        Point heart = object == null ? null : w.tileOf(object);
        if (heart == null) {
            return null;
        }
        int yours = 0;
        List<Map<String, Object>> seen = new ArrayList<>();
        for (IRoomController room : w.map().getRoomControllers()) {
            if (!PortalAdvice.isEntrance(w, room.getRoom()) || room.getRoomInstance().isDestroyed()) {
                continue;
            }
            short owner = room.getRoomInstance().getOwnerId();
            if (owner == LevelWorld.KEEPER) {
                yours++;
            } else if (owner == Player.NEUTRAL_PLAYER_ID || owner == 0) {
                room.getRoomInstance().getCoordinates().stream().filter(vigil::sees)
                        .min(Comparator.comparingInt((Point p) -> Vigil.distance(p, heart)).thenComparingInt(p -> p.y).thenComparingInt(p -> p.x))
                        .ifPresent(p -> {
                            Map<String, Object> portal = new LinkedHashMap<>();
                            portal.put("tile", List.of(p.x, p.y));
                            portal.put("distance", Vigil.distance(p, heart));
                            seen.add(portal);
                        });
            }
        }
        seen.sort(Comparator.comparingInt(p -> (Integer) p.get("distance")));
        List<Map<String, Object>> dark = seen.isEmpty() && yours < ENOUGH ? dark(w, vigil, heart) : List.of();
        if (seen.isEmpty() && dark.isEmpty()) {
            return null;
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("yours", yours);
        if (!seen.isEmpty()) {
            result.put("seen", seen);
        }
        if (!dark.isEmpty()) {
            result.put("dark", dark);
        }
        return result;
    }

    /** One direction from the Heart */
    private static final class Side {

        int unexplored;
        Point from;
        int steps;

        double worth() {
            return unexplored / (double) (NEAR + steps);
        }
    }

    private static List<Map<String, Object>> dark(WorldSource w, Vigil vigil, Point heart) {
        Side[] sides = new Side[DIRECTIONS.length];
        Arrays.setAll(sides, i -> new Side());
        for (int y = 1; y < w.height() - 1; y++) {
            for (int x = 1; x < w.width() - 1; x++) {
                Point p = new Point(x, y);
                if (!vigil.sees(p)) {
                    sides[side(heart, p)].unexplored++;
                }
            }
        }
        // The way of the imps: over open ground and through what can be dug, one step a tile
        int[] steps = new int[w.width() * w.height()];
        Arrays.fill(steps, -1);
        Deque<Point> open = new ArrayDeque<>(List.of(heart));
        steps[heart.y * w.width() + heart.x] = 0;
        while (!open.isEmpty()) {
            Point p = open.poll();
            for (int[] way : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                Point q = new Point(p.x + way[0], p.y + way[1]);
                if (q.x < 1 || q.y < 1 || q.x >= w.width() - 1 || q.y >= w.height() - 1 || steps[q.y * w.width() + q.x] >= 0) {
                    continue;
                }
                if (!vigil.sees(q)) {
                    // The first tile from which the dark is reached is the nearest one
                    Side side = sides[side(heart, q)];
                    if (side.from == null) {
                        side.from = p;
                        side.steps = steps[p.y * w.width() + p.x];
                    }
                } else if (passable(w, q)) {
                    steps[q.y * w.width() + q.x] = steps[p.y * w.width() + p.x] + 1;
                    open.add(q);
                }
            }
        }
        List<Map<String, Object>> result = new ArrayList<>();
        for (int i : java.util.stream.IntStream.range(0, sides.length).boxed().filter(i -> sides[i].from != null && sides[i].unexplored >= LEAST_DARK)
                .sorted(Comparator.comparingDouble((Integer i) -> -sides[i].worth())).limit(MAX_DARK).toList()) {
            Map<String, Object> side = new LinkedHashMap<>();
            side.put("direction", DIRECTIONS[i]);
            side.put("from", List.of(sides[i].from.x, sides[i].from.y));
            side.put("steps", sides[i].steps);
            side.put("unexplored", sides[i].unexplored);
            result.add(side);
        }
        return result;
    }

    /** Whether imps get over the tile or through it: not water, lava or what can't be dug */
    private static boolean passable(WorldSource w, Point p) {
        if (!w.map().isSolid(p)) {
            return Steps.carries(w, p, Steps.WALKER);
        }
        Terrain terrain = w.map().getTerrain(w.map().getMapData().getTile(p));
        return !terrain.getFlags().contains(Terrain.TerrainFlag.IMPENETRABLE);
    }

    /** The direction of the eight in which a tile lies from the Heart, the rows of the map count to the south */
    private static int side(Point heart, Point p) {
        double angle = Math.atan2(p.y - heart.y, p.x - heart.x);
        return (int) Math.round(angle / (Math.PI / 4) + DIRECTIONS.length) % DIRECTIONS.length;
    }
}
