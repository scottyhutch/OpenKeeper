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
package toniarts.openkeeper.view.control;

import com.jme3.anim.AnimComposer;
import com.jme3.anim.tween.action.Action;
import com.jme3.asset.AssetManager;
import com.jme3.asset.TextureKey;
import com.jme3.material.MatParamOverride;
import com.jme3.material.Material;
import com.jme3.material.RenderState;
import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector3f;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.ViewPort;
import com.jme3.renderer.queue.RenderQueue;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.jme3.shader.VarType;
import com.jme3.texture.Texture;
import com.simsilica.es.EntityComponent;
import com.simsilica.es.EntityData;
import com.simsilica.es.EntityId;
import java.lang.System.Logger;
import java.util.Collection;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.function.ToDoubleFunction;
import toniarts.openkeeper.Main;
import toniarts.openkeeper.animation.PoseBlend;
import toniarts.openkeeper.game.component.AttackTarget;
import toniarts.openkeeper.game.component.CastShot;
import toniarts.openkeeper.game.component.CombatPitFighter;
import toniarts.openkeeper.game.component.CreatureAi;
import toniarts.openkeeper.game.component.CreatureFall;
import toniarts.openkeeper.game.component.CreatureImprisoned;
import toniarts.openkeeper.game.component.CreatureComponent;
import toniarts.openkeeper.game.component.CreatureMood;
import toniarts.openkeeper.game.component.CreatureTortured;
import toniarts.openkeeper.game.component.CreatureViewState;
import toniarts.openkeeper.game.component.Death;
import toniarts.openkeeper.game.component.Frozen;
import toniarts.openkeeper.game.component.Health;
import toniarts.openkeeper.game.component.InHand;
import toniarts.openkeeper.game.component.Interaction;
import toniarts.openkeeper.game.component.SpeedBlur;
import toniarts.openkeeper.game.component.OnFire;
import toniarts.openkeeper.game.component.Opacity;
import toniarts.openkeeper.game.component.PortalGem;
import toniarts.openkeeper.game.component.TaskComponent;
import toniarts.openkeeper.game.controller.DropValidator;
import toniarts.openkeeper.game.controller.SlapRules;
import toniarts.openkeeper.game.controller.creature.CreatureController;
import toniarts.openkeeper.game.controller.creature.CreatureState;
import toniarts.openkeeper.game.logic.CreatureViewSystem;
import toniarts.openkeeper.game.data.Settings.Setting;
import toniarts.openkeeper.game.map.IMapTileInformation;
import toniarts.openkeeper.game.sound.FootstepSounds;
import toniarts.openkeeper.game.sound.SoundEngine;
import toniarts.openkeeper.game.sound.SoundManager;
import toniarts.openkeeper.game.sound.ThingSounds;
import toniarts.openkeeper.game.task.TaskType;
import toniarts.openkeeper.gui.CursorFactory;
import toniarts.openkeeper.tools.convert.AssetsConverter;
import toniarts.openkeeper.tools.convert.KmfModelLoader;
import toniarts.openkeeper.tools.convert.KmfModelMarkers;
import toniarts.openkeeper.tools.convert.kmf.ControlPointType;
import toniarts.openkeeper.tools.convert.map.ArtResource;
import toniarts.openkeeper.tools.convert.map.Creature;
import toniarts.openkeeper.tools.convert.map.Creature.CreatureFlag;
import toniarts.openkeeper.tools.convert.map.GameObject;
import toniarts.openkeeper.tools.convert.map.CreatureSpell;
import toniarts.openkeeper.tools.convert.map.Player;
import toniarts.openkeeper.tools.convert.map.Terrain;
import toniarts.openkeeper.utils.AssetUtils;
import toniarts.openkeeper.utils.Point;
import toniarts.openkeeper.utils.Utils;
import toniarts.openkeeper.utils.WorldUtils;
import toniarts.openkeeper.view.animation.AnimationLoader;
import toniarts.openkeeper.view.animation.CreatureAnimationRequest;
import toniarts.openkeeper.view.animation.LoopMode;
import toniarts.openkeeper.view.effect.EffectManagerState;
import toniarts.openkeeper.view.effect.PortalGemEffect;
import toniarts.openkeeper.view.effect.procedural.ProceduralMeshFactory;
import toniarts.openkeeper.view.text.EntityTextParser;

/**
 * View control that is intended specifically for creatures
 *
 * @author Toni Helenius <helenius.toni@gmail.com>
 */
public final class CreatureViewControl extends EntityViewControl<Creature, Creature.AnimationType> {

    private static final long IN_HAND_SOUND_INTERVAL_MS = 8000;
    /**
     * The "firey head effect" at the fire points of a burning creature
     */
    private static final int FIRE_EFFECT_ID = 262;
    /**
     * The Horned Reaper's "firey feet effect", and its "steaming feet" on water
     */
    private static final int FIERY_FEET_EFFECT_ID = 268;
    private static final int STEAMING_FEET_EFFECT_ID = 282;
    /**
     * The "persistent fire step" a foot of the Horned Reaper leaves on the
     * floor
     */
    private static final int FIRE_STEP_EFFECT_ID = 292;
    /**
     * How close to the floor a foot point has to be to leave a fire step, in
     * tiles (0x5A3AA0)
     */
    private static final float FIRE_STEP_HEIGHT = 0.01f;

    // The Imp's report uses three meshes present in the archives but absent from its animation table.
    private static final ArtResource IMP_HORN = new ArtResource("IMP_Horn", ArtResource.ArtResourceType.ANIMATING_MESH);
    static {
        IMP_HORN.getFlags().add(ArtResource.ArtResourceFlag.HAS_START_ANIMATION);
        IMP_HORN.getFlags().add(ArtResource.ArtResourceFlag.HAS_END_ANIMATION);
    }

    /**
     * The "Horney Eye Glow Effect" at the Horned Reaper's head point
     */
    private static final int EYE_GLOW_EFFECT_ID = 241;
    /**
     * How long the Horned Reaper's eyes glow when it goes into a fight, and
     * how long it has to be without an attack target before the next fight
     * makes them glow again, in seconds
     */
    private static final float EYE_GLOW_SECONDS = 3;
    private static final float EYE_GLOW_REST_SECONDS = 5;
    /**
     * The "Charge up Effect spiral" at the hand of a casting creature. DK II
     * has it in its data but never starts it
     */
    private static final int CHARGE_UP_EFFECT_ID = 211;
    /**
     * The charge up spiral's elements are 1 to 2.5 tiles across in the data,
     * made for something much bigger than a hand. At a fortieth of that the
     * spiral fits the hand
     */
    private static final float CHARGE_UP_SIZE_FACTOR = 0.025f;
    /**
     * The "Fire Flame Effect" DK II gives off around a burning creature
     * (0x48E160), here the charge up of the fire spells. Its flames rise
     * about a tile, at a third of their size and an eighth of their speed
     * they stay a small flame on the staff
     */
    private static final int FIRE_CHARGE_UP_EFFECT_ID = 88;
    private static final float FIRE_CHARGE_UP_SIZE_FACTOR = 0.3f;
    private static final float FIRE_CHARGE_UP_SPEED_FACTOR = 0.12f;
    /**
     * The "Frost Ball", never started by DK II, here the charge up of Freeze.
     * Its elements fly tiles away, slowed to a seventieth they stay around
     * the hand
     */
    private static final int FREEZE_CHARGE_UP_EFFECT_ID = 27;
    private static final float FREEZE_CHARGE_UP_SIZE_FACTOR = 0.12f;
    private static final float FREEZE_CHARGE_UP_SPEED_FACTOR = 0.015f;
    /**
     * The "Vampire Drain Charge.", never started by DK II, here the charge up
     * of Drain. Its element is 0.55 tiles across, about a sixteenth fits the
     * hand
     */
    private static final int DRAIN_CHARGE_UP_EFFECT_ID = 135;
    private static final float DRAIN_CHARGE_UP_SIZE_FACTOR = 0.06f;
    /**
     * The "Lightning charge up effect" DK II plays when the Lightning shot is
     * made, here also its charge up. Its elements are 0.7 tiles across, a
     * tenth fits the hand
     */
    private static final int LIGHTNING_CHARGE_UP_EFFECT_ID = 283;
    private static final float LIGHTNING_CHARGE_UP_SIZE_FACTOR = 0.1f;
    /**
     * The skeletons DK II shows on the Electric Chair for the creatures that
     * don't have their own, picked at random for each shock
     */
    private static final ArtResource[] ELECTROCUTE_SKELETONS = {
        new ArtResource("Electrocute1", ArtResource.ArtResourceType.ANIMATING_MESH),
        new ArtResource("Electrocute2", ArtResource.ArtResourceType.ANIMATING_MESH),
        new ArtResource("Electrocute3", ArtResource.ArtResourceType.ANIMATING_MESH),
        new ArtResource("Electrocute4", ArtResource.ArtResourceType.ANIMATING_MESH),
        new ArtResource("Electrocute5", ArtResource.ArtResourceType.ANIMATING_MESH),
        new ArtResource("Electrocute6", ArtResource.ArtResourceType.ANIMATING_MESH)
    };

    /**
     * DK II draws the trails only at a machine spec level over this
     * (0x5A3AA0)
     */
    private static final int TRAIL_MACHINE_SPEC_LEVEL = 3;
    /**
     * DK II's animations 5 and 6, the melee and the magic one, show the attack
     * trail (0x48BE50). The Imp digs with its melee animation there
     */
    private static final Set<Creature.AnimationType> ATTACK_ANIMATIONS = EnumSet.of(Creature.AnimationType.MELEE_ATTACK,
            Creature.AnimationType.CAST_SPELL, Creature.AnimationType.DIG);

