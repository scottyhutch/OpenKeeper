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

import com.simsilica.es.Entity;
import com.simsilica.es.EntityData;
import com.simsilica.es.EntityId;
import com.simsilica.es.EntitySet;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import toniarts.openkeeper.game.component.CreatureAi;
import toniarts.openkeeper.game.component.Mana;
import toniarts.openkeeper.game.component.Navigation;
import toniarts.openkeeper.game.component.Opacity;
import toniarts.openkeeper.game.component.Owner;
import toniarts.openkeeper.game.component.PortalGem;
import toniarts.openkeeper.game.component.Position;
import toniarts.openkeeper.game.component.ReaperStamp;
import toniarts.openkeeper.game.component.Slapped;
import toniarts.openkeeper.game.component.SummonedReaper;
import toniarts.openkeeper.game.controller.ICreaturesController;
import toniarts.openkeeper.game.controller.IDoorsController;
import toniarts.openkeeper.game.controller.IGameTimer;
import toniarts.openkeeper.game.controller.IPlayerController;
import toniarts.openkeeper.game.controller.ReaperSummoner;
import toniarts.openkeeper.game.controller.creature.CreatureState;
import toniarts.openkeeper.game.controller.creature.ICreatureController;
import toniarts.openkeeper.game.event.GameEventService;
import toniarts.openkeeper.game.event.GameEventType;
import toniarts.openkeeper.game.navigation.INavigationService;
import toniarts.openkeeper.tools.convert.map.Creature;

/**
 * Keeps the summoned Horned Reapers. The keeper pays nothing for the first 50
 * seconds, after that the Reaper costs the mana drain every second. When the
 * keeper has less mana than that, the Reaper leaves. A Reaper summoned for a
 * set time leaves when the time is up, and costs nothing. A summoned Reaper
 * fades in over eight game ticks (DKII.EXE 0x4747E0). Slapping the Reaper
 * sends him back too, and so does running out of things to destroy. A leaving
 * Reaper stops what he is doing, and after six seconds takes eight more game
 * ticks to fade away (DKII.EXE 0x474CC0). A Reaper sent for the Portal Gem at
 * the end of the level makes his grand entrance near the gem and then only goes
 * for the gem.
 */
public final class SummonedReaperSystem implements IGameLogicUpdatable {

    /**
     * How long the Reaper is free of charge after he has been summoned
     */
    public static final double UPKEEP_DELAY_SECONDS = 50;

    /**
     * How long the leaving Reaper stands before he fades away
     */
    public static final double LEAVE_DURATION_SECONDS = 6;

    /**
     * What the opacity changes by on each game tick as the Reaper arrives or
     * leaves (DKII.EXE 0x4747E0, 0x474CC0), as a Reaper on the map vanishes to
     * go for the Portal Gem (0x473F80), and as he makes his entrance there
     * (0x4741D0)
     */
    private static final int FADE_STEP = 32;
    private static final int VANISH_STEP = 64;
    private static final int ENTRANCE_STEP = 16;

    /**
     * The seconds until a Reaper sent for the Portal Gem is out of sight, he
     * starts to vanish after half of them, and the game ticks he then waits for
     * his entrance (DKII.EXE 0x473F80, 0x474100)
     */
    private static final int VANISH_SECONDS = 2;
    private static final int ENTRANCE_DELAY_TICKS = 4;

    /**
     * The "Horny Birth Trail" as the Reaper starts to vanish (DKII.EXE
     * 0x473F80)
     */
    private static final int BIRTH_TRAIL_EFFECT_ID = 30;

    /**
     * How long the sound of a summoned Reaper's arrival takes. He has one voice
     * and the arrival is the most important, so his roar isn't heard until it
     * is over (DKII.EXE 0x608C20)
     */
    private static final double ARRIVAL_SOUND_SECONDS = 23.8;

    /**
     * How long the Reaper holds the Portal Gem before its beams go up (DKII.EXE
     * 0x4744F0)
     */
    public static final double GEM_PICK_UP_SECONDS = 13;

    /**
     * How long the level end waits for a Reaper who doesn't get to the Portal
     * Gem, because he can't find a way or is held up. DK II has no such limit,
     * its Reaper only looks for a way again on the next turn (DKII.EXE
     * 0x474430), so this is only a safety net for the player.
     */
    public static final double GEM_FETCH_LIMIT_SECONDS = 120;

