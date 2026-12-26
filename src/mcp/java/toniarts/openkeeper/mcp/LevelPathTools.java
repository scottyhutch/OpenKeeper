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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import toniarts.openkeeper.game.component.DoorComponent;
import toniarts.openkeeper.game.controller.LevelWorld;
import toniarts.openkeeper.game.controller.room.IRoomController;
import toniarts.openkeeper.game.map.IMapTileInformation;
import toniarts.openkeeper.tools.convert.map.Door;
import toniarts.openkeeper.tools.convert.map.Terrain;
import toniarts.openkeeper.utils.Point;

/**
 * level_dig_path: what has to be dug and claimed to get from our land to a tile. It only reads and tags nothing. What
 * can be dug is the rule of level_can_dig ({@link LevelAdviceTools#diggable}), the fog is the switch of level_map
 * ({@link LevelMapTools#FOG_PROPERTY}).
 */
final class LevelPathTools {

    /** The most obstacle runs a "no route" answer lists */
    static final int MAX_BLOCKED = 8;

    private final Supplier<WorldSource> source;
    private final boolean fog;

    LevelPathTools(Supplier<WorldSource> source, boolean fog) {
        this.source = source;
        this.fog = fog;
    }

    static void register(ToolRegistry r) {
        Map<String, Object> column = Map.of("type", "integer", "minimum", 0, "description", "Tile column");
        Map<String, Object> row = Map.of("type", "integer", "minimum", 0, "description", "Tile row");
        r.tool("level_dig_path", "Which tiles to dig and claim to get from our land (or from the tile x, y) to the tile toX, toY, "
                + "with as few tiles to dig as possible. It only names the way and tags nothing. Returns reachable, digTiles (how "
                + "many tiles to dig), claimTiles (floor to claim on the way; dug tiles get claimed too), path [{dig or claim: "
                + "[x1, y1, x2, y2]}] in order from the start, and tag [[x1, y1, x2, y2]] (the dig rectangles, each is a "
                + "level_tag_tiles call as it is). Water, lava, rock, gems, another keeper's walls and doors are in the way: then "
                + "reachable is false, with reason and blocked [{why, rect}] (no bridges are planned). With the fog on, a way that only "
                + "the unexplored blocks has reachable \"unknown\": its {blind: rect} steps are in tag too, a tunnel into the dark",
                Map.of("toX", column, "toY", row,
                        "x", Map.of("type", "integer", "minimum", 0, "description", "Start tile column, with y; default our land"),
                        "y", Map.of("type", "integer", "minimum", 0, "description", "Start tile row, with x; default our land")),
                List.of("toX", "toY"), ToolRegistry.LEVEL_READ,
                env -> new LevelPathTools(env.source(), Sight.fog())::path);
    }

    Object path(ToolArgs args) {
        WorldSource w = source.get();
        Point to = LevelReadTools.tile(w, args, "toX", "toY");
        if (args.has("x") != args.has("y")) {
            throw new ToolException("give x and y both, or neither");
        }
        Point given = args.has("x") ? LevelReadTools.tile(w, args, "x", "y") : null;
        Vigil vigil = !fog ? null : w instanceof Vigil.Watched watched ? watched.vigil() : new Vigil(w);
        return w.read(() -> {
            DigPathPlanner.Ground ground = ground(w, vigil);
            List<Point> from = new ArrayList<>();
            if (given != null) {
                from.add(given);
            } else {
                for (int y = 0; y < w.height(); y++) {
                    for (int x = 0; x < w.width(); x++) {
                        if (ground.at(x, y) == DigPathPlanner.Cell.OWN) {
                            from.add(new Point(x, y));
                        }
                    }
                }
                if (from.isEmpty()) {
                    throw new ToolException("there is no floor of ours to start from, give x and y");
                }
            }
            List<Point> way = DigPathPlanner.path(w.width(), w.height(), ground, from, given != null, to);
            return describe(way, ground, to);
        });
    }

    /** The rectangles to tag for a way from the keeper's land to a tile, over what it sees; empty when there is none */
    @SuppressWarnings("unchecked")
    static List<List<Integer>> tags(WorldSource w, Vigil vigil, Point to) {
        return (List<List<Integer>>) fromOwnLand(w, vigil, to).getOrDefault("tag", List.of());
    }

