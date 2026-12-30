/*
 * Copyright (C) 2026 OpenKeeper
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

import com.jme3.anim.AnimClip;
import com.jme3.anim.AnimComposer;
import com.jme3.anim.AnimTrack;
import com.jme3.collision.CollisionResults;
import com.jme3.effect.ParticleEmitter;
import com.jme3.effect.ParticleMesh;
import com.jme3.math.Ray;
import com.jme3.math.Vector2f;
import com.jme3.math.Vector3f;
import com.jme3.renderer.Camera;
import com.jme3.scene.AssetLinkNode;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.jme3.scene.VertexBuffer;
import com.jme3.scene.shape.Box;
import com.jme3.scene.shape.Sphere;
import com.jme3.util.BufferUtils;
import com.simsilica.es.EntityId;
import com.simsilica.es.EntitySet;
import com.simsilica.es.base.DefaultEntityData;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;
import toniarts.openkeeper.game.component.DoorComponent;
import toniarts.openkeeper.game.component.Owner;
import toniarts.openkeeper.game.component.Position;
import toniarts.openkeeper.animation.Pose;
import toniarts.openkeeper.animation.PoseTrack;
import toniarts.openkeeper.tools.convert.map.ArtResource;
import toniarts.openkeeper.tools.convert.map.Creature;
import toniarts.openkeeper.tools.convert.map.GameObject;
import toniarts.openkeeper.tools.convert.map.GameObjectFixtures;
import toniarts.openkeeper.tools.convert.map.KeeperSpell;
import toniarts.openkeeper.tools.convert.map.PassiveExperienceFixtures;
import toniarts.openkeeper.tools.convert.map.ShotFixtures;
import toniarts.openkeeper.utils.AssetUtils;
import toniarts.openkeeper.view.animation.AnimationLoader;
import toniarts.openkeeper.view.control.CreatureViewControl;
import toniarts.openkeeper.view.control.EntityViewControl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PlayerInteractionStateTest {

    private final DefaultEntityData entityData = new DefaultEntityData();
    private final Node root = new Node("Root");

    @Test
    void cursorBesideAThinModelButInsideItsCirclePicksIt() {
        var imp = add(PassiveExperienceFixtures.creature((short) 1), new Box(0.02f, 0.25f, 0.02f), 0, 0);
        root.updateGeometricState();

        // 0.2 tiles beside a pole 0.04 tiles thick and 0.5 tiles high: no triangle there, the circle reaches 0.25
        assertSame(imp, pick(0.2f, 0, 0.2f, 0));
        assertNull(pick(0.6f, 0, 2, 2));
    }

    @Test
    void ofTwoCirclesUnderTheCursorTheNearerToTheCameraWins() {
        add(PassiveExperienceFixtures.creature((short) 1), new Box(0.3f, 0.01f, 0.3f), 0, 0);
        var upper = add(GameObjectFixtures.goldPile(), new Box(0.3f, 0.01f, 0.3f), 0, 0);
        upper.getSpatial().setLocalTranslation(0, 2, 0);
        root.updateGeometricState();

        assertSame(upper, pick(0.35f, 0, 0.35f, 0));
    }

    @Test
    void creatureWithinHalfATileOfThePointedSpotIsPicked() {
        var far = add(PassiveExperienceFixtures.creature((short) 1), new Box(0.01f, 0.01f, 0.01f), 0.4f, 0);
        var near = add(PassiveExperienceFixtures.creature((short) 2), new Box(0.01f, 0.01f, 0.01f), -0.2f, 0);
        add(GameObjectFixtures.gameObject("Gold", GameObject.ObjectFlag.CAN_BE_PICKED_UP), new Box(0.01f, 0.01f, 0.01f), 0, 0.1f);
        root.updateGeometricState();

        // The cursor is far from every circle, the spot it points at on the floor is what counts
        assertSame(near, pick(5, 5, 0, 0));
        assertSame(far, pick(5, 5, 0.6f, 0.2f));

        // Longer side plus half the shorter one: 0.4 + 0.15 is too far, straight 0.45 is not
        assertNull(pick(5, 5, 0.8f, 0.3f));
        assertSame(far, pick(5, 5, 0.85f, 0));
    }

    @Test
    void onlyObjectsThatCanBePickedUpWithinAQuarterTileArePicked() {
        add(GameObjectFixtures.gameObject("Torch"), new Box(0.01f, 0.01f, 0.01f), 0, 0);
        var gold = add(GameObjectFixtures.gameObject("Gold", GameObject.ObjectFlag.CAN_BE_PICKED_UP), new Box(0.01f, 0.01f, 0.01f), 1, 0);
        var heart = add(GameObjectFixtures.gameObject("Heart", (short) 13, 0), new Box(0.01f, 0.01f, 0.01f), 3, 0);
        root.updateGeometricState();

        assertNull(pick(5, 5, 0.1f, 0));
        assertSame(gold, pick(5, 5, 1.2f, 0));
        assertNull(pick(5, 5, 1.3f, 0));
        assertSame(heart, pick(5, 5, 3, 0.2f));
    }

    @Test
    void looksPastCreaturesNearTheCursorWhileOnlyObjectsArePickedUp() {
        add(PassiveExperienceFixtures.creature((short) 1), new Box(0.3f, 0.01f, 0.3f), 0, 0);
        var gold = add(GameObjectFixtures.gameObject("Gold", GameObject.ObjectFlag.CAN_BE_PICKED_UP), new Box(0.01f, 0.01f, 0.01f), 0.4f, 0);
        root.updateGeometricState();

        // On the circle of the creature, with the gold less than half a tile away
        assertSame(gold, pick(0, 0, 0, 0, true));
        assertNull(pick(0, 0, -0.2f, 0, true));
    }

    @Test
    void aModelHasOneCircleAroundAllOfItsMeshes() {
        var model = new Node("Imp_Run");
        ((Node) add(PassiveExperienceFixtures.creature((short) 1), new Box(0.01f, 0.01f, 0.01f), 0, 0).getSpatial()).attachChild(model);

        // Two meshes that share the vertices of the whole model, the box spans -0.3 to 0.1
        var vertices = new Box(new Vector3f(-0.3f, 0, 0), new Vector3f(0.1f, 0, 0));
        model.attachChild(new Geometry("Imp_Run_0", vertices));
        model.attachChild(new Geometry("Imp_Run_1", vertices));

        // Neither its sparks, however far they fly, nor the flower above it
        var sparks = new ParticleEmitter("Sparks", ParticleMesh.Type.Triangle, 1);
        sparks.setMesh(new Box(3, 0.01f, 3));
        model.attachChild(sparks);
        var flower = new Node("Flower");
        flower.attachChild(new Geometry("Flower", new Box(3, 0.01f, 3)));
        flower.setUserData(AssetUtils.USER_DATA_KEY_REMOVABLE, false);
        model.getParent().attachChild(flower);
        root.updateGeometricState();

        // The circle is 0.2 around -0.1
        assertNotNull(pick(-0.29f, 0, 5, 5));
        assertNotNull(pick(0.09f, 0, 5, 5));
        assertNull(pick(0.15f, 0, 5, 5));
        assertNull(pick(-0.35f, 0, 5, 5));
    }

    @Test
    void theCircleCoversEveryFrameOfTheAnimation() {
        var model = new Node("Imp_Run");
        ((Node) add(PassiveExperienceFixtures.creature((short) 1), new Box(0.01f, 0.01f, 0.01f), 2, 2).getSpatial()).attachChild(model);
        var mesh = new Geometry("Imp_Run_0", new Box(0.01f, 0.01f, 0.01f));
        model.attachChild(mesh);
        mesh.getMesh().setBuffer(VertexBuffer.Type.BindPosePosition, 3, BufferUtils.clone(mesh.getMesh().getFloatBuffer(VertexBuffer.Type.Position)));

        // In a later frame a vertex reaches out to 0.4, the circle is 0.205 around 0.195
        var pose = new Pose("Reach", new Vector3f[]{new Vector3f(0.4f, 0, 0)}, new int[]{0});
        var clip = new AnimClip("Run");
        clip.setTracks(new AnimTrack[]{new PoseTrack(mesh, new float[]{1}, new PoseTrack.PoseFrame[]{
            new PoseTrack.PoseFrame(new Pose[]{pose, pose, null, null}, new float[]{1, 0})})});
        var composer = new AnimComposer();
        composer.addAnimClip(clip);
        model.addControl(composer);
        model.getParent().setLocalTranslation(0, 0, 0);
        root.updateGeometricState();

        assertNotNull(pick(0.39f, 0, 5, 5));
        assertNull(pick(-0.05f, 0, 5, 5));
    }

    @Test
    void aHiddenAnimationHasNoCircleAndThePartsOfAGroupHaveTheirOwn() {
        var entity = (Node) add(GameObjectFixtures.goldPile(), new Box(0.01f, 0.01f, 0.01f), 0, 0).getSpatial();
        entity.detachAllChildren();
        var hidden = new Node("Imp_Idle1");
        hidden.attachChild(new Geometry("Imp_Idle1_0", new Box(1, 0.01f, 1)));
        hidden.setCullHint(Spatial.CullHint.Always);
        entity.attachChild(hidden);
        for (float x : new float[]{-0.3f, 0.3f}) {
            var part = new AssetLinkNode();
            part.attachChild(new Geometry("Part", new Box(new Vector3f(x - 0.05f, 0, 0), new Vector3f(x + 0.05f, 0, 0))));
            entity.attachChild(part);
        }
        root.updateGeometricState();

        // Between the two parts, one circle around both would reach
        assertNull(pick(0, 0, 5, 5));
        assertNotNull(pick(0.27f, 0, 5, 5));
        assertNotNull(pick(-0.33f, 0, 5, 5));
    }

    @Test
    void aFallingStunnedOrLandingCreatureIsPassedOverNearThePointedSpot() {
        var imp = add(PassiveExperienceFixtures.creature((short) 1), new Box(0.01f, 0.01f, 0.01f), 0, 0);
        var other = add(PassiveExperienceFixtures.creature((short) 2), new Box(0.01f, 0.01f, 0.01f), 0.3f, 0);
        root.updateGeometricState();

        for (var state : Creature.AnimationType.values()) {
            imp.setTargetState(state);
            boolean passedOver = state == Creature.AnimationType.FALLBACK || state == Creature.AnimationType.STUNNED
                    || state == Creature.AnimationType.GET_UP;

            assertSame(passedOver ? other : imp, pick(5, 5, 0.1f, 0), state.name());

            // Its own circle still gives it to the hand
            assertSame(imp, pick(0.005f, 0, 0.1f, 0), state.name());
        }
    }

    @Test
    void onlySpellsForCreaturesAreCastOnWhatTheHandPointsAt() {
        var imp = add(PassiveExperienceFixtures.creature((short) 1), new Box(0.02f, 0.25f, 0.02f), 0, 0);

        for (var rule : KeeperSpell.TargetRule.values()) {
            var spell = ShotFixtures.keeperSpell(KeeperSpell.CastRule.OWN_LAND, rule, 0);
            boolean onTile = rule == KeeperSpell.TargetRule.LAND || rule == KeeperSpell.TargetRule.ALL;

            assertEquals(onTile ? null : imp.getEntityId(), PlayerInteractionState.getSpellTarget(spell, imp));
            assertNull(PlayerInteractionState.getSpellTarget(spell, null));
        }
    }

    private <T> EntityViewControl<T, Creature.AnimationType> add(T data, Box shape, float x, float z) {
        var control = new EntityViewControl<T, Creature.AnimationType>(entityData.createEntity(), entityData, data, null, null, null) {
            @Override
            protected ArtResource getAnimationData(Creature.AnimationType state) {
                return null;
            }

            @Override
            public Creature.AnimationType getCurrentState() {
                return targetState;
            }
        };
        var model = new Node("Model");
        model.addControl(control);
        model.attachChild(new Geometry("Mesh", shape));
        model.setLocalTranslation(x, 0, z);
        root.attachChild(model);

        return control;
    }

    /**
     * Picks with a camera 10 tiles straight above the origin
     *
     * @param cursorX where on the floor the cursor is drawn
     * @param cursorZ where on the floor the cursor is drawn
     * @param pointedX the spot on the floor the game says the cursor points at
     * @param pointedZ the spot on the floor the game says the cursor points at
     */
    private Object pick(float cursorX, float cursorZ, float pointedX, float pointedZ) {
        return pick(cursorX, cursorZ, pointedX, pointedZ, false);
    }

    private Object pick(float cursorX, float cursorZ, float pointedX, float pointedZ, boolean objectsOnly) {
        var camera = new Camera(800, 600);
        camera.setFrustumPerspective(45, 800f / 600, 0.1f, 100);
        camera.setLocation(new Vector3f(0, 10, 0));
        camera.lookAt(Vector3f.ZERO, Vector3f.UNIT_Z);
        var cursor = camera.getScreenCoordinates(new Vector3f(cursorX, 0, cursorZ));

        return PlayerInteractionState.findEntityViewControlNear(root, camera, new Vector2f(cursor.x, cursor.y), new Vector2f(pointedX, pointedZ), objectsOnly);
    }

    @Test
    void hoverSoundSamplesEveryThreeSecondsWithoutCatchingUpMissedSounds() {
        var timer = new PlayerInteractionState.HoverSoundTimer();
        assertFalse(timer.update(2.75f));
        assertTrue(timer.update(0.5f));
        assertFalse(timer.update(2.5f));
        assertTrue(timer.update(0.25f));
        assertTrue(timer.update(7f));
        assertFalse(timer.update(0f));
        assertTrue(timer.update(2f));
    }

    @Test
    void resolvesGoldPileControlFromNestedMeshCollision() {
        var entityData = new DefaultEntityData();
        var control = new EntityViewControl<Void, Void>(entityData.createEntity(), entityData, null, null, null, null) {
            @Override
            protected ArtResource getAnimationData(Void state) {
                return null;
            }
        };
        var modelRoot = new Node("Root");
        var goldPile = new Node("Gold Pile");
        var meshGroup = new Node("Gold Pile_0");
        var mesh = new Geometry("Gold Pile_0:0", new Box(0.5f, 0.1f, 0.5f));
        modelRoot.addControl(control);
        modelRoot.attachChild(goldPile);
        goldPile.attachChild(meshGroup);
        meshGroup.attachChild(mesh);
        modelRoot.updateGeometricState();

        var results = new CollisionResults();
        modelRoot.collideWith(new Ray(new Vector3f(0, 1, 0), new Vector3f(0, -1, 0)), results);

        var collision = results.getClosestCollision();
        assertNotNull(collision);
        assertSame(control, PlayerInteractionState.findEntityViewControl(collision.getGeometry()));
    }

    @Test
    void looksPastCreaturesWhileOnlyObjectsArePickedUp() {
        var entityData = new DefaultEntityData();
        var gold = new EntityViewControl<Void, Void>(entityData.createEntity(), entityData, null, null, null, null) {
            @Override
            protected ArtResource getAnimationData(Void state) {
                return null;
            }
        };
        var creature = new CreatureViewControl(entityData.createEntity(), entityData, new Creature(), null, null, null, null);
        var root = new Node("Root");
        var goldPile = new Node("Gold Pile");
        goldPile.attachChild(new Geometry("Gold", new Box(0.5f, 0.1f, 0.5f)));
        goldPile.addControl(gold);
        var imp = new Node("Imp");
        imp.attachChild(new Geometry("Body", new Box(0.2f, 0.2f, 0.2f)));
        imp.setLocalTranslation(0, 0.5f, 0);
        imp.addControl(creature);
        root.attachChild(goldPile);
        root.attachChild(imp);
        root.updateGeometricState();

        // The Imp stands on the gold, the cursor is on the Imp
        var ray = new Ray(new Vector3f(0, 2, 0), new Vector3f(0, -1, 0));

        assertSame(creature, PlayerInteractionState.findEntityViewControl(root, ray, false));
        assertSame(gold, PlayerInteractionState.findEntityViewControl(root, ray, true));

        // With only the Imp under the cursor the hand finds nothing
        assertSame(creature, PlayerInteractionState.findEntityViewControl(imp, ray, false));
        assertNull(PlayerInteractionState.findEntityViewControl(imp, ray, true));
    }

    @Test
    void ignoresGeometryWithoutAnEntityControl() {
        var root = new Node("Effects");
        var mesh = new Geometry("Effect");
        root.attachChild(mesh);

        assertNull(PlayerInteractionState.findEntityViewControl(mesh));
    }

    @Test
    void picksASmoothedCreatureDrawnAsPatches() {
        var root = new Node("Creatures");
        var body = new Geometry("Imp_Run_0", new Box(0.5f, 0.5f, 0.5f));
        body.getMesh().setPatchVertexCount(3);
        body.getMesh().setMode(Mesh.Mode.Patch);
        root.attachChild(body);
        root.updateGeometricState();

        var ray = new Ray(new Vector3f(0.1f, 2, 0.2f), new Vector3f(0, -1, 0));

        assertSame(body, AnimationLoader.pick(root, ray, geometry -> true));
        assertEquals(Mesh.Mode.Patch, body.getMesh().getMode(), "still drawn as patches");
    }

    @Test
    void picksWhatARayThroughEveryTriangleHitsFirst() {
        var random = new Random(1);
        var root = new Node("Entities");
        for (int i = 0; i < 300; i++) {

            // Turned and scaled models of several parts, some with a hidden one like the start and end animations
            var entity = new Node("Entity " + i);
            entity.setLocalTranslation(random.nextFloat() * 12, random.nextFloat(), random.nextFloat() * 12);
            entity.rotate(random.nextFloat() * 6, random.nextFloat() * 6, random.nextFloat() * 6);
            entity.setLocalScale(0.3f + random.nextFloat());
            var model = new Node("Model");
            for (int part = 0; part < 3; part++) {
                Mesh mesh = random.nextBoolean() ? new Sphere(6, 8, 0.2f + random.nextFloat() * 0.3f)
                        : new Box(random.nextFloat() * 0.5f, 0.1f, 0.3f);
                var geometry = new Geometry("Part " + part, mesh);
                geometry.setLocalTranslation(random.nextFloat() - 0.5f, random.nextFloat() - 0.5f, random.nextFloat() - 0.5f);
                model.attachChild(geometry);
            }
            model.getChild(2).setCullHint(random.nextBoolean() ? Spatial.CullHint.Always : Spatial.CullHint.Inherit);
            entity.attachChild(model);
            root.attachChild(entity);
        }
        root.updateGeometricState();

        // From a camera above, looking down at a slant
        int hits = 0;
        for (int i = 0; i < 5000; i++) {
            var origin = new Vector3f(6, 12, 20);
            var ray = new Ray(origin, new Vector3f(random.nextFloat() * 12, 0, random.nextFloat() * 12).subtractLocal(origin).normalizeLocal());
            var results = new CollisionResults();
            root.collideWith(ray, results);
            var expected = results.size() == 0 ? null : results.getClosestCollision().getGeometry();

            assertSame(expected, AnimationLoader.pick(root, ray, geometry -> true));
            hits += expected == null ? 0 : 1;

            // Past the parts it doesn't want
            Geometry behind = null;
            for (var result : results) {
                if (result.getGeometry() != expected) {
                    behind = result.getGeometry();
                    break;
                }
            }
            assertSame(behind, AnimationLoader.pick(root, ray, geometry -> geometry != expected));
        }
        assertTrue(hits > 1000 && hits < 5000, hits + " of the rays hit something");
    }

    @Test
    void testsNoTrianglesOfModelsAwayFromTheCursor() {
        var root = new Node("Entities");
        for (int i = 0; i < 5; i++) {
            var entity = new Node("Entity " + i);
            entity.setLocalTranslation(i < 3 ? 0 : 4, -i, 0);
            entity.attachChild(new Geometry("Body " + i, new Box(0.2f, 0.2f, 0.2f)));
            root.attachChild(entity);
        }
        root.updateGeometricState();
        List<String> tested = new ArrayList<>();

        AnimationLoader.pick(root, new Ray(new Vector3f(0.05f, 2, 0.1f), new Vector3f(0, -1, 0)), geometry -> tested.add(geometry.getName()));

        assertEquals(List.of("Body 0"), tested, "the ones behind the hit and beside the ray are left out");
    }

    @Test
    void takesInChangesWhileDisabled() {
        List<EntitySet> entitySets = new ArrayList<>();
        var entityData = new DefaultEntityData() {
            @Override
            public EntitySet getEntities(Class... types) {
                EntitySet entitySet = super.getEntities(types);
                entitySets.add(entitySet);
                return entitySet;
            }
        };
        var state = new PlayerInteractionState(null, null, entityData, null, null) {
            @Override
            protected void onInteractionStateChange(InteractionState interactionState) {
            }
        };
        state.setEnabled(false);
        EntityId door = entityData.createEntity();
        entityData.setComponents(door, new DoorComponent(), new Position(0, new Vector3f(3, 0, 4)),
                new Owner((short) 3, (short) 3));

        state.updateConstructionBlockingTiles();

        assertTrue(entitySets.stream().anyMatch(entitySet -> entitySet.containsId(door)));
        entityData.close();
    }
}
