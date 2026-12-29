/*
 * Copyright (C) 2014-2018 OpenKeeper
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

import com.jme3.math.FastMath;
import com.jme3.math.Vector2f;
import com.jme3.util.SafeArrayList;
import com.simsilica.es.Entity;
import com.simsilica.es.EntityData;
import com.simsilica.es.EntityId;
import com.simsilica.es.EntitySet;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.Set;
import toniarts.openkeeper.game.component.Casino;
import toniarts.openkeeper.game.component.CombatPitSpectator;
import toniarts.openkeeper.game.component.CreatureAi;
import toniarts.openkeeper.game.component.CreatureComponent;
import toniarts.openkeeper.game.component.CreatureFall;
import toniarts.openkeeper.game.component.CreatureMeleeAttack;
import toniarts.openkeeper.game.component.CreatureTortured;
import toniarts.openkeeper.game.component.CreatureViewState;
import toniarts.openkeeper.game.component.Damage;
import toniarts.openkeeper.game.component.Death;
import toniarts.openkeeper.game.component.Drunk;
import toniarts.openkeeper.game.component.FoodHunt;
import toniarts.openkeeper.game.component.Frozen;
import toniarts.openkeeper.game.component.Health;
import toniarts.openkeeper.game.component.IdleAnimation;
import toniarts.openkeeper.game.component.Navigation;
import toniarts.openkeeper.game.component.Mobile;
import toniarts.openkeeper.game.component.HauledBy;
import toniarts.openkeeper.game.component.ObjectComponent;
import toniarts.openkeeper.game.component.PortalGem;
import toniarts.openkeeper.game.component.Position;
import toniarts.openkeeper.game.component.Possessed;
import toniarts.openkeeper.game.component.PossessedAbility;
import toniarts.openkeeper.game.component.PossessedMovement;
import toniarts.openkeeper.game.component.ReaperStamp;
import toniarts.openkeeper.game.component.SummonedReaper;
import toniarts.openkeeper.game.component.TaskComponent;
import toniarts.openkeeper.game.component.Teleport;
import toniarts.openkeeper.game.component.Unconscious;
import toniarts.openkeeper.game.controller.IMapController;
import toniarts.openkeeper.game.controller.creature.CreatureState;
import toniarts.openkeeper.game.controller.room.IRoomController;
import static toniarts.openkeeper.game.controller.creature.CreatureState.MELEE_ATTACK;
import toniarts.openkeeper.game.task.TaskType;
import static toniarts.openkeeper.game.task.TaskType.TRAIN;
import toniarts.openkeeper.tools.convert.map.ArtResource;
import toniarts.openkeeper.tools.convert.map.Creature;
import toniarts.openkeeper.tools.convert.map.WorkerAnimationType;
import toniarts.openkeeper.tools.convert.map.IKwdFile;
import toniarts.openkeeper.utils.GameTimeCounter;

/**
 * Handles creature animation states. These are based on the creature states and such. I'm not entirely sure
 * is this the way this would work but hey...
 *
 * @author Toni Helenius <helenius.toni@gmail.com>
 */
public final class CreatureViewSystem extends GameTimeCounter {

    static final short ELECTRIC_CHAIR_OBJECT_ID = 61;
    /**
     * DK II electrocutes the victim on the chair for 3 seconds, then lets it
     * sit for 3 seconds
     */
    private static final double ELECTROCUTION_TIME = 3;

    /**
     * How many times a gambler plays an animation before it picks the next
     */
    public static final int GAMBLE_PLAYS = 4;
    private static final Set<Creature.AnimationType> GAMBLE_ANIMATIONS = EnumSet.of(Creature.AnimationType.RESEARCHING,
            Creature.AnimationType.HAPPY, Creature.AnimationType.ANGRY, Creature.AnimationType.IDLE_1);
    /**
     * How near the end of its way a creature stops repeating its walk, squared
     * (0x470C80)
     */
    private static final float WALK_END_DISTANCE_SQUARED = 0x200 / 4096f;
    private static final Set<Creature.AnimationType> WALK_ANIMATIONS = EnumSet.of(Creature.AnimationType.WALK,
            Creature.AnimationType.RUN, Creature.AnimationType.DRUNKED_WALK, Creature.AnimationType.DRAG);
    private static final Set<Creature.AnimationType> DRINK_ANIMATIONS = EnumSet.of(Creature.AnimationType.DRINKING,
            Creature.AnimationType.DRUNKED_IDLE, Creature.AnimationType.IDLE_1);
    /**
     * How long a creature stays drunk, in seconds. DK II has this number in
     * its code (0x456B70), it doesn't read the level's drunken duration
     */
    private static final int DRUNK_SECONDS = 45;

