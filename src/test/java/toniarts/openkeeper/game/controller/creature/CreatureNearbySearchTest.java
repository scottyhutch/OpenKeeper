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
package toniarts.openkeeper.game.controller.creature;

import com.badlogic.gdx.ai.pfa.DefaultGraphPath;
import com.jme3.math.Vector3f;
import com.simsilica.es.EntityData;
import com.simsilica.es.EntityId;
import com.simsilica.es.base.DefaultEntityData;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.function.Predicate;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import toniarts.openkeeper.game.component.AttackTarget;
import toniarts.openkeeper.game.component.CreatureAi;
import toniarts.openkeeper.game.component.CreatureComponent;
import toniarts.openkeeper.game.component.CreatureImprisoned;
import toniarts.openkeeper.game.component.CreatureMeleeAttack;
import toniarts.openkeeper.game.component.CreatureTortured;
import toniarts.openkeeper.game.component.DoorComponent;
import toniarts.openkeeper.game.component.Health;
import toniarts.openkeeper.game.component.Invisible;
import toniarts.openkeeper.game.component.ObjectComponent;
import toniarts.openkeeper.game.component.Owner;
import toniarts.openkeeper.game.component.Position;
import toniarts.openkeeper.game.component.Senses;
import toniarts.openkeeper.game.component.Turncoat;
import toniarts.openkeeper.game.component.Unconscious;
import toniarts.openkeeper.game.controller.ICreaturesController;
import toniarts.openkeeper.game.controller.ILevelInfo;
import toniarts.openkeeper.game.controller.IMapController;
import toniarts.openkeeper.game.controller.entity.IEntityController;
import toniarts.openkeeper.game.controller.room.FiveByFiveRotatedController;
import toniarts.openkeeper.game.data.Keeper;
import toniarts.openkeeper.game.logic.IEntityPositionLookup;
import toniarts.openkeeper.game.logic.PositionSystem;
import toniarts.openkeeper.game.map.IMapDataInformation;
import toniarts.openkeeper.game.map.IMapTileInformation;
import toniarts.openkeeper.game.navigation.INavigationService;
import toniarts.openkeeper.tools.convert.map.Creature;
import toniarts.openkeeper.tools.convert.map.CreatureSleepFixtures;
import toniarts.openkeeper.tools.convert.map.IKwdFile;
import toniarts.openkeeper.tools.convert.map.Player;
import toniarts.openkeeper.tools.convert.map.Terrain;
import toniarts.openkeeper.tools.convert.map.TerrainFixtures;
import toniarts.openkeeper.utils.Point;
import toniarts.openkeeper.utils.WorldUtils;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The search for nearby enemies gives the same answers on the position system
 * as going through copies of everything on every tile around the creature,
 * which it still does with any other position lookup
 */
class CreatureNearbySearchTest {

    private static final int MAP_SIZE = 14;
    private static final short[] OWNERS = {Player.NEUTRAL_PLAYER_ID, Player.GOOD_PLAYER_ID,
        Player.KEEPER1_ID, Player.KEEPER2_ID, Player.KEEPER3_ID};
    private static final Terrain FLOOR = TerrainFixtures.terrain((short) 1, TerrainFixtures.flags(), 0, 0, 0, (short) 0);
    private static final Terrain ROCK = TerrainFixtures.terrain((short) 2, TerrainFixtures.flags(Terrain.TerrainFlag.SOLID), 0, 0, 0, (short) 0);

    private final Creature fighter = CreatureSleepFixtures.sleeper(1);
    private final Creature imp = CreatureSleepFixtures.worker();
    private final Map<Short, Keeper> keepers = new HashMap<>();
    private final boolean[][] walls = new boolean[MAP_SIZE][MAP_SIZE];
    private final List<EntityId> entities = new ArrayList<>();
    private final List<EntityId> observers = new ArrayList<>();
    private EntityData data;
    private Random random;
    private PositionSystem positions;
    private IMapController mapController;
    private ILevelInfo levelInfo;
    private int enemiesFound;
    private int impsFound;
    private long heartsFound;