    /**
     * What a frozen creature is drawn with (0x48BE50)
     */
    private static final String FROZEN_TEXTURE = "CreatureFreeze";
    private static final String THAWED_TEXTURE = "CreatureViewControl.thawedTexture";

    private EffectManagerState effectManager;
    private Node portalGemNode;
    private PortalGemEffect portalGemEffect;
    private PortalGemEffect fireEffect;
    private final Map<Integer, PortalGemEffect> fieryFeetEffects = new HashMap<>();
    private PortalGemEffect eyeGlowEffect;
    private float eyeGlowLeft;
    private float timeWithoutTarget = EYE_GLOW_REST_SECONDS;
    private PortalGemEffect chargeUpEffect;
    private short chargeUpSpellId;
    private boolean markersRendered;
    private boolean unfinishedExtras;

    private CreatureMood lastMood;
    private boolean unhappy;
    private boolean reactedToUnhappiness;
    private int unhappySound = SoundEngine.NO_HANDLE;
    private boolean angry;
    private boolean reactedToAnger;
    private int angryMoodSound = SoundEngine.NO_HANDLE;
    private int angryAnimationSound = SoundEngine.NO_HANDLE;
    /**
     * How much of the creature is drawn, it fades towards its opacity between
     * the game ticks
     */
    private float drawnOpacity = 1;
    private float targetOpacity = 1;
    private float fadeSpeed;
    private boolean opacityKnown;
    private final MatParamOverride opacityOverride = new MatParamOverride(VarType.Float, "Opacity", 1f);
    private final Set<Material> fadedMaterials = new HashSet<>();

    private Creature.AnimationType interruptedBySlap;
    private CreatureViewState stateAfterSlap;
    private long nextInHandSound;
    private int voiceSound = SoundEngine.NO_HANDLE;
    private int digSound = SoundEngine.NO_HANDLE;
    private long digTaskId = -1;
    private Point digTarget;
    private int digEvent = -1;
    /** The strike of the dig animation that was reached last, -1 before the first */
    private long digStrikes = -1;
    private Function<Point, Terrain> terrainLookup = location -> null;
    private static final Logger LOGGER = System.getLogger(CreatureViewControl.class.getName());

    private float previousStepTime = -1;
    private boolean stepWarningLogged;
    private Supplier<Spatial> possessedModel = () -> null;
    private int wingSound = SoundEngine.NO_HANDLE;
    private float wingRetry;
    private Predicate<Vector3f> waterCheck = position -> false;
    private CreatureAnimationRequest lastAttempt;
    private CreatureAnimationRequest activeRequest;
    private double presentationOrigin;
    private Creature.AnimationType requestedState;
    private boolean visualRequestActive;
    private static final java.util.function.DoubleSupplier LOCAL_TIME = () -> Double.NaN;
    private java.util.function.DoubleSupplier gameTime = LOCAL_TIME;
    private int ticksPerSecond = 4;
    /** The walk and run play by the distance walked, the authored seconds walked since the animation started */
    private boolean walked;
    private double walkedTime;
    private double walkedAt;
    private final com.jme3.math.Vector3f walkedFrom = new com.jme3.math.Vector3f();
    private ArtResource activeAnimation;
    private int[] stepMarks;
    private toniarts.openkeeper.view.animation.FootstepMarkers normalizedStepMarks;
    private double previousMarkerAge = Double.NaN;
    private CreatureTrail speedBlurTrail;
    private CreatureTrail attackTrail;
    private ToDoubleFunction<Vector3f> floorHeight = position -> WorldUtils.FLOOR_HEIGHT;
    private final GameObject chickenObject;
    private boolean drawnAsChicken;
    private boolean frozen;
    private float gameSpeed = 1;
    private int playsDone;
    private boolean walkEnding;
    private boolean walkEnded;
    private double playedStateStartTime;

    public void setGameTime(java.util.function.DoubleSupplier gameTime) {
        this.gameTime = Objects.requireNonNull(gameTime);
    }

    /**
     * The logic ticks a second of the level, a walk plays less than a cycle a
     * tick
     *
     * @param ticksPerSecond the ticks a second
     */
    public void setTicksPerSecond(int ticksPerSecond) {
        this.ticksPerSecond = Math.max(1, ticksPerSecond);
    }

    /** Silently re-seek after a presentation timeline policy change, retaining failed/paused holds. */
    public void synchronizePresentationClock() {
        if (spatial != null && visualRequestActive && activeRequest != null && !AnimationLoader.isPaused(spatial) && !walked) {
            AnimationLoader.bindPlaybackClock(spatial, () -> gameTime.getAsDouble(), presentationOrigin);
            previousMarkerAge = Double.NaN;
        }
    }

    /** Accepts restart identity even when the animation enum did not change. */
    public boolean setViewState(Creature creature, CreatureViewState state) {
        var request = new CreatureAnimationRequest(state);
        if (request.equals(lastAttempt) || request.equals(activeRequest)) return false;
        lastAttempt = request;
        acceptLogicalState(state.state);
        if (getDataObject() == creature && outlastsSlap(state.state)) {
            super.setTargetState(state.state);
            stateAfterSlap = state;
            return false;
        }
        interruptedBySlap = null;
        stateAfterSlap = null;
        Creature previous = getDataObject();
        if (previous != creature && spatial != null) {
            var cache = spatial.getControl(toniarts.openkeeper.view.animation.PreparedAnimationCache.class);
            if (cache != null) cache.clear();
        }
        setDataObject(creature);
        Creature.AnimationType previousTarget = targetState;
        super.setTargetState(state.state);
        if (!playAnimation(state.state)) {
            setDataObject(previous);
            super.setTargetState(previousTarget);
            holdFailedVisual();
            return false;
        }
        playStateSounds(state.state);
        activeRequest = request;
        double offset = toniarts.openkeeper.view.animation.LocomotionVariation.offset(
                toniarts.openkeeper.Main.getUserSettings().getBoolean(toniarts.openkeeper.game.data.Settings.Setting.ANIMATION_PHASE_VARIATION),
                getEntityId().getId(), request.sequence(), state.creatureId, state.state, activeAnimation,
                getPlaybackPolicy(), AnimationLoader.getWrapPeriod(spatial));
        presentationOrigin = request.startTime() - offset;
        walked = gameTime != LOCAL_TIME && toniarts.openkeeper.animation.AnimationTiming.isWalked(activeAnimation, state.state);
        walkedTime = 0;
        bindPlaybackClock();
        previousStepTime = -1;
        return true;
    }

    private void bindPlaybackClock() {
        if (walked) {
            walkedAt = gameTime.getAsDouble();
            walkedFrom.set(spatial.getWorldTranslation());
            AnimationLoader.bindPlaybackClock(spatial, this::getWalkedTime, presentationOrigin - activeRequest.startTime());
        } else {
            AnimationLoader.bindPlaybackClock(spatial, () -> gameTime.getAsDouble(), presentationOrigin);
        }
    }

    /**
     * The clock of a walk or run: the authored seconds of it the creature has
     * walked since it started, up to where it is shown now
     */
    private double getWalkedTime() {
        double now = gameTime.getAsDouble();
        if (Double.isFinite(now) && Double.isFinite(walkedAt) && now > walkedAt) {
            com.jme3.math.Vector3f position = spatial.getWorldTranslation();
            walkedTime += toniarts.openkeeper.animation.AnimationTiming.walkedTime(activeAnimation,
                    position.x - walkedFrom.x, position.z - walkedFrom.z, now - walkedAt, ticksPerSecond);
            walkedFrom.set(position);
        }
        if (Double.isFinite(now)) {
            walkedAt = Double.isFinite(walkedAt) ? Math.max(walkedAt, now) : now;
        }
        return walkedTime;
    }

    /**
     * Creates a creature view control
     *
     * @param entityId the creature entity
     * @param entityData the entity data
     * @param data the creature
     * @param animation the starting animation
     * @param chickenObject the object the Chicken spell turns creatures into,
     * can be {@code null}
     * @param assetManager the asset manager
     * @param textParser the tooltip parser, can be {@code null}
     */
    public CreatureViewControl(EntityId entityId, EntityData entityData, Creature data, Creature.AnimationType animation,
            GameObject chickenObject, AssetManager assetManager, EntityTextParser<Creature> textParser) {
        super(entityId, entityData, data, animation, assetManager, textParser);
        requestedState = animation;
        this.chickenObject = chickenObject;

        drawnAsChicken = isDrawnAsChicken();
    }

    private boolean isDrawnAsChicken() {
        return chickenObject != null && getEntity() != null && isChicken();
    }

    /** Logical activity is independent of whether its art could replace the last valid visual. */
    public Creature.AnimationType getRequestedState() { return requestedState; }

    @Override public void onAnimationAttached() {
        // Retained clips may have been used as a corpse during an earlier logical state.
        toniarts.openkeeper.view.CharredOverlay.clear(spatial);
        updateFrozenTexture();
        super.onAnimationAttached();
    }

    private void acceptLogicalState(Creature.AnimationType state) {
        requestedState = state;
        stopDigSound();
        previousStepTime = -1;
        previousMarkerAge = Double.NaN;
        nextInHandSound = 0;
        digStrikes = -1;
    }

    private void holdFailedVisual() {
        visualRequestActive = false;
        isAnimationPlaying = false;
        if (spatial != null) AnimationLoader.holdAnimation(spatial);
    }

