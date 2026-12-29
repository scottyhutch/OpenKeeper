/*
 * Copyright (C) 2014-2015 OpenKeeper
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
package toniarts.openkeeper.view;

import com.jme3.app.SimpleApplication;
import com.jme3.app.state.AppStateManager;
import com.jme3.math.Vector3f;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.simsilica.es.Entity;
import com.simsilica.es.EntityComponent;
import com.simsilica.es.EntityId;
import com.simsilica.es.base.DefaultEntityData;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import toniarts.openkeeper.game.component.CreatureViewState;
import toniarts.openkeeper.game.component.ObjectViewState;
import toniarts.openkeeper.game.component.Owner;
import toniarts.openkeeper.game.component.Position;
import toniarts.openkeeper.game.component.ShotViewState;
import toniarts.openkeeper.game.event.GeneratedEffect;
import toniarts.openkeeper.game.map.FakeMapData;
import toniarts.openkeeper.tools.convert.map.BridgeRoomFixtures;
import toniarts.openkeeper.tools.convert.map.Creature;
import toniarts.openkeeper.tools.convert.map.CreatureSleepFixtures;
import toniarts.openkeeper.tools.convert.map.GameObject;
import toniarts.openkeeper.tools.convert.map.GameObjectFixtures;
import toniarts.openkeeper.tools.convert.map.GraveyardFixtures;
import toniarts.openkeeper.tools.convert.map.IKwdFile;
import toniarts.openkeeper.tools.convert.map.PortalGemEffectFixtures;
import toniarts.openkeeper.tools.convert.map.Room;
import toniarts.openkeeper.tools.convert.map.RoomFixtures;
import toniarts.openkeeper.tools.convert.map.ShotFixtures;
import toniarts.openkeeper.tools.convert.map.Terrain;
import toniarts.openkeeper.tools.convert.map.TerrainFixtures;
import toniarts.openkeeper.utils.Point;
import toniarts.openkeeper.utils.WorldUtils;
import toniarts.openkeeper.view.control.CreatureViewControl;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Creatures and objects are drawn on the floor of their place, like in DK II
 * (DKII.EXE 0x4545C0): on the deck of a bridge, not in it, in the water and in
 * the Combat Pit
 */
class BridgeHeightViewTest {

    private static final short WATER_TERRAIN_ID = 4;
    private static final short PIT_TERRAIN_ID = 30;
    private static final short FAIRY_ID = 2;
    private static final Point BANK = new Point(4, 5);
    private static final Point WATER = new Point(5, 5);
    private static final float DELTA = 0.0001f;
    private static final float WATER_BED = 0.65f;

    private final DefaultEntityData entityData = new DefaultEntityData();
    private final FakeMapData mapData = new FakeMapData(10, 10);
    private final Node scene = new Node();
    private final PlayerEntityViewState view = new PlayerEntityViewState(kwdFile(), null, entityData, (short) 3, null,
            scene, mapData);

    @BeforeEach
    void start() {
        SimpleApplication app = new SimpleApplication() {
            @Override
            public void simpleInitApp() {
            }
        };
        view.initialize(new AppStateManager(app), app);
    }

    @AfterEach
    void close() {
        view.cleanup();
        entityData.close();
    }

    @Test
    void aBodyInTheWaterComesUpWithABridgeAndDownWhenItIsSold() throws Exception {
        mapData.getTile(WATER).terrainId = WATER_TERRAIN_ID;
        EntityId creature = entityData.createEntity();
        Node model = creatureModel(creature);
        place("creatureModelContainer", model, creature, WorldUtils.pointToVector3f(WATER).setY(WorldUtils.FLOOR_HEIGHT),
                new CreatureViewState((short) 1, 0, Creature.AnimationType.DIE));
        assertEquals(WATER_BED, height(model), DELTA);

        // A bridge next to the body is not under it
        mapData.getTile(BANK).terrainId = BridgeRoomFixtures.WOODEN_BRIDGE_TERRAIN_ID;
        updateMap();
        assertEquals(WATER_BED, height(model), DELTA);

        mapData.getTile(WATER).terrainId = BridgeRoomFixtures.WOODEN_BRIDGE_TERRAIN_ID;
        updateMap();
        assertEquals(WorldUtils.BRIDGE_HEIGHT, height(model), DELTA);

        // Told of the same tile once more, the body stays where it is
        updateMap();
        assertEquals(WorldUtils.BRIDGE_HEIGHT, height(model), DELTA);

        mapData.getTile(WATER).terrainId = WATER_TERRAIN_ID;
        updateMap();
        assertEquals(WATER_BED, height(model), DELTA);
    }

