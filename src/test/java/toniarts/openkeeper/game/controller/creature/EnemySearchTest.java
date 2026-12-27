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
import com.simsilica.es.EntityComponent;
import com.simsilica.es.EntityData;
import com.simsilica.es.EntityId;
import com.simsilica.es.base.DefaultEntityData;
import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import toniarts.openkeeper.game.component.AttackTarget;
import toniarts.openkeeper.game.component.CreatureAi;
import toniarts.openkeeper.game.component.CreatureComponent;
import toniarts.openkeeper.game.component.CreatureImprisoned;
import toniarts.openkeeper.game.component.CreatureMeleeAttack;
import toniarts.openkeeper.game.component.CreatureTortured;
import toniarts.openkeeper.game.component.Fearless;
import toniarts.openkeeper.game.component.Health;
import toniarts.openkeeper.game.component.InHand;
import toniarts.openkeeper.game.component.Invisible;
import toniarts.openkeeper.game.component.ObjectComponent;
import toniarts.openkeeper.game.component.Owner;
import toniarts.openkeeper.game.component.Position;
import toniarts.openkeeper.game.component.Senses;
import toniarts.openkeeper.game.component.Unconscious;
import toniarts.openkeeper.game.controller.ICreaturesController;
import toniarts.openkeeper.game.controller.ILevelInfo;
import toniarts.openkeeper.game.controller.IMapController;
import toniarts.openkeeper.game.controller.IObjectsController;
import toniarts.openkeeper.game.controller.object.IObjectController;
import toniarts.openkeeper.game.controller.room.IRoomController;
import toniarts.openkeeper.game.controller.room.FiveByFiveRotatedController;
import toniarts.openkeeper.game.data.Keeper;
import toniarts.openkeeper.game.logic.PositionSystem;
import toniarts.openkeeper.game.map.FakeMapData;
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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Whom a creature picks to fight, asked through its controller on a real
 * position system. These pin the behaviour, however the search is done
 */
class EnemySearchTest {

    private static final short KEEPER = 3;
    private static final short ENEMY = 4;
    private static final Terrain FLOOR = TerrainFixtures.terrain((short) 1, TerrainFixtures.flags(), 0, 0, 0, (short) 0);
    private static final Terrain ROCK = TerrainFixtures.terrain((short) 2, TerrainFixtures.flags(Terrain.TerrainFlag.SOLID), 0, 0, 0, (short) 0);

    private final EntityData data = new DefaultEntityData();
    private final Set<Point> walls = new HashSet<>();
    private final Set<Point> unreachable = new HashSet<>();
    private final Creature fighter = CreatureSleepFixtures.sleeper(1);
    private final Creature imp = CreatureSleepFixtures.worker();
    private final short fighterId = (short) (imp.getCreatureId() + 1);
    private final Map<EntityId, CreatureController> controllers = new HashMap<>();
    private final Map<Short, Keeper> keepers = new HashMap<>();
    private PositionSystem positions;
    private List<Point> walk = List.of();

    @AfterEach
    void close() {
        data.close();
    }

    @Test
    void picksTheNearestEnemy() {
        EntityId us = fighter(KEEPER, 10, 10);
        fighter(ENEMY, 13, 10);
        EntityId near = fighter(ENEMY, 10, 12);
        start();

        assertEquals(near, target(us));
    }

    @Test
    void leavesAlliesItsOwnAndTheNeutralsAlone() {
        EntityId us = fighter(KEEPER, 10, 10);
        fighter(KEEPER, 11, 10);
        fighter(Player.NEUTRAL_PLAYER_ID, 10, 11);
        keeper(KEEPER).createAlliance((short) 5);
        fighter((short) 5, 9, 10);
        start();

        assertNull(target(us));
    }

    @Test
    void ofTwoEnemiesAsNearItPicksOneAndStaysWithIt() {
        EntityId us = fighter(KEEPER, 10, 10);
        EntityId west = fighter(ENEMY, 8, 10);
        EntityId east = fighter(ENEMY, 12, 10);
        start();

        EntityId picked = target(us);

        assertTrue(picked.equals(west) || picked.equals(east));
        assertEquals(picked, target(us));
    }

    @Test
    void prefersTheNearestOfThoseAttackingIt() {
        EntityId us = fighter(KEEPER, 10, 10);
        fighter(ENEMY, 11, 10);
        EntityId attacker = fighter(ENEMY, 10, 12);
        EntityId farAttacker = fighter(ENEMY, 13, 10);
        data.setComponent(attacker, new AttackTarget(us));
        data.setComponent(farAttacker, new AttackTarget(us));
        start();

        assertEquals(attacker, target(us));
    }