    private final EntityData entityData;
    private final IKwdFile kwdFile;
    private final IMapController mapController;
    private final EntitySet creatureViewEntities;
    private final toniarts.openkeeper.game.controller.IGameTimer gameTimer;
    private final EntityId clockEntity;
    private final boolean publishMotion;
    private boolean publishMotionAfterTick;
    private long motionSequence;
    private final java.util.Map<EntityId, Position> previousPositions = new java.util.HashMap<>();
    private final EntitySet hauledEntities;

    // TODO: The creature shouldn't be able to access the world like this, needs breaking up to pieces
    private final SafeArrayList<EntityId> creatureEntities = new SafeArrayList<>(EntityId.class);

    public CreatureViewSystem(EntityData entityData, IKwdFile kwdFile) {
        this(entityData, kwdFile, null);
    }

    public CreatureViewSystem(EntityData entityData, IKwdFile kwdFile, toniarts.openkeeper.game.controller.IGameTimer gameTimer) {
        this(entityData, kwdFile, gameTimer, false);
    }

    public CreatureViewSystem(EntityData entityData, IKwdFile kwdFile,
            toniarts.openkeeper.game.controller.IGameTimer gameTimer, boolean publishMotion) {
        this(entityData, kwdFile, gameTimer, publishMotion, null);
    }

    /**
     * Creates the system
     *
     * @param entityData the entity data
     * @param kwdFile the level data
     * @param gameTimer the game timer, may be {@code null}
     * @param publishMotion publish the creatures' motion
     * @param mapController the map, for the room a gambler is at, may be {@code null}
     */
    public CreatureViewSystem(EntityData entityData, IKwdFile kwdFile,
            toniarts.openkeeper.game.controller.IGameTimer gameTimer, boolean publishMotion, IMapController mapController) {
        this.entityData = entityData;
        this.kwdFile = kwdFile;
        this.gameTimer = gameTimer;
        this.publishMotion = publishMotion;
        this.mapController = mapController;
        clockEntity = entityData.createEntity();

        // Position is not in the set, a set gets every change of its components, and Position changes with every step of every creature
        creatureViewEntities = entityData.getEntities(CreatureViewState.class);
        processAddedEntities(creatureViewEntities);
        hauledEntities = entityData.getEntities(HauledBy.class);
    }

