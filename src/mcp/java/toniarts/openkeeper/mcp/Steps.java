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

import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Collection;
import java.util.Deque;
import java.util.List;
import java.util.function.Predicate;
import toniarts.openkeeper.game.component.Mobile;
import toniarts.openkeeper.utils.Point;

/**
 * How many steps it is on foot from some tiles to all others, over the tiles that somebody knows. A step goes to one of
 * the four tiles next to a tile, so a way across the corner counts two. Doors are no obstacle: one's own open, and an
 * enemy breaks them.
 */
final class Steps {

    private static final int[][] AROUND = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
    /** Who walks on the ground only */
    static final Mobile WALKER = new Mobile(false, false, false, 1);
    /** Who crosses water and lava too */
    static final Mobile FLIER = new Mobile(true, false, false, 1);

    private final int width;
    private final int[] steps;

    private Steps(int width, int[] steps) {
        this.width = width;
        this.steps = steps;
    }

    /**
     * To be read inside {@link WorldSource#read}
     *
     * @param w the game
     * @param known which tiles are known, no way leads over others
     * @param from where the ways start, whatever is on these tiles
     * @param who how the one walks
     * @param most how many steps to look
     * @return the steps from the nearest of the start tiles
     */
    static Steps from(WorldSource w, Predicate<Point> known, Collection<Point> from, Mobile who, int most) {
        int width = w.width();
        int[] steps = new int[width * w.height()];
        Arrays.fill(steps, -1);
        Deque<Point> open = new ArrayDeque<>();
        for (Point p : from) {
            if (steps[p.y * width + p.x] < 0) {
                steps[p.y * width + p.x] = 0;
                open.add(p);
            }
        }
        while (!open.isEmpty()) {
            Point p = open.poll();
            int next = steps[p.y * width + p.x] + 1;
            if (next > most) {
                break;
            }
            for (int[] way : AROUND) {
                Point q = new Point(p.x + way[0], p.y + way[1]);
                if (q.x < 0 || q.y < 0 || q.x >= width || q.y >= w.height() || steps[q.y * width + q.x] >= 0
                        || !known.test(q) || !carries(w, q, who)) {
                    continue;
                }
                steps[q.y * width + q.x] = next;
                open.add(q);
            }
        }
        return new Steps(width, steps);
    }

    /** From one tile */
    static Steps from(WorldSource w, Predicate<Point> known, Point from, Mobile who, int most) {
        return from(w, known, List.of(from), who, most);
    }

    /** Whether one can stand on the tile: open ground, water and lava only for who can cross them. A bridge is ground */
    static boolean carries(WorldSource w, Point p, Mobile who) {
        return !w.map().isSolid(p) && (who.canFly || (who.canWalkOnWater || !w.map().isWater(p)) && (who.canWalkOnLava || !w.map().isLava(p)));
    }

    /** The steps to the tile, -1 if no way leads there */
    int to(Point p) {
        return steps[p.y * width + p.x];
    }

    /** Whether a way leads to the tile */
    boolean reaches(Point p) {
        return to(p) >= 0;
    }
}