    private static final double MANA_CHECK_INTERVAL_SECONDS = 1;

    /**
     * Takes the Reaper to the Portal Gem
     */
    @FunctionalInterface
    interface PortalGemFetch {

        /**
         * Lets the Reaper go for the Portal Gem and pick it up
         *
         * @param reaper the Reaper
         * @param gem the Portal Gem object
         */
        void fetchPortalGem(EntityId reaper, EntityId gem);

    }

    private final EntityData entityData;
    private final EntitySet reapers;
    private final Map<Short, IPlayerController> players;
    private final ICreaturesController creaturesController;
    private final IGameTimer gameTimer;
    private final int ticksPerSec;
    private final PortalGemFetch portalGemFetch;
    private final GameEventService gameEventService;

    public SummonedReaperSystem(EntityData entityData, Collection<IPlayerController> playerControllers,
            ICreaturesController creaturesController, IGameTimer gameTimer, int ticksPerSec, INavigationService navigationService,
            IEntityPositionLookup entityPositionLookup, IDoorsController doorsController,
            GameEventService gameEventService) {
        this(entityData, playerControllers, creaturesController, gameTimer, ticksPerSec,
                new ReaperGemWalk(entityData, creaturesController, doorsController, navigationService, entityPositionLookup), gameEventService);
    }

    SummonedReaperSystem(EntityData entityData, Collection<IPlayerController> playerControllers,
            ICreaturesController creaturesController, IGameTimer gameTimer, int ticksPerSec, PortalGemFetch portalGemFetch,
            GameEventService gameEventService) {
        this.entityData = entityData;
        this.creaturesController = creaturesController;
        this.gameTimer = gameTimer;
        this.ticksPerSec = ticksPerSec;
        this.gameEventService = gameEventService;
        players = HashMap.newHashMap(playerControllers.size());
        for (IPlayerController playerController : playerControllers) {
            players.put(playerController.getKeeper().getId(), playerController);
        }

        this.portalGemFetch = portalGemFetch;

        reapers = entityData.getEntities(SummonedReaper.class, Owner.class);
    }

    @Override
    public void processTick(float tpf) {
        reapers.applyChanges();

        double gameTime = gameTimer.getGameTime();
        for (Entity entity : reapers) {
            EntityId entityId = entity.getId();
            SummonedReaper summonedReaper = entity.get(SummonedReaper.class);
            short ownerId = entity.get(Owner.class).ownerId;

            if (summonedReaper.gem != null) {

                // Nothing can stop him now, he does it once he is on his feet
                CreatureAi creatureAi = entityData.getComponent(entityId, CreatureAi.class);
                if (creatureAi != null && !makeEntrance(entityId, summonedReaper, creatureAi, gameTime)) {
                    portalGemFetch.fetchPortalGem(entityId, summonedReaper.gem);
                    if (entityData.getComponent(entityId, PortalGem.class) != null) {
                        if (!summonedReaper.complete && summonedReaper.gemTime == SummonedReaper.NOT_YET) {
                            gameEventService.emit(GameEventType.REAPER_PICKED_UP_PORTAL_GEM, entityId);
                        }
                        setGemTime(entityId, summonedReaper, gameTime, summonedReaper.complete);
                        continue;
                    }
                }
                if (!summonedReaper.complete && isDoneWithGem(summonedReaper, gameTime)) {
                    setGemTime(entityId, summonedReaper, summonedReaper.gemTime, true);

                    // The gem's beams go up, once, if he got the gem (DKII.EXE 0x4744F0)
                    if (summonedReaper.gemTime != SummonedReaper.NOT_YET) {
                        gameEventService.emit(GameEventType.REAPER_GEM_TAKEN, entityId);
                    }
                }
            } else if (summonedReaper.isLeaving()) {
                int opacity = Opacity.OPAQUE - FADE_STEP * getTicksSince(summonedReaper.leaveTime + LEAVE_DURATION_SECONDS, gameTime);
                if (opacity <= 0) {
                    creaturesController.createController(entityId).remove();
                } else {
                    setOpacity(entityId, opacity);
                }
            } else if (isDismissed(entityId, ownerId, summonedReaper, gameTime) || hasNothingLeftToAttack(entityId)) {
                leave(entityId, summonedReaper, gameTime);
            } else if (entityData.getComponent(entityId, Opacity.class) != null) {
                setOpacity(entityId, FADE_STEP * getTicksSince(summonedReaper.summonTime, gameTime));
            }
        }
    }