    @Test
    void aCreatureWalksOnToTheDeckAndOffIt() throws Exception {
        mapData.getTile(WATER).terrainId = BridgeRoomFixtures.STONE_BRIDGE_TERRAIN_ID;
        EntityId creature = entityData.createEntity();
        Node model = creatureModel(creature);
        CreatureViewState walking = new CreatureViewState((short) 1, 0, Creature.AnimationType.WALK);

        place("creatureModelContainer", model, creature, new Vector3f(4.4f, WorldUtils.FLOOR_HEIGHT, 5), walking);
        assertEquals(WorldUtils.FLOOR_HEIGHT, height(model), DELTA);

        place("creatureModelContainer", model, creature, new Vector3f(4.6f, WorldUtils.FLOOR_HEIGHT, 5), walking);
        assertEquals(WorldUtils.BRIDGE_HEIGHT, height(model), DELTA);

        place("creatureModelContainer", model, creature, new Vector3f(5.6f, WorldUtils.FLOOR_HEIGHT, 5), walking);
        assertEquals(WorldUtils.FLOOR_HEIGHT, height(model), DELTA);
    }

    @Test
    void goldDroppedOnABridgeLandsOnTheDeck() throws Exception {
        mapData.getTile(WATER).terrainId = BridgeRoomFixtures.HERO_STONE_BRIDGE_TERRAIN_ID;
        EntityId gold = entityData.createEntity();
        Node model = new Node();
        attach("nodeObjects", model);
        ObjectViewState viewState = new ObjectViewState((short) 1, null, null, true);

        // On its way down it is where the game has it
        place("objectModelContainer", model, gold, WorldUtils.pointToVector3f(WATER).setY(WorldUtils.DROP_HEIGHT), viewState);
        assertEquals(WorldUtils.DROP_HEIGHT, height(model), DELTA);

        place("objectModelContainer", model, gold, WorldUtils.pointToVector3f(WATER).setY(WorldUtils.FLOOR_HEIGHT), viewState);
        assertEquals(WorldUtils.BRIDGE_HEIGHT, height(model), DELTA);
    }

    @Test
    void aCreatureWadesDeeperAwayFromTheBank() throws Exception {
        mapData.getTile(WATER).terrainId = WATER_TERRAIN_ID;
        mapData.getTile(6, 5).terrainId = WATER_TERRAIN_ID;
        EntityId creature = entityData.createEntity();
        Node model = creatureModel(creature);
        CreatureViewState walking = new CreatureViewState((short) 1, 0, Creature.AnimationType.WALK);

        place("creatureModelContainer", model, creature, new Vector3f(4.75f, WorldUtils.FLOOR_HEIGHT, 5), walking);
        assertEquals(0.825f, height(model), DELTA);

        place("creatureModelContainer", model, creature, new Vector3f(5, WorldUtils.FLOOR_HEIGHT, 5), walking);
        assertEquals(WATER_BED, height(model), DELTA);
    }

    @Test
    void aFighterStandsOnTheFloorOfTheCombatPit() throws Exception {
        buildPit();
        EntityId creature = entityData.createEntity();
        Node model = creatureModel(creature);
        CreatureViewState standing = new CreatureViewState((short) 1, 0, Creature.AnimationType.STAND_STILL);

        place("creatureModelContainer", model, creature, new Vector3f(5, WorldUtils.FLOOR_HEIGHT, 5), standing);
        assertEquals(0.25f, height(model), DELTA);
        place("creatureModelContainer", model, creature, new Vector3f(4, WorldUtils.FLOOR_HEIGHT, 5), standing);
        assertEquals(WorldUtils.FLOOR_HEIGHT, height(model), DELTA);

        // In the air and under the floor it is where the game has it
        place("creatureModelContainer", model, creature, new Vector3f(5, 2.5f, 5), standing);
        assertEquals(2.5f, height(model), DELTA);
        place("creatureModelContainer", model, creature, new Vector3f(5, 0.1f, 5), standing);
        assertEquals(0.1f, height(model), DELTA);
    }

    @Test
    void aFlyerHoversOverTheCombatPitAndLiesInItWhenItIsDead() throws Exception {
        buildPit();
        EntityId fairy = entityData.createEntity();
        Node model = creatureModel(fairy);
        Vector3f inThePit = new Vector3f(5, WorldUtils.FLOOR_HEIGHT, 5);

        // Half way between its height of 0.52 and the top of the walls at 2
        place("creatureModelContainer", model, fairy, inThePit,
                new CreatureViewState(FAIRY_ID, 0, Creature.AnimationType.STAND_STILL));
        assertEquals(0.74f, height(model), DELTA);
        place("creatureModelContainer", model, fairy, inThePit,
                new CreatureViewState(FAIRY_ID, 0, Creature.AnimationType.DIE));
        assertEquals(0.25f, height(model), DELTA);

        // Over the ground it is at the height it always was
        place("creatureModelContainer", model, fairy, new Vector3f(1, WorldUtils.FLOOR_HEIGHT, 1),
                new CreatureViewState(FAIRY_ID, 0, Creature.AnimationType.WALK));
        assertEquals(WorldUtils.FLOOR_HEIGHT, height(model), DELTA);
    }

