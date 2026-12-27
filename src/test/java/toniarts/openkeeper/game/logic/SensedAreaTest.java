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
package toniarts.openkeeper.game.logic;

import com.jme3.math.Vector3f;
import com.simsilica.es.EntityData;
import com.simsilica.es.EntityId;
import com.simsilica.es.base.DefaultEntityData;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import org.junit.jupiter.api.Test;
import toniarts.openkeeper.game.component.DoorComponent;
import toniarts.openkeeper.game.component.DoorPicked;
import toniarts.openkeeper.game.component.Owner;
import toniarts.openkeeper.game.component.Position;
import toniarts.openkeeper.game.component.Senses;
import toniarts.openkeeper.game.controller.IDoorsController;
import toniarts.openkeeper.game.controller.IMapController;
import toniarts.openkeeper.game.controller.door.IDoorController;
import toniarts.openkeeper.game.map.IMapDataInformation;
import toniarts.openkeeper.game.map.IMapTileInformation;
import toniarts.openkeeper.tools.convert.map.Terrain;
import toniarts.openkeeper.tools.convert.map.TerrainFixtures;
import toniarts.openkeeper.utils.Point;
import toniarts.openkeeper.utils.WorldUtils;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The senses give the same entities, in the same order, as the plain walk over
 * the tiles one step at a time that is written out here
 */
class SensedAreaTest {

    private static final int MAP_SIZE = 12;
    private static final Terrain FLOOR = TerrainFixtures.terrain((short) 1, TerrainFixtures.flags(), 0, 0, 0, (short) 0);
    private static final Terrain ROCK = TerrainFixtures.terrain((short) 2, TerrainFixtures.flags(Terrain.TerrainFlag.SOLID), 0, 0, 0, (short) 0);

    private final Set<EntityId> barricades = new HashSet<>();
    private final boolean[][] walls = new boolean[MAP_SIZE][MAP_SIZE];
    private final IMapTileInformation[][] tiles = new IMapTileInformation[MAP_SIZE][MAP_SIZE];
    private IMapController mapController;
    private EntityData data;
    private PositionSystem positions;
    private int sensed;
    private int behindDoors;

    @Test
    void sensesTheSameAsTheWalkStepByStep() {
        mapController = mapController();
        for (int seed = 0; seed < 1500; seed++) {
            Random random = new Random(seed);
            data = new DefaultEntityData();
            compare(random, "seed " + seed);
            data.close();
        }

        // The situations are not all empty
        assertTrue(sensed > 10000, "sensed: " + sensed);
        assertTrue(behindDoors > 100, "behind doors: " + behindDoors);
    }

    private void compare(Random random, String message) {
        barricades.clear();
        for (int x = 0; x < MAP_SIZE; x++) {
            for (int y = 0; y < MAP_SIZE; y++) {
                walls[x][y] = random.nextInt(6) == 0;
            }
        }
        List<EntityId> entities = new ArrayList<>();
        int count = 1 + random.nextInt(60);
        for (int i = 0; i < count; i++) {
            entities.add(entity(random));
        }
        List<EntityId> sensing = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            EntityId entity = data.createEntity();
            data.setComponent(entity, position(random));
            short owner = (short) (1 + random.nextInt(3));
            data.setComponent(entity, new Owner(owner, owner));
            data.setComponent(entity, new Senses(random.nextInt(7), random.nextInt(7)));
            entities.add(entity);
            sensing.add(entity);
        }
        IDoorsController doors = proxy(IDoorsController.class, (method, args) -> {
            EntityId door = (EntityId) args[0];
            return proxy(IDoorController.class, (m, a) -> barricades.contains(door));
        });
        positions = new PositionSystem(mapController, data, null, doors, null);