    @Override
    protected Collection<Class<? extends EntityComponent>> getWatchedComponents() {
        Collection<Class<? extends EntityComponent>> components = super.getWatchedComponents();
        components.add(CreatureAi.class);
        components.add(CreatureMood.class);
        components.add(InHand.class);
        components.add(CreatureImprisoned.class);
        components.add(SpeedBlur.class);
        components.add(Health.class);
        components.add(CreatureTortured.class);
        components.add(CombatPitFighter.class);
        components.add(CreatureComponent.class);
        components.add(CreatureFall.class);
        components.add(PortalGem.class);
        components.add(Opacity.class);
        components.add(Death.class);
        components.add(TaskComponent.class);
        components.add(OnFire.class);
        components.add(Frozen.class);
        components.add(AttackTarget.class);
        components.add(CastShot.class);
        return components;
    }

    @Override
    public DroppableStatus getDroppableStatus(IMapTileInformation tile, Terrain terrain, short playerId) {
        CreatureComponent creatureComponent = getEntity().get(CreatureComponent.class);
        boolean tool = creatureComponent != null && creatureComponent.tool;
        return DropValidator.canDrop(getEntity().get(Interaction.class), tool, tile, terrain, playerId) ? DroppableStatus.DROPPABLE : DroppableStatus.NOT_DROPPABLE;
    }

    @Override
    public boolean isPickable(short playerId) {
        return !isFalling() && super.isPickable(playerId);
    }

    @Override
    public boolean isInteractable(short playerId) {
        return !isFalling() && super.isInteractable(playerId);
    }

    /**
     * Like in DK II, the hand can't touch a creature that still falls from it
     * (0x48E6A0), so the hand doesn't mark it either
     */
    private boolean isFalling() {
        return getEntity().get(CreatureFall.class) != null;
    }

    @Override
    public boolean isSlappable(short playerId) {
        Interaction interaction = getEntity().get(Interaction.class);
        if (interaction == null || !interaction.slappable || isFalling()) {
            return false;
        }

        boolean imprisoned = getEntity().get(CreatureImprisoned.class) != null;
        return SlapRules.canSlapCreature(playerId, getOwnerId(), getControlId(), imprisoned);
    }

    @Override
    public void setSpatial(Spatial spatial) {
        stopWings();
        clearPortalGemEffect();
        clearFireEffect();
        clearFieryFeet();
        clearEyeGlow();
        clearChargeUpEffect();
        stopUnhappySound();
        stopAngryMoodSound();
        super.setSpatial(spatial);
        if (spatial != null && spatial.getControl(toniarts.openkeeper.view.animation.PreparedAnimationCache.class) == null) {
            int clips = Math.clamp(toniarts.openkeeper.Main.getUserSettings().getInteger(
                    toniarts.openkeeper.game.data.Settings.Setting.ANIMATION_CACHE_CLIPS),0,32);
            long bytes = Math.clamp(toniarts.openkeeper.Main.getUserSettings().getInteger(
                    toniarts.openkeeper.game.data.Settings.Setting.ANIMATION_CACHE_KIB),0,4096) * 1024L;
            if (clips > 0) spatial.addControl(new toniarts.openkeeper.view.animation.PreparedAnimationCache(clips,bytes));
        }
        if (spatial == null) {
            stopDigSound();
        }

        if (spatial != null) {
            updateModelScale();
            if (currentState != null) {
                playAnimation(currentState);
            }
        }
    }

    private void updateModelScale() {
        CreatureComponent creature = getEntity().get(CreatureComponent.class);
        float scale = creature != null ? creature.modelScale : getDataObject().getScale();
        if (usesChickenMesh(currentState)) {
            scale = 1f;
        }
        if (spatial.getLocalScale().x != scale) {
            spatial.setLocalScale(scale);
        }
    }

    @Override
    public void cleanup() {
        if (spatial != null) {
            var cache = spatial.getControl(toniarts.openkeeper.view.animation.PreparedAnimationCache.class);
            if (cache != null) cache.clear();
        }
        stopUnhappySound();
        stopAngryMoodSound();
        stopDigSound();
        stopWings();
        clearPortalGemEffect();
        if (speedBlurTrail != null) {
            speedBlurTrail.remove();
        }
        if (attackTrail != null) {
            attackTrail.remove();
        }
        clearFireEffect();
        clearFieryFeet();
        clearEyeGlow();
        clearChargeUpEffect();
        super.cleanup();
    }

    @Override
    public String getTooltip(short playerId) {
        return getText(playerId, "2841");
    }

    /**
     * The text the Query Tool shows of the creature, DK II's 0x48D340. Own
     * creatures show their name, blood group, wage and the gold they hold
     *
     * @param playerId the player asking
     * @return the text, empty for another keeper's creature
     */
    public String getQueryText(short playerId) {
        return getText(playerId, "2409");
    }

    private String getText(short playerId, String ownCreatureTextId) {

        // Like DK II, only own creatures, heroes and neutral creatures have a tooltip, other keepers' creatures have none
        String tooltip;
        if (getOwnerId() == playerId) {

            // The Horned Reaper has a text of its own (0x48D880, 0x48D340)
            tooltip = Utils.getMainTextResourceBundle().getString(
                    getDataObject().getFlags().contains(Creature.CreatureFlag.IS_HORNY) ? "2793" : ownCreatureTextId);
        } else if (getOwnerId() == Player.GOOD_PLAYER_ID) {
            tooltip = Utils.getMainTextResourceBundle().getString("2412");
        } else if (getOwnerId() == Player.NEUTRAL_PLAYER_ID) {
            tooltip = Utils.getMainTextResourceBundle().getString("2415");
        } else {
            return "";
        }

        return textParser.parseText(tooltip, getEntity(), getDataObject());
    }


    @Override
    public boolean isStopAnimation() {
        return super.isStopAnimation()
                || walkEnding && (currentState == Creature.AnimationType.WALK || currentState == Creature.AnimationType.RUN)
                || (currentState != Creature.AnimationType.WALK
                && currentState != Creature.AnimationType.RUN && currentState != Creature.AnimationType.STEALTH_WALK
                && currentState != Creature.AnimationType.DRUNKED_WALK
                && currentState != Creature.AnimationType.DRAG
                && currentState != Creature.AnimationType.IN_HAND
                && currentState != Creature.AnimationType.TORTURED_CHAIR_SKELETON
                && (!isWorkAnimation() || isPlayedOut()) && !isAngryAgain());
    }

    @Override
    public void onAnimationCycleDone() {
        playsDone++;
        walkEnded |= walkEnding;
    }

    /**
     * Tells whether the creature is about to arrive. Its walk then goes on to
     * the end of the cycle and to its end part
     *
     * @param walkEnding whether the walk isn't repeated any more
     * @return true if the creature walks on after all and has to start the
     * walk again
     */
    public boolean setWalkEnding(boolean walkEnding) {

        // A walk without an end part stops on its last frame in DK II, and the creature glides on to where it stands.
        // In the film it walks until it stands and the poses are blended
        if (PoseBlend.SECONDS > 0 && activeAnimation != null
                && !activeAnimation.getFlags().contains(ArtResource.ArtResourceFlag.HAS_END_ANIMATION)) {
            walkEnding = false;
        }
        this.walkEnding = walkEnding;
        if (walkEnding || !walkEnded) {
            return false;
        }
        walkEnded = false;
        lastAttempt = null;
        activeRequest = null;
        return true;
    }

    /**
     * A gambler plays its animation four times and the big winner its dance
     * once. The next animation only comes on a game turn, until then they stay
     * on the last frame instead of starting another play (DKII.EXE 0x496AA0)
     */
    private boolean isPlayedOut() {
        TaskComponent task = getEntity().get(TaskComponent.class);
        if (task != null && task.taskType == TaskType.GAMBLE) {
            return playsDone >= CreatureViewSystem.GAMBLE_PLAYS;
        }
        CreatureAi creatureAi = getEntity().get(CreatureAi.class);
        return currentState == Creature.AnimationType.DANCE && creatureAi != null
                && creatureAi.getCreatureState() == CreatureState.CELEBRATING && playsDone > 0;
    }

    /**
     * An angry prisoner plays the animation as many times as its state is
     * long, and then stays on the last frame until the state is over (DKII.EXE
     * 0x496AA0)
     */
    private boolean isAngryAgain() {
        return isAngryPrisoner() && playsDone < Math.round(getEntity().get(CreatureAi.class).stateDuration
                / CreatureController.getAnimationTime(getDataObject(), Creature.AnimationType.ANGRY));
    }

    private boolean isAngryPrisoner() {
        CreatureAi creatureAi = getEntity().get(CreatureAi.class);
        return currentState == Creature.AnimationType.ANGRY && creatureAi != null
                && creatureAi.getCreatureState() == CreatureState.IMPRISONED;
    }

    /**
     * Play the confirmed slap once, independently of the creature's ongoing activity.
     * The slap event already supplies the voice. Starting a normal recoil through
     * setTargetState would also play the combat hit sound.
     */
    public void playSlapRecoil() {
        if (spatial == null || AnimationLoader.isHidden(spatial) || targetState == null
                || !canRecoil(targetState) || frozen || drawnAsChicken || isChicken() || getEntity().get(Death.class) != null) {
            return;
        }
        ArtResource recoil = getDataObject().getAnimation(Creature.AnimationType.RECOIL_FORWARDS);
        if (recoil == null || recoil.getType() != ArtResource.ArtResourceType.ANIMATING_MESH) {
            return;
        }

        // Without a model the creature just goes on with what it does
        if (playAnimation(Creature.AnimationType.RECOIL_FORWARDS) && interruptedBySlap == null) {
            interruptedBySlap = targetState;
        }
    }

