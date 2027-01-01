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

import com.badlogic.gdx.ai.fsm.StateMachine;
import com.jme3.math.Vector3f;
import com.simsilica.es.EntityData;
import com.simsilica.es.EntityId;
import com.simsilica.es.base.DefaultEntityData;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import toniarts.openkeeper.common.RoomInstance;
import toniarts.openkeeper.game.component.CombatPitFighter;
import toniarts.openkeeper.game.component.CreatureComponent;
import toniarts.openkeeper.game.component.CreatureExperience;
import toniarts.openkeeper.game.component.CreatureImprisoned;
import toniarts.openkeeper.game.component.CreatureTortured;
import toniarts.openkeeper.game.component.Damage;
import toniarts.openkeeper.game.component.Health;
import toniarts.openkeeper.game.component.Owner;
import toniarts.openkeeper.game.component.Position;
import toniarts.openkeeper.game.component.PrisonEscape;
import toniarts.openkeeper.game.component.Stored;
import toniarts.openkeeper.game.component.Unconscious;
import toniarts.openkeeper.game.controller.ICreaturesController;
import toniarts.openkeeper.game.controller.ILevelInfo;
import toniarts.openkeeper.game.controller.IMapController;
import toniarts.openkeeper.game.controller.IObjectsController;
import toniarts.openkeeper.game.controller.creature.CreatureState;
import toniarts.openkeeper.game.controller.creature.ICreatureController;
import toniarts.openkeeper.game.controller.entity.EntityController;
import toniarts.openkeeper.game.controller.room.AbstractRoomController;
import toniarts.openkeeper.game.controller.room.IRoomController;
import toniarts.openkeeper.game.controller.room.TempleController;
import toniarts.openkeeper.game.controller.room.storage.IRoomObjectControl;
import toniarts.openkeeper.game.event.GameEventService;
import toniarts.openkeeper.game.map.IMapTileInformation;
import toniarts.openkeeper.tools.convert.map.Creature;
import toniarts.openkeeper.tools.convert.map.CreatureSleepFixtures;
import toniarts.openkeeper.tools.convert.map.IKwdFile;
import toniarts.openkeeper.tools.convert.map.Room;
import toniarts.openkeeper.tools.convert.map.ShotFixtures;
import toniarts.openkeeper.tools.convert.map.TempleFixtures;
import toniarts.openkeeper.tools.convert.map.Variable.MiscVariable.MiscType;
import toniarts.openkeeper.utils.Point;
import toniarts.openkeeper.utils.WorldUtils;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A killed Vampire above level 1 comes back in its keeper's Graveyard one level
 * lower while the Graveyards have a free place (DKII.EXE 0x48FFC0, 0x4DDCA0,
 * 0x48AFA0)
 */
class HealthSystemVampireTest {

    private static final short KEEPER = 3;
    private static final short ENEMY = 4;
    private static final short VAMPIRE_ID = 8;
    private static final short OTHER_ID = 9;
    private static final Point GRAVEYARD_CENTRE = new Point(11, 21);
    private static final Point SECOND_GRAVEYARD_CENTRE = new Point(31, 41);

    private final EntityData entityData = new DefaultEntityData();
    private final List<List<Object>> levelChanges = new ArrayList<>();
    private final List<CreatureState> states = new ArrayList<>();
    private int graveyardPlaces = 1;
    private final EntityId prison = entityData.createEntity();
    private final List<EntityId> releasedPrisoners = new ArrayList<>();
    private final EntityId tortureChamber = entityData.createEntity();
    private final List<EntityId> releasedTortured = new ArrayList<>();
    private int graveyardCount = 1;
    private Point tileLocation = new Point(1, 1);
    private TempleController temple;