    @Override
    public void processTick(float tpf) {
        super.processTick(tpf);
        if (gameTimer != null) timeElapsed = gameTimer.getGameTime();
        if (!publishMotionAfterTick) publishClock(tpf);
        // Add new & remove old
        if (creatureViewEntities.applyChanges()) {
            processAddedEntities(creatureViewEntities.getAddedEntities());
            processDeletedEntities(creatureViewEntities.getRemovedEntities());
        }

        hauledEntities.applyChanges();
        Set<EntityId> haulers = new HashSet<>();
        for (Entity load : hauledEntities) {
            if (entityData.getComponent(load.getId(), Position.class) != null) {
                haulers.add(load.get(HauledBy.class).entityId);
            }
        }

        // Process ticks
        for (EntityId entityId : creatureEntities.getArray()) {
            // Determine what animation to show
            CreatureViewState state = entityData.getComponent(entityId, CreatureViewState.class);
            if (state == null) continue;
            Creature.AnimationType currentState = state.state;
            Creature.AnimationType targetState = currentState;
            Position position = entityData.getComponent(entityId, Position.class);
            if (position == null) {

                // In the hand, or gone from the map: nothing to present
                previousPositions.remove(entityId);
                if (publishMotion) entityData.removeComponent(entityId, toniarts.openkeeper.game.component.CreatureMotion.class);
                continue;
            }
            Position previous = previousPositions.put(entityId, position);
            float dx = previous == null || position == null ? 0 : position.position.x - previous.position.x;
            float dz = previous == null || position == null ? 0 : position.position.z - previous.position.z;
            boolean moving = dx * dx + dz * dz > 1e-8f;
            boolean restart = false;
            boolean knockedDown = false;
            CreatureFall creatureFall = entityData.getComponent(entityId, CreatureFall.class);
            if (creatureFall != null) {

                // A conjured creature comes down standing, only a dropped one tumbles and lands dazed. Falling
                // into the portal, the creature struggles like in the hand instead of falling over
                targetState = switch (creatureFall.fallType) {
                    case DROPPED, POOL_DROP -> Creature.AnimationType.FALLBACK;
                    case CONJURED -> Creature.AnimationType.IDLE_1;
                    case PORTAL_DROP -> Creature.AnimationType.IN_HAND;
                };
            } else if (entityData.getComponent(entityId, Death.class) != null) {
                targetState = Creature.AnimationType.DEATH_POSE;
            } else if (entityData.getComponent(entityId, Unconscious.class) != null) {
                targetState = Creature.AnimationType.DIE;
            } else if (haulers.contains(entityId) && hasDragAnimation(state.creatureId)) {
                targetState = Creature.AnimationType.DRAG;
            } else if (entityData.getComponent(entityId, Navigation.class) != null) {

                // A stale route never makes the dead or the knocked out walk. DK II shows the walk only while the
                // creature gets on, it stands while it turns on the spot and from the turn it stops (0x48BE50)
                Navigation navigation = entityData.getComponent(entityId, Navigation.class);
                Creature.AnimationType walk = getWalkAnimation(entityId);
                targetState = !moving ? Creature.AnimationType.STAND_STILL
                        : navigation.pursuingAttackTarget ? Creature.AnimationType.RUN
                        : walk == Creature.AnimationType.WALK ? getMovementAnimation(entityId, state) : walk;
            } else if (entityData.getComponent(entityId, Teleport.class) != null) {
                targetState = Creature.AnimationType.SPECIAL_1; // The Imp's jump
            } else if (entityData.getComponent(entityId, Possessed.class) != null) {
                targetState = getPossessedAnimation(entityId, state, moving);
            } else if (isLeavingReaper(entityId)) {

                // A Horned Reaper that leaves roars once as it starts to leave (DK II 0x474CC0), then stands
                targetState = currentState == Creature.AnimationType.ROAR && isPlaying(state, 1)
                        ? Creature.AnimationType.ROAR : Creature.AnimationType.STAND_STILL;
            } else if (!moving && WALK_ANIMATIONS.contains(currentState) && !isStateNew(entityId)) {

                // The walk ended in this turn, the creature starts what it came for in its next one
                targetState = Creature.AnimationType.STAND_STILL;
            } else {
                TaskComponent taskComponent = entityData.getComponent(entityId, TaskComponent.class);
                ReaperStamp stamp = entityData.getComponent(entityId, ReaperStamp.class);
                if (stamp != null && stamp.isStamping()) {
                    targetState = Creature.AnimationType.STAMP_ON_CHICKEN;
                } else if (taskComponent != null && taskComponent.taskType == TaskType.GAMBLE) {

                    // A gambler plays an animation four times, then picks the next one, which can be the same: DK II asks
                    // for three (0x4567D0), and an animation it repeats plays once more than asked for (0x496AA0).
                    // The target of its task is the Alcove Barrels when it stands at them, there it drinks
                    boolean drinking = taskComponent.targetEntity != null;
                    restart = !(drinking ? DRINK_ANIMATIONS : GAMBLE_ANIMATIONS).contains(currentState)
                            || !isPlaying(state, GAMBLE_PLAYS);
                    if (restart) {
                        Creature creature = kwdFile.getCreature(state.creatureId);
                        targetState = drinking ? getDrinkAnimation(entityId, creature) : getGambleAnimation(creature,
                                mapController != null ? mapController.getRoomControllerByCoordinates(taskComponent.targetLocation) : null);
                    }
                } else if (taskComponent != null && taskComponent.taskType == TaskType.WATCH_COMBAT_PIT) {

                    // The spectator cheers or idles, as its task tells
                    CombatPitSpectator spectator = entityData.getComponent(entityId, CombatPitSpectator.class);
                    targetState = spectator != null ? spectator.animation : Creature.AnimationType.STAND_STILL;
                } else if (taskComponent != null && taskComponent.taskType == TaskType.TORTURE) {
                    targetState = getTorturerAnimation(taskComponent.targetEntity, state);

                    // Every lash is an action of its own, the state asks for the next one when it is over (0x483FF0)
                    restart = targetState == Creature.AnimationType.SPECIAL_1 && currentState == targetState
                            && hasAnimation(kwdFile.getCreature(state.creatureId), targetState) && !isPlaying(state, 1);
                } else if (taskComponent != null && taskComponent.taskType == TaskType.SULK) {

                    // Like in DK II (0x482F80), the sulker stands and plays its angry animation once each time it sulks out loud
                    targetState = currentState == Creature.AnimationType.ANGRY && isPlaying(state, 1)
                            ? Creature.AnimationType.ANGRY : Creature.AnimationType.STAND_STILL;
                } else if (taskComponent != null) {
                    targetState = taskComponent.taskType == TaskType.MANUFACTURE
                            ? getManufactureAnimation(kwdFile.getCreature(state.creatureId))
                            : getAnimation(taskComponent);
                } else {
                    CreatureAi aiState = entityData.getComponent(entityId, CreatureAi.class);
                    if (aiState != null && aiState.getCreatureState() == CreatureState.CELEBRATING) {
                        targetState = getCelebrationAnimation(state);
                    } else if (aiState != null && aiState.getCreatureState() == CreatureState.TORTURED) {
                        CreatureTortured tortured = entityData.getComponent(entityId, CreatureTortured.class);
                        targetState = getTortureAnimation(tortured != null ? tortured.device : null, state);
                    } else if (aiState != null && aiState.getCreatureState() == CreatureState.IMPRISONED) {

                        // A prisoner eats the chicken it has caught (DKII.EXE 0x473750), and is angry only now and then,
                        // for as long as its state says (0x473350)
                        FoodHunt foodHunt = entityData.getComponent(entityId, FoodHunt.class);
                        if (foodHunt != null && timeElapsed < foodHunt.eatingUntil) {
                            targetState = Creature.AnimationType.EATING;
                        } else {
                            targetState = timeElapsed < aiState.stateStartTime + aiState.stateDuration
                                    ? Creature.AnimationType.ANGRY : Creature.AnimationType.STAND_STILL;
                        }
                    } else if (aiState != null) {
                        targetState = getAnimation(aiState.getCreatureState());

                        // What knocks it down can also take its last health. That is taken off only in the next turn, but
                        // it falls once
                        knockedDown = aiState.getCreatureState() == CreatureState.FALLEN;
                        if (knockedDown && isLosingItsLastHealth(entityId)) {
                            targetState = Creature.AnimationType.DIE;
                        }

                        // The idle animation the creature chose to stand through
                        IdleAnimation idle = aiState.getCreatureState() == CreatureState.IDLE
                                ? entityData.getComponent(entityId, IdleAnimation.class) : null;
                        if (idle != null && idle.animation != null && timeElapsed < idle.endTime) {
                            targetState = idle.animation;
                        }
                        CreatureMeleeAttack meleeAttack = entityData.getComponent(entityId, CreatureMeleeAttack.class);
                        if (aiState.getCreatureState() == MELEE_ATTACK && meleeAttack != null && meleeAttack.swipe) {
                            targetState = Creature.AnimationType.SWIPE;
                        }
                    } else if (entityData.getComponent(entityId, PortalGem.class) != null) {

                        // The Horned Reaper picks up the Portal Gem. His pick-up animation, REA3_PickUpGem4, is in
                        // his praying slot. DK II's pick-up state (0x4744F0) plays it for 13 seconds
                        targetState = Creature.AnimationType.PRAYING;
                    }
                }
            }

            // The freeze stops what the creature was playing, and it is held in how it stands (0x48CB60, 0x48BE50).
            // A dead, falling or knocked out creature still shows that
            if (creatureFall == null && targetState != Creature.AnimationType.DEATH_POSE && targetState != Creature.AnimationType.DIE
                    && entityData.getComponent(entityId, Frozen.class) != null) {
                targetState = Creature.AnimationType.STAND_STILL;
                restart = false;
            }

            // Change!
            if (currentState != targetState || restart) {

                // The turn's step is drawn from the end of the last turn to the end of this one, and the walk with it
                boolean step = WALK_ANIMATIONS.contains(targetState)
                        || WALK_ANIMATIONS.contains(currentState) && targetState == Creature.AnimationType.STAND_STILL;

                // What knocks a creature down isn't drawn a turn late like the creature, so the fall starts at once
                state = state.next(step || knockedDown ? Math.max(0, timeElapsed - tpf) : timeElapsed, targetState);
                entityData.setComponent(entityId, state);
            }
            if (!publishMotionAfterTick) publishMotion(entityId, position, state, tpf);
        }
    }