    @AfterEach
    void close() {
        data.close();
    }

    @Test
    void findsTheSameAsTheCopiesOfEveryTile() {
        fighter.getFlags().add(Creature.CreatureFlag.IS_EVIL);
        assertTrue(imp.getFlags() == null || imp.getFlags().add(Creature.CreatureFlag.IS_GOOD));
        for (short owner : OWNERS) {
            keepers.put(owner, new Keeper(false, owner));
        }
        keepers.get(Player.KEEPER1_ID).createAlliance(Player.KEEPER2_ID);
        keepers.get(Player.KEEPER2_ID).createAlliance(Player.KEEPER1_ID);

        for (int seed = 0; seed < 600; seed++) {
            world(seed);
            compare(seed + " at the start of the tick");

            // Everything changes within the tick, the tiles only with the next one
            for (int i = 0; i < 25; i++) {
                change(entities.get(random.nextInt(entities.size())));
            }
            entities.add(entity());
            compare(seed + " within the tick");

            positions.processTick(0.25f);
            compare(seed + " in the next tick");
            if (seed < 599) {
                data.close();
            }
        }

        // The situations are not all empty
        assertTrue(enemiesFound > 1000, "enemies found: " + enemiesFound);
        assertTrue(impsFound > 20, "imps found: " + impsFound);
        assertTrue(heartsFound > 100, "hearts found: " + heartsFound);
    }

    private void world(int seed) {
        random = new Random(seed);
        data = new DefaultEntityData();
        entities.clear();
        observers.clear();
        for (int x = 0; x < MAP_SIZE; x++) {
            for (int y = 0; y < MAP_SIZE; y++) {
                walls[x][y] = random.nextInt(10) == 0;
            }
        }
        IMapDataInformation<?> mapData = proxy(IMapDataInformation.class, (method, args) -> {
            if (method.equals("getWidth") || method.equals("getHeight")) {
                return MAP_SIZE;
            }
            Point point = args.length == 1 ? (Point) args[0] : new Point((int) args[0], (int) args[1]);
            return point.x < 0 || point.y < 0 || point.x >= MAP_SIZE || point.y >= MAP_SIZE ? null : tile(point);
        });
        mapController = proxy(IMapController.class, (method, args) -> switch (method) {
            case "getTerrain" -> isWall(((IMapTileInformation) args[0]).getLocation()) ? ROCK : FLOOR;
            case "getMapData" -> mapData;
            default -> throw new UnsupportedOperationException(method);
        });
        IKwdFile levelData = proxy(IKwdFile.class, (method, args) -> switch (method) {
            case "getImp" -> imp;
            case "getCreature" -> (short) args[0] == imp.getCreatureId() ? imp : fighter;
            default -> throw new UnsupportedOperationException(method);
        });
        levelInfo = proxy(ILevelInfo.class, (method, args) -> switch (method) {
            case "getPlayer" -> keepers.get((Short) args[0]);
            case "getLevelData" -> levelData;
            default -> throw new UnsupportedOperationException(method);
        });

        int count = 5 + random.nextInt(60);
        for (int i = 0; i < count; i++) {
            entities.add(entity());
        }
        for (int i = 0; i < 6; i++) {
            EntityId observer = creature();
            data.setComponent(observer, new Senses(1 + random.nextInt(4), 1 + random.nextInt(4)));
            data.setComponent(observer, new Health(10, 10));
            entities.add(observer);
            observers.add(observer);
        }
        positions = new PositionSystem(mapController, data, null, null, null);
    }

    private Position position() {
        float x = random.nextInt(MAP_SIZE);
        float z = random.nextInt(MAP_SIZE);

        // Half of them in the middle of a tile, so that distances are often equal
        if (random.nextBoolean()) {
            x += random.nextFloat() * 0.98f - 0.49f;
            z += random.nextFloat() * 0.98f - 0.49f;
        }
        return new Position(0, new Vector3f(x * WorldUtils.TILE_WIDTH, 0, z * WorldUtils.TILE_WIDTH));
    }

    private Owner owner() {
        short owner = OWNERS[random.nextInt(OWNERS.length)];
        return new Owner(owner, owner);
    }