    private static boolean canRecoil(Creature.AnimationType state) {
        return switch (state) {
            case IN_HAND, DRAGGED, DIE, DEATH_POSE, FALLBACK, STUNNED, GET_UP,
                    TORTURED_WHEEL, TORTURED_CHAIR, TORTURED_CHAIR_SKELETON -> false;
            default -> true;
        };
    }

    /**
     * Work may give way to idling or walking on the same tick as the slap.
     * New actions such as attacks, pickup and death take over immediately.
     *
     * @param state the new state of the creature
     * @return true if the new state has to wait for the end of the recoil
     */
    private boolean outlastsSlap(Creature.AnimationType state) {
        if (interruptedBySlap == null) {
            return false;
        }
        boolean waits = state == interruptedBySlap || switch (state) {
            case STAND_STILL, IDLE_1, IDLE_2, IDLE_3, IDLE_4, IDLE_3_1, IDLE_4_1, DRUNKED_IDLE,
                    WALK, RUN, DRUNKED_WALK, STEALTH_WALK, BACK_OFF -> true;
            default -> false;
        };
        stateAfterSlap = null;
        if (!waits) {
            interruptedBySlap = null;
        }
        return waits;
    }

    /**
     * Goes on with what the creature does by now. An activity that is still the
     * same goes on where it would be without the slap, and isn't heard again
     */
    private void resumeAfterSlap() {
        boolean unchanged = interruptedBySlap == targetState;
        CreatureViewState state = stateAfterSlap;
        interruptedBySlap = null;
        stateAfterSlap = null;
        if (state != null) {
            lastAttempt = null;
            setViewState(getDataObject(), state);
        } else if (!unchanged) {
            setTargetState(targetState);
        } else if (playAnimation(targetState) && activeRequest != null) {
            bindPlaybackClock();
        }
    }

    // Resolve the visual once per start. Keep the action for sounds, looping and interruptions.
    static Creature.AnimationType playbackSlot(Creature creature, Creature.AnimationType action, BooleanSupplier chooseAlternative) {
        if (action == Creature.AnimationType.DIG) {
            // Dig action 2 requests slot 5 (0x4951B6), the same swing timed by DigTileTask.
            ArtResource swing = creature.getAnimation(Creature.AnimationType.MELEE_ATTACK);
            if (swing != null && swing.getType() != ArtResource.ArtResourceType.NONE) {
                return Creature.AnimationType.MELEE_ATTACK;
            }
        }
        // Combat already chose its swing on the server. Only roll here for the idle clips.
        if ((action == Creature.AnimationType.IDLE_1 || action == Creature.AnimationType.IDLE_2)
                && creature.hasFirstAlternative(action) && chooseAlternative.getAsBoolean()) {
            return Creature.AnimationType.SWIPE;
        }
        return action;
    }

    private boolean playAnimation(Creature.AnimationType animation) {
        // DK II keeps advancing the skeleton descriptor during a shock (0x48C124).
        // Its animation clock wraps back to the start at the end of each cycle (0x4B3F67).
        LoopMode playbackMode = animation == Creature.AnimationType.TORTURED_CHAIR_SKELETON ? LoopMode.Loop : null;
        Creature.AnimationType slot = playbackSlot(getDataObject(), animation, ThreadLocalRandom.current()::nextBoolean);
        ArtResource resource = getAnimationData(slot);
        boolean variantTextures = resource == getDataObject().getAnimationForState(getAvailableAnimation(slot))
                && getDataObject().getFlags() != null && getDataObject().getFlags().contains(CreatureFlag.IS_UNIQUE);
        PoseBlend blend = PoseBlend.from(getSpatial(), PoseBlend.SECONDS);
        if (AnimationLoader.playAnimation(getSpatial(), resource, (name, art) -> {
                Spatial model = animation == Creature.AnimationType.DRAG
                        ? AssetUtils.loadModelWithAuthoredTranslations(assetManager, name, art)
                        : AssetUtils.loadModel(assetManager, name, art);
                if (variantTextures)
                    CreatureVariantTextures.apply(model,assetManager);

                // Here and not on the played model, a retained model keeps its arcs
                if (animation == Creature.AnimationType.TORTURED_CHAIR && name.equals(art.getName())
                        && ((Node) model).getChild(0) instanceof Node seatedMesh)
                    ProceduralMeshFactory.attachElectricChairBodyArc(seatedMesh,assetManager);
                double fps = toniarts.openkeeper.animation.AnimationTiming.framesPerSecond(art);
                if (gameTime == LOCAL_TIME) toniarts.openkeeper.view.animation.TextureAnimationControl.install(model,fps);
                else toniarts.openkeeper.view.animation.TextureAnimationControl.install(model,()->gameTime.getAsDouble(),fps);
                return model;
            }, false, playbackMode)
                != AnimationLoader.PlaybackResult.STARTED) return false;
        if (blend != null) {
            blend.start(getSpatial());
        }
        activeAnimation = resource;
        visualRequestActive = true;
        isAnimationPlaying = true;
        currentState = animation;
        stepMarks = FootstepSounds.getMarks(getDataObject(), getAvailableAnimation(animation));
        normalizedStepMarks = stepMarks == null ? null : new toniarts.openkeeper.view.animation.FootstepMarkers(
                stepMarks, toniarts.openkeeper.animation.AnimationTiming.framesPerSecond(resource));
        previousMarkerAge = Double.NaN;
        previousStepTime = -1;
        playsDone = 0;
        walkEnded = false;
        CreatureAi creatureAi = getEntity().get(CreatureAi.class);
        playedStateStartTime = creatureAi != null ? creatureAi.stateStartTime : 0;
        return true;
    }

    /**
     * A frozen creature is held in its pose, covered in ice, until it thaws
     * (0x48BE50)
     */
    private void updateFrozen() {
        boolean nowFrozen = getEntity().get(Frozen.class) != null;
        if (spatial == null || !nowFrozen && !frozen) {
            return;
        }
        if (!nowFrozen) {

            // The animation goes on from where it was held
            AnimationLoader.resumeAnimations(spatial);
            double origin = gameTime.getAsDouble() - AnimationLoader.getPlaybackAge(spatial);
            if (visualRequestActive && !walked && Double.isFinite(origin)) {
                presentationOrigin = origin;
                AnimationLoader.bindPlaybackClock(spatial, () -> gameTime.getAsDouble(), origin);
            }
        } else if (!AnimationLoader.isPaused(spatial)) {
            AnimationLoader.pauseAnimations(spatial);
        }
        if (nowFrozen != frozen) {
            frozen = nowFrozen;
            updateFrozenTexture();
        }
    }

    private void updateFrozenTexture() {
        for (Spatial child : ((Node) spatial).getChildren()) {
            if (!Boolean.FALSE.equals(child.getUserData(AssetUtils.USER_DATA_KEY_REMOVABLE))) {
                child.depthFirstTraversal(node -> {
                    if (node instanceof Geometry geometry) {
                        updateFrozenTexture(geometry);
                    }
                });
            }
        }
    }

    private void updateFrozenTexture(Geometry geometry) {
        Material material = geometry.getMaterial();
        Texture thawed = geometry.getUserData(THAWED_TEXTURE);
        if (!frozen && thawed != null) {
            material.setTexture("DiffuseMap", thawed);
            geometry.setUserData(THAWED_TEXTURE, null);
        } else if (frozen && thawed == null && material != null && material.getTextureParam("DiffuseMap") != null) {
            geometry.setUserData(THAWED_TEXTURE, material.getTextureParam("DiffuseMap").getTextureValue());
            Material ice = material.clone();
            ice.setTexture("DiffuseMap", AssetUtils.enableWorldTextureMipmaps(assetManager.loadTexture(new TextureKey(
                    AssetUtils.getCanonicalAssetKey(AssetsConverter.TEXTURES_FOLDER + "/" + FROZEN_TEXTURE + ".png"), false))));
            geometry.setMaterial(ice);
        }
    }

    @Override
    protected void controlUpdate(float tpf) {
        super.controlUpdate(tpf);
        if (interruptedBySlap != null && !isAnimationPlaying) {
            resumeAfterSlap();
        }
        updateFrozen();
        updateOpacity(tpf);
        markersRendered = false;
        updatePortalGemEffect(tpf);
        updateFireEffect(tpf);
        updateFieryFeet(tpf);
        updateEyeGlow(tpf);
        updateChargeUpEffect(tpf);

        // The Chicken spell changes the look, and back again when it wears off
        boolean nowChicken = isDrawnAsChicken();
        if (nowChicken != drawnAsChicken) {
            ArtResource before = currentState != null ? getAnimationData(currentState) : null;
            drawnAsChicken = nowChicken;
            if (interruptedBySlap != null) {
                resumeAfterSlap();
            } else if (currentState != null && before != getAnimationData(currentState)) {
                playAnimation(currentState);
            }
        }

        if (spatial != null) {
            updateModelScale();
        }

        // A prisoner can get angry again on the very tick it was done with it
        if (targetState == currentState && isAngryPrisoner() && getEntity().get(CreatureAi.class).stateStartTime != playedStateStartTime) {
            playAnimation(currentState);
        }

        // The trails behind the limbs, of a creature that was sped up and of a swing or a cast
        boolean blur = getEntity().get(SpeedBlur.class) != null;
        boolean attack = ATTACK_ANIMATIONS.contains(currentState);
        if ((blur || attack) && Main.getUserSettings().getInteger(Setting.MACHINE_SPEC_LEVEL) <= TRAIL_MACHINE_SPEC_LEVEL) {
            blur = false;
            attack = false;
        }
        speedBlurTrail = updateTrail(speedBlurTrail, blur, KmfModelLoader.SPEED_BLUR_POINTS, CreatureTrail.SPEED_BLUR);
        attackTrail = updateTrail(attackTrail, attack, KmfModelLoader.ATTACK_TRAIL_POINTS, CreatureTrail.ATTACK);

        // The moods are heard whatever the animation is up to
        updateMood();
        updateUnhappySound();
        updateAngryMoodSound();

        if (AnimationLoader.isPaused(spatial) || !visualRequestActive || requestedState != currentState) {
            previousStepTime = -1;
            previousMarkerAge = Double.NaN;
            return;
        }

        // A creature in the hand talks, one line every few seconds as long as it is held. It is heard at the hand
        if (currentState == Creature.AnimationType.IN_HAND) {
            long now = System.currentTimeMillis();
            if (now >= nextInHandSound) {
                nextInHandSound = now + IN_HAND_SOUND_INTERVAL_MS;
                String category = getDataObject().getSoundCategory();
                if (category != null && !category.isEmpty()) {
                    SoundManager.playSound(category, ThingSounds.IN_HAND);
                }
            }
        } else {
            nextInHandSound = 0;
        }

        updateDigSound();
        updateWings(tpf);
        playFootsteps();
    }