    /** That water or lava shuts a tile off from the keeper's land, or that the way round is a long one, {@code null} for neither */
    @SuppressWarnings("unchecked")
    static String overLiquid(WorldSource w, Vigil vigil, Point to) {
        Map<String, Object> way = fromOwnLand(w, vigil, to);
        if (((Number) way.getOrDefault("digTiles", 0)).intValue() > RoomOrders.MOST_WAY) {
            return "the way there by land is " + way.get("digTiles") + " tiles to dig, and none of it is tagged for you: is there lava or water between, order a Stone Bridge over it "
                    + "(level_build_room), or take ground on your side; level_dig_path shows the way";
        }
        List<Map<String, Object>> blocked = ((List<Map<String, Object>>) way.getOrDefault("blocked", List.of())).stream()
                .filter(b -> !b.get("why").equals(why(DigPathPlanner.Cell.UNSEEN))).toList();
        if (blocked.isEmpty() || !blocked.stream().allMatch(b -> b.get("why").equals("lava") || b.get("why").equals("water"))) {
            return null;
        }
        return "no imp of yours can get there: " + blocked.get(0).get("why") + " lies between, at " + blocked.stream().map(b -> b.get("rect").toString()).collect(Collectors.joining(", "))
                + ". Dig to its edge and order a Stone Bridge over it (level_build_room), or take ground on your side";
    }

    private static Map<String, Object> fromOwnLand(WorldSource w, Vigil vigil, Point to) {
        DigPathPlanner.Ground ground = ground(w, Sight.fog() ? vigil : null);
        List<Point> from = LevelSummary.ownLand(w).stream().filter(p -> ground.at(p.x, p.y) == DigPathPlanner.Cell.OWN).toList();
        return from.isEmpty() ? Map.of() : describe(DigPathPlanner.path(w.width(), w.height(), ground, from, false, to), ground, to);
    }

    /** The answer for a way the planner found, which may run through obstacles */
    static Map<String, Object> describe(List<Point> way, DigPathPlanner.Ground ground, Point to) {
        Map<String, Object> result = new LinkedHashMap<>();
        List<DigPathPlanner.Run> runs = DigPathPlanner.runs(way, ground);
        List<DigPathPlanner.Run> blocked = runs.stream().filter(r -> r.cell().obstacle()).toList();
        // What is not explored is no wall: a player tags a tunnel into the dark and sees what the imps find
        boolean dark = !blocked.isEmpty() && blocked.stream().allMatch(r -> r.cell() == DigPathPlanner.Cell.UNSEEN);
        result.put("reachable", blocked.isEmpty() ? Boolean.TRUE : dark ? "unknown" : Boolean.FALSE);
        result.put("from", List.of(way.get(0).x, way.get(0).y));
        result.put("to", List.of(to.x, to.y));
        if (dark) {
            result.put("reason", "unknown: part of the way is not explored. The blind steps are a straight tunnel into the dark: tag them too "
                    + "(level_tag_tiles takes tiles you do not see), the imps dig what can be dug and you see what they find. "
                    + "Sight of Evil shows a place before you dig to it");
        } else if (!blocked.isEmpty()) {
            boolean liquidOnly = blocked.stream().allMatch(r -> r.cell().liquid());
            result.put("reason", liquidOnly
                    ? "water or lava alone blocks the way: it needs a bridge, which is not planned here"
                    : "no way: there is something in every direction that cannot be dug or walked, see blocked");
            result.put("blocked", blocked.stream().limit(MAX_BLOCKED)
                    .map(r -> Map.of("why", why(r.cell()), "rect", r.rect())).toList());
            return result;
        }
        result.put("digTiles", way.stream().filter(p -> ground.at(p.x, p.y) == DigPathPlanner.Cell.DIG).count());
        result.put("claimTiles", way.stream().filter(p -> ground.at(p.x, p.y) == DigPathPlanner.Cell.CLAIM).count());
        List<Map<String, Object>> steps = new ArrayList<>();
        List<List<Integer>> tag = new ArrayList<>();
        for (DigPathPlanner.Run run : runs) {
            if (run.cell() == DigPathPlanner.Cell.DIG) {
                steps.add(Map.of("dig", run.rect()));
                tag.add(run.rect());
            } else if (run.cell() == DigPathPlanner.Cell.CLAIM) {
                steps.add(Map.of("claim", run.rect()));
            } else if (run.cell() == DigPathPlanner.Cell.UNSEEN) {
                steps.add(Map.of("blind", run.rect()));
                tag.add(run.rect());
            }
        }
        result.put("path", steps);
        result.put("tag", tag);
        return result;
    }

