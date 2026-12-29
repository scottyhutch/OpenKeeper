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
import com.simsilica.es.EntityId;
import com.simsilica.es.base.DefaultEntityData;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import toniarts.openkeeper.game.component.CreatureAi;
import toniarts.openkeeper.game.component.CreatureComponent;
import toniarts.openkeeper.game.component.CreatureFall;
import toniarts.openkeeper.game.component.Damage;
import toniarts.openkeeper.game.component.Position;
import toniarts.openkeeper.game.component.Unconscious;
import toniarts.openkeeper.game.controller.ICreaturesController;
import toniarts.openkeeper.game.controller.IGameTimer;
import toniarts.openkeeper.game.controller.creature.CreatureState;
import toniarts.openkeeper.game.event.GameEventService;
import toniarts.openkeeper.game.event.GameEventType;
import toniarts.openkeeper.game.map.FakeMapData;
import toniarts.openkeeper.game.map.FloorHeights;
import toniarts.openkeeper.game.map.IMapInformation;
import toniarts.openkeeper.tools.convert.map.IKwdFile;
import toniarts.openkeeper.tools.convert.map.Room;
import toniarts.openkeeper.tools.convert.map.RoomFixtures;
import toniarts.openkeeper.tools.convert.map.Terrain;
import toniarts.openkeeper.tools.convert.map.TerrainFixtures;
import toniarts.openkeeper.utils.Point;
import toniarts.openkeeper.utils.WorldUtils;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CreatureFallSystemTest {

    /**
     * A tile per turn per turn
     */
    private static final float GRAVITY_CONSTANT = 256;
    private static final float TURN = 1f / 4;

    private DefaultEntityData entityData;
    private final FakeMapData mapData = new FakeMapData(10, 10);
    private final Set<Point> solidTiles = new HashSet<>();
    private final List<Integer> effects = new ArrayList<>();
    private final List<EntityId> left = new ArrayList<>();
    private final List<GameEventType> events = new ArrayList<>();
    private Room room;
    private CreatureFallSystem fallSystem;
    private CreatureLandingSystem landingSystem;

    @BeforeEach
    void setUp() {
        entityData = new DefaultEntityData();
        IGameTimer gameTimer = (IGameTimer) Proxy.newProxyInstance(IGameTimer.class.getClassLoader(),
                new Class<?>[]{IGameTimer.class}, (proxy, method, args) -> switch (method.getName()) {
            case "getGameTime" -> 0d;
            default -> throw new UnsupportedOperationException(method.getName());
        });
        IMapInformation<?> mapInformation = (IMapInformation<?>) Proxy.newProxyInstance(IMapInformation.class.getClassLoader(),
                new Class<?>[]{IMapInformation.class}, (proxy, method, args) -> switch (method.getName()) {
            case "getMapData" -> mapData;
            case "isSolid" -> solidTiles.contains((Point) args[0]);
            default -> throw new UnsupportedOperationException(method.getName());
        });

        GameEventService gameEventService = (GameEventService) Proxy.newProxyInstance(GameEventService.class.getClassLoader(),
                new Class<?>[]{GameEventService.class}, (proxy, method, args) -> {
            if (method.getName().equals("emitEffect")) {
                effects.add((Integer) args[0]);
            } else if (method.getName().equals("emit")) {
                events.add((GameEventType) args[0]);
            }
            return null;
        });
        ICreaturesController creaturesController = (ICreaturesController) Proxy.newProxyInstance(ICreaturesController.class.getClassLoader(),
                new Class<?>[]{ICreaturesController.class}, (proxy, method, args) -> {
            if (method.getName().equals("leaveDungeon")) {
                left.add((EntityId) args[0]);
            }
            return null;
        });
        fallSystem = new CreatureFallSystem(entityData, createFloorHeights());
        landingSystem = new CreatureLandingSystem(entityData, mapInformation, GRAVITY_CONSTANT, gameTimer, gameEventService, creaturesController, null, createFloorHeights());
    }

    @AfterEach
    void tearDown() {
        fallSystem.stop();
        landingSystem.stop();
        entityData.close();
    }

    @Test
    void thrownCreatureFliesAWholeTurnOnEachLogicTickAndLandsWhereItsVelocityTakesIt() {
        EntityId creature = createThrownCreature(new Vector3f(0, 1, 1));

        // The animation loop leaves a thrown creature to the game logic
        fallSystem.processTick(TURN);
        assertEquals(new Vector3f(2, WorldUtils.FLOOR_HEIGHT + 1, 2), entityData.getComponent(creature, Position.class).position);

        landingSystem.processTick(TURN);

        assertPosition(new Vector3f(2, WorldUtils.FLOOR_HEIGHT + 1, 3), creature);
        assertEquals(new Vector3f(0, 0, 1), entityData.getComponent(creature, CreatureFall.class).velocity);
        assertNull(entityData.getComponent(creature, CreatureAi.class));
        assertNull(entityData.getComponent(creature, Damage.class));

        // It lands on the tick it comes down
        landingSystem.processTick(TURN);

        assertPosition(new Vector3f(2, WorldUtils.FLOOR_HEIGHT, 4), creature);
        assertNull(entityData.getComponent(creature, CreatureFall.class));
        assertNotNull(entityData.getComponent(creature, CreatureAi.class));
    }

    private void assertPosition(Vector3f expected, EntityId creature) {
        Vector3f position = entityData.getComponent(creature, Position.class).position;
        assertTrue(expected.isSimilar(position, 0.001f), "it's at " + position);
    }

    @Test
    void thrownCreatureBouncesOffAWall() {
        solidTiles.add(new Point(2, 4));
        EntityId creature = createThrownCreature(new Vector3f(0, 1, 2));

        // It gets to 3.33 and goes back with half its speed for the rest of the turn
        landingSystem.processTick(TURN);
        assertEquals(2.33f, entityData.getComponent(creature, Position.class).position.z, 0.01f);

        landingSystem.processTick(TURN);
        assertEquals(1.33f, entityData.getComponent(creature, Position.class).position.z, 0.01f);
        assertEquals(WorldUtils.FLOOR_HEIGHT, entityData.getComponent(creature, Position.class).position.y);
    }

    @Test
    void thrownCreatureDoesNotPassThroughAWallOneTileThick() {
        solidTiles.add(new Point(2, 3));
        EntityId creature = createThrownCreature(new Vector3f(0, 1, 2));

        landingSystem.processTick(TURN);

        assertTrue(entityData.getComponent(creature, Position.class).position.z < 2.5f);
    }

    @Test
    void thrownCreatureTakesTheDamageAndRaisesDustAsItLands() {
        EntityId creature = createThrownCreature(new Vector3f(0, 0, 0));

        landingSystem.processTick(TURN);

        assertEquals(WorldUtils.FLOOR_HEIGHT, entityData.getComponent(creature, Position.class).position.y);
        assertEquals(50, entityData.getComponent(creature, Damage.class).damage);
        assertEquals(List.of(117), effects);
    }

    @Test
    void droppedCreatureLandsStunned() {
        EntityId creature = fall(new CreatureFall(), 3f);

        assertEquals(CreatureState.FALLEN, entityData.getComponent(creature, CreatureAi.class).getCreatureState());
        assertNull(entityData.getComponent(creature, CreatureFall.class));
        Position landed = entityData.getComponent(creature, Position.class);
        assertEquals(new Vector3f(1.45f, WorldUtils.FLOOR_HEIGHT, 0.6f), landed.position);
        assertEquals(1.25f, landed.rotation);
        assertTrue(left.isEmpty(), "it stays");
        fallSystem.processTick(1f);
        assertEquals(List.of(GameEventType.CREATURE_LAND, GameEventType.CREATURE_STUNNED_BY_DROP), events);
    }

    @Test
    void conjuredCreatureIsNotStunned() {
        EntityId creature = fall(new CreatureFall(CreatureFall.FallType.CONJURED), 3f);

        assertEquals(CreatureState.IDLE, entityData.getComponent(creature, CreatureAi.class).getCreatureState());
        assertEquals(List.of(GameEventType.CREATURE_LAND), events);
    }

    @Test
    void droppedCreatureWithoutStunDurationIsNotStunned() {
        EntityId creature = fall(new CreatureFall(), 0f);

        assertEquals(CreatureState.IDLE, entityData.getComponent(creature, CreatureAi.class).getCreatureState());
        assertEquals(List.of(GameEventType.CREATURE_LAND), events);
    }

    @Test
    void knockedOutCreatureStaysDownWhenItLands() {
        EntityId creature = drop(new CreatureFall(), 3f);
        entityData.setComponent(creature, new Unconscious(0));

        fallSystem.processTick(10f);
        landingSystem.processTick(TURN);

        assertEquals(CreatureState.UNCONSCIOUS, entityData.getComponent(creature, CreatureAi.class).getCreatureState());
    }

    @Test
    void creatureDroppedOnThePortalLeavesWhenItLands() {
        room = RoomFixtures.room((short) 3, 0, Room.RoomFlag.PLACEABLE_ON_LAND);
        EntityId portal = entityData.createEntity();
        for (int x = 0; x <= 2; x++) {
            for (int y = 0; y <= 2; y++) {
                mapData.getTile(x, y).roomId = portal;
            }
        }
        EntityId creature = drop(new CreatureFall(CreatureFall.FallType.PORTAL_DROP), 3f);

        // Still falling
        fallSystem.processTick(0.1f);
        landingSystem.processTick(TURN);
        assertTrue(left.isEmpty());

        fallSystem.processTick(10f);
        assertEquals(WorldUtils.UNDERFLOOR_HEIGHT, entityData.getComponent(creature, Position.class).position.y,
                "it falls through the floor");
        landingSystem.processTick(TURN);
        assertEquals(List.of(GameEventType.CREATURE_LAND), events);
        assertNull(entityData.getComponent(creature, CreatureAi.class), "it doesn't get up");
        assertEquals(List.of(creature), left);
    }

    private EntityId fall(CreatureFall creatureFall, float stunDuration) {
        EntityId creature = drop(creatureFall, stunDuration);
        fallSystem.processTick(10f);
        landingSystem.processTick(TURN);

        return creature;
    }

    private EntityId drop(CreatureFall creatureFall, float stunDuration) {
        CreatureComponent creatureComponent = new CreatureComponent();
        creatureComponent.stunDuration = stunDuration;

        EntityId creature = entityData.createEntity();
        entityData.setComponents(creature, creatureComponent, creatureFall,
                new Position(1.25f, new Vector3f(1.45f, WorldUtils.DROP_HEIGHT, 0.6f)));

        return creature;
    }

    private EntityId createThrownCreature(Vector3f velocity) {
        EntityId entity = entityData.createEntity();
        entityData.setComponents(entity, new CreatureComponent(), new Position(0, new Vector3f(2, WorldUtils.FLOOR_HEIGHT + 1, 2)),
                new CreatureFall(velocity, 50));
        return entity;
    }

    private FloorHeights createFloorHeights() {
        Terrain ground = TerrainFixtures.terrain((short) 0, TerrainFixtures.flags(), 0, 0, 0, (short) 0);
        return new FloorHeights(mapData, (IKwdFile) Proxy.newProxyInstance(IKwdFile.class.getClassLoader(),
                new Class<?>[]{IKwdFile.class}, (proxy, method, args) -> switch (method.getName()) {
            case "getRoomByTerrain" -> room;
            case "getTerrain" -> ground;
            default -> throw new UnsupportedOperationException(method.getName());
        }));
    }
}