    @Test
    void aShotFliesOverABridgeAtItsOwnHeight() throws Exception {
        mapData.getTile(WATER).terrainId = BridgeRoomFixtures.WOODEN_BRIDGE_TERRAIN_ID;
        EntityId shot = entityData.createEntity();
        Node model = new Node();

        place("shotModelContainer", model, shot, WorldUtils.pointToVector3f(WATER).setY(1.5f), new ShotViewState((short) 1));

        assertEquals(1.5f, height(model), DELTA);
    }

    @Test
    void anEffectIsOnTheFloorOfItsPlace() throws Exception {
        buildPit();
        Method position = PlayerEntityViewState.class.getDeclaredMethod("getEffectPosition", GeneratedEffect.class);
        position.setAccessible(true);

        assertEquals(new Vector3f(5, 0.25f, 5),
                position.invoke(view, new GeneratedEffect(1, new Vector3f(5, WorldUtils.FLOOR_HEIGHT, 5), 0)));
        assertEquals(new Vector3f(5, 0.7f, 5), position.invoke(view, new GeneratedEffect(1, new Vector3f(5, 0.7f, 5), 0)));
    }

    private void buildPit() {
        for (int x = 4; x <= 6; x++) {
            for (int y = 4; y <= 6; y++) {
                mapData.getTile(x, y).terrainId = PIT_TERRAIN_ID;
            }
        }
    }

    /**
     * Gives the model its place like the view does when the server moved the entity
     */
    private void place(String container, Spatial model, EntityId entityId, Vector3f position, EntityComponent viewState)
            throws Exception {
        entityData.setComponents(entityId, new Position(0, position), viewState);
        var field = PlayerEntityViewState.class.getDeclaredField(container);
        field.setAccessible(true);
        Object models = field.get(view);
        Method updateObject = models.getClass().getDeclaredMethod("updateObject", Spatial.class, Entity.class);
        updateObject.setAccessible(true);
        updateObject.invoke(models, model, entityData.getEntity(entityId, Position.class, viewState.getClass()));

        // A model that is drawn between the game turns gets there
        model.updateLogicalState(1);
    }

    private void updateMap() {
        view.onMapChanged();
        scene.updateLogicalState(1);
    }

    /**
     * Hangs the model where the view hangs the ones it makes
     */
    private void attach(String node, Node model) throws Exception {
        var field = PlayerEntityViewState.class.getDeclaredField(node);
        field.setAccessible(true);
        ((Node) field.get(view)).attachChild(model);
    }

    /**
     * How high the model is drawn
     */
    private float height(Node model) {
        scene.updateGeometricState();
        return model.getWorldTranslation().y;
    }

    /**
     * A creature's model, known to the view like one it has made itself
     */
    @SuppressWarnings("unchecked")
    private Node creatureModel(EntityId creature) throws Exception {
        entityData.setComponent(creature, new Owner((short) 3, (short) 3));
        Node model = new Node();
        CreatureViewControl control = new CreatureViewControl(creature, entityData, PortalGemEffectFixtures.creature(),
                null, null, null, null);
        model.addControl(control);
        attach("nodeCreatures", model);
        var controls = PlayerEntityViewState.class.getDeclaredField("entityViewControls");
        controls.setAccessible(true);
        ((Map<EntityId, Object>) controls.get(view)).put(creature, control);
        return model;
    }

    private IKwdFile kwdFile() {
        Map<Short, Room> rooms = Map.of(
                BridgeRoomFixtures.WOODEN_BRIDGE_TERRAIN_ID, BridgeRoomFixtures.woodenBridge(),
                BridgeRoomFixtures.STONE_BRIDGE_TERRAIN_ID, BridgeRoomFixtures.stoneBridge(),
                BridgeRoomFixtures.HERO_STONE_BRIDGE_TERRAIN_ID, BridgeRoomFixtures.heroStoneBridge(),
                PIT_TERRAIN_ID, RoomFixtures.room((short) 16, 0, Room.RoomFlag.PLACEABLE_ON_LAND));
        GameObject gold = GameObjectFixtures.gameObject("Gold", (short) 1, 0);
        Creature fairy = GraveyardFixtures.creature(FAIRY_ID, Creature.CreatureFlag.CAN_FLY);
        ShotFixtures.setSize(fairy, 0.5f, 0.52f);
        Terrain ground = TerrainFixtures.terrain((short) 0, TerrainFixtures.flags(), 0, 0, 0, (short) 0);
        Terrain water = TerrainFixtures.terrain(WATER_TERRAIN_ID, TerrainFixtures.flags(Terrain.TerrainFlag.WATER), 0, 0, 0,
                WATER_TERRAIN_ID);
        return (IKwdFile) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[]{IKwdFile.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "getGameLevel" -> CreatureSleepFixtures.level(4);
                    case "getRoomByTerrain" -> rooms.get((Short) args[0]);
                    case "getTerrain" -> (Short) args[0] == WATER_TERRAIN_ID ? water : ground;
                    case "getCreature" -> (Short) args[0] == FAIRY_ID ? fairy : PortalGemEffectFixtures.creature();
                    case "getObject" -> gold;
                    default -> null;
                });
    }

}