    @Test
    void prefersTheOneAttackingItToABystanderAsNear() {
        EntityId us = fighter(KEEPER, 10, 10);
        EntityId west = fighter(ENEMY, 8, 10);
        EntityId east = fighter(ENEMY, 12, 10);
        start();

        data.setComponent(east, new AttackTarget(us));
        assertEquals(east, target(us));

        data.removeComponent(us, AttackTarget.class);
        data.removeComponent(east, AttackTarget.class);
        data.setComponent(west, new AttackTarget(us));
        assertEquals(west, target(us));
    }

    @Test
    void takesAnEnemyWithNoWayToItThatIsAlreadyInReach() {
        EntityId us = fighter(KEEPER, 10, 10);
        data.setComponent(us, new CreatureMeleeAttack(0, 10, 1, 1.5f));
        EntityId enemy = fighter(ENEMY, 11, 10);
        unreachable.add(new Point(11, 10));
        start();

        assertEquals(enemy, target(us));
    }

    @Test
    void findsAnEnemyFromTheCornerOfTheMap() {
        EntityId us = fighter(KEEPER, 0, 0);
        EntityId enemy = fighter(ENEMY, 2, 1);
        start();

        assertEquals(enemy, target(us));
    }

    @Test
    void findsAnEnemyInSightInEveryDirection() {
        for (Point offset : List.of(new Point(3, 0), new Point(-3, 0), new Point(0, 3), new Point(0, -3),
                new Point(3, 2), new Point(-2, -3))) {
            EntityId us = fighter(KEEPER, 10, 10);
            EntityId enemy = fighter(ENEMY, 10 + offset.x, 10 + offset.y);
            start();

            assertEquals(enemy, target(us), offset.toString());
            data.removeEntity(us);
            data.removeEntity(enemy);
            positions.processTick(0.25f);
        }
    }

    @Test
    void anEnemyThatIsNoCreatureIsNoCreatureTarget() {
        EntityId us = fighter(KEEPER, 10, 10);
        EntityId thing = data.createEntity();
        data.setComponents(thing, new Owner(ENEMY, ENEMY), new Health(100, 100), position(11, 10));
        start();

        assertNull(target(us));
    }

    @Test
    void anEnemyKilledWithinTheTickIsNoTargetAtOnce() {
        assertTheNextOneIsPicked(enemy -> data.removeComponent(enemy, Health.class));
    }

    @Test
    void anEnemyKnockedOutWithinTheTickIsNoTargetAtOnce() {
        assertTheNextOneIsPicked(enemy -> data.setComponent(enemy, new Unconscious(0)));
    }

    @Test
    void anEnemyPickedUpWithinTheTickIsNoTargetAtOnce() {
        assertTheNextOneIsPicked(enemy -> {
            data.removeComponent(enemy, Position.class);
            data.setComponent(enemy, new InHand());
        });
    }

    @Test
    void anEnemyThatLostItsPlaceWithinTheTickIsNoTargetAtOnce() {
        assertTheNextOneIsPicked(enemy -> data.removeComponent(enemy, Position.class));
    }

    @Test
    void anEnemyConvertedToOurSideWithinTheTickIsNoTargetAtOnce() {
        assertTheNextOneIsPicked(enemy -> data.setComponent(enemy, new Owner(KEEPER, KEEPER)));
    }

    @Test
    void anEnemyTurningInvisibleWithinTheTickIsNoTargetAtOnce() {
        assertTheNextOneIsPicked(enemy -> data.setComponent(enemy, new Invisible()));
    }

    @Test
    void anEnemyImprisonedWithinTheTickIsNoTargetAtOnce() {
        assertTheNextOneIsPicked(enemy -> data.setComponent(enemy, new CreatureImprisoned(0, 0)));
    }

    @Test
    void anEnemyTorturedWithinTheTickIsNoTargetAtOnce() {
        assertTheNextOneIsPicked(enemy -> data.setComponent(enemy, new CreatureTortured()));
    }

    private void assertTheNextOneIsPicked(Consumer<EntityId> change) {
        EntityId us = fighter(KEEPER, 10, 10);
        EntityId near = fighter(ENEMY, 11, 10);
        EntityId far = fighter(ENEMY, 13, 10);
        start();
        assertEquals(near, target(us));

        change.accept(near);

        assertEquals(far, target(us));
    }

    @Test
    void ourOwnConvertedWithinTheTickIsATargetAtOnce() {
        EntityId us = fighter(KEEPER, 10, 10);
        EntityId other = fighter(KEEPER, 11, 10);
        start();
        assertNull(target(us));

        data.setComponent(other, new Owner(ENEMY, ENEMY));

        assertEquals(other, target(us));
    }

