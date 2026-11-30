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

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import org.junit.jupiter.api.Test;
import toniarts.openkeeper.game.controller.IGameController;
import toniarts.openkeeper.game.controller.ILevelInfo;
import toniarts.openkeeper.game.controller.creature.ICreatureController;
import toniarts.openkeeper.game.trigger.AbstractThingTriggerControl;
import toniarts.openkeeper.game.trigger.TriggerActionData;
import toniarts.openkeeper.tools.convert.map.IKwdFile;
import toniarts.openkeeper.tools.convert.map.Player;
import toniarts.openkeeper.tools.convert.map.Trigger;
import toniarts.openkeeper.tools.convert.map.TriggerFixtures;
import toniarts.openkeeper.tools.convert.map.TriggerGeneric;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CreatureTriggerControlTest {

    private static final short TRIGGER_PLAYER_ID = 5;
    private static final short OTHER_PLAYER_ID = 3;

    @Test
    @SuppressWarnings("unchecked")
    void convertedEventHoldsForCreatureOfAnotherOwner() throws Exception {
        CreatureTriggerControl control = control();
        Field eventStates = CreatureTriggerControl.class.getDeclaredField("eventStates");
        eventStates.setAccessible(true);
        Predicate<ICreatureController> converted = ((Map<TriggerGeneric.TargetType, Predicate<ICreatureController>>) eventStates.get(control))
                .get(TriggerGeneric.TargetType.CREATURE_CONVERTED);

        assertTrue(converted.test(creature(false, OTHER_PLAYER_ID)));
        assertFalse(converted.test(creature(false, TRIGGER_PLAYER_ID)));
    }

    @Test
    void polledEventsIgnoreCreatureThatIsGone() throws Exception {

        // A dead creature has no Owner component, asking for its owner would throw
        pollEvents(control(), creature(true, (short) -1));
    }

    @Test
    void setObjectiveGivesAHeroTheObjective() throws Exception {
        List<String> calls = new ArrayList<>();

        setObjective(control(), heroCreature(false, calls));

        assertTrue(calls.contains("setObjective"));
    }

    @Test
    void setObjectiveIgnoresACreatureThatIsGone() throws Exception {

        // A dead or removed creature has no Owner component, asking for its owner would throw
        List<String> calls = new ArrayList<>();

        setObjective(control(), heroCreature(true, calls));

        assertFalse(calls.contains("setObjective"));
    }

    private static void setObjective(CreatureTriggerControl control, ICreatureController creature) throws Exception {
        Method setThing = AbstractThingTriggerControl.class.getDeclaredMethod("setThing", Object.class);
        setThing.setAccessible(true);
        setThing.invoke(control, creature);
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
            case "setObjective", "setObjectiveTargetPlayerId", "setObjectiveTargetActionPointId" -> {
                calls.add(method.getName());
                yield null;
            }
            default ->
                fail(method);
        });
    }

    private CreatureTriggerControl control() {
        Map<Integer, Trigger> triggers = Map.of(1, TriggerFixtures.generic(1, TriggerGeneric.TargetType.CREATURE_CONVERTED));
        IKwdFile kwdFile = proxy(IKwdFile.class, (method, args) -> method.getName().equals("getTriggers") ? triggers : fail(method));
        ILevelInfo levelInfo = proxy(ILevelInfo.class, (method, args) -> method.getName().equals("getLevelData") ? kwdFile : fail(method));
        IGameController gameController = proxy(IGameController.class, (method, args) -> null);
        return new CreatureTriggerControl(gameController, levelInfo, null, null, null, 1, TRIGGER_PLAYER_ID, null, null, false);
    }

    private static void pollEvents(CreatureTriggerControl control, ICreatureController creature) throws Exception {
        Method setThing = AbstractThingTriggerControl.class.getDeclaredMethod("setThing", Object.class);
        setThing.setAccessible(true);
        setThing.invoke(control, creature);
        Method pollEvents = CreatureTriggerControl.class.getDeclaredMethod("pollEvents");
        pollEvents.setAccessible(true);
        pollEvents.invoke(control);
    }

    private static ICreatureController creature(boolean dead, short ownerId) {
        return proxy(ICreatureController.class, (method, args) -> switch (method.getName()) {
            case "isDead" ->
                dead;
            case "getOwnerId" ->
                dead ? failOwner() : ownerId;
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