    @Test
    void killedVampireComesBackInTheGraveyardALevelLower() {
        EntityId vampire = createVampire(3, new Owner(KEEPER, KEEPER));
        entityData.setComponent(vampire, new Damage(500));

        createHealthSystem().processTick(0.25f);

        assertEquals(List.of(List.of(vampire, 2, 0)), levelChanges);
        Health health = entityData.getComponent(vampire, Health.class);
        assertEquals(health.maxHealth, health.health);
        Vector3f position = entityData.getComponent(vampire, Position.class).position;
        assertEquals(WorldUtils.pointToVector3f(GRAVEYARD_CENTRE).x, position.x);
        assertEquals(WorldUtils.pointToVector3f(GRAVEYARD_CENTRE).z, position.z);
        assertEquals(List.of(CreatureState.IDLE), states);
        assertNull(entityData.getComponent(vampire, Unconscious.class));
    }

    @Test
    void imprisonedVampireComesBackFree() {
        EntityId vampire = createVampire(2, new Owner(KEEPER, ENEMY));
        entityData.setComponents(vampire, new CreatureImprisoned(0, 0), new PrisonEscape(), new Stored(prison, AbstractRoomController.ObjectType.PRISONER),
                new Damage(500));

        createHealthSystem().processTick(0.25f);

        assertEquals(List.of(List.of(vampire, 1, 0)), levelChanges);
        assertNull(entityData.getComponent(vampire, CreatureImprisoned.class));
        assertNull(entityData.getComponent(vampire, PrisonEscape.class));
        assertNull(entityData.getComponent(vampire, Stored.class));
        assertEquals(List.of(vampire), releasedPrisoners);
        assertEquals(KEEPER, entityData.getComponent(vampire, Owner.class).controlId);
    }

    @Test
    void vampireBeatenInTheCombatPitIsNoFighterAnymore() {
        EntityId vampire = createVampire(3, new Owner(KEEPER, ENEMY));
        entityData.setComponents(vampire, new CombatPitFighter(entityData.createEntity()), new Damage(500));

        createHealthSystem().processTick(0.25f);

        assertEquals(List.of(List.of(vampire, 2, 0)), levelChanges);
        assertNull(entityData.getComponent(vampire, CombatPitFighter.class));
    }

    @Test
    void levelOneVampireDies() {
        EntityId vampire = createVampire(1, new Owner(KEEPER, KEEPER));
        entityData.setComponent(vampire, new Damage(500));

        createHealthSystem().processTick(0.25f);

        assertTrue(levelChanges.isEmpty());
        assertNotNull(entityData.getComponent(vampire, Unconscious.class));
    }

    @Test
    void vampireDiesWhenTheOtherVampiresFillTheGraveyards() {
        createVampire(5, new Owner(KEEPER, KEEPER));
        createVampire(5, new Owner(ENEMY, ENEMY));
        EntityId vampire = createVampire(3, new Owner(KEEPER, KEEPER));
        entityData.setComponent(vampire, new Damage(500));

        createHealthSystem().processTick(0.25f);

        assertTrue(levelChanges.isEmpty());
        assertNotNull(entityData.getComponent(vampire, Unconscious.class));
    }

    @Test
    void vampireComesBackWhileAPlaceIsLeftBesideTheOtherVampires() {
        graveyardPlaces = 2;
        createVampire(5, new Owner(KEEPER, KEEPER));
        EntityId vampire = createVampire(3, new Owner(KEEPER, KEEPER));
        entityData.setComponent(vampire, new Damage(500));

        createHealthSystem().processTick(0.25f);

        assertEquals(List.of(List.of(vampire, 2, 0)), levelChanges);
    }

    @Test
    void vampireKilledByAMonkStaysDead() {
        EntityId vampire = createVampire(3, new Owner(KEEPER, KEEPER));
        EntityController.setDamage(entityData, vampire, 500, true);

        createHealthSystem().processTick(0.25f);

        assertTrue(levelChanges.isEmpty());
        assertNotNull(entityData.getComponent(vampire, Unconscious.class));
        assertEquals(List.of(CreatureState.UNCONSCIOUS), states);
    }

    @Test
    void vampireComesBackWhenAnotherCreatureKillsItAfterAMonkHitIt() {
        EntityId vampire = createVampire(3, new Owner(KEEPER, KEEPER));
        HealthSystem healthSystem = createHealthSystem();
        EntityController.setDamage(entityData, vampire, 10, true);
        healthSystem.processTick(0.25f);
        EntityController.setDamage(entityData, vampire, 500);

        healthSystem.processTick(0.25f);

        assertEquals(List.of(List.of(vampire, 2, 0)), levelChanges);
    }