    /**
     * Is the creature not to be seen, before it fades in or once it has faded
     * out. Its model isn't drawn then
     *
     * @return true if the creature is invisible
     */
    public boolean isFadedOut() {
        return drawnOpacity == 0 && targetOpacity == 0;
    }

    /**
     * Fades the creature in or out. The server sets its opacity on each game
     * tick, here it changes smoothly in between. Only a creature that isn't to
     * be seen yet is gone at once, also if it is fading in already when its
     * view comes
     */
    private void updateOpacity(float tpf) {
        Opacity opacity = getEntity().get(Opacity.class);
        float target = opacity != null ? opacity.opacity / (float) Opacity.OPAQUE : 1;
        if (target != targetOpacity) {
            targetOpacity = target;
            if (drawnOpacity == 1 && (target == 0 || !opacityKnown)) {
                drawnOpacity = 0;
            }
            fadeSpeed = Math.abs(target - drawnOpacity) * ticksPerSecond * gameSpeed;
        }
        opacityKnown = true;
        if (drawnOpacity == target && fadedMaterials.isEmpty()) {
            return;
        }
        drawnOpacity = drawnOpacity < target ? Math.min(target, drawnOpacity + fadeSpeed * tpf)
                : Math.max(target, drawnOpacity - fadeSpeed * tpf);

        // Taken off before its value changes, it is found by its value
        spatial.removeMatParamOverride(opacityOverride);
        if (drawnOpacity == 1) {
            spatial.setQueueBucket(RenderQueue.Bucket.Inherit);
            fadedMaterials.forEach(material -> material.getAdditionalRenderState().setBlendMode(RenderState.BlendMode.Off));
            fadedMaterials.clear();
            return;
        }
        opacityOverride.setValue(drawnOpacity);
        spatial.addMatParamOverride(opacityOverride);
        spatial.setQueueBucket(RenderQueue.Bucket.Transparent);

        // Each animation is a model of its own and comes when it is played. What is translucent anyway stays as it is
        spatial.depthFirstTraversal(child -> {
            if (child instanceof Geometry geometry && geometry.getMaterial().getMaterialDef().getMaterialParam("Opacity") != null
                    && geometry.getMaterial().getAdditionalRenderState().getBlendMode() == RenderState.BlendMode.Off) {
                geometry.getMaterial().getAdditionalRenderState().setBlendMode(RenderState.BlendMode.Alpha);
                fadedMaterials.add(geometry.getMaterial());
            }
        });
    }

    private CreatureTrail updateTrail(CreatureTrail trail, boolean shown, String pointsKey, ColorRGBA color) {
        if (shown && trail == null) {
            trail = new CreatureTrail(assetManager, pointsKey, color);
        }
        if (trail != null) {
            trail.update(spatial, shown);
        }
        return trail;
    }

    /**
     * How fast the shown animation plays for a step of the creature. DK II
     * (0x48BE50, 0x4B41E0) plays the walk and the run by the speed of the
     * creature: the start distance of the animation is the speed, in 1/4096
     * tiles a second, at which its frames play at their own frame rate. A step
     * is measured as its longer side plus half the shorter one, and the
     * animation plays less than a cycle a tick. Without a start distance it
     * doesn't play. Other animations play at the game speed.
     *
     * @param dx the step along x, in tiles
     * @param dz the step along z, in tiles
     * @param tpf how long the step took, in seconds
     * @return the speed for the animation, 1 plays it at
     * {@link KmfModelLoader#FRAMES_PER_SECOND}
     */
    float getWalkSpeed(float dx, float dz, float tpf) {

        // A chicken has only its walk, standing it holds still on it
        if (drawnAsChicken && currentState == Creature.AnimationType.STAND_STILL) {
            return 0;
        }
        ArtResource animation = getAnimationData(currentState);
        if ((currentState != Creature.AnimationType.WALK && currentState != Creature.AnimationType.RUN) || animation == null) {
            return gameSpeed;
        }
        Number startDistance = animation.getData(ArtResource.KEY_START_DIST);
        Number fps = animation.getData(ArtResource.KEY_FPS);
        if (startDistance == null || startDistance.floatValue() <= 0 || fps == null || tpf <= 0) {
            return 0;
        }

        float longer = Math.max(Math.abs(dx), Math.abs(dz));
        float shorter = Math.min(Math.abs(dx), Math.abs(dz));
        float framesPerSecond = fps.floatValue() * (longer + shorter / 2) * 4096 / startDistance.floatValue() / tpf;
        Number frames = animation.getData(ArtResource.KEY_FRAMES);
        if (frames != null && ticksPerSecond > 0) {
            framesPerSecond = Math.min(framesPerSecond, frames.floatValue() * ticksPerSecond * gameSpeed * 4095 / 4096);
        }
        return framesPerSecond / KmfModelLoader.FRAMES_PER_SECOND;
    }

    /** Supplies the level definitions for the carried portal gem's sparkles, the fire, the fiery feet, the eye glow and the charge up. */
    public void setEffectManager(EffectManagerState effectManager) {
        clearPortalGemEffect();
        clearFireEffect();
        clearFieryFeet();
        clearEyeGlow();
        clearChargeUpEffect();
        this.effectManager = effectManager;
    }

    /**
     * Sets whether to show the effects that are in Dungeon Keeper II's data
     * but the original never shows. Off unless set
     *
     * @param unfinishedExtras true to show them
     */
    public void setUnfinishedExtras(boolean unfinishedExtras) {
        this.unfinishedExtras = unfinishedExtras;
    }

    private void updatePortalGemEffect(float tpf) {
        if (!(spatial instanceof Node node) || effectManager == null
                || getEntity().get(PortalGem.class) == null || getEntity().get(Death.class) != null
                || currentState == Creature.AnimationType.DEATH_POSE
                || currentState == Creature.AnimationType.IN_HAND) {
            clearPortalGemEffect();
            return;
        }
        if (portalGemEffect == null) {
            var effect = effectManager.getKwdFile().getEffect(PortalGemEffect.EFFECT_ID);
            if (effect == null) {
                return;
            }
            portalGemNode = new Node("Carried portal gem");
            // Animation changes hide model children; this attachment must survive them.
            portalGemNode.setUserData(AssetUtils.USER_DATA_KEY_REMOVABLE, false);
            node.attachChild(portalGemNode);
            portalGemEffect = new PortalGemEffect(effectManager);
            portalGemNode.attachChild(portalGemEffect);
        }
        portalGemEffect.advance(tpf);
    }

    /**
     * A creature on fire gives off the firey head effect at each of its fire
     * points every time it is drawn (DKII.EXE 0x5A3AA0, with the flag 0x48BE50
     * sets while the creature's fire timer runs)
     */
    private void updateFireEffect(float tpf) {
        if (!(spatial instanceof Node node) || effectManager == null
                || getEntity().get(OnFire.class) == null || getEntity().get(Death.class) != null
                || currentState == Creature.AnimationType.DEATH_POSE
                || currentState == Creature.AnimationType.IN_HAND) {
            clearFireEffect();
            return;
        }
        if (fireEffect == null) {
            if (effectManager.getKwdFile().getEffect(FIRE_EFFECT_ID) == null) {
                return;
            }
            fireEffect = new PortalGemEffect(effectManager, FIRE_EFFECT_ID);
            // Animation changes hide model children; this attachment must survive them.
            fireEffect.setUserData(AssetUtils.USER_DATA_KEY_REMOVABLE, false);
            node.attachChild(fireEffect);
        }
        fireEffect.advance(tpf);
    }

    private void clearFireEffect() {
        if (fireEffect != null) {
            fireEffect.clear();
            fireEffect.removeFromParent();
            fireEffect = null;
        }
    }

