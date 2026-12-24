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

import com.badlogic.gdx.ai.fsm.DefaultStateMachine;
import com.badlogic.gdx.ai.fsm.StateMachine;
import com.simsilica.es.EntityData;
import com.simsilica.es.EntityId;
import com.simsilica.es.base.DefaultEntityData;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import toniarts.openkeeper.game.component.CreatureAi;
import toniarts.openkeeper.game.component.Mana;
import toniarts.openkeeper.game.component.Opacity;
import toniarts.openkeeper.game.component.Owner;
import toniarts.openkeeper.game.component.PortalGem;
import toniarts.openkeeper.game.component.Position;
import toniarts.openkeeper.game.component.Slapped;
import toniarts.openkeeper.game.component.SummonedReaper;
import toniarts.openkeeper.game.controller.ICreaturesController;
import toniarts.openkeeper.game.controller.IPlayerController;
import toniarts.openkeeper.game.controller.creature.CreatureState;
import toniarts.openkeeper.game.controller.creature.ICreatureController;
import toniarts.openkeeper.game.controller.player.PlayerManaControl;
import toniarts.openkeeper.game.controller.player.PlayerManaFixtures;
import toniarts.openkeeper.game.data.Keeper;
import toniarts.openkeeper.game.event.GameEventService;
import toniarts.openkeeper.game.event.GameEventType;
import toniarts.openkeeper.tools.convert.map.Creature;
import toniarts.openkeeper.utils.WorldUtils;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SummonedReaperSystemTest {

    private static final short PLAYER_ID = 3;
    private static final int MANA_DRAIN = 2000;

    private final EntityData entityData = new DefaultEntityData();
    private final Keeper keeper = new Keeper(false, PLAYER_ID);
    private final PlayerManaControl manaControl;
    private final List<EntityId> removedCreatures = new ArrayList<>();
    private final List<Creature.AnimationType> playedAnimations = new ArrayList<>();
    private final List<EntityId> fetchedGems = new ArrayList<>();
    private final List<EntityId> gemsTaken = new ArrayList<>();
    private final List<EntityId> emitters = new ArrayList<>();
    private final List<EntityId> arrivals = new ArrayList<>();
    private final List<EntityId> roarers = new ArrayList<>();
    private final List<Integer> effects = new ArrayList<>();
    private final StateMachine<ICreatureController, CreatureState> stateMachine = new DefaultStateMachine<>();
    private boolean stateTimeExceeded;
    private boolean gemReached;
    private double now = 0;

    SummonedReaperSystemTest() {
        manaControl = PlayerManaFixtures.manaControl(entityData, keeper, 1000);
    }

    @Test
    void keeperPaysNothingForTheFirstFiftySeconds() {
        EntityId reaper = addReaper(0, MANA_DRAIN);
        SummonedReaperSystem system = system();

        tickAt(system, 49.9);

        assertNull(entityData.getComponent(reaper, Mana.class));
    }

    @Test
    void reaperDrainsManaOnceTheFiftySecondsAreUp() {
        setMana(100000);
        EntityId reaper = addReaper(0, MANA_DRAIN);
        SummonedReaperSystem system = system();

        tickAt(system, 50);

        assertEquals(-MANA_DRAIN, entityData.getComponent(reaper, Mana.class).manaGeneration);
    }

    @Test
    void reaperStaysWhileTheKeeperCanPay() {
        setMana(MANA_DRAIN);
        EntityId reaper = addReaper(0, MANA_DRAIN);
        SummonedReaperSystem system = system();

        tickAt(system, 50);
        tickAt(system, 51);
        tickAt(system, 52);

        assertFalse(isLeaving(reaper));
    }

    @Test
    void reaperLeavesWhenTheKeeperRunsOutOfMana() {
        setMana(MANA_DRAIN - 1);
        EntityId reaper = addReaper(0, MANA_DRAIN);
        SummonedReaperSystem system = system();

        tickAt(system, 50);
        assertFalse(isLeaving(reaper));
        tickAt(system, 51);

        assertTrue(isLeaving(reaper));

        // He roars once as he starts to leave (DK II 0x474CC0)
        assertEquals(List.of(Creature.AnimationType.ROAR), playedAnimations);

        // He doesn't cost anything on his way out, and he doesn't do anything anymore
        assertNull(entityData.getComponent(reaper, Mana.class));
        assertNull(entityData.getComponent(reaper, CreatureAi.class));
        assertTrue(removedCreatures.isEmpty());
    }

    @Test
    void leavingReaperIsGoneAfterSixSecondsAndTheEightTicksOfItsFade() {
        setMana(0);
        EntityId reaper = addReaper(0, MANA_DRAIN);
        SummonedReaperSystem system = system();
        tickAt(system, 50);
        tickAt(system, 51);

        // The ticks here are a quarter of a second
        tickAt(system, 58.9);
        assertTrue(removedCreatures.isEmpty());
        tickAt(system, 59);

        assertEquals(List.of(reaper), removedCreatures);
    }

    @Test
    void aSlowTickDoesNotHoldBackTheFade() {
        setMana(0);
        EntityId reaper = addReaper(0, MANA_DRAIN);
        SummonedReaperSystem system = system();
        tickAt(system, 50);
        tickAt(system, 51);

        // The fade is eight of the level's ticks, however long the loop took this time
        now = 59;
        system.processTick(1f);

        assertEquals(List.of(reaper), removedCreatures);
    }

    @Test
    void leavingReaperGivesBackTheOtherManaFlow() {
        setMana(0);
        EntityId reaper = addReaper(0, MANA_DRAIN);
        entityData.setComponent(reaper, new Mana(5));
        SummonedReaperSystem system = system();

        tickAt(system, 50);
        assertEquals(5 - MANA_DRAIN, entityData.getComponent(reaper, Mana.class).manaGeneration);
        tickAt(system, 51);

        assertEquals(5, entityData.getComponent(reaper, Mana.class).manaGeneration);
    }

    @Test
    void oneShotReaperLeavesWhenItsTimeIsUp() {
        EntityId reaper = addReaper(99, 0);
        SummonedReaperSystem system = system();

        tickAt(system, 98.9);
        assertFalse(isLeaving(reaper));
        tickAt(system, 99);

        assertTrue(isLeaving(reaper));
        assertNull(entityData.getComponent(reaper, Mana.class));
    }

    @Test
    void reaperStaysWhileItHunts() {
        EntityId reaper = addReaper(0, MANA_DRAIN);
        entityData.setComponent(reaper, new CreatureAi(now, CreatureState.REAPER_HUNT, (short) 27));

        tickAt(system(), 1);

        assertFalse(isLeaving(reaper));
        assertNotNull(entityData.getComponent(reaper, CreatureAi.class));
    }

    @Test
    void reaperLeavesWhenItsStateSaysThereIsNothingLeft() {
        EntityId reaper = addReaper(0, MANA_DRAIN);
        entityData.setComponent(reaper, new CreatureAi(now, CreatureState.REAPER_LEAVE, (short) 27));

        tickAt(system(), 1);

        assertTrue(isLeaving(reaper));
        assertNull(entityData.getComponent(reaper, CreatureAi.class));
    }

    @Test
    void slappingSendsTheReaperBack() {
        EntityId reaper = addReaper(0, MANA_DRAIN);
        SummonedReaperSystem system = system();
        tickAt(system, 5);
        entityData.setComponent(reaper, new Slapped(5));

        tickAt(system, 5.25);

        assertTrue(isLeaving(reaper));
        assertNull(entityData.getComponent(reaper, CreatureAi.class));
    }

    @Test
    void fallingReaperStays() {
        EntityId reaper = addReaper(0, MANA_DRAIN);
        entityData.removeComponent(reaper, CreatureAi.class);

        tickAt(system(), 1);

        assertFalse(isLeaving(reaper));
    }

    @Test
    void reaperFetchingThePortalGemOnlyGoesForTheGem() {
        setMana(0);
        EntityId reaper = addReaper(0, MANA_DRAIN);
        EntityId gem = entityData.createEntity();
        SummonedReaper summonedReaper = entityData.getComponent(reaper, SummonedReaper.class);
        summonedReaper.gem = gem;
        entityData.setComponent(reaper, summonedReaper);
        entityData.setComponent(reaper, new Slapped(0));
        SummonedReaperSystem system = system();

        tickAt(system, 50);
        tickAt(system, 51);

        // No upkeep, no slap and no other plans can stop him now
        assertFalse(isLeaving(reaper));
        assertNull(entityData.getComponent(reaper, Mana.class));
        assertEquals(List.of(gem, gem), fetchedGems);
    }

    @Test
    void reaperHoldsThePortalGemThirteenSecondsBeforeHeIsComplete() {
        EntityId reaper = addReaper(0, MANA_DRAIN);
        SummonedReaper summonedReaper = entityData.getComponent(reaper, SummonedReaper.class);
        summonedReaper.gem = entityData.createEntity();
        entityData.setComponent(reaper, summonedReaper);
        SummonedReaperSystem system = system();
        tickAt(system, 10);
        gemReached = true;
        tickAt(system, 20);
        assertEquals(20, entityData.getComponent(reaper, SummonedReaper.class).gemTime);

        tickAt(system, 32.75);
        assertFalse(entityData.getComponent(reaper, SummonedReaper.class).complete);
        tickAt(system, 33);
        assertTrue(entityData.getComponent(reaper, SummonedReaper.class).complete);
        assertEquals(20, entityData.getComponent(reaper, SummonedReaper.class).gemTime);
    }

    @Test
    void gemBeamsGoUpThirteenSecondsAfterTheReaperPickedUpTheGem() {
        EntityId reaper = addReaper(0, MANA_DRAIN);
        SummonedReaper summonedReaper = entityData.getComponent(reaper, SummonedReaper.class);
        summonedReaper.gem = entityData.createEntity();
        entityData.setComponent(reaper, summonedReaper);
        SummonedReaperSystem system = system();
        tickAt(system, 10);
        gemReached = true;
        tickAt(system, 20);

        tickAt(system, 32.75);
        assertTrue(gemsTaken.isEmpty());
        tickAt(system, 33);
        tickAt(system, 33.25);

        // Once
        assertEquals(List.of(reaper), gemsTaken);
        assertTrue(entityData.getComponent(reaper, SummonedReaper.class).complete);
    }

    @Test
    void reaperWhoDoesNotKnowTheWayToTheGemJustStandsThere() {
        EntityId reaper = addReaperAfterTheGem();
        SummonedReaperSystem system = new SummonedReaperSystem(entityData, List.of(playerController()), creaturesController(), () -> now, 4,
                (reaperId, gemId) -> {
                }, gameEventService());

        tickAt(system, 10);
        tickAt(system, 20);

        SummonedReaper summonedReaper = entityData.getComponent(reaper, SummonedReaper.class);
        assertNull(entityData.getComponent(reaper, PortalGem.class));
        assertEquals(SummonedReaper.NOT_YET, summonedReaper.gemTime);
        assertFalse(summonedReaper.complete);
    }

    @Test
    void reaperOnTheGemTileTakesTheGemAndThenHoldsItThirteenSeconds() {
        EntityId reaper = addReaperAfterTheGem();
        EntityId gem = entityData.getComponent(reaper, SummonedReaper.class).gem;
        entityData.setComponent(gem, new Position(0, WorldUtils.pointToVector3f(5, 5)));
        entityData.setComponent(reaper, new Position(0, WorldUtils.pointToVector3f(5, 5)));
        SummonedReaperSystem system = new SummonedReaperSystem(entityData, List.of(playerController()), creaturesController(), () -> now, 4,
                null, entityPositionLookup(), null, gameEventService());

        tickAt(system, 10);

        assertNotNull(entityData.getComponent(reaper, PortalGem.class));
        assertEquals(List.of(reaper), emitters);
        assertNull(entityData.getComponent(gem, Position.class));
        assertEquals(10, entityData.getComponent(reaper, SummonedReaper.class).gemTime);
        assertFalse(entityData.getComponent(reaper, SummonedReaper.class).complete);

        tickAt(system, 23);
        assertEquals(List.of(reaper), emitters);

        assertTrue(entityData.getComponent(reaper, SummonedReaper.class).complete);
    }

    @Test
    void reaperWhoNeverReachesTheGemIsGivenUpOnSomeDay() {
        EntityId reaper = addReaperAfterTheGem();
        SummonedReaperSystem system = system();

        for (int time = 0; time <= 3600; time++) {
            tickAt(system, time);
        }

        assertTrue(entityData.getComponent(reaper, SummonedReaper.class).complete);
    }

    @Test
    void reaperWhoDoesNotGetToTheGemIsGivenUpOnAtTheLimitAfterHeWasSent() {
        EntityId reaper = addReaperAfterTheGem();
        SummonedReaper summonedReaper = entityData.getComponent(reaper, SummonedReaper.class);
        summonedReaper.sentTime = 100;
        entityData.setComponent(reaper, summonedReaper);
        SummonedReaperSystem system = system();

        tickAt(system, 100 + SummonedReaperSystem.GEM_FETCH_LIMIT_SECONDS - 0.25);
        assertFalse(entityData.getComponent(reaper, SummonedReaper.class).complete);

        tickAt(system, 100 + SummonedReaperSystem.GEM_FETCH_LIMIT_SECONDS);
        assertTrue(emitters.isEmpty());
        assertTrue(entityData.getComponent(reaper, SummonedReaper.class).complete);
        assertEquals(SummonedReaper.NOT_YET, entityData.getComponent(reaper, SummonedReaper.class).gemTime);
    }

    @Test
    void reaperWithoutAiOnTheWayIsGivenUpOnToo() {
        EntityId reaper = addReaperAfterTheGem();
        entityData.removeComponent(reaper, CreatureAi.class);
        SummonedReaperSystem system = system();

        tickAt(system, SummonedReaperSystem.GEM_FETCH_LIMIT_SECONDS);

        assertTrue(fetchedGems.isEmpty());
        assertTrue(entityData.getComponent(reaper, SummonedReaper.class).complete);
    }

    @Test
    void gemPickedUpAfterTheReaperWasGivenUpOnDoesNotHoldTheLevelAgain() {
        EntityId reaper = addReaperAfterTheGem();
        SummonedReaperSystem system = system();
        tickAt(system, SummonedReaperSystem.GEM_FETCH_LIMIT_SECONDS);

        gemReached = true;
        tickAt(system, SummonedReaperSystem.GEM_FETCH_LIMIT_SECONDS + 1);

        SummonedReaper summonedReaper = entityData.getComponent(reaper, SummonedReaper.class);
        assertTrue(emitters.isEmpty());
        assertEquals(SummonedReaperSystem.GEM_FETCH_LIMIT_SECONDS + 1, summonedReaper.gemTime);
        assertTrue(summonedReaper.complete);
    }

    @Test
    void summonedReaperFadesInOverEightTicks() {
        EntityId reaper = addReaper(0, MANA_DRAIN);
        entityData.setComponent(reaper, new Opacity(0));
        SummonedReaperSystem system = system();

        assertEquals(List.of(0, 32, 64, 96, 128, 160, 192, 224, 255), opacities(system, reaper, 0, 9));
    }

    @Test
    void leavingReaperGoesInSmokeAndFadesAfterSixSeconds() {
        EntityId reaper = addReaper(99, 0);
        entityData.setComponent(reaper, new Position(0, WorldUtils.pointToVector3f(5, 5)));
        SummonedReaperSystem system = system();
        tickAt(system, 99);

        assertEquals(List.of(122), effects);
        assertEquals(List.of(reaper), roarers);
        assertEquals(List.of(255, 223, 191, 159, 127, 95, 63, 31), opacities(system, reaper, 105, 8));
        tickAt(system, 107);
        assertEquals(List.of(reaper), removedCreatures);
    }

    @Test
    void reaperThatLeavesAtOnceIsNotHeardOverTheSoundOfHisArrival() {
        EntityId reaper = addReaper(0, MANA_DRAIN);
        SummonedReaperSystem system = system();
        entityData.setComponent(reaper, new Slapped(5));

        tickAt(system, 5.25);

        assertTrue(isLeaving(reaper));
        assertEquals(List.of(Creature.AnimationType.ROAR), playedAnimations);
        assertTrue(roarers.isEmpty());
    }

    @Test
    void reaperOfTheMapVanishesAndMakesHisEntranceNearTheGem() {
        EntityId reaper = addReaperSentToTheGem();
        SummonedReaperSystem system = system();

        // Four ticks a second: he starts to vanish after one second, and after two he is where he will appear
        assertEquals(List.of(255, 255, 255, 255, 255, 191, 127, 63), opacities(system, reaper, 0, 8));
        assertEquals(List.of(30), effects);
        assertEquals(WorldUtils.pointToVector3f(1, 1), entityData.getComponent(reaper, Position.class).position);
        assertEquals(List.of(0, 0, 0, 0, 0), opacities(system, reaper, 2, 5));
        assertEquals(WorldUtils.pointToVector3f(5, 5), entityData.getComponent(reaper, Position.class).position);
        assertEquals(CreatureState.REAPER_SENT, stateMachine.getCurrentState());

        tickAt(system, 3.25);
        assertEquals(CreatureState.REAPER_ENTRANCE, stateMachine.getCurrentState());
        assertEquals(List.of(30, 126), effects);
        assertEquals(List.of(reaper), arrivals);
        entityData.setComponent(reaper, new CreatureAi(now, CreatureState.REAPER_ENTRANCE, (short) 27));
        assertEquals(List.of(16, 32, 48), opacities(system, reaper, 3.5, 3));

        // All there when his entrance is over, and he roars before he goes
        stateTimeExceeded = true;
        tickAt(system, 9);
        assertNull(entityData.getComponent(reaper, Opacity.class));
        assertEquals(CreatureState.REAPER_ROAR, stateMachine.getCurrentState());
        assertEquals(List.of(reaper), roarers);
        entityData.setComponent(reaper, new CreatureAi(now, CreatureState.REAPER_ROAR, (short) 27));
        tickAt(system, 9.25);
        assertTrue(fetchedGems.isEmpty());

        entityData.setComponent(reaper, new CreatureAi(now, CreatureState.REAPER_HUNT, (short) 27));
        tickAt(system, 9.5);
        assertEquals(1, fetchedGems.size());
    }

    @Test
    void newReaperStaysUnseenUntilHisEntrance() {
        EntityId reaper = addReaperSentToTheGem();
        entityData.setComponent(reaper, new Opacity(0));
        SummonedReaperSystem system = system();

        for (int opacity : opacities(system, reaper, 0, 13)) {
            assertEquals(0, opacity);
        }
        assertTrue(effects.isEmpty());

        tickAt(system, 3.25);
        assertEquals(List.of(126), effects);
        assertEquals(CreatureState.REAPER_ENTRANCE, stateMachine.getCurrentState());
    }

    private EntityId addReaperSentToTheGem() {
        EntityId reaper = addReaperAfterTheGem();
        SummonedReaper summonedReaper = entityData.getComponent(reaper, SummonedReaper.class);
        summonedReaper.entrance = WorldUtils.pointToVector3f(5, 5);
        entityData.setComponent(reaper, summonedReaper);
        entityData.setComponent(reaper, new CreatureAi(now, CreatureState.REAPER_SENT, (short) 27));
        stateMachine.changeState(CreatureState.REAPER_SENT);
        return reaper;
    }

    /**
     * Runs ticks of a quarter of a second and tells the opacity after each
     */
    private List<Integer> opacities(SummonedReaperSystem system, EntityId reaper, double from, int ticks) {
        List<Integer> result = new ArrayList<>();
        for (int i = 0; i < ticks; i++) {
            tickAt(system, from + i * 0.25);
            Opacity opacity = entityData.getComponent(reaper, Opacity.class);
            result.add(opacity != null ? opacity.opacity : Opacity.OPAQUE);
        }
        return result;
    }

    private EntityId addReaperAfterTheGem() {
        EntityId reaper = addReaper(0, MANA_DRAIN);
        SummonedReaper summonedReaper = entityData.getComponent(reaper, SummonedReaper.class);
        summonedReaper.gem = entityData.createEntity();
        entityData.setComponent(reaper, summonedReaper);
        entityData.setComponent(reaper, new Position(0, WorldUtils.pointToVector3f(1, 1)));
        return reaper;
    }

    private static IEntityPositionLookup entityPositionLookup() {
        return (IEntityPositionLookup) Proxy.newProxyInstance(IEntityPositionLookup.class.getClassLoader(),
                new Class<?>[]{IEntityPositionLookup.class}, (proxy, method, args) -> {
                    if (!method.getName().equals("getEntitiesInLocation")) {
                        throw new UnsupportedOperationException(method.getName());
                    }
                    return List.of();
                });
    }

    private IPlayerController playerController() {
        return (IPlayerController) Proxy.newProxyInstance(IPlayerController.class.getClassLoader(),
                new Class<?>[]{IPlayerController.class}, (proxy, method, args) -> {
                    return switch (method.getName()) {
                        case "getKeeper" -> keeper;
                        case "getManaControl" -> manaControl;
                        default -> throw new UnsupportedOperationException(method.getName());
                    };
                });
    }

    private void setMana(int mana) {
        manaControl.addMana(mana - manaControl.getMana());
    }

    private boolean isLeaving(EntityId reaper) {
        SummonedReaper summonedReaper = entityData.getComponent(reaper, SummonedReaper.class);
        assertNotNull(summonedReaper);
        return summonedReaper.isLeaving();
    }

    private EntityId addReaper(double lifetime, int manaDrain) {
        EntityId reaper = entityData.createEntity();
        entityData.setComponent(reaper, new Owner(PLAYER_ID, PLAYER_ID));
        entityData.setComponent(reaper, new CreatureAi(now, CreatureState.IDLE, (short) 27));
        entityData.setComponent(reaper, new SummonedReaper(now, lifetime, manaDrain));
        return reaper;
    }

    private void tickAt(SummonedReaperSystem system, double time) {
        now = time;
        system.processTick(0.25f);
    }

    private SummonedReaperSystem system() {
        IPlayerController playerController = (IPlayerController) Proxy.newProxyInstance(IPlayerController.class.getClassLoader(),
                new Class<?>[]{IPlayerController.class}, (proxy, method, args) -> {
                    return switch (method.getName()) {
                        case "getKeeper" -> keeper;
                        case "getManaControl" -> manaControl;
                        default -> throw new UnsupportedOperationException(method.getName());
                    };
                });
        return new SummonedReaperSystem(entityData, List.of(playerController), creaturesController(), () -> now, 4,
                (reaper, gem) -> {
                    fetchedGems.add(gem);
                    if (gemReached) {
                        entityData.setComponent(reaper, new PortalGem());
                        entityData.removeComponent(reaper, CreatureAi.class);
                    }
                }, gameEventService());
    }

    private GameEventService gameEventService() {
        return (GameEventService) Proxy.newProxyInstance(GameEventService.class.getClassLoader(),
                new Class<?>[]{GameEventService.class}, (proxy, method, args) -> {
                    if (method.getName().equals("emitEffect")) {
                        effects.add((Integer) args[0]);
                        return null;
                    }
                    if (method.getName().equals("emit") && args[0] == GameEventType.REAPER_ROARED) {
                        roarers.add((EntityId) args[1]);
                        return null;
                    }
                    if (method.getName().equals("emit") && args[0] == GameEventType.REAPER_SUMMONED_FOR_PORTAL_GEM) {
                        arrivals.add((EntityId) args[1]);
                        return null;
                    }
                    if (method.getName().equals("emit") && args[0] == GameEventType.REAPER_PICKED_UP_PORTAL_GEM) {
                        emitters.add((EntityId) args[1]);
                        return null;
                    }
                    if (!method.getName().equals("emit") || args[0] != GameEventType.REAPER_GEM_TAKEN) {
                        throw new UnsupportedOperationException(method.getName());
                    }
                    gemsTaken.add((EntityId) args[1]);
                    return null;
                });
    }

    private ICreaturesController creaturesController() {
        return (ICreaturesController) Proxy.newProxyInstance(ICreaturesController.class.getClassLoader(),
                new Class<?>[]{ICreaturesController.class}, (proxy, method, args) -> {
                    if (!method.getName().equals("createController")) {
                        throw new UnsupportedOperationException(method.getName());
                    }
                    EntityId entityId = (EntityId) args[0];
                    return creatureController(entityId);
                });
    }

    private ICreatureController creatureController(EntityId entityId) {
        return (ICreatureController) Proxy.newProxyInstance(ICreatureController.class.getClassLoader(),
                new Class<?>[]{ICreatureController.class}, (proxy, method, args) -> switch (method.getName()) {
                    case "remove" -> {
                        removedCreatures.add(entityId);
                        entityData.removeEntity(entityId);
                        yield null;
                    }
                    case "unassingCurrentTask", "stopCreature" -> null;
                    case "getStateMachine" -> stateMachine;
                    case "isStateTimeExceeded" -> stateTimeExceeded;
                    case "playAnimation" -> {
                        playedAnimations.add((Creature.AnimationType) args[0]);
                        yield null;
                    }
                    default -> throw new UnsupportedOperationException(method.getName());
                });
    }

}