        for (EntityId entity : sensing) {
            Senses senses = data.getComponent(entity, Senses.class);
            int range = (int) Math.max(senses.distanceCanHear, senses.distanceCanSee);
            short owner = data.getComponent(entity, Owner.class).ownerId;
            IMapTileInformation tile = positions.getEntityLocation(entity);

            Set<EntityId> expected = walk(tile, range, owner, true);
            expected.remove(entity);
            assertEquals(new ArrayList<>(expected), new ArrayList<>(positions.getSensedEntities(entity)), message);
            sensed += expected.size();

            Set<EntityId> throughDoors = walk(tile, range, owner, false);
            for (EntityId other : entities) {
                boolean behind = !throughDoors.contains(other);
                assertEquals(behind, positions.isBehindBlockingDoor(entity, other), message);
                if (behind && expected.contains(other)) {
                    behindDoors++;
                }
            }
        }
    }

    private Set<EntityId> walk(IMapTileInformation startTile, int range, short playerId, boolean overBarricades) {
        Set<EntityId> found = new HashSet<>();
        Set<IMapTileInformation> visitedTiles = new HashSet<>();
        List<IMapTileInformation> step = List.of(startTile);
        for (int distance = 0; distance <= range && !step.isEmpty(); distance++) {
            List<IMapTileInformation> nextTiles = new ArrayList<>();
            for (IMapTileInformation tile : step) {
                if (!visitedTiles.add(tile) || tile == null || walls[tile.getX()][tile.getY()]) {
                    continue;
                }

                // A copy keeps the order of the tile
                for (EntityId entity : positions.getEntitiesInLocation(tile)) {
                    found.add(entity);
                }

                boolean barricade = positions.getEntitiesInLocation(tile).stream()
                        .filter(entity -> data.getComponent(entity, DoorComponent.class) != null)
                        .findFirst().map(barricades::contains).orElse(false);
                if (positions.isTileBlocked(tile, playerId) && !(overBarricades && barricade)) {
                    continue;
                }

                var mapData = mapController.getMapData();
                nextTiles.add(mapData.getTile(tile.getX() + 1, tile.getY()));
                nextTiles.add(mapData.getTile(tile.getX() - 1, tile.getY()));
                nextTiles.add(mapData.getTile(tile.getX(), tile.getY() + 1));
                nextTiles.add(mapData.getTile(tile.getX(), tile.getY() - 1));
            }
            step = nextTiles;
        }
        return found;
    }

    private EntityId entity(Random random) {
        EntityId entity = data.createEntity();
        data.setComponent(entity, position(random));
        if (random.nextInt(4) == 0) {
            short owner = (short) (1 + random.nextInt(3));
            data.setComponent(entity, new Owner(owner, owner));
            DoorComponent door = new DoorComponent();
            door.locked = random.nextInt(3) == 0;
            door.blueprint = random.nextInt(5) == 0;
            data.setComponent(entity, door);
            if (random.nextInt(4) == 0) {
                barricades.add(entity);
            }
            if (random.nextInt(5) == 0) {
                data.setComponent(entity, new DoorPicked());
            }
        }
        return entity;
    }

    private static Position position(Random random) {
        return new Position(0, new Vector3f(random.nextInt(MAP_SIZE) * WorldUtils.TILE_WIDTH, 0,
                random.nextInt(MAP_SIZE) * WorldUtils.TILE_WIDTH));
    }

    private IMapController mapController() {
        for (int x = 0; x < MAP_SIZE; x++) {
            for (int y = 0; y < MAP_SIZE; y++) {
                Point point = new Point(x, y);
                tiles[x][y] = proxy(IMapTileInformation.class, (method, args) -> switch (method) {
                    case "getX" -> point.x;
                    case "getY" -> point.y;
                    case "getLocation" -> point;
                    default -> throw new UnsupportedOperationException(method);
                });
            }
        }
        IMapDataInformation<?> mapData = proxy(IMapDataInformation.class, (method, args) -> {
            if (method.equals("getWidth") || method.equals("getHeight")) {
                return MAP_SIZE;
            }
            int x = args.length == 1 ? ((Point) args[0]).x : (int) args[0];
            int y = args.length == 1 ? ((Point) args[0]).y : (int) args[1];
            return x < 0 || y < 0 || x >= MAP_SIZE || y >= MAP_SIZE ? null : tiles[x][y];
        });
        return proxy(IMapController.class, (method, args) -> switch (method) {
            case "getMapData" -> mapData;
            case "getTerrain" -> {
                IMapTileInformation tile = (IMapTileInformation) args[0];
                yield walls[tile.getX()][tile.getY()] ? ROCK : FLOOR;
            }
            default -> throw new UnsupportedOperationException(method);
        });
    }

    @FunctionalInterface
    private interface Invocation {

        Object call(String method, Object[] args);
    }

    @SuppressWarnings("unchecked")
    private static <T> T proxy(Class<T> type, Invocation call) {
        return (T) Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type},
                (object, method, args) -> switch (method.getName()) {
                    case "toString" -> type.getSimpleName();
                    case "hashCode" -> System.identityHashCode(object);
                    case "equals" -> object == args[0];
                    default -> call.call(method.getName(), args);
                });
    }
}
