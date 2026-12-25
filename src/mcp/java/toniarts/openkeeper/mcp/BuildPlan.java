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
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import toniarts.openkeeper.game.controller.LevelWorld;
import toniarts.openkeeper.game.controller.room.IRoomController;
import toniarts.openkeeper.game.map.IMapTileInformation;
import toniarts.openkeeper.tools.convert.map.Room;
import toniarts.openkeeper.utils.Point;

/**
 * What a keeper builds next and which gold it digs next, for the todo lines of level_summary. The order of the rooms is
 * the one that won the most games against the computer player. Each line carries the whole order for the tool, so that it can be given
 * as it stands. To be read inside {@link WorldSource#read}.
 */
final class BuildPlan {

    /**
     * A step of the plan
     *
     * @param room the type of room
     * @param tiles how many tiles of it the keeper has after the step, in all its rooms of the type
     * @param x the sides of the block
     * @param y the other side
     * @param fighters the step waits for so many fighters
     */
    private record Step(String room, int tiles, int x, int y, int fighters) {
    }

    private static final List<Step> STEPS = List.of(
            new Step("Lair", 9, 3, 3, 0),
            new Step("Hatchery", 9, 3, 3, 0),
            // Its Black Knights are the army, only tiles inside count, so it is built large or not at all
            new Step("Combat Pit", 25, 5, 5, 0),
            new Step("Lair", 21, 4, 3, 0),
            new Step("Library", 16, 4, 4, 0),
            new Step("Training Room", 25, 5, 5, 0),
            new Step("Hatchery", 18, 3, 3, 8),
            new Step("Combat Pit", 50, 5, 5, 0),
            new Step("Training Room", 50, 5, 5, 0),
            new Step("Hatchery", 27, 3, 3, 16),
            new Step("Combat Pit", 75, 5, 5, 0));
    /** So many rooms are ordered ahead of the gold */
    private static final int AHEAD = 2;
    /** With fewer tagged gold tiles than this more are to be tagged */
    private static final int GOLD_TAGGED = 4;
    /** How far from the nearest gold tile others are dug with it */
    private static final int VEIN = 2;

    private BuildPlan() {
    }

    /**
     * The next room to order
     *
     * @return {@code null} when enough is ordered ahead, or nothing fits
     */
    static String room(WorldSource w, Vigil vigil, int fighters, int gold) {
        if (vigil.rooms().size() >= AHEAD) {
            return null;
        }
        Map<String, Integer> have = new HashMap<>();
        for (IRoomController room : w.map().getRoomControllers()) {
            if (!room.getRoomInstance().isDestroyed() && room.getRoomInstance().getOwnerId() == LevelWorld.KEEPER) {
                have.merge(room.getRoom().getName(), room.getRoomInstance().getCoordinates().size(), Integer::sum);
            }
        }
        int most = w.game().getPlayerController(LevelWorld.KEEPER).getGoldControl().getGoldMax();
        for (Step step : STEPS) {
            Room room = RoomOrders.available(w, step.room());
            if (room == null || fighters < step.fighters() || have.getOrDefault(step.room(), 0) + vigil.rooms().ordered(step.room()) >= step.tiles()) {
                continue;
            }
            int cost = room.getCost() * step.x() * step.y();
            Room treasury = RoomOrders.available(w, "Treasury");
            if (cost > most && treasury != null && vigil.rooms().ordered("Treasury") == 0) {
                String order = order(vigil, treasury, 3, 3);
                if (order != null) {
                    return "A " + room.getName() + " of " + step.x() + " x " + step.y() + " costs " + cost + " gold and your Treasuries hold " + most + ": order a Treasury first, " + order;
                }
            }
            String order = order(vigil, room, step.x(), step.y());
            if (order != null) {
                return (gold >= LevelSummary.UNSPENT_GOLD ? gold + " gold lies unspent. " : "") + "Order the next room now, ahead of the gold: " + order
                        + " It tags the ground, and the room is built by itself once that is claimed and paid.";
            }
        }
        return null;
    }

    /** The order for the tool, on the best ground for a room of this size, {@code null} when there is none */
    static String order(Vigil vigil, Room room, int x, int y) {
        FloorPlan.Block block = vigil.floor().place(x, y);
        if (block == null) {
            return null;
        }
        List<Integer> r = block.rect();
        return "level_build_room type=\"" + room.getName() + "\" x1=" + r.get(0) + " y1=" + r.get(1) + " x2=" + r.get(2) + " y2=" + r.get(3) + " dig=true ("
                + room.getCost() * x * y + " gold, " + (block.dig() == 0 ? "the floor is there" : block.dig() + " tiles to dig") + ").";
    }

    /**
     * The gold to dig next
     *
     * @return {@code null} while enough is tagged, or when the keeper sees none that is safe
     */
    static String gold(WorldSource w, Vigil vigil) {
        EntityId object = Attacks.heartOf(w, LevelWorld.KEEPER);
        Point heart = object == null ? null : w.tileOf(object);
        if (heart == null) {
            return null;
        }
        List<Point> danger = FloorPlan.danger(w, vigil);
        List<Point> gold = new ArrayList<>();
        int tagged = 0;
        for (int y = 0; y < w.height(); y++) {
            for (int x = 0; x < w.width(); x++) {
                Point p = new Point(x, y);
                if (!vigil.sees(p) || !w.map().isSolid(p)) {
                    continue;
                }
                IMapTileInformation tile = w.map().getMapData().getTile(p);
                if (tile.getGold() <= 0 || !vigil.explored().passable(x, y)) {
                    continue;
                }
                if (tile.isSelected(LevelWorld.KEEPER)) {
                    tagged++;
                } else if (FloorPlan.safe(danger, p)) {
                    gold.add(p);
                }
            }
        }
        if (tagged >= GOLD_TAGGED || gold.isEmpty()) {
            return null;
        }
        Point first = gold.stream().min(Comparator.comparingInt((Point p) -> Vigil.distance(p, vigil.explored().nearestOwn(p)) * 2 + Vigil.distance(p, heart))
                .thenComparingInt(p -> p.y).thenComparingInt(p -> p.x)).orElseThrow();
        List<Point> vein = gold.stream().filter(p -> Vigil.distance(p, first) <= VEIN).toList();
        List<Integer> r = List.of(vein.stream().mapToInt(p -> p.x).min().orElseThrow(), vein.stream().mapToInt(p -> p.y).min().orElseThrow(),
                vein.stream().mapToInt(p -> p.x).max().orElseThrow(), vein.stream().mapToInt(p -> p.y).max().orElseThrow());
        List<?> way = ((List<?>) LevelPathTools.tags(w, vigil, first)).stream().filter(tag -> !FloorPlan.inside(rect(tag), r)).toList();
        return (tagged == 0 ? "No gold is tagged, so none comes in" : "Only " + tagged + " gold tiles are tagged") + ": tag " + r + (way.isEmpty() ? "" : " and the way there " + way)
                + " (level_tag_tiles), " + vein.size() + " gold tiles.";
    }

    @SuppressWarnings("unchecked")
    private static List<Integer> rect(Object tag) {
        return (List<Integer>) tag;
    }
}