    private boolean isLosingItsLastHealth(EntityId entityId) {
        Damage damage = entityData.getComponent(entityId, Damage.class);
        Health health = entityData.getComponent(entityId, Health.class);
        return damage != null && health != null && damage.damage >= health.health;
    }

    /**
     * Has the creature's AI state begun in this turn
     */
    private boolean isStateNew(EntityId entityId) {
        CreatureAi aiState = entityData.getComponent(entityId, CreatureAi.class);
        return aiState == null || aiState.stateStartTime >= timeElapsed;
    }

    private Creature.AnimationType getMovementAnimation(EntityId entityId, CreatureViewState state) {
        Mobile mobile = entityData.getComponent(entityId, Mobile.class);
        if (mobile != null && mobile.running) {
            Creature creature = kwdFile.getCreature(state.creatureId);
            ArtResource run = creature == null ? null : creature.getAnimation(Creature.AnimationType.RUN);
            if (run != null && run.getType() != ArtResource.ArtResourceType.NONE) {
                return Creature.AnimationType.RUN;
            }
        }
        return Creature.AnimationType.WALK;
    }

    private boolean hasDragAnimation(short creatureId) {
        if (kwdFile == null) {
            return false;
        }
        Creature creature = kwdFile.getCreature(creatureId);
        ArtResource resource = creature == null ? null
                : creature.getAnimation(WorkerAnimationType.DRAG);
        return resource != null && resource.getType() != ArtResource.ArtResourceType.NONE;
    }