    private EntityId entity() {
        if (random.nextInt(5) < 2) {
            EntityId object = data.createEntity();
            data.setComponent(object, position());
            data.setComponent(object, owner());
            if (random.nextInt(4) == 0) {
                data.setComponent(object, new ObjectComponent(FiveByFiveRotatedController.OBJECT_HEART_ID, null));
            }
            if (random.nextBoolean()) {
                data.setComponent(object, new Health(10, 10));
            }
            return object;
        }
        EntityId creature = creature();
        if (random.nextInt(8) != 0) {
            data.setComponent(creature, new Health(10, 10));
        }
        for (int i = random.nextInt(8) - 5; i >= 0; i--) {
            state(creature);
        }
        return creature;
    }

    private EntityId creature() {
        EntityId creature = data.createEntity();
        data.setComponent(creature, position());
        data.setComponent(creature, owner());
        CreatureComponent component = new CreatureComponent();
        boolean worker = random.nextInt(3) == 0;
        component.worker = worker;
        component.creatureId = (worker ? imp : fighter).getCreatureId();
        data.setComponent(creature, component);
        data.setComponent(creature, new CreatureMeleeAttack(0, 1, 1, 1));
        return creature;
    }

    private void state(EntityId entity) {
        switch (random.nextInt(8)) {
            case 0 -> data.setComponent(entity, new Unconscious(0));
            case 1 -> data.setComponent(entity, new CreatureImprisoned(0, 0));
            case 2 -> data.setComponent(entity, new CreatureTortured(0, 0, 0));
            case 3 -> data.setComponent(entity, new Invisible(100));
            case 4 -> data.removeComponent(entity, Health.class);
            case 5 -> data.setComponent(entity, new CreatureAi(0, CreatureState.FLEE, (short) 6));
            case 6 -> data.setComponent(entity, new Turncoat(owner().ownerId, 100));
            default -> data.setComponent(entity, new AttackTarget(entities.isEmpty() || random.nextBoolean() && !observers.isEmpty()
                    ? entity : entities.get(random.nextInt(entities.size()))));
        }
    }

    private void change(EntityId entity) {
        if (observers.contains(entity) || DungeonHeartTarget.isDungeonHeart(data, entity)) {
            return;
        }
        switch (random.nextInt(8)) {
            case 0 -> data.removeComponent(entity, Position.class); // Picked up
            case 1 -> data.removeComponent(entity, Health.class); // Killed
            case 2 -> data.removeComponent(entity, CreatureComponent.class);
            case 3 -> data.setComponent(entity, owner()); // Converted
            case 4 -> data.setComponent(entity, position()); // Moved or dropped
            case 5 -> data.setComponent(entity, new CreatureComponent());
            default -> state(entity);
        }
    }

    private void compare(String situation) {
        for (EntityId observer : observers) {
            String message = "seed " + situation + ", observer " + observer;
            CreatureController old = controller(observer, copies());
            CreatureController controller = controller(observer, positions);

            // The same creatures in the same order, so that the first of equal ones stays the first
            List<EntityId> expected = new ArrayList<>(nearby(old));
            expected.removeIf(entity -> !isCreatureOrHeart(entity));
            List<EntityId> actual = new ArrayList<>(nearby(controller));
            actual.removeIf(entity -> !isCreatureOrHeart(entity));
            heartsFound += actual.stream().filter(entity -> DungeonHeartTarget.isDungeonHeart(data, entity)).count();
            assertEquals(expected, actual, message);

            Object enemy = call(old, "getNearestEnemy");
            assertEquals(enemy, call(controller, "getNearestEnemy"), message);
            if (enemy != null) {
                enemiesFound++;
            }

            AttackTarget before = data.getComponent(observer, AttackTarget.class);
            EntityId impInReach = id((IEntityController) call(old, "getEnemyImpInReach"));
            restore(observer, before);
            assertEquals(impInReach, id((IEntityController) call(controller, "getEnemyImpInReach")), message);
            restore(observer, before);
            if (impInReach != null) {
                impsFound++;
            }

            EntityId target = (EntityId) call(old, "pickAttackTarget");
            restore(observer, before);
            assertEquals(target, call(controller, "pickAttackTarget"), message);
            restore(observer, before);
        }
    }