    @Test
    void anEnemyThatShowsUpIsNoticedFromTheNextTick() {
        EntityId us = fighter(KEEPER, 10, 10);
        start();
        assertNull(target(us));

        EntityId enemy = fighter(ENEMY, 11, 10);
        assertNull(target(us));
        positions.processTick(0.25f);

        assertEquals(enemy, target(us));
    }

    @Test
    void aCreatureThatLostItsPlaceWithinTheTickNoticesNobody() {
        EntityId us = fighter(KEEPER, 10, 10);
        fighter(ENEMY, 11, 10);
        start();
        CreatureController controller = controller(us);

        data.removeComponent(us, Position.class);

        assertNull(controller.getAttackTarget());
    }

    @Test
    void dropsItsTargetWhenItIsKnockedOutOrCaughtOrGoneFromSight() {
        for (Object component : List.of(new Unconscious(0), new CreatureImprisoned(0, 0), new Invisible())) {
            EntityId us = fighter(KEEPER, 10, 10);
            EntityId enemy = fighter(ENEMY, 12, 10);
            start();
            assertEquals(enemy, target(us));

            data.setComponent(enemy, (EntityComponent) component);

            assertNull(target(us), component.toString());
            assertNull(data.getComponent(us, AttackTarget.class));
            data.removeEntity(us);
            data.removeEntity(enemy);
        }
    }

    @Test
    void onlyAHornedReaperGoesOnAfterOneThatRuns() {
        EntityId us = fighter(KEEPER, 10, 10);
        EntityId enemy = fighter(ENEMY, 12, 10);
        start();
        assertEquals(enemy, target(us));
        data.setComponent(enemy, new CreatureAi(0, CreatureState.FLEE, fighterId));

        fighter.getFlags().add(Creature.CreatureFlag.IS_HORNY);
        assertEquals(enemy, target(us));

        fighter.getFlags().remove(Creature.CreatureFlag.IS_HORNY);
        assertNull(target(us));
    }

    @Test
    void goesForAHeartWhenOnlyAWorkerFurtherOffIsAround() {
        EntityId us = fighter(KEEPER, 10, 10);
        worker(ENEMY, 13, 10);
        EntityId heart = heart(ENEMY, 12, 10);
        start();

        assertEquals(heart, target(us));
    }

    @Test
    void goesForAWorkerNoFurtherThanTheHeart() {
        EntityId us = fighter(KEEPER, 10, 10);
        EntityId worker = worker(ENEMY, 9, 10); // Nearer than the heart's nearest pillar
        heart(ENEMY, 12, 10);
        start();

        assertEquals(worker, target(us));
    }

    @Test
    void forgetsAHeartThatIsDestroyed() {
        EntityId us = fighter(KEEPER, 10, 10);
        EntityId heart = heart(ENEMY, 12, 10);
        start();
        assertEquals(heart, target(us));

        data.setComponent(heart, new Health(0, 1000));

        assertNull(target(us));
    }

    @Test
    void anImpFightsAnEnemyImpNextToIt() {
        EntityId us = imp(KEEPER, 10, 10);
        EntityId enemy = imp(ENEMY, 10.8f, 10);
        start();

        assertTrue(controller(us).shouldFleeOrAttack());
        assertEquals(enemy, data.getComponent(us, AttackTarget.class).entityId);
    }

    @Test
    void anImpBetweenTwoEnemyImpsTakesOneOfThem() {
        EntityId us = imp(KEEPER, 10, 10);
        EntityId west = imp(ENEMY, 9.2f, 10);
        EntityId east = imp(ENEMY, 10.8f, 10);
        start();

        assertTrue(controller(us).shouldFleeOrAttack());

        EntityId picked = data.getComponent(us, AttackTarget.class).entityId;
        assertTrue(picked.equals(west) || picked.equals(east));
    }

    @Test
    void anImpLeavesAnImpItCanNotFightAlone() {
        List<Consumer<EntityId>> changes = List.of(
                e -> data.setComponent(e, new Unconscious(0)),
                e -> data.setComponent(e, new CreatureImprisoned(0, 0)),
                e -> data.setComponent(e, new Owner(KEEPER, KEEPER)),
                e -> data.removeComponent(e, CreatureComponent.class),
                e -> data.removeComponent(e, Position.class));
        for (int i = 0; i < changes.size(); i++) {
            EntityId us = imp(KEEPER, 10, 10);
            EntityId enemy = imp(ENEMY, 10.8f, 10);
            start();
            CreatureController controller = controller(us);

            changes.get(i).accept(enemy);

            assertFalse(controller.shouldFleeOrAttack(), "change " + i);
            assertNull(data.getComponent(us, AttackTarget.class));
            data.removeEntity(us);
            data.removeEntity(enemy);
        }
    }