    /**
     * Publishes the motion at the end of the logic tick, after the creatures
     * have moved, instead of when the animations are chosen. The creatures
     * move on the logic tick and the view interpolates up to the last
     * publication, so this shows them a tick closer to where they are.
     *
     * @return the publication, to run after the movement
     */
    public IGameLogicUpdatable getMotionPublication() {
        publishMotionAfterTick = true;
        return new IGameLogicUpdatable() {
            @Override
            public void start() {
            }

            @Override
            public void processTick(float tpf) {
                publishClock(tpf);
                for (EntityId entityId : creatureEntities.getArray()) {
                    CreatureViewState state = entityData.getComponent(entityId, CreatureViewState.class);
                    Position position = entityData.getComponent(entityId, Position.class);
                    if (state != null && position != null) {
                        publishMotion(entityId, position, state, tpf);
                    }
                }
            }

            @Override
            public void stop() {
            }
        };
    }

    private void publishClock(float tpf) {
        entityData.setComponent(clockEntity, new toniarts.openkeeper.game.component.SimulationTime(timeElapsed, tpf));
        motionSequence++;
    }

    private void publishMotion(EntityId entityId, Position position, CreatureViewState state, float tpf) {
        if (!publishMotion) {
            return;
        }
        var hauled = entityData.getComponent(entityId, toniarts.openkeeper.game.component.HauledBy.class);
        var snapshot = new toniarts.openkeeper.game.component.CreatureMotion(
                timeElapsed, tpf, motionSequence, position, state,
                hauled != null || state.state == Creature.AnimationType.TORTURED_WHEEL);
        snapshot.hauler = hauled == null ? null : hauled.entityId;
        snapshot.walkEnding = isWalkEnding(entityId, position);
        entityData.setComponent(entityId, snapshot);
    }

    /**
     * Near the end of its way DK II lets a walking creature finish the cycle
     * and play the end part of its walk (0x470C80). A prisoner in its cage and
     * a creature after its enemy walk in other states and never do.
     */
    private boolean isWalkEnding(EntityId entityId, Position position) {
        Navigation navigation = entityData.getComponent(entityId, Navigation.class);
        if (navigation == null || navigation.pursuingAttackTarget || navigation.navigationPath == null
                || navigation.navigationPath.isEmpty()) {
            return false;
        }
        CreatureAi aiState = entityData.getComponent(entityId, CreatureAi.class);
        return (aiState == null || aiState.getCreatureState() != CreatureState.IMPRISONED)
                && navigation.navigationPath.getLast().dst2(position.position.x, position.position.z) < WALK_END_DISTANCE_SQUARED;
    }

