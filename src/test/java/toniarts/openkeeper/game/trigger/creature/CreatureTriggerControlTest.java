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
package toniarts.openkeeper.game.trigger.creature;

import com.badlogic.gdx.ai.fsm.DefaultStateMachine;
import com.simsilica.es.EntityId;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import toniarts.openkeeper.game.controller.ICreaturesController;
import toniarts.openkeeper.game.controller.IGameController;
import toniarts.openkeeper.game.controller.ILevelInfo;
import toniarts.openkeeper.game.controller.creature.ICreatureController;
import toniarts.openkeeper.game.trigger.AbstractThingTriggerControl;
import toniarts.openkeeper.game.trigger.TriggerActionData;
import toniarts.openkeeper.tools.convert.map.IKwdFile;
import toniarts.openkeeper.tools.convert.map.Player;
import toniarts.openkeeper.tools.convert.map.PlayerBreachFixtures;
import toniarts.openkeeper.tools.convert.map.Trigger;
import toniarts.openkeeper.tools.convert.map.TriggerGeneric;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Only an explicit conversion fires the event. Updating the tree after a
 * creature dies or leaves must be safe even when its owner is gone.
 */
class CreatureTriggerControlTest {

    private static final short TRIGGER_PLAYER_ID = 5;
    private static final short OTHER_PLAYER_ID = 3;

    private final int[] flags = new int[2];
    private boolean dead = false;
    private boolean pickedUp = false;
    private short ownerId = TRIGGER_PLAYER_ID;

    @Test
    void convertedFiresOnExplicitDeliveryEvenAfterTheNewOwnerIsVisible() throws Exception {
        CreatureTriggerControl control = convertedTree(creature());
        control.update(1);
        ownerId = OTHER_PLAYER_ID;
        control.update(1);
        assertEquals(0, flags[1]);
        control.onEvent(TriggerGeneric.TargetType.CREATURE_CONVERTED, creature());
        assertEquals(1, flags[1]);
        control.update(1);
        assertEquals(1, flags[1]);
    }

    @Test
    void createdFiresOnlyForANewCreature() throws Exception {
        CreatureTriggerControl control = tree(TriggerGeneric.TargetType.CREATURE_CREATED, creature());
        control.update(1);
        control.update(1);
        assertEquals(1, flags[1]);

        // The creature of a loaded game was created before the save
        CreatureTriggerControl loaded = tree(TriggerGeneric.TargetType.CREATURE_CREATED, creature());
        loaded.setState(control.getState());
        loaded.update(1);
        assertEquals(1, flags[1]);
    }

    @Test
    void convertedIgnoresCreatureThatIsGone() throws Exception {
        CreatureTriggerControl control = convertedTree(creature());
        control.update(1);

        // A dead or removed creature has no Owner component, asking for its owner would throw
        dead = true;
        ownerId = -1;
        control.update(1);
        control.update(1);
        assertEquals(0, flags[1]);
    }

    @Test
    void convertedIgnoresMissingCreature() throws Exception {
        CreatureTriggerControl control = convertedTree(null);
        control.update(1);
        assertEquals(0, flags[1]);
    }

    /**
     * Level 6b: Lord Ironhelm escapes, he is removed from the map and the next
     * action sets the flag that loses the level
     */
    @ParameterizedTest
    @EnumSource(value = TriggerGeneric.TargetType.class, names = {"CREATURE_CREATED", "CREATURE_PICKED_UP"})
    void actionsAfterRemoveFromMapStillRun(TriggerGeneric.TargetType event) throws Exception {
        CreatureTriggerControl control = tree(creature(), Map.of(
                1, PlayerBreachFixtures.condition(1, event, -1, 2, 255),
                -1, PlayerBreachFixtures.removeFromMap(-1, -2),
                -2, PlayerBreachFixtures.action(-2, 1, 0),
                2, PlayerBreachFixtures.condition(2, TriggerGeneric.TargetType.CREATURE_KILLED, -3, 0, 255),
                -3, PlayerBreachFixtures.action(-3, 0, 0)));
        control.update(1);
        pickedUp = true;
        control.update(1);
        control.update(1);

        assertTrue(dead);
        assertEquals(1, flags[1]);
        assertEquals(0, flags[0], "Removed isn't killed");
    }

    @Test
    void setObjectiveGivesAHeroTheObjective() throws Exception {
        List<String> calls = new ArrayList<>();

        setObjective(convertedTree(heroCreature(false, calls)));

        assertTrue(calls.contains("setObjective"));
    }

    @Test
    void setObjectiveIgnoresACreatureThatIsGone() throws Exception {

        // A dead or removed creature has no Owner component, asking for its owner would throw
        List<String> calls = new ArrayList<>();

        setObjective(convertedTree(heroCreature(true, calls)));

        assertFalse(calls.contains("setObjective"));
    }

    private static void setObjective(CreatureTriggerControl control) throws Exception {
        TriggerActionData action = new TriggerActionData(2);
        action.setUserData("playerId", (short) 0);
        action.setUserData("type", (short) 1);
        action.setUserData("actionPointId", 0);
        Method setObjective = CreatureTriggerControl.class.getDeclaredMethod("setObjective", TriggerActionData.class);
        setObjective.setAccessible(true);
        setObjective.invoke(control, action);
    }