    private boolean isCreatureOrHeart(EntityId entity) {
        return data.getComponent(entity, CreatureComponent.class) != null || DungeonHeartTarget.isDungeonHeart(data, entity);
    }

    private void restore(EntityId observer, AttackTarget target) {
        if (target == null) {
            data.removeComponent(observer, AttackTarget.class);
        } else {
            data.setComponent(observer, target);
        }
    }

    private static EntityId id(IEntityController controller) {
        return controller == null ? null : controller.getEntityId();
    }

    @SuppressWarnings("unchecked")
    private static Collection<EntityId> nearby(CreatureController controller) {
        return (Collection<EntityId>) call(controller, "getEntitiesInNoticeRange");
    }

    private static Object call(CreatureController controller, String name, Object... args) {
        try {
            var method = args.length == 0 ? CreatureController.class.getDeclaredMethod(name)
                    : CreatureController.class.getDeclaredMethod(name, boolean.class);
            method.setAccessible(true);
            return method.invoke(controller, args);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    /**
     * The position system behind an interface, so that the search goes through
     * copies of every tile
     */
    @SuppressWarnings("unchecked")
    private IEntityPositionLookup copies() {
        return proxy(IEntityPositionLookup.class, (method, args) -> switch (method) {
            case "getEntityLocation" -> positions.getEntityLocation((EntityId) args[0]);
            case "getEntitiesInLocation" -> positions.getEntitiesInLocation((IMapTileInformation) args[0]);
            case "getSensedEntities" -> positions.getSensedEntities((EntityId) args[0]);
            case "hasLineOfSight" -> args.length == 2 ? positions.hasLineOfSight((Vector3f) args[0], (Vector3f) args[1])
                    : positions.hasLineOfSight((Vector3f) args[0], (Vector3f) args[1], (Predicate<DoorComponent>) args[2]);
            default -> throw new UnsupportedOperationException(method);
        });
    }

    private CreatureController controller(EntityId observer, IEntityPositionLookup lookup) {
        ICreaturesController creatures = proxy(ICreaturesController.class, (method, args) -> switch (method) {
            case "isValidEntity" -> data.getComponent((EntityId) args[0], CreatureComponent.class) != null;
            case "createController" -> proxy(ICreatureController.class, (m, a) -> switch (m) {
                case "getEntityId" -> args[0];
                case "isWorker" -> data.getComponent((EntityId) args[0], CreatureComponent.class).worker;
                default -> throw new UnsupportedOperationException(m);
            });
            default -> throw new UnsupportedOperationException(method);
        });
        INavigationService navigation = proxy(INavigationService.class, (method, args) -> {
            Point from = (Point) args[0];
            Point to = (Point) args[1];
            boolean way = !isWall(to) && (from.x * 7 + from.y * 3 + to.x * 5 + to.y) % 6 != 0;
            if (method.equals("isReachable")) {
                return way;
            }
            if (method.equals("findPath") && way) {
                DefaultGraphPath<IMapTileInformation> path = new DefaultGraphPath<>();
                path.add(tile(to));
                return path;
            }
            return null;
        });
        CreatureComponent component = data.getComponent(observer, CreatureComponent.class);
        return new CreatureController(observer, data, component.worker ? imp : fighter, navigation, null, () -> 0,
                new HashMap<>(), creatures, lookup, mapController, levelInfo, null, null, null);
    }

    private boolean isWall(Point point) {
        return walls[point.x][point.y];
    }

    private static IMapTileInformation tile(Point point) {
        return proxy(IMapTileInformation.class, (method, args) -> switch (method) {
            case "getX" -> point.x;
            case "getY" -> point.y;
            case "getLocation" -> point;
            default -> throw new UnsupportedOperationException(method);
        });
    }

    @FunctionalInterface
    private interface Invocation {

        Object call(String method, Object[] args) throws InvocationTargetException;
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