    @Test
    void aMonksHitBeforeTheKillingBlowOfTheSameTickDoesNotCount() {
        EntityId vampire = createVampire(3, new Owner(KEEPER, KEEPER));
        EntityController.setDamage(entityData, vampire, 10, true);
        EntityController.setDamage(entityData, vampire, 30);

        createHealthSystem().processTick(0.25f);

        assertEquals(List.of(List.of(vampire, 2, 0)), levelChanges);
    }

    @Test
    void aMonksKillingBlowCountsWhateverHitsAfterItInTheSameTick() {
        EntityId vampire = createVampire(3, new Owner(KEEPER, KEEPER));
        EntityController.setDamage(entityData, vampire, 10);
        EntityController.setDamage(entityData, vampire, 30, true);
        EntityController.setDamage(entityData, vampire, 10);

        createHealthSystem().processTick(0.25f);

        assertTrue(levelChanges.isEmpty());
    }

    @Test
    void aMonksHitAfterTheKillingBlowOfTheSameTickDoesNotCount() {
        EntityId vampire = createVampire(3, new Owner(KEEPER, KEEPER));
        EntityController.setDamage(entityData, vampire, 40);
        EntityController.setDamage(entityData, vampire, 10, true);

        createHealthSystem().processTick(0.25f);

        assertEquals(List.of(List.of(vampire, 2, 0)), levelChanges);
    }

    @Test
    void aMonksBlowHealedAwayBeforeAnotherKillsDoesNotCount() {
        EntityId vampire = createVampire(3, new Owner(KEEPER, KEEPER));
        EntityController.setDamage(entityData, vampire, 40, true);
        EntityController.setDamage(entityData, vampire, -20);
        EntityController.setDamage(entityData, vampire, 30);

        createHealthSystem().processTick(0.25f);

        assertEquals(List.of(List.of(vampire, 2, 0)), levelChanges);
    }

    @Test
    void vampireKilledInTheSacrificePoolDies() {
        temple = createTemple();
        tileLocation = new Point(12, 22);
        EntityId vampire = createVampire(3, new Owner(KEEPER, KEEPER));
        entityData.setComponent(vampire, new Damage(500));

        createHealthSystem().processTick(0.25f);

        assertTrue(levelChanges.isEmpty());
        assertNotNull(entityData.getComponent(vampire, Unconscious.class));
    }

    @Test
    void vampireKilledInTheTempleBesideThePoolComesBack() {
        temple = createTemple();
        tileLocation = new Point(10, 22);
        EntityId vampire = createVampire(3, new Owner(KEEPER, KEEPER));
        entityData.setComponent(vampire, new Damage(500));

        createHealthSystem().processTick(0.25f);

        assertEquals(List.of(List.of(vampire, 2, 0)), levelChanges);
    }

    @Test
    void anotherKeepersVampireTakesNoPlace() {
        createVampire(5, new Owner(ENEMY, ENEMY));
        EntityId vampire = createVampire(3, new Owner(KEEPER, KEEPER));
        entityData.setComponent(vampire, new Damage(500));

        createHealthSystem().processTick(0.25f);

        assertEquals(List.of(List.of(vampire, 2, 0)), levelChanges);
    }

    @Test
    void knockedOutVampireTakesNoPlace() {
        EntityId knockedOut = createVampire(5, new Owner(KEEPER, KEEPER));
        entityData.setComponents(knockedOut, new Health(0, 100), new Unconscious(0));
        EntityId vampire = createVampire(3, new Owner(KEEPER, KEEPER));
        entityData.setComponent(vampire, new Damage(500));

        createHealthSystem().processTick(0.25f);

        assertEquals(List.of(List.of(vampire, 2, 0)), levelChanges);
    }

