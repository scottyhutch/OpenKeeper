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
package toniarts.openkeeper.view.control;

import com.jme3.asset.DesktopAssetManager;
import com.jme3.asset.ModelKey;
import com.jme3.asset.TextureKey;
import com.jme3.material.Material;
import com.jme3.math.Vector3f;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.jme3.scene.VertexBuffer;
import com.jme3.texture.Image;
import com.jme3.texture.Texture;
import com.jme3.texture.Texture2D;
import com.jme3.texture.image.ColorSpace;
import com.jme3.util.BufferUtils;
import com.simsilica.es.EntityId;
import com.simsilica.es.base.DefaultEntityData;
import org.junit.jupiter.api.Test;
import toniarts.openkeeper.game.component.CreatureAi;
import toniarts.openkeeper.game.component.CreatureComponent;
import toniarts.openkeeper.game.component.CreatureFall;
import toniarts.openkeeper.game.component.CreatureMood;
import toniarts.openkeeper.game.component.Frozen;
import toniarts.openkeeper.game.component.Interaction;
import toniarts.openkeeper.game.component.Owner;
import toniarts.openkeeper.game.component.TaskComponent;
import toniarts.openkeeper.game.controller.creature.CreatureState;
import toniarts.openkeeper.game.task.TaskType;
import toniarts.openkeeper.tools.convert.map.ArtResource;
import toniarts.openkeeper.tools.convert.map.Creature;
import toniarts.openkeeper.tools.convert.map.CreatureFixtures;
import toniarts.openkeeper.tools.convert.map.CreatureMoodFixtures;
import toniarts.openkeeper.tools.convert.map.GameObjectFixtures;
import toniarts.openkeeper.utils.Point;
import toniarts.openkeeper.view.animation.AnimationLoader;
import toniarts.openkeeper.view.text.CreatureTextParser;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CreatureViewControlTest {

    /**
     * The Mistress walk, Mis_Walk: 48 frames at 20 a second, start distance 573
     */
    private static final float MISTRESS_START_DISTANCE = 573 / 4096f;

    private static final short KEEPER = 3;

    private static CreatureViewControl hoverCreature(Creature.AnimationType animation, int anger) {
        var data = new DefaultEntityData();
        EntityId id = data.createEntity();
        data.setComponents(id, new Owner(KEEPER, KEEPER), new Interaction(true, true, true, false, false),
                new CreatureMood(anger, 0, 0, 0, 0, 0));
        Creature creature = CreatureMoodFixtures.creature((short) 2, "Goblin", (short) 0, (short) 0, (short) 50);
        return new CreatureViewControl(id, data, creature, animation, null, null, null);
    }

    @Test
    void hoverUsesMoodOnlyOutsideRooms() {
        assertEquals(202, hoverCreature(Creature.AnimationType.WALK, 0).getHoverSound(KEEPER, false));
        assertEquals(203, hoverCreature(Creature.AnimationType.IDLE_1, 20000).getHoverSound(KEEPER, false));
        var angry = hoverCreature(Creature.AnimationType.STAND_STILL, 32768);
        assertEquals(204, angry.getHoverSound(KEEPER, false));
        assertEquals(-1, angry.getHoverSound(KEEPER, true));
    }

    @Test
    void hoverPrefersAnActionEvenInARoom() {
        var eating = hoverCreature(Creature.AnimationType.EATING, 32768);
        assertEquals(205, eating.getHoverSound(KEEPER, true));
        assertEquals(205, eating.getHoverSound(KEEPER, false));
        assertEquals(-1, eating.getHoverSound((short) 4, false));
    }

    @Test
    void hoverDoesNotRepeatDiggingOrHeldAndDeadCreatureSounds() {
        for (var animation : new Creature.AnimationType[]{Creature.AnimationType.DIG, Creature.AnimationType.IN_HAND,
            Creature.AnimationType.DIE, Creature.AnimationType.DEATH_POSE}) {
            assertEquals(-1, hoverCreature(animation, 0).getHoverSound(KEEPER, false));
        }
    }

    @Test
    void modelScaleFollowsComponentChangesWithoutCompounding() {
        DefaultEntityData data = new DefaultEntityData();
        EntityId id = data.createEntity();
        CreatureComponent creature = new CreatureComponent();
        creature.modelScale = 1.25f;
        data.setComponent(id, creature);
        CreatureViewControl control = new CreatureViewControl(id, data, new Creature(), null,
                GameObjectFixtures.gameObject((short) 9, null), null, null);
        Node root = new Node();
        root.addControl(control);
        assertEquals(new Vector3f(1.25f, 1.25f, 1.25f), root.getLocalScale());

        CreatureComponent leveled = new CreatureComponent(creature);
        assertEquals(1.25f, leveled.modelScale);
        leveled.modelScale = 1.5f;
        data.setComponent(id, leveled);
        control.update(0.1f);
        control.update(0.1f);
        assertEquals(new Vector3f(1.5f, 1.5f, 1.5f), root.getLocalScale());

        data.setComponent(id, new CreatureAi(0, CreatureState.CHICKEN, (short) 1));
        control.update(0.1f);
        assertEquals(Vector3f.UNIT_XYZ, root.getLocalScale());
        data.removeComponent(id, CreatureAi.class);
        control.update(0.1f);
        assertEquals(1.5f, root.getLocalScale().x);
    }

    @Test
    void shakingSkeletonRepeatsWhileTheShockIsActive() {
        var control = mistress(Creature.AnimationType.TORTURED_CHAIR_SKELETON, 0);
        assertFalse(control.isStopAnimation());

        assertTrue(mistress(Creature.AnimationType.TORTURED_CHAIR, 0).isStopAnimation());
    }

    @Test
    void reportUsesAllThreeHornMeshesWithoutAnEntryInTheCreatureTable() {
        DefaultEntityData data = new DefaultEntityData();
        CreatureViewControl control = new CreatureViewControl(data.createEntity(), data, new Creature(),
                Creature.AnimationType.IMP_HORN, null, null, null);
        ArtResource horn = control.getAnimationData(Creature.AnimationType.IMP_HORN);
        assertEquals("IMP_Horn", horn.getName());
        assertEquals(ArtResource.ArtResourceType.ANIMATING_MESH, horn.getType());
        assertEquals(java.util.EnumSet.of(ArtResource.ArtResourceFlag.HAS_START_ANIMATION,
                ArtResource.ArtResourceFlag.HAS_END_ANIMATION), horn.getFlags());
    }

    @Test
    void creatureOfAnotherKeeperHasNoTooltip() {
        DefaultEntityData entityData = new DefaultEntityData();
        EntityId creature = entityData.createEntity();
        entityData.setComponent(creature, new Owner((short) 4, (short) 4));

        CreatureViewControl control = new CreatureViewControl(creature, entityData, new Creature(), null, null, null, new CreatureTextParser(null));

        assertEquals("", control.getTooltip((short) 3));
    }

    @Test
    void creatureBeingRemovedIsControlledByNoPlayer() {
        DefaultEntityData entityData = new DefaultEntityData();
        EntityId creature = entityData.createEntity();
        entityData.setComponent(creature, new Owner((short) 3, (short) 3));
        CreatureViewControl control = new CreatureViewControl(creature, entityData, new Creature(), null, null, null, new CreatureTextParser(null));

        // The game logic removes the creature while it is still under the cursor
        entityData.removeEntity(creature);
        control.update(0);

        assertEquals(-1, control.getControlId());
    }

    @Test
    void frozenCreatureIsHeldAndCoveredInIceUntilItThaws() {
        Texture skin = texture("Skin.png");
        DesktopAssetManager assets = new DesktopAssetManager(true) {
            @Override
            public Spatial loadModel(ModelKey key) {
                Mesh mesh = new Mesh();
                mesh.setBuffer(VertexBuffer.Type.Position, 3, new float[]{0, 0, 0});
                Geometry geometry = new Geometry("body", mesh);
                Material material = new Material(this, "Common/MatDefs/Light/Lighting.j3md");
                material.setTexture("DiffuseMap", skin);
                geometry.setMaterial(material);
                Node model = new Node("model");
                model.attachChild(geometry);
                Node wrapper = new Node();
                wrapper.attachChild(model);
                return wrapper;
            }

            @Override
            public Texture loadTexture(TextureKey key) {
                return texture(key.getName());
            }
        };
        DefaultEntityData entityData = new DefaultEntityData();
        EntityId entity = entityData.createEntity();
        Creature creature = new Creature();
        creature.getAnimations().put(Creature.AnimationType.WALK, new ArtResource("frozen-walk", ArtResource.ArtResourceType.MESH));
        creature.getAnimations().put(Creature.AnimationType.STAND_STILL, new ArtResource("frozen-stand", ArtResource.ArtResourceType.MESH));
        Node root = new Node();
        CreatureViewControl control = new CreatureViewControl(entity, entityData, creature, Creature.AnimationType.WALK, null, assets, null);
        root.addControl(control);

        entityData.setComponent(entity, new Frozen(0, 10));
        root.updateLogicalState(0.1f);
        assertTrue(AnimationLoader.isPaused(root));
        assertTrue(getTexture(root).getName().contains("CreatureFreeze"));

        // The model of another animation gets the ice too, and the game going on after a pause doesn't free it
        control.setTargetState(Creature.AnimationType.STAND_STILL);
        AnimationLoader.resumeAnimations(root);
        root.updateLogicalState(0.1f);
        assertTrue(AnimationLoader.isPaused(root));
        assertTrue(getTexture(root).getName().contains("CreatureFreeze"));

        entityData.removeComponent(entity, Frozen.class);
        root.updateLogicalState(0.1f);
        assertFalse(AnimationLoader.isPaused(root));
        assertSame(skin, getTexture(root));

        // Nor is the first model still frozen
        control.setTargetState(Creature.AnimationType.WALK);
        assertSame(skin, getTexture(root));
        control.cleanup();
    }

    private static Texture getTexture(Node root) {
        return ((Geometry) root.getChild("body")).getMaterial().getTextureParam("DiffuseMap").getTextureValue();
    }

    private static Texture texture(String name) {
        Texture texture = new Texture2D(new Image(Image.Format.RGBA8, 1, 1, BufferUtils.createByteBuffer(4), ColorSpace.Linear));
        texture.setKey(new TextureKey(name));
        texture.setName(name);
        return texture;
    }

    @Test
    void theHandDoesNotMarkACreatureThatStillFalls() {
        DefaultEntityData entityData = new DefaultEntityData();
        EntityId creature = entityData.createEntity();
        entityData.setComponents(creature, new Owner((short) 3, (short) 3), new Interaction(true, true, true, false, false),
                new CreatureFall());
        CreatureViewControl control = new CreatureViewControl(creature, entityData, new Creature(), null, null, null, null);

        assertFalse(control.isPickable((short) 3));
        assertFalse(control.isInteractable((short) 3));
        assertFalse(control.isSlappable((short) 3));

        // It has landed
        entityData.removeComponent(creature, CreatureFall.class);
        control.update(0);

        assertTrue(control.isPickable((short) 3));
        assertTrue(control.isInteractable((short) 3));
    }

    @Test
    void walkPlaysAtItsFrameRateAtTheStartDistanceSpeed() {
        CreatureViewControl control = mistress(Creature.AnimationType.WALK, 573);

        // A tenth of a second at 573/4096 tiles a second, the 20 frames a second of the walk on clips timed at 30
        assertEquals(20 / 30f, control.getWalkSpeed(MISTRESS_START_DISTANCE / 10, 0, 0.1f), 1e-4f);

        // Twice as fast plays twice as fast
        assertEquals(40 / 30f, control.getWalkSpeed(0, -MISTRESS_START_DISTANCE / 5, 0.1f), 1e-4f);
    }

    @Test
    void walkCyclePerStrideOfTheMistress() {
        CreatureViewControl control = mistress(Creature.AnimationType.WALK, 573);

        // One cycle of 48 frames every 48 / 20 * 573 / 4096 = 0.34 tiles, here walked in 30 frames of 1/60 s
        float stride = 48 / 20f * MISTRESS_START_DISTANCE;
        float tpf = 1 / 60f;
        float framesPerStep = control.getWalkSpeed(stride / 30, 0, tpf) * tpf * 30;
        assertEquals(0.336f, stride, 1e-3f);
        float frames = framesPerStep * 30;
        assertEquals(48, frames, 1e-2f);
    }

    @Test
    void diagonalStepIsTheLongerSidePlusHalfTheShorter() {
        CreatureViewControl control = mistress(Creature.AnimationType.WALK, 573);

        float side = MISTRESS_START_DISTANCE / 10;
        assertEquals(1.5f * 20 / 30f, control.getWalkSpeed(side, side, 0.1f), 1e-4f);
        assertEquals(1.25f * 20 / 30f, control.getWalkSpeed(side / 2, -side, 0.1f), 1e-4f);
    }

    @Test
    void walkPlaysLessThanACycleATick() {
        CreatureViewControl control = mistress(Creature.AnimationType.WALK, 573);
        control.setTicksPerSecond(4);

        // Dropped five tiles away in one frame
        float framesPerSecond = control.getWalkSpeed(5, 0, 1 / 60f) * 30;
        assertEquals(48 * 4 * 4095 / 4096f, framesPerSecond, 1e-2f);
    }

    @Test
    void walkWithoutStartDistanceDoesNotPlay() {
        CreatureViewControl control = mistress(Creature.AnimationType.WALK, 0);

        assertEquals(0, control.getWalkSpeed(MISTRESS_START_DISTANCE / 10, 0, 0.1f));
    }

    @Test
    void runIsPlayedByTheDistanceButOtherAnimationsAreNot() {
        assertEquals(20 / 30f, mistress(Creature.AnimationType.RUN, 573).getWalkSpeed(MISTRESS_START_DISTANCE / 10, 0, 0.1f), 1e-4f);
        assertEquals(0, mistress(Creature.AnimationType.RUN, 573).getWalkSpeed(0, 0, 0.1f));

        // A drunk walk, stealth walk or idle plays at the speed of its clip
        assertEquals(1, mistress(Creature.AnimationType.DRUNKED_WALK, 573).getWalkSpeed(MISTRESS_START_DISTANCE / 10, 0, 0.1f));
        assertEquals(1, mistress(Creature.AnimationType.STEALTH_WALK, 573).getWalkSpeed(MISTRESS_START_DISTANCE / 10, 0, 0.1f));
        assertEquals(1, mistress(Creature.AnimationType.IDLE_1, 573).getWalkSpeed(MISTRESS_START_DISTANCE / 10, 0, 0.1f));
    }

    @Test
    void animationsKeepUpWithTheGameSpeed() {
        CreatureViewControl control = mistress(Creature.AnimationType.IDLE_1, 573);
        control.setGameSpeed(2);

        assertEquals(2, control.getWalkSpeed(0, 0, 0.1f));
    }

    @Test
    void aChickenStandingStillHoldsItsWalk() {
        DefaultEntityData entityData = new DefaultEntityData();
        EntityId creature = entityData.createEntity();
        entityData.setComponent(creature, new CreatureAi(0, CreatureState.CHICKEN, (short) 1));
        Creature data = CreatureFixtures.creatureWithAnimation(Creature.AnimationType.STAND_STILL, 48, 20, 573);
        CreatureViewControl control = new CreatureViewControl(creature, entityData, data, Creature.AnimationType.STAND_STILL,
                GameObjectFixtures.gameObject((short) 9, new ArtResource("Chicken-Walk", ArtResource.ArtResourceType.ANIMATING_MESH)),
                null, null);

        assertEquals(0, control.getWalkSpeed(0, 0, 0.1f));
    }

    @Test
    void digPlaysTheMeleeAnimation() {
        Creature imp = CreatureFixtures.creatureWithDigAndMeleeAnimation();
        CreatureViewControl control = new CreatureViewControl(new DefaultEntityData().createEntity(), new DefaultEntityData(),
                imp, Creature.AnimationType.DIG, null, null, null);

        assertSame(imp.getAnimation(Creature.AnimationType.MELEE_ATTACK), control.getAnimationData(Creature.AnimationType.DIG));
    }

    @Test
    void theWalkGoesOnToItsEndPartWhenTheCreatureIsAboutToArrive() {
        CreatureViewControl control = mistress(Creature.AnimationType.WALK, 573);
        control.currentState = Creature.AnimationType.WALK;
        control.setTargetState(Creature.AnimationType.WALK);
        assertFalse(control.isStopAnimation());

        assertFalse(control.setWalkEnding(true));
        assertTrue(control.isStopAnimation());

        // It walks on before the cycle was over, the walk just goes on
        assertFalse(control.setWalkEnding(false));
        assertFalse(control.isStopAnimation());

        // After the end of the cycle it has to start again
        control.setWalkEnding(true);
        control.onAnimationCycleDone();
        assertTrue(control.setWalkEnding(false));
        assertFalse(control.setWalkEnding(false));
    }

    @Test
    void swingAtTheTrainingDummyPlaysOnce() {
        assertTrue(worker(TaskType.TRAIN, Creature.AnimationType.MELEE_ATTACK).isStopAnimation());

        // Other work goes on and on
        assertFalse(worker(TaskType.RESEARCH, Creature.AnimationType.RESEARCHING).isStopAnimation());
    }

    private static CreatureViewControl worker(TaskType task, Creature.AnimationType animation) {
        DefaultEntityData entityData = new DefaultEntityData();
        EntityId creature = entityData.createEntity();
        entityData.setComponents(creature, new CreatureAi(0, CreatureState.WORK, (short) 1),
                new TaskComponent(1, null, new Point(2, 2), task, 0, true));
        CreatureViewControl control = new CreatureViewControl(creature, entityData,
                CreatureFixtures.creatureWithAnimation(animation, ArtResource.ArtResourceType.NONE),
                animation, null, null, null);
        control.currentState = animation;
        return control;
    }

    @Test
    void gamblerStaysOnTheLastFrameAfterFourPlays() {
        CreatureViewControl control = worker(TaskType.GAMBLE, Creature.AnimationType.HAPPY);
        for (int plays = 1; plays <= 4; plays++) {
            control.onAnimationCycleDone();
            assertEquals(plays == 4, control.isStopAnimation());
        }
    }

    @Test
    void aLashIsPlayedOnceUntilTheNextOneStarts() {
        assertTrue(worker(TaskType.TORTURE, Creature.AnimationType.SPECIAL_1).isStopAnimation());

        // On the Torture Wheel it goes on
        assertFalse(worker(TaskType.TORTURE, Creature.AnimationType.TORTURED_WHEEL).isStopAnimation());
    }

    @Test
    void bigWinnerDancesOnceAndDancersGoOn() {
        for (CreatureState state : new CreatureState[]{CreatureState.CELEBRATING, CreatureState.DANCING}) {
            DefaultEntityData entityData = new DefaultEntityData();
            EntityId creature = entityData.createEntity();
            entityData.setComponent(creature, new CreatureAi(0, state, (short) 1));
            CreatureViewControl control = new CreatureViewControl(creature, entityData,
                    CreatureFixtures.creatureWithAnimation(Creature.AnimationType.DANCE, 97, 30), Creature.AnimationType.DANCE, null, null, null);
            control.currentState = Creature.AnimationType.DANCE;
            assertFalse(control.isStopAnimation());
            control.onAnimationCycleDone();
            assertEquals(state == CreatureState.CELEBRATING, control.isStopAnimation());
        }
    }

    @Test
    void anAngryPrisonerPlaysTheAnimationForAsLongAsItsStateLasts() {

        // The Giant's angry animation is 23 frames at 30 a second, the state is three times that
        double animationTime = 23 / 30d;
        DefaultEntityData entityData = new DefaultEntityData();
        EntityId creature = entityData.createEntity();
        entityData.setComponent(creature, new CreatureAi(5, CreatureState.IMPRISONED, (short) 1, null, 3 * animationTime));
        CreatureViewControl control = angryGiant(entityData, creature);

        control.onAnimationCycleDone();
        assertFalse(control.isStopAnimation());
        control.onAnimationCycleDone();
        assertFalse(control.isStopAnimation());

        // Then it holds the last frame, not a fourth round cut short by the end of the state
        control.onAnimationCycleDone();
        assertTrue(control.isStopAnimation());
    }

    @Test
    void otherAngryCreaturesPlayTheAnimationOnce() {
        DefaultEntityData entityData = new DefaultEntityData();
        EntityId creature = entityData.createEntity();
        entityData.setComponent(creature, new CreatureAi(5, CreatureState.IDLE, (short) 1, null, 10));
        CreatureViewControl control = angryGiant(entityData, creature);

        control.onAnimationCycleDone();
        assertTrue(control.isStopAnimation());
    }

    private static CreatureViewControl angryGiant(DefaultEntityData entityData, EntityId creature) {
        CreatureViewControl control = new CreatureViewControl(creature, entityData,
                CreatureFixtures.creatureWithAnimation(Creature.AnimationType.ANGRY, 23, 30), Creature.AnimationType.ANGRY, null, null, null);
        control.currentState = Creature.AnimationType.ANGRY;
        return control;
    }

    private static CreatureViewControl mistress(Creature.AnimationType animation, int startDistance) {
        DefaultEntityData entityData = new DefaultEntityData();
        EntityId creature = entityData.createEntity();
        Creature data = CreatureFixtures.creatureWithAnimation(animation, 48, 20, startDistance);
        return new CreatureViewControl(creature, entityData, data, animation, null, null, null);
    }

}