    @Test
    void anImpDoesNotNoticeAnImpPastTheCornerOfTwoWalls() {
        EntityId us = imp(KEEPER, 13.4f, 22.4f);
        imp(ENEMY, 13.6f, 22.6f);
        walls.add(new Point(14, 22));
        walls.add(new Point(13, 23));
        unreachable.add(new Point(14, 23));
        start();

        assertFalse(controller(us).shouldFleeOrAttack());
    }

    @Test
    void anEnemyFighterComesBeforeANearerHeart() {
        EntityId us = fighter(KEEPER, 10, 10);
        EntityId enemy = fighter(ENEMY, 13, 10);
        heart(ENEMY, 11, 10);
        start();

        assertEquals(enemy, target(us));
    }

    @Test
    void remembersTheHeartItGoesFor() {
        EntityId us = fighter(KEEPER, 10, 10);
        EntityId heart = heart(ENEMY, 12, 10);
        start();

        target(us);

        assertEquals(heart, data.getComponent(us, AttackTarget.class).entityId);
    }

    @Test
    void anEnemyExactlyAtTheEndOfItsSensesIsLeftAlone() {
        EntityId us = fighter(KEEPER, 10, 10);
        fighter(ENEMY, 14, 10);
        start();

        assertNull(target(us));
    }

    @Test
    void aDiagonalStepCountsOneAndAHalfForTheHearing() {
        EntityId us = fighter(KEEPER, 10, 10);
        fighter(ENEMY, 12, 10);
        walls.add(new Point(11, 10));
        start();

        // Three diagonal steps: 4.5, further than it hears
        walk = List.of(new Point(11, 11), new Point(12, 12), new Point(13, 11));
        assertNull(target(us));

        // Two: 3
        walk = List.of(new Point(11, 11), new Point(12, 10));
        assertTrue(target(us) != null);
    }

    @Test
    void seesAnEnemyOfTheOtherAlignmentFiveTilesAwayInEveryDirection() {
        fighter.getFlags().add(Creature.CreatureFlag.IS_GOOD);
        imp.getFlags().add(Creature.CreatureFlag.IS_EVIL);

        // 4.1 tiles, from one end of a tile to the far end of the fifth one on
        for (Point direction : List.of(new Point(1, 0), new Point(-1, 0), new Point(0, 1), new Point(0, -1))) {
            EntityId us = fighter(KEEPER, 10 + 0.45f * direction.x, 10 + 0.45f * direction.y);
            EntityId enemy = imp(ENEMY, 10 + 4.55f * direction.x, 10 + 4.55f * direction.y);
            start();

            assertEquals(enemy, target(us), direction.toString());
            data.removeEntity(us);
            data.removeEntity(enemy);
        }
    }

    @Test
    void sensesAsFarInEveryDirection() {
        EntityId us = fighter(KEEPER, 10, 10);
        Set<EntityId> near = Set.of(fighter(ENEMY, 14, 10), fighter(ENEMY, 6, 10), fighter(ENEMY, 10, 14),
                fighter(ENEMY, 10, 6));
        fighter(ENEMY, 15, 10);
        fighter(ENEMY, 5, 10);
        fighter(ENEMY, 10, 15);
        fighter(ENEMY, 10, 5);
        start();

        assertEquals(near, positions.getSensedEntities(us));
    }

    @Test
    void anImpOutOfReachIsForgotten() {
        EntityId us = imp(KEEPER, 10, 10);
        imp(ENEMY, 12, 10);
        start();

        assertFalse(controller(us).shouldFleeOrAttack());
        assertNull(data.getComponent(us, AttackTarget.class));
    }

    @Test
    void anImpNearItsHeartTakesOnAnEnemyImpThatRuns() {
        keeper(KEEPER).setDungeonHeartLocation(new Point(10, 8));
        EntityId us = imp(KEEPER, 10, 10);
        EntityId enemy = imp(ENEMY, 10.8f, 10);
        data.setComponent(enemy, new CreatureAi(0, CreatureState.FLEE, imp.getCreatureId()));
        start();

        assertTrue(controller(us).shouldFleeOrAttack());
        assertEquals(enemy, data.getComponent(us, AttackTarget.class).entityId);
    }

    private void start() {
        FakeMapData mapData = new FakeMapData(30, 30);
        positions = new PositionSystem(mapController(mapData), data, null, null, null);
        controllers.clear();
    }