    @Test
    void torturedVampireComesBackFree() {
        EntityId vampire = createVampire(2, new Owner(KEEPER, ENEMY));
        entityData.setComponents(vampire, new CreatureTortured(0, 0, 0, null),
                new Stored(tortureChamber, AbstractRoomController.ObjectType.TORTUREE), new Damage(500));

        createHealthSystem().processTick(0.25f);

        assertEquals(List.of(List.of(vampire, 1, 0)), levelChanges);
        assertNull(entityData.getComponent(vampire, CreatureTortured.class));
        assertNull(entityData.getComponent(vampire, Stored.class));
        assertEquals(List.of(vampire), releasedTortured);
        assertEquals(KEEPER, entityData.getComponent(vampire, Owner.class).controlId);
    }

    @Test
    void placesOfAllGraveyardsAddUpAndTheVampireAppearsInTheFirst() {
        graveyardCount = 2;
        createVampire(5, new Owner(KEEPER, KEEPER));
        EntityId vampire = createVampire(3, new Owner(KEEPER, KEEPER));
        entityData.setComponent(vampire, new Damage(500));

        createHealthSystem().processTick(0.25f);

        assertEquals(List.of(List.of(vampire, 2, 0)), levelChanges);
        Vector3f position = entityData.getComponent(vampire, Position.class).position;
        assertEquals(WorldUtils.pointToVector3f(GRAVEYARD_CENTRE).x, position.x);
        assertEquals(WorldUtils.pointToVector3f(GRAVEYARD_CENTRE).z, position.z);
    }

    @Test
    void creatureThatCannotBeResurrectedDies() {
        EntityId creature = createVampire(3, new Owner(KEEPER, KEEPER));
        CreatureComponent other = new CreatureComponent();
        other.creatureId = OTHER_ID;
        entityData.setComponents(creature, other, new Damage(500));

        createHealthSystem().processTick(0.25f);

        assertTrue(levelChanges.isEmpty());
        assertNotNull(entityData.getComponent(creature, Unconscious.class));
    }

    /**
     * A temple of 5 x 5 tiles from (10, 20), its inner 3 x 3 tiles are the pool
     */
    private TempleController createTemple() {
        RoomInstance roomInstance = new RoomInstance(TempleFixtures.temple());
        for (int x = 10; x < 15; x++) {
            for (int y = 20; y < 25; y++) {
                roomInstance.addCoordinate(new Point(x, y));
            }
        }
        IObjectsController objectsController = proxy(IObjectsController.class,
                (method, args) -> method.equals("loadObject") ? entityData.createEntity() : null);
        TempleController controller = new TempleController(entityData.createEntity(), entityData, null, roomInstance,
                objectsController, () -> 0.0);
        controller.construct();
        return controller;
    }

    private IRoomController createGraveyard(Point centre) {
        RoomInstance roomInstance = new RoomInstance(new Room());
        roomInstance.addCoordinate(centre);
        IRoomObjectControl<?> bodies = proxy(IRoomObjectControl.class,
                (method, args) -> method.equals("getMaxCapacity") ? graveyardPlaces : null);
        return proxy(IRoomController.class, (method, args) -> switch (method) {
            case "getObjectControl" -> bodies;
            case "getRoomInstance" -> roomInstance;
            default -> null;
        });
    }

    private EntityId createVampire(int level, Owner owner) {
        EntityId vampire = entityData.createEntity();
        CreatureComponent creatureComponent = new CreatureComponent();
        creatureComponent.creatureId = VAMPIRE_ID;
        entityData.setComponents(vampire, creatureComponent, owner, new Health(40, 100),
                new CreatureExperience(level, 50, 100, 0, 0), new Position(0, new Vector3f(1, 0, 1)));
        return vampire;
    }