    /**
     * The Reaper's entrance before he walks to the Portal Gem. One from the map
     * goes up in smoke and vanishes first, a new one is not to be seen yet.
     * Then he appears near the gem, makes his entrance and roars (DK II states
     * 0xE4 to 0xE7, 0x473F80, 0x474100, 0x4741D0 and 0x4743C0)
     *
     * @return {@code false} once he is ready to go
     */
    private boolean makeEntrance(EntityId entityId, SummonedReaper summonedReaper, CreatureAi creatureAi, double gameTime) {
        switch (creatureAi.getCreatureState()) {
            case REAPER_SENT -> {
                Opacity opacity = entityData.getComponent(entityId, Opacity.class);
                int ticks = getTicksSince(summonedReaper.sentTime, gameTime);
                int vanishTicks = VANISH_SECONDS * ticksPerSec;
                if (ticks > vanishTicks + ENTRANCE_DELAY_TICKS) {
                    gameEventService.emitEffect(ReaperSummoner.ENTRANCE_EFFECT_ID, summonedReaper.entrance, 0);
                    gameEventService.emit(GameEventType.REAPER_SUMMONED_FOR_PORTAL_GEM, entityId);
                    creaturesController.createController(entityId).getStateMachine().changeState(CreatureState.REAPER_ENTRANCE);
                } else if (ticks >= vanishTicks) {
                    setOpacity(entityId, 0);
                    entityData.setComponent(entityId, new Position(0, summonedReaper.entrance));
                } else if (ticks >= ticksPerSec && opacity == null) {
                    gameEventService.emitEffect(BIRTH_TRAIL_EFFECT_ID, entityData.getComponent(entityId, Position.class).position, 0);
                    entityData.setComponent(entityId, new Opacity(Opacity.OPAQUE));
                } else if (ticks > ticksPerSec) {
                    setOpacity(entityId, Math.min(opacity.opacity, Opacity.OPAQUE - VANISH_STEP * (ticks - ticksPerSec)));
                }
                return true;
            }
            case REAPER_ENTRANCE -> {
                ICreatureController creatureController = creaturesController.createController(entityId);
                if (creatureController.isStateTimeExceeded()) {
                    entityData.removeComponent(entityId, Opacity.class);
                    creatureController.getStateMachine().changeState(CreatureState.REAPER_ROAR);
                    gameEventService.emit(GameEventType.REAPER_ROARED, entityId);
                } else if (entityData.getComponent(entityId, Opacity.class) != null) {
                    setOpacity(entityId, ENTRANCE_STEP * getTicksSince(creatureAi.stateStartTime, gameTime));
                }
                return true;
            }
            case REAPER_ROAR -> {
                return true;
            }
            default -> {
                return false;
            }
        }
    }

    /**
     * The whole game ticks since a time, 0 before it
     */
    private int getTicksSince(double time, double gameTime) {

        // The game time is a sum of ticks, a tiny bit off
        return Math.max(0, (int) ((gameTime - time) * ticksPerSec + 0.01));
    }

    /**
     * Lets the creature fade, it is all there without the component
     */
    private void setOpacity(EntityId entityId, int opacity) {
        if (opacity >= Opacity.OPAQUE) {
            entityData.removeComponent(entityId, Opacity.class);
        } else {
            entityData.setComponent(entityId, new Opacity(Math.max(0, opacity)));
        }
    }

    /**
     * The Reaper hunts by its own creature states, and ends up in the leaving
     * state when it finds nothing it can reach
     */
    private boolean hasNothingLeftToAttack(EntityId entityId) {
        CreatureAi creatureAi = entityData.getComponent(entityId, CreatureAi.class);
        return creatureAi != null && creatureAi.getCreatureState() == CreatureState.REAPER_LEAVE;
    }

    private boolean isDismissed(EntityId entityId, short ownerId, SummonedReaper summonedReaper, double gameTime) {

        // A slap sends him back
        Slapped slapped = entityData.getComponent(entityId, Slapped.class);
        if (slapped != null && slapped.startTime >= summonedReaper.summonTime) {
            return true;
        }

        if (summonedReaper.lifetime > 0) {
            return gameTime >= summonedReaper.summonTime + summonedReaper.lifetime;
        }
        if (summonedReaper.manaDrain > 0 && gameTime >= summonedReaper.summonTime + UPKEEP_DELAY_SECONDS) {
            return !payUpkeep(entityId, ownerId, summonedReaper, gameTime);
        }

        return false;
    }

