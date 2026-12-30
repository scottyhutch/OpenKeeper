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
package toniarts.openkeeper.game.controller;

import com.jme3.math.Vector2f;
import com.jme3.math.Vector3f;
import com.simsilica.es.EntityData;
import com.simsilica.es.EntityId;
import com.simsilica.es.base.DefaultEntityData;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import toniarts.openkeeper.common.RoomInstance;
import toniarts.openkeeper.game.component.CreatureComponent;
import toniarts.openkeeper.game.component.CreatureAi;
import toniarts.openkeeper.game.component.CreatureExperience;
import toniarts.openkeeper.game.component.CreatureFall;
import toniarts.openkeeper.game.component.CreatureMotion;
import toniarts.openkeeper.game.component.Gold;
import toniarts.openkeeper.game.component.KeeperComponent;
import toniarts.openkeeper.game.component.Owner;
import toniarts.openkeeper.game.component.Position;
import toniarts.openkeeper.game.controller.creature.ICreatureController;
import toniarts.openkeeper.game.controller.player.PlayerManaControl;
import toniarts.openkeeper.game.controller.room.IRoomController;
import toniarts.openkeeper.game.controller.room.TempleController;
import toniarts.openkeeper.game.data.Keeper;
import toniarts.openkeeper.game.event.GameEvent.ThingFlag;
import toniarts.openkeeper.game.event.GameEventService;
import toniarts.openkeeper.game.event.GameEventType;
import toniarts.openkeeper.game.logic.CreatureFallSystem;
import toniarts.openkeeper.game.logic.CreatureLandingSystem;
import toniarts.openkeeper.game.map.FakeMapData;
import toniarts.openkeeper.game.map.FloorHeights;
import toniarts.openkeeper.tools.convert.map.IKwdFile;
import toniarts.openkeeper.tools.convert.map.Player;
import toniarts.openkeeper.tools.convert.map.Room;
import toniarts.openkeeper.tools.convert.map.RoomFixtures;
import toniarts.openkeeper.tools.convert.map.TempleFixtures;
import toniarts.openkeeper.tools.convert.map.Terrain;
import toniarts.openkeeper.tools.convert.map.TerrainFixtures;
import toniarts.openkeeper.tools.convert.map.Variable;
import toniarts.openkeeper.tools.convert.map.Variable.MiscVariable;
import toniarts.openkeeper.tools.convert.map.Variable.MiscVariable.MiscType;
import toniarts.openkeeper.tools.convert.map.Variable.SacrificeRewardType;
import toniarts.openkeeper.utils.Point;
import toniarts.openkeeper.utils.WorldUtils;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SacrificeControllerTest {

    private static final short OWNER = 3;
    private static final short IMP = 1;
    private static final short MISTRESS = 4;
    private static final short DARK_ELF = 6;
    private static final short SKELETON = 9;
    private static final short TROLL = 10;
    private static final short CRATE_ALARM = 5;

    private EntityData entityData;
    private TempleController temple;
    private PlayerManaControl manaControl;
    private final List<Object[]> spawnedCreatures = new ArrayList<>();
    private final List<Object[]> loadedObjects = new ArrayList<>();
    private final List<List<Object>> events = new ArrayList<>();
    private SacrificeController sacrificeController;
    private int droppedGold;
    private GameEventService gameEventService;
    private boolean templeSold;

    @BeforeEach
    void setUp() {
        entityData = new DefaultEntityData();
        RoomInstance roomInstance = new RoomInstance(TempleFixtures.temple());
        roomInstance.setOwnerId(OWNER);
        for (int x = 10; x < 15; x++) {
            for (int y = 20; y < 25; y++) {
                roomInstance.addCoordinate(new Point(x, y));
            }
        }
        IObjectsController objectsController = (IObjectsController) Proxy.newProxyInstance(
                IObjectsController.class.getClassLoader(), new Class<?>[]{IObjectsController.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "loadObject" -> {
                        loadedObjects.add(args);
                        yield entityData.createEntity();
                    }
                    default -> throw new UnsupportedOperationException(method.getName());
                });
        temple = new TempleController(entityData.createEntity(), entityData, null, roomInstance, objectsController, () -> 0);
        temple.construct();
        loadedObjects.clear();

        Map<MiscType, MiscVariable> gameSettings = new EnumMap<>(MiscType.class);
        gameSettings.put(MiscType.MAXIMUM_MANA_THRESHOLD, TempleFixtures.miscVariable(MiscType.MAXIMUM_MANA_THRESHOLD, 200000));
        gameSettings.put(MiscType.MAXIMUM_MANA_GAIN_PER_SECOND, TempleFixtures.miscVariable(MiscType.MAXIMUM_MANA_GAIN_PER_SECOND, 500));
        entityData.setComponent(entityData.createEntity(), new KeeperComponent(OWNER));
        manaControl = new PlayerManaControl(new Keeper(false, OWNER), entityData, gameSettings);
        IPlayerController playerController = (IPlayerController) Proxy.newProxyInstance(
                IPlayerController.class.getClassLoader(), new Class<?>[]{IPlayerController.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "getManaControl" -> manaControl;
                    default -> throw new UnsupportedOperationException(method.getName());
                });

        List<Variable.Sacrifice> recipes = List.of(
                TempleFixtures.creatureSacrifice(SacrificeRewardType.OBJECT, CRATE_ALARM, IMP, DARK_ELF),
                TempleFixtures.creatureSacrifice(SacrificeRewardType.CREATURE, SKELETON, MISTRESS, MISTRESS),
                TempleFixtures.withSpeech(TempleFixtures.creatureSacrifice(SacrificeRewardType.MANA, 5000, TROLL, TROLL), 24));
        gameEventService = (GameEventService) Proxy.newProxyInstance(
                GameEventService.class.getClassLoader(), new Class<?>[]{GameEventService.class},
                (proxy, method, args) -> {
                    events.add(List.of(args));
                    return null;
                });
        IMapController mapController = (IMapController) Proxy.newProxyInstance(
                IMapController.class.getClassLoader(), new Class<?>[]{IMapController.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "getRoomControllerByCoordinates" ->
                        !templeSold && roomInstance.hasCoordinate((Point) args[0]) ? temple : null;
                    default -> throw new UnsupportedOperationException(method.getName());
                });
        IGameWorldController gameWorldController = (IGameWorldController) Proxy.newProxyInstance(
                IGameWorldController.class.getClassLoader(), new Class<?>[]{IGameWorldController.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "getMapController" -> mapController;
                    default -> throw new UnsupportedOperationException(method.getName());
                });
        sacrificeController = new SacrificeController(entityData, recipes, creaturesController(), objectsController,
                gameWorldController, Map.of(OWNER, playerController), gameEventService);
    }

    @Test
    void aCreatureDroppedIntoThePoolSinksToTheBottomAndIsSacrificedThere() {
        EntityId creature = creature(TROLL, 1);
        entityData.setComponents(creature, new CreatureFall(CreatureFall.FallType.POOL_DROP),
                new Position(0, new Vector3f(12, WorldUtils.HAND_DROP_HEIGHT, 22)));
        CreatureFallSystem fallSystem = new CreatureFallSystem(entityData, createFloorHeights());
        CreatureLandingSystem landingSystem = new CreatureLandingSystem(entityData, null, 0f, () -> 0, gameEventService, null,
                sacrificeController, createFloorHeights());

        // Still above the water
        fallSystem.processTick(0.1f);
        landingSystem.processTick(0.25f);
        assertTrue(events.isEmpty());

        // It goes under, the temple's bubbles rise where it went in and it cries out
        fallSystem.processTick(1f);
        landingSystem.processTick(0.25f);
        Vector3f surface = new Vector3f(12, WorldUtils.FLOOR_HEIGHT, 22);
        assertEquals(List.of(List.of(98, surface.clone().setY(Math.nextUp(surface.y)), 0f), List.of(GameEventType.CREATURE_SACRIFICED, creature, surface)), events);
        assertTrue(entityData.getComponent(creature, Position.class).position.y < WorldUtils.FLOOR_HEIGHT);

        // At the bottom it waits until it has been drawn there
        CreatureMotion motion = new CreatureMotion();
        motion.x = 12;
        motion.z = 22;
        motion.y = entityData.getComponent(creature, Position.class).position.y;
        entityData.setComponent(creature, motion);
        fallSystem.processTick(10f);
        landingSystem.processTick(0.25f);
        assertTrue(entityData.getComponent(creature, CreatureFall.class) != null);

        // It is sacrificed there, without the thud of a landing
        motion = new CreatureMotion();
        entityData.setComponent(creature, motion);
        landingSystem.processTick(0.25f);
        assertNull(entityData.getComponent(creature, CreatureComponent.class));
        assertEquals(List.of(GameEventType.SACRIFICE_SPEECH, 1, OWNER), events.get(events.size() - 1));
        assertTrue(events.stream().noneMatch(event -> event.get(0) == GameEventType.CREATURE_LAND));
        assertEquals(1, events.stream().filter(event -> event.get(0) == GameEventType.CREATURE_SACRIFICED).count(), "one cry");
        assertEquals(1, temple.getSacrificeHistory().size());
    }

    @Test
    void aCreatureWhosePoolIsGoneLandsOnTheFloor() {
        EntityId creature = creature(TROLL, 1);
        entityData.setComponents(creature, new CreatureFall(CreatureFall.FallType.POOL_DROP),
                new Position(0, new Vector3f(12, WorldUtils.HAND_DROP_HEIGHT, 22)));
        templeSold = true;

        new CreatureFallSystem(entityData, createFloorHeights()).processTick(10f);
        new CreatureLandingSystem(entityData, null, 0f, () -> 0, gameEventService, null, sacrificeController, createFloorHeights()).processTick(0.25f);

        assertEquals(WorldUtils.FLOOR_HEIGHT, entityData.getComponent(creature, Position.class).position.y);
        assertEquals(List.of(GameEventType.CREATURE_LAND), events.stream().map(event -> event.get(0)).toList());
        assertTrue(entityData.getComponent(creature, CreatureAi.class) != null, "it gets up");
    }

    @Test
    void theMentorRepliesToASacrificeThatCompletesNothing() {
        sacrificeController.sacrificeCreature(temple, creature(TROLL, 1));

        assertEquals(List.of(List.of(GameEventType.SACRIFICE_SPEECH, 1, OWNER)), events);
    }

    @Test
    void aRewardAppearsInTheTempleEffectAndTheMentorSaysTheRecipesSpeech() {
        sacrificeController.sacrificeCreature(temple, creature(TROLL, 1));
        events.clear();

        sacrificeController.sacrificeCreature(temple, creature(TROLL, 1));

        assertEquals(2, events.size());
        List<Object> reward = events.get(0);
        assertEquals(List.of(GameEventType.SACRIFICE_REWARD, ThingFlag.ROOM, 13), reward.subList(0, 3));
        assertOnTempleFloor((Point) reward.get(3));
        assertEquals(List.of(GameEventType.SACRIFICE_SPEECH, 24, OWNER), events.get(1));
    }

    @Test
    void aRecipeWithoutSpeechSaysNothing() {
        sacrificeController.sacrificeCreature(temple, creature(MISTRESS, 1));
        events.clear();

        sacrificeController.sacrificeCreature(temple, creature(MISTRESS, 1));

        assertTrue(events.stream().noneMatch(event -> event.get(0) == GameEventType.SACRIFICE_SPEECH));
    }

    @Test
    void theSacrificedCreatureIsGone() {
        EntityId creature = creature(TROLL, 1);

        sacrificeController.sacrificeCreature(temple, creature);

        assertNull(entityData.getComponent(creature, CreatureComponent.class));
    }

    @Test
    void theGoldTheSacrificedCreatureCarriesGoesWithIt() {
        EntityId creature = creature(TROLL, 1);
        entityData.setComponent(creature, new Gold(500, 1000));

        sacrificeController.sacrificeCreature(temple, creature);

        assertEquals(0, droppedGold);
    }

    @Test
    void anUnmatchedSacrificeGivesNothing() {
        assertNull(sacrificeController.sacrificeCreature(temple, creature(IMP, 1)));

        assertTrue(spawnedCreatures.isEmpty());
        assertTrue(loadedObjects.isEmpty());
        assertEquals(0, manaControl.getMana());
    }

    @Test
    void aCreatureRewardJoinsTheTempleOwnerOnTheTempleFloor() {
        sacrificeController.sacrificeCreature(temple, creature(MISTRESS, 2));
        sacrificeController.sacrificeCreature(temple, creature(MISTRESS, 7));

        assertEquals(1, spawnedCreatures.size());
        Object[] spawn = spawnedCreatures.get(0);
        assertEquals(SKELETON, spawn[0]);
        assertEquals(OWNER, spawn[1]);
        assertEquals(4, spawn[2]);
        assertOnTempleFloor(WorldUtils.vectorToPoint((Vector2f) spawn[3]));
    }

    @Test
    void anObjectRewardAppearsOnTheTempleFloor() {
        sacrificeController.sacrificeCreature(temple, creature(IMP, 1));
        sacrificeController.sacrificeCreature(temple, creature(DARK_ELF, 1));

        assertEquals(1, loadedObjects.size());
        Object[] load = loadedObjects.get(0);
        assertEquals(CRATE_ALARM, load[0]);
        assertEquals(OWNER, load[1]);
        assertOnTempleFloor(new Point((int) load[2], (int) load[3]));
    }

    @Test
    void aManaRewardGoesToTheTempleOwner() {
        sacrificeController.sacrificeCreature(temple, creature(TROLL, 1));
        sacrificeController.sacrificeCreature(temple, creature(TROLL, 1));

        assertEquals(5000, manaControl.getMana());
    }

    @Test
    void workerDroppedOntoTheMiddleTileOfTheDungeonHeartIsTurnedBackIntoMana() {
        EntityId imp = worker(OWNER);
        entityData.setComponent(imp, new Gold(200, 250));

        assertTrue(sacrificeController.returnWorkerToHeart(heart(false), imp, new Point(12, 22), 1500));

        // Gone with its gold, nothing is left to drop
        assertNull(entityData.getComponent(imp, CreatureComponent.class));
        assertNull(entityData.getComponent(imp, Gold.class));
        assertEquals(1500, manaControl.getMana());
    }

    @Test
    void onlyAKeepersWorkerOnTheMiddleTileOfALivingHeartGoesIntoIt() {
        IRoomController heart = heart(false);

        // The heart's edge, a tile next to the middle one, a fighter, a hero's worker, a destroyed heart, another
        // room and bare land
        assertFalse(sacrificeController.returnWorkerToHeart(heart, worker(OWNER), new Point(10, 22), 1500));
        assertFalse(sacrificeController.returnWorkerToHeart(heart, worker(OWNER), new Point(11, 23), 1500));
        EntityId fighter = worker(OWNER);
        entityData.getComponent(fighter, CreatureComponent.class).worker = false;
        assertFalse(sacrificeController.returnWorkerToHeart(heart, fighter, new Point(12, 22), 1500));
        assertFalse(sacrificeController.returnWorkerToHeart(heart, worker(Player.GOOD_PLAYER_ID), new Point(12, 22), 1500));
        assertFalse(sacrificeController.returnWorkerToHeart(heart(true), worker(OWNER), new Point(12, 22), 1500));
        assertFalse(sacrificeController.returnWorkerToHeart(temple, worker(OWNER), new Point(12, 22), 1500));
        assertFalse(sacrificeController.returnWorkerToHeart(null, worker(OWNER), new Point(12, 22), 1500));

        assertEquals(0, manaControl.getMana());
    }

    private EntityId worker(short ownerId) {
        EntityId entity = creature(IMP, 1);
        entityData.getComponent(entity, CreatureComponent.class).worker = true;
        entityData.setComponent(entity, new Owner(ownerId, ownerId));
        return entity;
    }

    private IRoomController heart(boolean destroyed) {
        return (IRoomController) Proxy.newProxyInstance(IRoomController.class.getClassLoader(),
                new Class<?>[]{IRoomController.class}, (proxy, method, args) -> switch (method.getName()) {
                    case "isDungeonHeart" -> true;
                    case "isDestroyed" -> destroyed;
                    case "getRoomInstance" -> temple.getRoomInstance();
                    case "getOwnerId" -> OWNER;
                    default -> throw new UnsupportedOperationException(method.getName());
                });
    }

    private void assertOnTempleFloor(Point p) {
        assertTrue(temple.getRoomInstance().getCoordinates().contains(p), p + " is not in the temple");
        assertFalse(temple.isSacrificePool(p), p + " is in the pool");
    }

    private EntityId creature(short creatureId, int level) {
        EntityId entity = entityData.createEntity();
        CreatureComponent creatureComponent = new CreatureComponent();
        creatureComponent.creatureId = creatureId;
        entityData.setComponent(entity, creatureComponent);
        CreatureExperience experience = new CreatureExperience();
        experience.level = level;
        entityData.setComponent(entity, experience);
        return entity;
    }

    private ICreaturesController creaturesController() {
        return (ICreaturesController) Proxy.newProxyInstance(ICreaturesController.class.getClassLoader(),
                new Class<?>[]{ICreaturesController.class}, (proxy, method, args) -> switch (method.getName()) {
                    case "createController" -> creatureController((EntityId) args[0]);
                    case "spawnCreature" -> {
                        spawnedCreatures.add(args);
                        yield entityData.createEntity();
                    }
                    default -> throw new UnsupportedOperationException(method.getName());
                });
    }

    private ICreatureController creatureController(EntityId entityId) {
        return (ICreatureController) Proxy.newProxyInstance(ICreatureController.class.getClassLoader(),
                new Class<?>[]{ICreatureController.class}, (proxy, method, args) -> switch (method.getName()) {
                    case "getEntityId" -> entityId;
                    case "remove" -> {

                        // Like the real one, it drops the gold the creature carries
                        Gold gold = entityData.getComponent(entityId, Gold.class);
                        droppedGold += gold != null ? gold.gold : 0;
                        entityData.removeEntity(entityId);
                        yield null;
                    }
                    default -> throw new UnsupportedOperationException(method.getName());
                });
    }

    /**
     * The whole map is a Temple, until it is sold
     */
    private FloorHeights createFloorHeights() {
        Room temple = RoomFixtures.room((short) 13, 0, Room.RoomFlag.PLACEABLE_ON_LAND);
        Terrain ground = TerrainFixtures.terrain((short) 0, TerrainFixtures.flags(), 0, 0, 0, (short) 0);
        return new FloorHeights(new FakeMapData(30, 30), (IKwdFile) Proxy.newProxyInstance(IKwdFile.class.getClassLoader(),
                new Class<?>[]{IKwdFile.class}, (proxy, method, args) -> switch (method.getName()) {
            case "getRoomByTerrain" -> templeSold ? null : temple;
            case "getTerrain" -> ground;
            default -> throw new UnsupportedOperationException(method.getName());
        }));
    }
}