    private HealthSystem createHealthSystem() {
        Creature vampire = ShotFixtures.creature(VAMPIRE_ID,
                EnumSet.of(Creature.CreatureFlag.GENERATE_DEAD_BODY, Creature.CreatureFlag.CAN_BE_RESURECTED),
                EnumSet.noneOf(Creature.CreatureFlag3.class));
        Creature other = ShotFixtures.creature(OTHER_ID, EnumSet.of(Creature.CreatureFlag.GENERATE_DEAD_BODY),
                EnumSet.noneOf(Creature.CreatureFlag3.class));
        IKwdFile kwdFile = proxy(IKwdFile.class, (method, args) -> switch (method) {
            case "getCreature" -> (Short) args[0] == OTHER_ID ? other : vampire;
            case "getGameLevel" -> CreatureSleepFixtures.level(4);
            default -> null;
        });
        ILevelInfo levelInfo = proxy(ILevelInfo.class, (method, args) -> method.equals("getLevelData") ? kwdFile : null);
        IMapTileInformation tile = proxy(IMapTileInformation.class, (method, args) -> switch (method) {
            case "getLocation" -> tileLocation;
            case "getTerrainId" -> (short) 0;
            default -> null;
        });
        IEntityPositionLookup positionLookup = proxy(IEntityPositionLookup.class,
                (method, args) -> method.equals("getEntityLocation") ? tile : null);
        List<IRoomController> graveyards = new ArrayList<>(List.of(createGraveyard(GRAVEYARD_CENTRE)));
        if (graveyardCount > 1) {
            graveyards.add(createGraveyard(SECOND_GRAVEYARD_CENTRE));
        }
        IRoomObjectControl<?> prisoners = proxy(IRoomObjectControl.class, (method, args) -> {
            if (method.equals("removeItem")) {
                releasedPrisoners.add((EntityId) args[0]);
            }
            return null;
        });
        IRoomController prisonRoom = proxy(IRoomController.class,
                (method, args) -> method.equals("getObjectControl") && args[0] == AbstractRoomController.ObjectType.PRISONER ? prisoners : null);
        IRoomObjectControl<?> tortured = proxy(IRoomObjectControl.class, (method, args) -> {
            if (method.equals("removeItem")) {
                releasedTortured.add((EntityId) args[0]);
            }
            return null;
        });
        IRoomController tortureRoom = proxy(IRoomController.class,
                (method, args) -> method.equals("getObjectControl") && args[0] == AbstractRoomController.ObjectType.TORTUREE ? tortured : null);
        IMapController mapController = proxy(IMapController.class, (method, args) -> switch (method) {
            case "getRoomsByFunction" -> KEEPER == (Short) args[1] ? graveyards : List.of();
            case "getRoomController" -> prison.equals(args[0]) ? prisonRoom : tortureChamber.equals(args[0]) ? tortureRoom : null;
            case "getRoomControllerByCoordinates" -> temple;
            default -> null;
        });
        StateMachine<?, ?> stateMachine = proxy(StateMachine.class, (method, args) -> {
            if (method.equals("changeState")) {
                states.add((CreatureState) args[0]);
            }
            return null;
        });
        ICreatureController creatureController = proxy(ICreatureController.class,
                (method, args) -> method.equals("getStateMachine") ? stateMachine : null);
        ICreaturesController creaturesController = proxy(ICreaturesController.class, (method, args) -> switch (method) {
            case "levelUpCreature" -> {
                levelChanges.add(List.of(args));
                yield null;
            }
            case "createController" -> creatureController;
            default -> null;
        });

        return new HealthSystem(entityData, positionLookup,
                Map.of(MiscType.CREATURE_DYING_STATE_DURATION_SECONDS, CreatureSleepFixtures.variable(MiscType.CREATURE_DYING_STATE_DURATION_SECONDS, 10),
                        MiscType.PRISON_MODIFY_CREATURE_HEALTH_PER_SECOND, CreatureSleepFixtures.variable(MiscType.PRISON_MODIFY_CREATURE_HEALTH_PER_SECOND, -5),
                        MiscType.MODIFY_HEALTH_OF_CREATURE_IN_LAIR_PER_SECOND, CreatureSleepFixtures.variable(MiscType.MODIFY_HEALTH_OF_CREATURE_IN_LAIR_PER_SECOND, 10)),
                creaturesController, levelInfo, List.of(), mapController, () -> 0.0, proxy(GameEventService.class, (method, args) -> null));
    }

    @SuppressWarnings("unchecked")
    private static <T> T proxy(Class<T> type, Answer answer) {
        return (T) Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type},
                (proxy, method, args) -> answer.answer(method.getName(), args));
    }

    private interface Answer {

        Object answer(String method, Object[] args);
    }
}