    /**
     * A possessed creature has no AI to tell its animation. It walks or stands
     * as its keeper steers it, or prays. A melee swing shows for half of the
     * attack's recharge time, so that the next swing starts the animation
     * again.
     */
    private Creature.AnimationType getPossessedAnimation(EntityId entityId, CreatureViewState state, boolean moving) {

        // The cast animation plays once a cast (0x514830)
        if (state.state == Creature.AnimationType.CAST_SPELL && isPlaying(state, 1)) {
            return state.state;
        }

        CreatureMeleeAttack meleeAttack = entityData.getComponent(entityId, CreatureMeleeAttack.class);
        if ((state.state == Creature.AnimationType.MELEE_ATTACK || state.state == Creature.AnimationType.DIG) && meleeAttack != null
                && timeElapsed < state.stateStartTime + meleeAttack.rechargeTime / 2) {
            return state.state;
        }

        PossessedAbility possessedAbility = entityData.getComponent(entityId, PossessedAbility.class);
        if (possessedAbility != null && possessedAbility.ability == Creature.SpecialAbility.PRAY) {
            return Creature.AnimationType.PRAYING;
        }

        PossessedMovement movement = entityData.getComponent(entityId, PossessedMovement.class);
        if (movement != null && moving) {
            Creature.AnimationType gait = switch (movement.speedMode) {
                case PossessedMovement.SPEED_RUN -> Creature.AnimationType.RUN;
                case PossessedMovement.SPEED_CREEP -> Creature.AnimationType.STEALTH_WALK;
                default -> Creature.AnimationType.WALK;
            };
            return gait == Creature.AnimationType.WALK || kwdFile == null
                    || !hasAnimation(kwdFile.getCreature(state.creatureId), gait) ? Creature.AnimationType.WALK : gait;
        }
        return Creature.AnimationType.STAND_STILL;
    }

    private void processAddedEntities(Set<Entity> entities) {
        for (Entity entity : entities) {
            int index = Collections.binarySearch(creatureEntities, entity.getId());
            creatureEntities.add(~index, entity.getId());
            previousPositions.put(entity.getId(), entityData.getComponent(entity.getId(), Position.class));
        }
    }

    private void processDeletedEntities(Set<Entity> entities) {
        for (Entity entity : entities) {
            int index = Collections.binarySearch(creatureEntities, entity.getId());
            creatureEntities.remove(index);
            previousPositions.remove(entity.getId());
            if (publishMotion) entityData.removeComponent(entity.getId(), toniarts.openkeeper.game.component.CreatureMotion.class);
        }
    }

    @Override
    public void start() {

    }

    @Override
    public void stop() {
        entityData.removeEntity(clockEntity);
        if (publishMotion) for (EntityId id : creatureEntities.getArray())
            entityData.removeComponent(id, toniarts.openkeeper.game.component.CreatureMotion.class);
        creatureViewEntities.release();
        hauledEntities.release();
        creatureEntities.clear();
        previousPositions.clear();
    }

    /**
     * Get the animation of a torture victim. A victim on the Electric Chair is
     * shown as its skeleton while it is electrocuted, and sits in the chair in
     * between. Like in DK II, the first shock comes when it sits down. The
     * others are on the Torture Wheel.
     */
    private Creature.AnimationType getTortureAnimation(EntityId device, CreatureViewState state) {
        if (device != null) {
            ObjectComponent deviceObject = entityData.getComponent(device, ObjectComponent.class);
            if (deviceObject != null && deviceObject.objectId == ELECTRIC_CHAIR_OBJECT_ID) {
                if (isShockDue(state, timeElapsed)) {
                    return Creature.AnimationType.TORTURED_CHAIR_SKELETON;
                }
                if (state.state == Creature.AnimationType.TORTURED_CHAIR_SKELETON
                        && timeElapsed - state.stateStartTime >= ELECTROCUTION_TIME) {
                    return Creature.AnimationType.TORTURED_CHAIR;
                }
                return state.state;
            }
        }
        return Creature.AnimationType.TORTURED_WHEEL;
    }

    /**
     * Get the animation of a creature doing the Torture job: like in the
     * original (action 0x3F, 0x483E90) it whips its victim with its first
     * special animation, or it is tortured on the device itself
     */
    private Creature.AnimationType getTorturerAnimation(EntityId target, CreatureViewState state) {
        if (target != null && entityData.getComponent(target, CreatureComponent.class) != null) {
            return Creature.AnimationType.SPECIAL_1;
        }
        return getTortureAnimation(target, state);
    }