    /**
     * The Horned Reaper's feet burn all the time. DK II sets the flag for it
     * from the creature's IS_HORNY flag (0x48BE50) and the renderer makes the
     * effects at the feet points every time the creature is drawn (0x5A3AA0)
     */
    private void updateFieryFeet(float tpf) {
        if (!(spatial instanceof Node node) || effectManager == null
                || !getDataObject().getFlags().contains(CreatureFlag.IS_HORNY)
                || getEntity().get(Death.class) != null
                || currentState == Creature.AnimationType.DEATH_POSE
                || currentState == Creature.AnimationType.IN_HAND) {
            clearFieryFeet();
            return;
        }
        if (fieryFeetEffects.isEmpty()) {
            for (int effectId : new int[]{FIERY_FEET_EFFECT_ID, STEAMING_FEET_EFFECT_ID, FIRE_STEP_EFFECT_ID}) {
                if (effectManager.getKwdFile().getEffect(effectId) != null) {
                    PortalGemEffect effect = new PortalGemEffect(effectManager, effectId);
                    // Animation changes hide model children; this attachment must survive them.
                    effect.setUserData(AssetUtils.USER_DATA_KEY_REMOVABLE, false);
                    node.attachChild(effect);
                    fieryFeetEffects.put(effectId, effect);
                }
            }
        }
        for (PortalGemEffect effect : fieryFeetEffects.values()) {
            effect.advance(tpf);
        }
    }

    private void clearFieryFeet() {
        for (PortalGemEffect effect : fieryFeetEffects.values()) {
            effect.clear();
            effect.removeFromParent();
        }
        fieryFeetEffects.clear();
    }

    /**
     * Like DK II (0x5A3AA0), the feet give off the steaming feet on a water
     * tile and the fiery feet elsewhere. Off water, every feet point at floor
     * height also leaves a fire step
     */
    private void requestFieryFeet(Node root) {
        boolean water = waterCheck.test(root.getWorldTranslation());
        PortalGemEffect feet = fieryFeetEffects.get(water ? STEAMING_FEET_EFFECT_ID : FIERY_FEET_EFFECT_ID);
        PortalGemEffect step = water ? null : fieryFeetEffects.get(FIRE_STEP_EFFECT_ID);

        // The feet points follow each other from the first feet id
        Vector3f footPoint = new Vector3f();
        for (int id = ControlPointType.FIERY_FEET.getFirstId(); id <= ControlPointType.FIERY_FEET.getLastId()
                && AnimationLoader.getControlPoint(root, id, footPoint) != null; id++) {
            root.localToWorld(footPoint, footPoint);
            if (feet != null) {
                feet.request(footPoint);
            }
            if (step != null && Math.abs(footPoint.y - floorHeight.applyAsDouble(footPoint)) < FIRE_STEP_HEIGHT) {
                step.request(footPoint);
            }
        }
    }

    /**
     * The Horned Reaper's eyes glow for a moment when it goes into a fight, that
     * is when it gets an attack target after a while without one. A new target
     * in the same fight doesn't start the glow again. DK II has the head point
     * (7000) and the effect in its data but never starts it, so it only shows
     * with the unfinished extras on
     */
    private void updateEyeGlow(float tpf) {
        if (!unfinishedExtras || !(spatial instanceof Node node) || effectManager == null
                || !getDataObject().getFlags().contains(CreatureFlag.IS_HORNY)) {
            clearEyeGlow();
            return;
        }
        boolean fighting = getEntity().get(AttackTarget.class) != null;
        if (fighting && timeWithoutTarget >= EYE_GLOW_REST_SECONDS) {
            eyeGlowLeft = EYE_GLOW_SECONDS;
        }
        timeWithoutTarget = fighting ? 0 : timeWithoutTarget + tpf;
        eyeGlowLeft = Math.max(0, eyeGlowLeft - tpf);
        if (eyeGlowLeft <= 0 || getEntity().get(Death.class) != null) {
            clearEyeGlow();
            return;
        }
        if (eyeGlowEffect == null) {
            if (effectManager.getKwdFile().getEffect(EYE_GLOW_EFFECT_ID) == null) {
                return;
            }
            eyeGlowEffect = new PortalGemEffect(effectManager, EYE_GLOW_EFFECT_ID);
            // Animation changes hide model children; this attachment must survive them.
            eyeGlowEffect.setUserData(AssetUtils.USER_DATA_KEY_REMOVABLE, false);
            node.attachChild(eyeGlowEffect);
        }
        eyeGlowEffect.advance(tpf);
    }

    private void clearEyeGlow() {
        if (eyeGlowEffect != null) {
            eyeGlowEffect.clear();
            eyeGlowEffect.removeFromParent();
            eyeGlowEffect = null;
        }
    }

    /**
     * A casting creature charges its spell up at its hand, the first launch
     * point, from the start of the cast until the shot leaves. DK II has the
     * point and the effects but never shows a charge up, and no data links a
     * spell to one. Which spell gets which effect is OpenKeeper's choice, by
     * the shot of the spell: fire for the Fireball and the Firebombs, the
     * frost, drain and lightning effects for Freeze, Drain and Lightning, and
     * the spiral for the others. It only shows with the unfinished extras on
     */
    private void updateChargeUpEffect(float tpf) {
        CastShot castShot = getEntity().get(CastShot.class);
        if (!unfinishedExtras || !(spatial instanceof Node node) || effectManager == null
                || castShot == null || getEntity().get(Death.class) != null
                || currentState == Creature.AnimationType.DEATH_POSE
                || currentState == Creature.AnimationType.IN_HAND) {
            clearChargeUpEffect();
            return;
        }
        if (chargeUpSpellId != castShot.creatureSpellId) {
            clearChargeUpEffect();
        }
        if (chargeUpEffect == null) {
            CreatureSpell spell = effectManager.getKwdFile().getCreatureSpellById(castShot.creatureSpellId);
            int effectId = CHARGE_UP_EFFECT_ID;
            float sizeFactor = CHARGE_UP_SIZE_FACTOR;

            // The elements of the spiral, drain and lightning effects don't move
            float speedFactor = 1;
            switch (spell != null ? spell.getShotTypeId() : 0) {
                case 1, 16, 56 -> {
                    effectId = FIRE_CHARGE_UP_EFFECT_ID;
                    sizeFactor = FIRE_CHARGE_UP_SIZE_FACTOR;
                    speedFactor = FIRE_CHARGE_UP_SPEED_FACTOR;
                }
                case 8 -> {
                    effectId = FREEZE_CHARGE_UP_EFFECT_ID;
                    sizeFactor = FREEZE_CHARGE_UP_SIZE_FACTOR;
                    speedFactor = FREEZE_CHARGE_UP_SPEED_FACTOR;
                }
                case 42 -> {
                    effectId = DRAIN_CHARGE_UP_EFFECT_ID;
                    sizeFactor = DRAIN_CHARGE_UP_SIZE_FACTOR;
                }
                case 30 -> {
                    effectId = LIGHTNING_CHARGE_UP_EFFECT_ID;
                    sizeFactor = LIGHTNING_CHARGE_UP_SIZE_FACTOR;
                }
            }
            if (effectManager.getKwdFile().getEffect(effectId) == null) {
                return;
            }
            chargeUpSpellId = castShot.creatureSpellId;
            chargeUpEffect = new PortalGemEffect(effectManager, effectId);
            chargeUpEffect.setSizeFactor(sizeFactor);
            chargeUpEffect.setSpeedFactor(speedFactor);
            // Animation changes hide model children; this attachment must survive them.
            chargeUpEffect.setUserData(AssetUtils.USER_DATA_KEY_REMOVABLE, false);
            node.attachChild(chargeUpEffect);
        }
        chargeUpEffect.advance(tpf);
    }

    private void clearChargeUpEffect() {
        if (chargeUpEffect != null) {
            chargeUpEffect.clear();
            chargeUpEffect.removeFromParent();
            chargeUpEffect = null;
        }
    }

    @Override
    protected void controlRender(RenderManager renderManager, ViewPort viewPort) {
        if (markersRendered || AnimationLoader.isHidden(spatial)) {
            return;
        }

        markersRendered = true;

        Node root = (Node) spatial;
        if (fireEffect != null) {

            // The fire points follow each other from the first fire id in every model
            Vector3f firePoint = new Vector3f();
            for (int id = ControlPointType.FIRE.getFirstId(); id <= ControlPointType.FIRE.getLastId()
                    && AnimationLoader.getControlPoint(root, id, firePoint) != null; id++) {
                fireEffect.request(root.localToWorld(firePoint, firePoint));
            }
        }
        if (!fieryFeetEffects.isEmpty()) {
            requestFieryFeet(root);
        }
        Vector3f eyes = eyeGlowEffect != null
                ? AnimationLoader.getControlPoint(root, ControlPointType.REAPER_HEAD.getFirstId(), new Vector3f()) : null;
        if (eyes != null) {
            eyeGlowEffect.request(root.localToWorld(eyes, eyes));
        }

        // Creatures without the point, like the Elven Archer and the Monk, show no charge up
        Vector3f hand = chargeUpEffect != null
                ? AnimationLoader.getControlPoint(root, ControlPointType.LAUNCH_POINT.getFirstId(), new Vector3f()) : null;
        if (hand != null) {
            chargeUpEffect.follow(root.localToWorld(hand, hand));
        }
        if (portalGemEffect == null) {
            return;
        }

        Vector3f point = AnimationLoader.getControlPoint(
                root, KmfModelMarkers.PORTAL_GEM, new Vector3f());

        if (point != null) {
            portalGemEffect.request(root.localToWorld(point, point));
            return;
        }

        // Fall back to the markers for static models.
        spatial.depthFirstTraversal(child -> {
            if (Integer.valueOf(KmfModelMarkers.PORTAL_GEM)
                    .equals(child.getUserData(KmfModelMarkers.MARKER_ID))
                    && child.getCullHint() != Spatial.CullHint.Always) {
                portalGemEffect.request(child.getWorldTranslation());
            }
        });
    }

    private void clearPortalGemEffect() {
        if (portalGemEffect != null) {
            portalGemEffect.clear();
            portalGemEffect = null;
        }
        if (portalGemNode != null) {
            portalGemNode.removeFromParent();
            portalGemNode = null;
        }
    }