    private static String why(DigPathPlanner.Cell cell) {
        return switch (cell) {
            case WATER -> "water";
            case LAVA -> "lava";
            case DOOR -> "a door that is locked or not ours, or a Barricade";
            case UNSEEN -> "not explored";
            default -> "rock, gems or a wall that cannot be dug";
        };
    }

    private static DigPathPlanner.Ground ground(WorldSource w, Vigil vigil) {
        DigPathPlanner.Cell[] cells = new DigPathPlanner.Cell[w.width() * w.height()];
        return new DigPathPlanner.Ground() {
            @Override
            public DigPathPlanner.Cell at(int x, int y) {
                int i = y * w.width() + x;
                if (cells[i] == null) {
                    cells[i] = cell(w, vigil, new Point(x, y));
                }
                return cells[i];
            }

            @Override
            public int health(int x, int y) {
                return w.map().getMapData().getTile(new Point(x, y)).getHealth();
            }
        };
    }

    /** Whether a door keeps its own keeper's creatures out too: one that is locked, and every Barricade */
    private static boolean shut(WorldSource w, DoorComponent door) {
        return door.locked || w.level().getDoorById(door.doorId).getFlags().contains(Door.DoorFlag.IS_BARRICADE);
    }

    /** Whether a door of the keeper on the tile keeps its own creatures out */
    static boolean shutByOwnDoor(WorldSource w, Point p) {
        return w.game().getEntityLookupService().getEntitiesInLocation(p).stream().anyMatch(id -> w.entityData().getComponent(id, DoorComponent.class) instanceof DoorComponent door
                && !door.blueprint && w.ownerOf(id) == LevelWorld.KEEPER && shut(w, door));
    }

    private static DigPathPlanner.Cell cell(WorldSource w, Vigil vigil, Point p) {
        if (vigil != null && !vigil.sees(p)) {
            return DigPathPlanner.Cell.UNSEEN;
        }
        IMapTileInformation tile = w.map().getMapData().getTile(p);
        Terrain terrain = w.map().getTerrain(tile);
        if (terrain.getFlags().contains(Terrain.TerrainFlag.SOLID)) {
            return LevelAdviceTools.diggable(terrain, tile.getOwnerId()) ? DigPathPlanner.Cell.DIG : DigPathPlanner.Cell.ROCK;
        }
        boolean ours = tile.getOwnerId() == LevelWorld.KEEPER;
        for (EntityId id : w.game().getEntityLookupService().getEntitiesInLocation(p)) {
            DoorComponent door = w.entityData().getComponent(id, DoorComponent.class);
            if (door != null && !door.blueprint && (w.ownerOf(id) != LevelWorld.KEEPER || shut(w, door))) {
                return DigPathPlanner.Cell.DOOR;
            }
        }
        IRoomController room = w.map().getRoomControllerByCoordinates(p);
        if (room != null && !room.getRoomInstance().isDestroyed()) {
            return ours ? DigPathPlanner.Cell.OWN : DigPathPlanner.Cell.FLOOR;
        }
        if (terrain.getFlags().contains(Terrain.TerrainFlag.WATER)) {
            return DigPathPlanner.Cell.WATER;
        }
        if (terrain.getFlags().contains(Terrain.TerrainFlag.LAVA)) {
            return DigPathPlanner.Cell.LAVA;
        }
        if (ours) {
            return DigPathPlanner.Cell.OWN;
        }
        // The terrain rule of the game's claiming, without its "beside our land": that changes as the imps work
        boolean claimable = terrain.getFlags().contains(Terrain.TerrainFlag.OWNABLE)
                ? terrain.getFlags().contains(Terrain.TerrainFlag.ATTACKABLE)
                : terrain.getMaxHealthTypeTerrainId() != terrain.getTerrainId();
        return claimable ? DigPathPlanner.Cell.CLAIM : DigPathPlanner.Cell.FLOOR;
    }
}