    /**
     * Tells if a victim on the Electric Chair gets a shock now: when it sits
     * down, and after it has sat in the chair for the time of a shock
     *
     * @param state the animation state of the victim
     * @param time the game time now
     * @return true if the victim is electrocuted from now on
     */
    static boolean isShockDue(CreatureViewState state, double time) {
        if (state.state == Creature.AnimationType.TORTURED_CHAIR_SKELETON) {
            return false;
        }
        return state.state != Creature.AnimationType.TORTURED_CHAIR || time - state.stateStartTime >= ELECTROCUTION_TIME;
    }

    private boolean isLeavingReaper(EntityId entityId) {
        SummonedReaper summonedReaper = entityData.getComponent(entityId, SummonedReaper.class);
        return summonedReaper != null && summonedReaper.isLeaving();
    }

    private static Creature.AnimationType getAnimation(CreatureState creatureState) {
        switch (creatureState) {
            case IDLE:
            case RISING:
                return Creature.AnimationType.IDLE_1;
            case STUNNED:
                return Creature.AnimationType.STUNNED;
            case FALLEN:
                return Creature.AnimationType.FALLBACK;
            case GETTING_UP:
                return Creature.AnimationType.GET_UP;
            case ENTERING_DUNGEON:
                return Creature.AnimationType.ENTRANCE;
            case TORTURED:
                return Creature.AnimationType.TORTURED_WHEEL; // hmmm....
            case SLEEPING:
            case RECUPERATING:
                return Creature.AnimationType.SLEEPING;
            case MELEE_ATTACK:
            case TELLING_OFF:
                return Creature.AnimationType.MELEE_ATTACK;
            case BLOWING_HORN:
                return Creature.AnimationType.IMP_HORN;
            case CAST_SPELL:
                return Creature.AnimationType.CAST_SPELL;
            case DANCING:
                return Creature.AnimationType.DANCE;
            case CELEBRATING:
            case COMBAT_PIT_VICTORY:
                return Creature.AnimationType.HAPPY;
            case EATING:
                return Creature.AnimationType.EATING;
            case REAPER_ENTRANCE:

                // The Horned Reaper's entrance, REA3_GemIntro, is in his dragged slot (DK II instance 0x3B)
                return Creature.AnimationType.DRAGGED;
            case REAPER_ROAR:
                return Creature.AnimationType.ROAR;
            default:
                return Creature.AnimationType.STAND_STILL;
        }
    }

    private static Creature.AnimationType getAnimation(TaskComponent taskComponent) {
        switch (taskComponent.taskType) {
            case CLAIM_ROOM:
            case CLAIM_TILE:
                return Creature.AnimationType.EATING;
            case REPAIR_WALL:
            case CLAIM_WALL:
                return Creature.AnimationType.SLEEPING;
            case DESTROY_ROOM_TILE:

                // The blows are timed from the melee attack animation
                return Creature.AnimationType.MELEE_ATTACK;
            case DIG_TILE:
                return Creature.AnimationType.DIG;
            case TRAIN:

                // Hitting a Training Dummy, or casting at a wall target
                return taskComponent.targetEntity == null ? Creature.AnimationType.MELEE_ATTACK : Creature.AnimationType.CAST_SPELL;
            case RESEARCH:
                return Creature.AnimationType.RESEARCHING;
            case PRAY:
                return Creature.AnimationType.PRAYING;
            default:
                return Creature.AnimationType.STAND_STILL;
        }
    }

    /**
     * The original (0x4567D0) has no gambling animation. Half of the time the
     * gambler plays its research animation, if it has one and a happy one too.
     * Otherwise it is happy three times out of four and idles for the rest. A
     * creature without a happy animation only idles. When the Casino takes the
     * gamblers' money, the angry animation takes the place of the happy one.
     */
    private static Creature.AnimationType getGambleAnimation(Creature creature, IRoomController casino) {
        Creature.AnimationType mood = casino != null && casino.getCasinoPayOut() == Casino.PayOut.MONEY
                ? Creature.AnimationType.ANGRY : Creature.AnimationType.HAPPY;
        boolean happy = hasAnimation(creature, mood);
        int roll = FastMath.rand.nextInt(100);
        if (happy && roll < 50 && hasAnimation(creature, Creature.AnimationType.RESEARCHING)) {
            return Creature.AnimationType.RESEARCHING;
        }
        if (happy && roll < 75) {
            return mood;
        }
        return Creature.AnimationType.IDLE_1;
    }