    private void updateMood() {
        CreatureMood mood = getEntity().get(CreatureMood.class);
        if (mood != lastMood) {
            lastMood = mood;
            int threshold = CreatureMood.toRuntimeThreshold(getDataObject().getAttributes().getUnhappyThreshold());
            unhappy = mood != null && threshold > 0 && mood.getState(threshold) == 1;
            if (!unhappy) {
                reactedToUnhappiness = false;
            }
            angry = mood != null && threshold > 0 && mood.getState(threshold) == 2;
            if (!angry) {
                reactedToAnger = false;
            }
        }
    }

    private void updateAngryMoodSound() {
        Health health = getEntity().get(Health.class);
        if (!angry || !isHeard()
                || getOwnerId() <= Player.NEUTRAL_PLAYER_ID || health == null || health.health <= 0
                || getEntity().get(Death.class) != null || getEntity().get(InHand.class) != null
                || currentState == Creature.AnimationType.IN_HAND || isChicken()) {
            stopAngryMoodSound();
            return;
        }

        // One reaction per angry period, even if the dominant complaint changes.
        if (!reactedToAnger && SoundManager.isInitialized() && !SoundManager.getEngine().isPaused()) {
            reactedToAnger = true;
            if (currentState == Creature.AnimationType.ANGRY || SoundManager.isPlaying(angryAnimationSound)) {
                return;
            }
            angryMoodSound = ThingSounds.play(getDataObject().getSoundCategory(), ThingSounds.CREATURE_ANGRY,
                    spatial.getWorldTranslation());
        }
    }

    private void stopAngryMoodSound() {
        if (angryMoodSound != SoundEngine.NO_HANDLE) {
            SoundManager.stopSound(angryMoodSound);
            angryMoodSound = SoundEngine.NO_HANDLE;
        }
    }

    private void updateUnhappySound() {
        Health health = getEntity().get(Health.class);
        if (!unhappy || !isHeard()
                || getOwnerId() <= Player.NEUTRAL_PLAYER_ID || health == null || health.health <= 0
                || getEntity().get(Death.class) != null || getEntity().get(InHand.class) != null
                || currentState == Creature.AnimationType.IN_HAND || isChicken()) {
            stopUnhappySound();
            return;
        }

        // One reaction per unhappy period, even if the dominant complaint changes.
        if (!reactedToUnhappiness && SoundManager.isInitialized() && !SoundManager.getEngine().isPaused()) {
            reactedToUnhappiness = true;
            unhappySound = ThingSounds.play(getDataObject().getSoundCategory(), ThingSounds.CREATURE_UNHAPPY,
                    spatial.getWorldTranslation());
        }
    }

    private void stopUnhappySound() {
        if (unhappySound != SoundEngine.NO_HANDLE) {
            SoundManager.stopSound(unhappySound);
            unhappySound = SoundEngine.NO_HANDLE;
        }
    }

    // DK II 0x48FE30 checks local possession, then the emitting creature's type.
    // Only the ordinary Firefly (12) and Fairy (20) use 338, even when a variant shares their bank.
    private void updateWings(float tpf) {
        Creature creature = getDataObject();
        if (creature.getCreatureId() != 12 && creature.getCreatureId() != 20) {
            return;
        }
        if (possessedModel.get() == null || !isHeard() || !creature.getFlags().contains(CreatureFlag.CAN_FLY)
                || isChicken() || getEntity().get(Death.class) != null || !isAirborne(currentState)) {
            stopWings();
            return;
        }

        SoundEngine engine = SoundManager.getEngine();
        if (engine == null) {
            return;
        }
        var tile = WorldUtils.vectorToPoint(spatial.getWorldTranslation());
        if (wingSound != SoundEngine.NO_HANDLE && engine.move(wingSound, tile)) {
            return;
        }
        wingRetry -= tpf;
        if (wingRetry <= 0) {
            wingSound = ThingSounds.play(creature.getSoundCategory(), ThingSounds.CREATURE_WINGS, tile);
            wingRetry = wingSound == SoundEngine.NO_HANDLE ? 1f / Math.max(1, ticksPerSecond) : 0;
        }
    }

    private static boolean isAirborne(Creature.AnimationType animation) {
        return switch (animation) {
            case null -> false;
            case IN_HAND, DRAGGED, STUNNED, FALLBACK, GET_UP, SLEEPING, DIE, DEATH_POSE,
                    TORTURED_WHEEL, TORTURED_CHAIR, TORTURED_CHAIR_SKELETON -> false;
            default -> true;
        };
    }

    private void stopWings() {
        if (wingSound != SoundEngine.NO_HANDLE) {
            SoundManager.stopSound(wingSound);
            wingSound = SoundEngine.NO_HANDLE;
        }
        wingRetry = 0;
    }

    /**
     * The native work animation begins at the strike pose. Sound it when the
     * main animation reaches that pose, after any wind-up, and when it wraps
     * back to it. Clip completion alone never requests another sound.
     */
    private void updateDigSound() {
        // The possessed creature strikes blow by blow, each one brings its own sound
        if (currentState == Creature.AnimationType.DIG && possessedModel.get() == spatial) {
            return;
        }
        if (currentState != Creature.AnimationType.DIG || targetState != Creature.AnimationType.DIG) {
            stopDigSound();
            return;
        }
        // The strikes are counted all the time, one that nobody hears is not caught up on
        double age = AnimationLoader.getPlaybackAge(spatial) - AnimationLoader.getMainStartDelay(spatial);
        double period = AnimationLoader.getWrapPeriod(spatial);
        long strikes = age >= 0 ? (period > 0 ? (long) (age / period) : 0) : -1;
        boolean strike = strikes >= 0 && strikes != digStrikes;
        digStrikes = strikes;

        TaskComponent task = getEntity().get(TaskComponent.class);
        if (!isHeard() || task == null || task.taskType != TaskType.DIG_TILE || !task.taskStarted
                || task.targetLocation == null) {
            stopDigSound();
            return;
        }
        int event = ThingSounds.getDigEvent(terrainLookup.apply(task.targetLocation));
        if (event == -1) {
            stopDigSound();
            return;
        }
        if (task.taskId != digTaskId || !Objects.equals(task.targetLocation, digTarget) || event != digEvent) {
            stopDigSound();
            digTaskId = task.taskId;
            digTarget = task.targetLocation;
            digEvent = event;
        }
        if (strike && !SoundManager.isPlaying(digSound)) {
            digSound = ThingSounds.play(getDataObject().getSoundCategory(), event, spatial.getWorldTranslation());
        }
    }

    private void stopDigSound() {
        if (digSound != SoundEngine.NO_HANDLE) {
            SoundManager.stopSound(digSound);
            digSound = SoundEngine.NO_HANDLE;
        }
        digTaskId = -1;
        digTarget = null;
        digEvent = -1;
    }

    /**
     * Supplies terrain from the replicated client map, without entity lookups.
     *
     * @param terrainLookup the definition at a work target, or null if unavailable
     */
    public void setTerrainLookup(Function<Point, Terrain> terrainLookup) {
        this.terrainLookup = terrainLookup;
    }

    /**
     * A creature out of sight is not heard, but the one the player looks out of
     * is, although its model is hidden
     */
    private boolean isHeard() {
        return spatial != null && (!AnimationLoader.isHidden(spatial) || possessedModel.get() == spatial);
    }

    /**
     * A walking or running creature steps when the animation passes a footstep mark
     */
    private void playFootsteps() {
        int[] marks = stepMarks;
        if (marks == null || spatial == null || AnimationLoader.isHidden(spatial)) {
            previousStepTime = -1;
            previousMarkerAge = Double.NaN;
            return;
        }

        AnimComposer animComposer = getAnimComposer();
        Action action = animComposer != null ? animComposer.getCurrentAction() : null;
        if (action == null) {
            if (!stepWarningLogged) {
                stepWarningLogged = true;
                LOGGER.log(Logger.Level.WARNING, "No animation to follow for the footsteps of {0}", getDataObject().getName());
            }
            previousStepTime = -1;
            return;
        }

        float time = (float) animComposer.getTime(AnimComposer.DEFAULT_LAYER);
        double age = AnimationLoader.getPlaybackAge(spatial) - AnimationLoader.getMainStartDelay(spatial);
        if (previousStepTime >= 0) {
            int event = FootstepSounds.getStep(marks, previousStepTime, time, (float) action.getLength(),
                    toniarts.openkeeper.animation.AnimationTiming.framesPerSecond(activeAnimation));
            if (Double.isFinite(age) && Double.isFinite(previousMarkerAge)) {
                var mode = getPlaybackPolicy() == PlaybackPolicy.LOOP ? AnimationLoader.getLoopModeOnChannel(animComposer.getSpatial())
                        : toniarts.openkeeper.view.animation.LoopMode.DontLoop;
                long crossings = normalizedStepMarks.crossings(previousMarkerAge,age,action.getLength(),mode);
                // One audible catch-up per render update; the shared crowd budget applies afterward.
                event = crossings == 0 ? FootstepSounds.NO_STEP : event == FootstepSounds.NO_STEP ? FootstepSounds.STEP_A : event;
            }
            if (event != FootstepSounds.NO_STEP && FootstepSounds.tryAcquire(System.currentTimeMillis())) {
                LOGGER.log(Logger.Level.DEBUG, "Footstep {0} of {1} at {2}", Integer.toHexString(event), getDataObject().getName(), time);
                Vector3f position = spatial.getWorldTranslation();
                ThingSounds.play(getDataObject().getSoundCategory(),
                        FootstepSounds.getEvent(event, waterCheck.test(position)), position);
            }
        }
        previousStepTime = time;
        previousMarkerAge = age;
    }