    private EntityId target(EntityId us) {
        var target = controller(us).getAttackTarget();
        return target != null ? target.getEntityId() : null;
    }

    private EntityId fighter(short owner, float x, float y) {
        return creature(owner, x, y, fighterId);
    }

    private EntityId imp(short owner, float x, float y) {
        return creature(owner, x, y, imp.getCreatureId());
    }

    private EntityId worker(short owner, float x, float y) {
        return imp(owner, x, y);
    }

    private EntityId creature(short owner, float x, float y, short creatureId) {
        EntityId entity = data.createEntity();
        CreatureComponent component = new CreatureComponent();
        component.creatureId = creatureId;
        data.setComponents(entity, component, new Senses(4, 4), new Health(1000, 1000), new Owner(owner, owner),
                position(x, y), new CreatureMeleeAttack(0, 10, 1, 0.6f), new Fearless());
        return entity;
    }

    private EntityId heart(short owner, int x, int y) {
        EntityId entity = data.createEntity();
        data.setComponents(entity, new ObjectComponent(FiveByFiveRotatedController.OBJECT_HEART_ID, null),
                new Health(1000, 1000), new Owner(owner, owner), position(x, y));
        return entity;
    }

    private static Position position(float x, float y) {
        return new Position(0, new Vector3f(x, WorldUtils.FLOOR_HEIGHT, y));
    }

    private Keeper keeper(short id) {
        return keepers.computeIfAbsent(id, i -> new Keeper(false, i));
    }

    private IMapController mapController(FakeMapData mapData) {
        return proxy(IMapController.class, (method, args) -> switch (method) {
            case "getMapData" -> mapData;
            case "getTerrain" -> walls.contains(((IMapTileInformation) args[0]).getLocation()) ? ROCK : FLOOR;
            case "getRoomControllerByCoordinates" -> proxy(IRoomController.class, (m, a) -> switch (m) {
                case "isDestroyed" -> false;
                default -> throw new UnsupportedOperationException(m);
            });
            default -> throw new UnsupportedOperationException(method);
        });
    }

    private CreatureController controller(EntityId us) {
        return controllers.computeIfAbsent(us, this::createController);
    }

    private CreatureController createController(EntityId us) {
        ICreaturesController creaturesController = proxy(ICreaturesController.class, (method, args) -> switch (method) {
            case "isValidEntity" -> data.getComponent((EntityId) args[0], CreatureComponent.class) != null;
            case "createController" -> {
                EntityId id = (EntityId) args[0];
                yield proxy(ICreatureController.class, (m, a) -> switch (m) {
                    case "getEntityId" -> id;
                    case "isWorker" -> data.getComponent(id, CreatureComponent.class).creatureId == imp.getCreatureId();
                    default -> throw new UnsupportedOperationException(m);
                });
            }
            default -> throw new UnsupportedOperationException(method);
        });
        IObjectsController objectsController = proxy(IObjectsController.class, (method, args) -> {
            EntityId id = (EntityId) args[0];
            return proxy(IObjectController.class, (m, a) -> switch (m) {
                case "getEntityId" -> id;
                default -> throw new UnsupportedOperationException(m);
            });
        });
        IKwdFile levelData = proxy(IKwdFile.class, (method, args) -> switch (method) {
            case "getImp" -> imp;
            case "getCreature" -> (short) args[0] == imp.getCreatureId() ? imp : fighter;
            default -> throw new UnsupportedOperationException(method);
        });
        ILevelInfo levelInfo = proxy(ILevelInfo.class, (method, args) -> switch (method) {
            case "getPlayer" -> keeper((short) args[0]);
            case "getLevelData" -> levelData;
            default -> throw new UnsupportedOperationException(method);
        });
        INavigationService navigationService = proxy(INavigationService.class, (method, args) -> switch (method) {
            case "isReachable" -> !unreachable.contains((Point) args[1]);
            case "findPath" -> {
                if (unreachable.contains((Point) args[1])) {
                    yield null;
                }
                DefaultGraphPath<IMapTileInformation> path = new DefaultGraphPath<>();
                FakeMapData mapData = new FakeMapData(30, 30);
                walk.forEach(point -> path.add(mapData.getTile(point.x, point.y)));
                yield path;
            }
            default -> throw new UnsupportedOperationException(method);
        });
        boolean isImp = data.getComponent(us, CreatureComponent.class).creatureId == imp.getCreatureId();
        return new CreatureController(us, data, isImp ? imp : fighter, navigationService, null, () -> 0,
                new HashMap<>(), creaturesController, positions, mapController(new FakeMapData(30, 30)), levelInfo,
                objectsController, null, null);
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