    /**
     * At the Alcove Barrels the original (0x456B70) lets the creature sway
     * with its drunk idle animation one time out of four, if it has one.
     * Otherwise it drinks, and one drink out of four makes a creature that has
     * a drunk walk animation drunk for 45 seconds, starting over if it is
     * drunk already.
     */
    private Creature.AnimationType getDrinkAnimation(EntityId entityId, Creature creature) {
        if (FastMath.rand.nextInt(100) >= 75 && hasAnimation(creature, Creature.AnimationType.DRUNKED_IDLE)) {
            return Creature.AnimationType.DRUNKED_IDLE;
        }
        if (FastMath.rand.nextInt(100) < 25 && hasAnimation(creature, Creature.AnimationType.DRUNKED_WALK)) {
            entityData.setComponent(entityId, new Drunk(timeElapsed + DRUNK_SECONDS));
        }
        return hasAnimation(creature, Creature.AnimationType.DRINKING)
                ? Creature.AnimationType.DRINKING : Creature.AnimationType.IDLE_1;
    }

    /**
     * A drunk creature walks with its drunk walk animation until it has
     * sobered up, nothing else about it changes (0x48BE50)
     */
    private Creature.AnimationType getWalkAnimation(EntityId entityId) {
        Drunk drunk = entityData.getComponent(entityId, Drunk.class);
        if (drunk == null) {
            return Creature.AnimationType.WALK;
        }
        if (timeElapsed < drunk.endTime) {
            return Creature.AnimationType.DRUNKED_WALK;
        }
        entityData.removeComponent(entityId, Drunk.class);
        return Creature.AnimationType.WALK;
    }

    /**
     * The big winner dances once, if it can, and then cheers until it goes to
     * collect its winnings, as in the original (0x456EC0)
     */
    private Creature.AnimationType getCelebrationAnimation(CreatureViewState state) {
        if (state.state != Creature.AnimationType.HAPPY
                && hasAnimation(kwdFile.getCreature(state.creatureId), Creature.AnimationType.DANCE)
                && (state.state != Creature.AnimationType.DANCE || isPlaying(state, 1))) {
            return Creature.AnimationType.DANCE;
        }
        return Creature.AnimationType.HAPPY;
    }

    /**
     * Is the creature still playing its animation the given number of times,
     * with the start part before and the end part after them (DKII.EXE
     * 0x4B3C10)
     */
    private boolean isPlaying(CreatureViewState state, int plays) {
        ArtResource animation = kwdFile.getCreature(state.creatureId).getAnimationForState(state.state);
        if (animation == null) {
            return false;
        }

        // A second for an animation without timing
        double length = toniarts.openkeeper.animation.AnimationTiming.duration(animation, 1);
        double parts = 0;
        if (animation.getFlags().contains(ArtResource.ArtResourceFlag.HAS_START_ANIMATION)) {
            parts += animation.<Number>getData(ArtResource.KEY_START_AF).doubleValue();
        }
        if (animation.getFlags().contains(ArtResource.ArtResourceFlag.HAS_END_ANIMATION)) {
            parts += animation.<Number>getData(ArtResource.KEY_END_AF).doubleValue();
        }
        return timeElapsed < state.stateStartTime + plays * length
                + parts / toniarts.openkeeper.animation.AnimationTiming.framesPerSecond(animation);
    }

    private static boolean hasAnimation(Creature creature, Creature.AnimationType animation) {
        if (creature == null) return false;
        ArtResource resource = creature.getAnimation(animation);
        return resource != null && resource.getType() != ArtResource.ArtResourceType.NONE;
    }

    /**
     * Only the Bile Demon has an animation of its own for the workshop, the
     * others, like the Troll, swing their hammer, their melee attack
     *
     * @param creature the creature manufacturing
     * @return the animation to show
     */
    public static Creature.AnimationType getManufactureAnimation(Creature creature) {
        ArtResource manufacturing = creature.getAnimation(Creature.AnimationType.MANUFACTURING);
        if (manufacturing != null && manufacturing.getType() != ArtResource.ArtResourceType.NONE) {
            return Creature.AnimationType.MANUFACTURING;
        }
        return Creature.AnimationType.MELEE_ATTACK;
    }

}