    /**
     * @param waterCheck tells if a world position is on a water tile, creatures wade there
     */
    public void setWaterCheck(Predicate<Vector3f> waterCheck) {
        this.waterCheck = waterCheck;
    }

    /**
     * @param floorHeight gives the height of the floor at a world position, a bridge is higher than the ground
     */
    public void setFloorHeight(ToDoubleFunction<Vector3f> floorHeight) {
        this.floorHeight = floorHeight;
    }

    /**
     * @param possessedModel the creature the local player looks out of, or null in overhead view
     */
    public void setPossessedModel(Supplier<Spatial> possessedModel) {
        this.possessedModel = possessedModel;
    }

    /**
     * @param gameSpeed how fast the game runs, the animations keep up with it
     */
    public void setGameSpeed(float gameSpeed) {
        this.gameSpeed = gameSpeed;
    }

    private AnimComposer getAnimComposer() {
        ArtResource animation = activeAnimation;
        if (animation == null || !(spatial instanceof Node node)) {
            return null;
        }
        Spatial animNode = node.getChild(animation.getName());
        return animNode != null ? animNode.getControl(AnimComposer.class) : null;
    }

    @Override
    public void setTargetState(Creature.AnimationType state) {
        if (requestedState != state) acceptLogicalState(state);
        Creature.AnimationType previousTarget = targetState;
        super.setTargetState(state);
        if (outlastsSlap(state)) {
            return;
        }

        // Play immediately
        if (!Objects.equals(currentState, targetState) || !visualRequestActive) {
            // Task and animation changes can arrive in the same client update.
            super.controlUpdate(0);
            if (!playAnimation(state)) { super.setTargetState(previousTarget); holdFailedVisual(); return; }
            activeRequest = null;
            playStateSounds(state);
        }
    }

    private void playStateSounds(Creature.AnimationType state) {
        // State exit always releases a loop, including transitions hidden by fog.
        stopDigSound();
        if (isHeard()) {
            // The strikes of a dig are heard one by one as they land
            if (state == Creature.AnimationType.DIG && possessedModel.get() != spatial) {
                return;
            }
            int event = getActionSound(state);
            int handle;
            if (event == ThingSounds.CREATURE_ANGRY && SoundManager.isPlaying(angryMoodSound)) {
                handle = angryMoodSound;
            } else {
                handle = playVoice(event);
                if (event == ThingSounds.CREATURE_ANGRY) {
                    angryAnimationSound = handle;
                }
            }
            digSound = state == Creature.AnimationType.DIG ? handle : SoundEngine.NO_HANDLE;
        }
    }

    private int getActionSound(Creature.AnimationType state) {
        // Dummy training shares the melee animation, prisoners share the angry animation.
        TaskComponent task = getEntity().get(TaskComponent.class);
        if (state == Creature.AnimationType.MELEE_ATTACK && task != null && task.taskType == TaskType.TRAIN
                && task.taskStarted && task.targetEntity == null) {
            return ThingSounds.CREATURE_TRAIN;
        }
        if (state == Creature.AnimationType.ANGRY && getEntity().get(CreatureImprisoned.class) != null) {
            return ThingSounds.CREATURE_IMPRISONED;
        }
        // The Horned Reaper's praying slot is his pick-up of the Portal Gem, which has its own sound (0x4744F0)
        if (state == Creature.AnimationType.PRAYING && getDataObject().getFlags().contains(CreatureFlag.IS_HORNY)) {
            return -1;
        }
        return ThingSounds.getCreatureEvent(state);
    }

    private int playVoice(int event) {
        if (event < 0) {
            return SoundEngine.NO_HANDLE;
        }
        int handle = ThingSounds.play(getDataObject().getSoundCategory(), event, spatial.getWorldTranslation());
        if (handle != SoundEngine.NO_HANDLE) {
            voiceSound = handle;
        }
        return handle;
    }

    public void playHoverSound(short playerId, boolean inRoom) {
        if (spatial == null || AnimationLoader.isHidden(spatial) || SoundManager.isPlaying(voiceSound)
                || SoundManager.isPlaying(angryMoodSound) || SoundManager.isPlaying(unhappySound)) {
            return;
        }
        playVoice(getHoverSound(playerId, inRoom));
    }

    int getHoverSound(short playerId, boolean inRoom) {
        // The strikes of a dig are already heard one by one, see updateDigSound().
        if (!isSlappable(playerId) || !isPickable(playerId) || drawnAsChicken || currentState == null
                || currentState == Creature.AnimationType.IN_HAND || currentState == Creature.AnimationType.DIG
                || currentState == Creature.AnimationType.DIE || currentState == Creature.AnimationType.DEATH_POSE) {
            return -1;
        }
        int action = getActionSound(currentState);
        if (action >= 0 || inRoom) {
            return action;
        }
        CreatureMood mood = getEntity().get(CreatureMood.class);
        if (mood == null) {
            return -1;
        }
        int threshold = CreatureMood.toRuntimeThreshold(getDataObject().getAttributes().getUnhappyThreshold());
        return switch (mood.getState(threshold)) {
            case 1 -> ThingSounds.CREATURE_UNHAPPY;
            case 2 -> ThingSounds.CREATURE_ANGRY;
            default -> ThingSounds.CREATURE_HAPPY;
        };
    }

    @Override
    public int getSlapEffectId(short playerId) {
        return getDataObject().getSlapEffectId();
    }

     @Override
    public int getDeathEffectId() {
        return getDataObject().getDeathEffectId();
    }

    @Override
    public ArtResource getInHandIcon() {
        return getDataObject().getIcon1Resource();
    }

    @Override
    public ArtResource getInHandMesh() {
        return getAnimationData(Creature.AnimationType.IN_HAND);
    }

    @Override
    public CursorFactory.CursorType getInHandCursor() {
        return CursorFactory.CursorType.HOLD_THING;
    }

    private boolean usesChickenMesh(Creature.AnimationType state) {
        // A chicken dies with the creature's own animations (0x48BE50).
        return drawnAsChicken && state != Creature.AnimationType.DIE && state != Creature.AnimationType.DEATH_POSE;
    }

    @Override
    protected ArtResource getAnimationData(Creature.AnimationType state) {

        // DK II digs with the melee animation, the Imp's is called Imp_Dig
        state = playbackSlot(getDataObject(), state, () -> false);
        if (usesChickenMesh(state)) {
            return state == Creature.AnimationType.IN_HAND ? chickenObject.getInHandMeshResource() : chickenObject.getMeshResource();
        }
        if (state == Creature.AnimationType.IMP_HORN) {
            return IMP_HORN;
        }
        ArtResource animation = getDataObject().getAnimationForState(getAvailableAnimation(state));
        if (animation == null && state == Creature.AnimationType.TORTURED_CHAIR_SKELETON) {
            return ELECTROCUTE_SKELETONS[ThreadLocalRandom.current().nextInt(ELECTROCUTE_SKELETONS.length)];
        }
        return animation;
    }

    /**
     * Whether the creature is a chicken, as by the Chicken spell
     *
     * @return true if the creature is a chicken
     */
    public boolean isChicken() {
        CreatureAi creatureAi = getEntity().get(CreatureAi.class);
        return creatureAi != null && creatureAi.getCreatureState() == CreatureState.CHICKEN;
    }

    /**
     * Whether the creature is held in a Prison, on a torture device or in a
     * Combat Pit, its own keeper's included
     *
     * @return true if the creature is held
     */
    public boolean isCaptive() {
        return getOwnerId() != getControlId() || getEntity().get(CreatureImprisoned.class) != null
                || getEntity().get(CreatureTortured.class) != null || getEntity().get(CombatPitFighter.class) != null;
    }

    /**
     * Whether the creature is at its full health
     *
     * @return true if the creature has all of its health
     */
    public boolean isAtFullHealth() {
        Health health = getEntity().get(Health.class);
        return health != null && health.health == health.maxHealth;
    }

    private Creature.AnimationType getAvailableAnimation(Creature.AnimationType state) {
        if (state == Creature.AnimationType.RUN && getDataObject().getAnimation(state) == null) {
            return Creature.AnimationType.WALK;
        }
        return state;
    }

    private boolean isWorkAnimation() {
        // Requests/owner timeline run before the normal view-control update.
        // Resolve completion policy from the latest replicated AI snapshot.
        refreshEntity();
        CreatureAi creatureAi = getEntity().get(CreatureAi.class);
        if (creatureAi != null) {
            CreatureState state = creatureAi.getCreatureState();

            // A trainee swings at the Training Dummy once and stays where the swing ends until it picks its next spot
            // (0x496AA0, 0x4857F0)
            TaskComponent task = getEntity().get(TaskComponent.class);
            if (currentState == Creature.AnimationType.MELEE_ATTACK && task != null && task.taskType == TaskType.TRAIN) {
                return false;
            }

            // A lash is played once too, the next one starts on a game turn (0x483FF0)
            if (currentState == Creature.AnimationType.SPECIAL_1 && task != null && task.taskType == TaskType.TORTURE) {
                return false;
            }

            // Dancing in the Casino, the jackpot and Combat Pit celebrations and sleeping go on until the state
            // changes. DK II starts the sleep action again each time it ends (0x46FA60)
            return state == CreatureState.WORK || state == CreatureState.DANCING || state == CreatureState.CELEBRATING
                    || state == CreatureState.COMBAT_PIT_VICTORY || state == CreatureState.SLEEPING
                    || state == CreatureState.RECUPERATING;
        }
        return false;
    }

}