    /**
     * Charges the upkeep
     *
     * @return {@code false} if the keeper can't pay
     */
    private boolean payUpkeep(EntityId entityId, short ownerId, SummonedReaper summonedReaper, double gameTime) {
        if (!summonedReaper.isPaying()) {
            addManaGeneration(entityId, -summonedReaper.manaDrain);
            setSummonedReaper(entityId, summonedReaper, gameTime, summonedReaper.leaveTime);
            return true;
        }
        if (gameTime - summonedReaper.manaCheckTime < MANA_CHECK_INTERVAL_SECONDS) {
            return true;
        }

        // The drain is already in the mana loss, he leaves if the keeper couldn't pay another second
        IPlayerController player = players.get(ownerId);
        if (player == null || player.getManaControl().getMana() < summonedReaper.manaDrain) {
            return false;
        }
        setSummonedReaper(entityId, summonedReaper, gameTime, summonedReaper.leaveTime);
        return true;
    }

    private void leave(EntityId entityId, SummonedReaper summonedReaper, double gameTime) {
        if (summonedReaper.isPaying()) {
            addManaGeneration(entityId, summonedReaper.manaDrain);
        }
        setSummonedReaper(entityId, summonedReaper, SummonedReaper.NOT_YET, gameTime);

        // He's done, nothing more to do or go to. He roars once as he starts to leave, in a cloud of smoke (DK II
        // 0x474CC0)
        entityData.removeComponent(entityId, Opacity.class);
        Position position = entityData.getComponent(entityId, Position.class);
        if (position != null) {
            gameEventService.emitEffect(ReaperSummoner.SMOKE_EFFECT_ID, position.position, 0);
        }
        if (gameTime >= summonedReaper.summonTime + ARRIVAL_SOUND_SECONDS) {
            gameEventService.emit(GameEventType.REAPER_ROARED, entityId);
        }
        ICreatureController creatureController = creaturesController.createController(entityId);
        creatureController.unassingCurrentTask();
        creatureController.playAnimation(Creature.AnimationType.ROAR);
        entityData.removeComponent(entityId, ReaperStamp.class);
        entityData.removeComponent(entityId, CreatureAi.class);
        entityData.removeComponent(entityId, Navigation.class);
    }

    private void setSummonedReaper(EntityId entityId, SummonedReaper summonedReaper, double manaCheckTime, double leaveTime) {
        entityData.setComponent(entityId, new SummonedReaper(summonedReaper.summonTime, summonedReaper.lifetime,
                summonedReaper.manaDrain, manaCheckTime, leaveTime));
    }

    private void setGemTime(EntityId entityId, SummonedReaper old, double gemTime, boolean complete) {
        SummonedReaper summonedReaper = new SummonedReaper(old.summonTime, old.lifetime, old.manaDrain,
                old.manaCheckTime, old.leaveTime);
        summonedReaper.gem = old.gem;
        summonedReaper.sentTime = old.sentTime;
        summonedReaper.gemTime = gemTime;
        summonedReaper.complete = complete;
        entityData.setComponent(entityId, summonedReaper);
    }

    /**
     * The gem's beams go up 13 seconds after the pick-up. A Reaper who hasn't
     * picked it up is given up on after {@link #GEM_FETCH_LIMIT_SECONDS}.
     */
    private static boolean isDoneWithGem(SummonedReaper summonedReaper, double gameTime) {
        if (summonedReaper.gemTime != SummonedReaper.NOT_YET) {
            return gameTime >= summonedReaper.gemTime + GEM_PICK_UP_SECONDS;
        }
        return gameTime >= summonedReaper.sentTime + GEM_FETCH_LIMIT_SECONDS;
    }

    private void addManaGeneration(EntityId entityId, int amount) {
        Mana mana = entityData.getComponent(entityId, Mana.class);
        int manaGeneration = (mana != null ? mana.manaGeneration : 0) + amount;
        if (manaGeneration == 0) {
            entityData.removeComponent(entityId, Mana.class);
        } else {
            entityData.setComponent(entityId, new Mana(manaGeneration));
        }
    }

    @Override
    public void start() {

    }

    @Override
    public void stop() {
        reapers.release();
    }

}