    private static ICreatureController heroCreature(boolean dead, List<String> calls) {
        return proxy(ICreatureController.class, (method, args) -> switch (method.getName()) {
            case "isDead" ->
                dead;
            case "getOwnerId" ->
                dead ? failOwner() : Player.GOOD_PLAYER_ID;
            case "isImprisoned", "isUnconscious" ->
                false;
            case "getStateMachine" ->
                new DefaultStateMachine<>(); // Not at work
            case "setObjective", "setObjectiveTargetPlayerId", "setObjectiveTargetActionPointId" -> {
                calls.add(method.getName());
                yield null;
            }
            default ->
                fail(method);
        });
    }

    @Test
    void forceFirstPersonPossessesTheCreatureForItsOwnKeeper() throws Exception {
        assertEquals(List.of("2:true"), forceFirstPerson(null));
    }

    @Test
    void forceFirstPersonLeavesTheCreaturePossessedUntilNow() throws Exception {
        assertEquals(List.of("1:false", "2:true"), forceFirstPerson(new EntityId(1)));
    }

    /**
     * Forces first person on creature 2 of the other player. There is no player
     * service here, the local player isn't told to possess it.
     */
    private List<String> forceFirstPerson(EntityId possessed) throws Exception {
        List<String> calls = new ArrayList<>();
        ICreaturesController creatures = proxy(ICreaturesController.class, (method, args) -> switch (method.getName()) {
            case "getPossessedCreature" ->
                (short) args[0] == OTHER_PLAYER_ID ? possessed : fail(method);
            case "createController" ->
                possessable((EntityId) args[0], calls);
            default ->
                fail(method);
        });

        convertedTree(possessable(new EntityId(2), calls), creatures)
                .doAction(new TriggerActionData(2, null, TriggerAction.ActionType.FORCE_FIRST_PERSON));
        return calls;
    }

    private static ICreatureController possessable(EntityId entityId, List<String> calls) {
        return proxy(ICreatureController.class, (method, args) -> switch (method.getName()) {
            case "getEntityId" ->
                entityId;
            case "getOwnerId" ->
                OTHER_PLAYER_ID;
            case "setPossession" -> {
                calls.add(entityId.getId() + ":" + args[0]);
                yield null;
            }
            default ->
                fail(method);
        });
    }

    /**
     * A tree of "when Converted, add 1 to flag 1", bound to the creature
     */
    private CreatureTriggerControl convertedTree(ICreatureController creature) throws Exception {
        return convertedTree(creature, null);
    }

    private CreatureTriggerControl convertedTree(ICreatureController creature, ICreaturesController creatures) throws Exception {
        return tree(TriggerGeneric.TargetType.CREATURE_CONVERTED, creature, creatures);
    }

    private CreatureTriggerControl tree(TriggerGeneric.TargetType event, ICreatureController creature) throws Exception {
        return tree(event, creature, null);
    }

    private CreatureTriggerControl tree(TriggerGeneric.TargetType event, ICreatureController creature, ICreaturesController creatures) throws Exception {
        Map<Integer, Trigger> triggers = Map.of(
                1, PlayerBreachFixtures.condition(1, event, -1, 0, 255),
                -1, PlayerBreachFixtures.action(-1, 1, 0));
        return tree(creature, Map.of(
                1, PlayerBreachFixtures.condition(1, TriggerGeneric.TargetType.CREATURE_CONVERTED, -1, 0, 255),
                -1, PlayerBreachFixtures.action(-1, 1, 0)));
    }

    private CreatureTriggerControl tree(ICreatureController creature, Map<Integer, Trigger> triggers) throws Exception {
        IKwdFile kwdFile = proxy(IKwdFile.class, (method, args) -> method.getName().equals("getTriggers") ? triggers : fail(method));
        ILevelInfo levelInfo = proxy(ILevelInfo.class, (method, args) -> switch (method.getName()) {
            case "getLevelData" ->
                kwdFile;
            case "getFlag" ->
                flags[((Number) args[0]).intValue()];
            case "setFlag" -> {
                flags[((Number) args[0]).intValue()] = (int) args[1];
                yield null;
            }
            default ->
                fail(method);
        });
        IGameController game = proxy(IGameController.class, (method, args) -> null); // No player controllers
        CreatureTriggerControl control = new CreatureTriggerControl(game, levelInfo, null, null, creatures, 1, TRIGGER_PLAYER_ID, null, null, false);

        Method setThing = AbstractThingTriggerControl.class.getDeclaredMethod("setThing", Object.class);
        setThing.setAccessible(true);
        setThing.invoke(control, creature);
        return control;
    }

    private ICreatureController creature() {
        return proxy(ICreatureController.class, (method, args) -> switch (method.getName()) {
            case "isDead" ->
                dead;
            case "getOwnerId" ->
                dead ? failOwner() : ownerId;
            case "isPickedUp" ->
                pickedUp;
            case "removeFromMap" -> {
                dead = true;
                yield null;
            }
            default ->
                fail(method);
        });
    }

    private static short failOwner() {
        throw new NullPointerException("owner is null");
    }

    private static Object fail(Method method) {
        throw new UnsupportedOperationException(method.getName());
    }

    private interface Handler {

        Object handle(Method method, Object[] args);
    }

    @SuppressWarnings("unchecked")
    private static <T> T proxy(Class<T> type, Handler handler) {
        return (T) Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type},
                (proxy, method, args) -> handler.handle(method, args));
    }
}
