/* Copyright (C) 2014-2026 OpenKeeper, licensed under GPL-3.0-or-later. */
package toniarts.openkeeper.view.animation;

import com.jme3.anim.AnimComposer;
import com.jme3.asset.AssetManager;
import com.jme3.bounding.BoundingBox;
import com.jme3.bounding.BoundingVolume;
import com.jme3.collision.CollisionResults;
import com.jme3.math.Ray;
import com.jme3.math.Vector3f;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import java.lang.System.Logger.Level;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.HashMap;
import java.util.function.DoubleSupplier;
import java.util.function.Predicate;
import com.jme3.scene.VertexBuffer;
import java.lang.System.Logger;
import java.nio.FloatBuffer;
import toniarts.openkeeper.animation.PoseTrack;
import toniarts.openkeeper.animation.VertexTextureBackend;
import java.util.SortedMap;
import java.util.TreeMap;
import toniarts.openkeeper.tools.convert.KmfModelLoader;
import toniarts.openkeeper.tools.convert.map.ArtResource;
import toniarts.openkeeper.utils.AssetUtils;

/** Prepares owner-isolated visuals; AnimationPlayback owns their elapsed-time lifecycle. */
public final class AnimationLoader {
    private static final System.Logger LOGGER = System.getLogger(AnimationLoader.class.getName());
    private static final String MODEL_REVISION = "AnimationLoader.modelRevision";
    private static final String LAST_FAILURE = "AnimationLoader.lastFailure";
    private static final String PAUSED = "AnimationLoader.paused";
    private static final String WAS_ENABLED = "AnimationLoader.wasEnabled";
    private static final float PICK_MARGIN = 0.01f;

    public enum PlaybackResult { STARTED, UNAVAILABLE, FAILED }
    @FunctionalInterface public interface ModelSource {
        /** Return an owner-isolated model with resource decorations already applied. */
        Spatial load(String name, ArtResource resource);
    }
    private AnimationLoader() { }

    private static List<Spatial> prepareResource(ArtResource resource, ModelSource source) {
        List<Spatial> prepared = new ArrayList<>(3);
        if (resource.getType() != ArtResource.ArtResourceType.ANIMATING_MESH
                && resource.getType() != ArtResource.ArtResourceType.MESH
                && resource.getType() != ArtResource.ArtResourceType.PROCEDURAL_MESH) return prepared;
        prepared.add(loadModel(source,resource.getName(),resource,resource.getName(),true));
        if (resource.getFlags().contains(ArtResource.ArtResourceFlag.HAS_START_ANIMATION))
            prepared.add(loadModel(source,resource.getName()+"Start",resource,"Start",false));
        if (resource.getFlags().contains(ArtResource.ArtResourceFlag.HAS_END_ANIMATION))
            prepared.add(loadModel(source,resource.getName()+"End",resource,"End",false));
        return prepared;
    }

    private static Spatial loadModel(ModelSource source, String name, ArtResource resource, String nodeName, boolean main) {
        Spatial wrapper = source.load(name,resource);
        if (!(wrapper instanceof Node node) || node.getQuantity() == 0)
            throw new IllegalArgumentException("Empty model resource: "+name);
        Spatial model = node.getChild(0);
        var composer = model.getControl(AnimComposer.class);
        if (resource.getType() == ArtResource.ArtResourceType.ANIMATING_MESH && composer == null)
            throw new IllegalArgumentException("Missing animation composer: "+name);
        model.setName(nodeName); model.setCullHint(Spatial.CullHint.Always);
        if (composer != null) {
            composer.setEnabled(false);
            composer.addAction(AnimationPlayback.ACTION,new PlaybackAction(new TimedClip(composer,resource,main)));
        }
        return model;
    }

    /** In DK II every looping animation starts again from its first frame, CLAMP or WRAP (DKII.EXE 0x4B3C10, 0x585ED0). */
    public static LoopMode getLoopModeOnChannel(Spatial spatial) {
        return LoopMode.Loop;
    }

    public static PlaybackResult playAnimation(Spatial spatial, ArtResource art, AssetManager assets) {
        return playAnimation(spatial,art,assets,false);
    }
    public static PlaybackResult playAnimation(Spatial spatial, ArtResource art, AssetManager assets, boolean endFrame) {
        return playAnimation(spatial,art,(name,resource)->AssetUtils.loadModel(assets,name,resource),endFrame);
    }
    public static PlaybackResult playAnimation(Spatial spatial, ArtResource art, ModelSource source, boolean endFrame) {
        return playAnimation(spatial,art,source,endFrame,null);
    }
    /** Plays an animation with a caller-provided loop mode, or uses the model's mode when it is null. */
    public static PlaybackResult playAnimation(Spatial spatial, ArtResource art, ModelSource source, boolean endFrame,
            LoopMode loopMode) {
        if (!(spatial instanceof Node root) || art == null || art.getType() == ArtResource.ArtResourceType.NONE)
            return PlaybackResult.UNAVAILABLE;
        var cache = root.getControl(PreparedAnimationCache.class);
        boolean retained = false;
        try {
            List<Spatial> prepared = cache == null ? null : cache.get(art);
            // An active entry cannot be sampled transactionally without changing its live buffers.
            // Reuse inactive entries; active restarts prepare an isolated replacement.
            if (prepared != null) for (Spatial child : prepared) if (child.getParent() == root) { prepared = null; break; }
            retained = prepared != null;
            if (prepared == null) {
                prepared = prepareResource(art,source);
            } else for (Spatial child : prepared) child.depthFirstTraversal(node -> {
                node.setUserData(WAS_ENABLED,null);
                var composer = node.getControl(AnimComposer.class);
                if (composer != null) {
                    composer.reset(); composer.setEnabled(false); composer.setGlobalSpeed(1);
                }
            });
            if (prepared.isEmpty()) return PlaybackResult.UNAVAILABLE;
            Node staging = new Node("Animation preparation");
            for (Spatial child : prepared) staging.attachChild(child);
            var playback = new AnimationPlayback(prepared,art,loopMode);
            var control = root.getControl(AnimationControl.class);
            playback.prepare(endFrame,control == null
                    ? AnimationControl.PlaybackPolicy.LOOP : control.getPlaybackPolicy());

            var oldChildren = List.copyOf(root.getChildren());
            var oldPlayback = root.getControl(AnimationPlayback.class);
            var oldData = new HashMap<String,Object>();
            for (String key : root.getUserDataKeys()) oldData.put(key,root.getUserData(key));
            try {
                for (Spatial child : oldChildren)
                    if (!Boolean.FALSE.equals(child.getUserData(AssetUtils.USER_DATA_KEY_REMOVABLE))) child.removeFromParent();
                for (Spatial child : prepared) root.attachChild(child);
                root.removeControl(AnimationPlayback.class);
                root.addControlAt(0,playback);
                if (control != null) control.onAnimationAttached();
                if (cache != null) cache.put(art,prepared);
                root.setUserData(MODEL_REVISION,getModelRevision(root)+1);
            } catch (Exception failure) {
                root.removeControl(playback);
                root.detachAllChildren();
                for (Spatial child : oldChildren) root.attachChild(child);
                if (oldPlayback != null) root.addControlAt(0,oldPlayback);
                for (String key : List.copyOf(root.getUserDataKeys())) root.setUserData(key,null);
                oldData.forEach(root::setUserData);
                throw failure;
            }
            root.setUserData(LAST_FAILURE,null);
            return PlaybackResult.STARTED;
        } catch (Exception exception) {
            // A failed inactive entry must not poison future preparation attempts.
            if (cache != null && retained) cache.remove(art);
            if (!art.getName().equals(root.getUserData(LAST_FAILURE))) {
                LOGGER.log(Level.WARNING,"Could not prepare animation "+art.getName(),exception);
                root.setUserData(LAST_FAILURE,art.getName());
            }
            return PlaybackResult.FAILED;
        }
    }

    public static int getModelRevision(Spatial spatial) {
        Integer revision = spatial.getUserData(MODEL_REVISION);
        return revision == null ? 0 : revision;
    }
    /** Initial/discontinuous seeks never replay historical callbacks. */
    public static void seekAnimation(Spatial spatial, ArtResource resource, double age) {
        var playback = spatial.getControl(AnimationPlayback.class);
        if (playback != null && resource != null) playback.seek(age);
    }

    /**
     * Start playing an animation from its last frame back to its first
     *
     * @param spatial the root
     * @param anim wanted animation
     * @param assetManager the AssetManager
     */
    public static void playAnimationBackwards(Spatial spatial, ArtResource anim, AssetManager assetManager) {
        // The GPU playback samples the clip itself and has no reversed action yet,
        // so the animation plays forwards here (master #1524 runs it backwards)
        playAnimation(spatial, anim, assetManager);
    }

    /**
     * Get where a control point of the shown animation is right now, e.g.
     * 5000 over the creature's head
     *
     * @param root the creature root
     * @param controlPointId the control point id
     * @param store where to put the point
     * @return the point in the root's local space, or {@code null} if the
     * shown animation doesn't have the point
     */
    public static Vector3f getControlPoint(Node root, int controlPointId, Vector3f store) {
        return getAnimationPoint(root, KmfModelLoader.ANIM_CONTROL_POINT + controlPointId, store);
    }

    /**
     * Get where the vertex at the front of the shown animation's last frame is
     * right now, after a fall the head
     *
     * @param root the creature root
     * @param store where to put the point
     * @return the point in the root's local space, or {@code null} if the
     * shown animation doesn't have the point
     */
    public static Vector3f getFrontPoint(Node root, Vector3f store) {
        return getAnimationPoint(root, KmfModelLoader.ANIM_FRONT_POINT, store);
    }

    /**
     * Get where the control points of the shown animation in an id range are
     * right now, e.g. the body points below 2000 that the lightning arcs jump
     * between
     *
     * @param root the creature root
     * @param firstId the first control point id
     * @param lastId the last control point id
     * @return the points in the root's local space by id, empty if the shown
     * animation has none in the range
     */
    public static SortedMap<Integer, Vector3f> getControlPoints(Node root, int firstId, int lastId) {
        SortedMap<Integer, Vector3f> points = new TreeMap<>();
        for (Spatial child : root.getChildren()) {
            if (child.getCullHint() == Spatial.CullHint.Always || !(child instanceof Node animNode)) {
                continue;
            }
            for (String key : child.getUserDataKeys()) {
                if (key.startsWith(KmfModelLoader.ANIM_CONTROL_POINT)) {
                    int id = Integer.parseInt(key, KmfModelLoader.ANIM_CONTROL_POINT.length(), key.length(), 10);
                    if (id >= firstId && id <= lastId) {
                        points.put(id, getVertex(root, animNode, child.getUserData(key), new Vector3f()));
                    }
                }
            }
        }
        return points;
    }

    private static Vector3f getAnimationPoint(Node root, String key, Vector3f store) {
        for (Spatial child : root.getChildren()) {
            String point = child.getUserData(key);
            if (point == null || child.getCullHint() == Spatial.CullHint.Always || !(child instanceof Node animNode)) {
                continue;
            }
            return getVertex(root, animNode, point, store);
        }
        return null;
    }

    private static Vector3f getVertex(Node root, Node animNode, String point, Vector3f store) {

        // "geometry index, vertex index", the animation keeps the position buffer up to date (on the
        // VERTEX_TEXTURE backend only when asked)
        int separator = point.indexOf(' ');
        Geometry geometry = (Geometry) animNode.getChild(Integer.parseInt(point, 0, separator, 10));
        FloatBuffer positions = getShownPose(animNode, geometry).getFloatBuffer(VertexBuffer.Type.Position);
        int vertex = Integer.parseInt(point, separator + 1, point.length(), 10) * 3;
        store.set(positions.get(vertex), positions.get(vertex + 1), positions.get(vertex + 2));
        geometry.localToWorld(store, store);
        return root.worldToLocal(store, store);
    }

    /**
     * The mesh with the shown pose of an animated geometry. Control points are
     * read while the scene is drawn (the creature effects), when the scene
     * graph mustn't change, so on the VERTEX_TEXTURE backend the geometry keeps
     * its mesh and the pose is written into a copy
     *
     * @param animNode the animation model
     * @param geometry the geometry of the model
     * @return the mesh to read the positions from
     */
    private static Mesh getShownPose(Node animNode, Geometry geometry) {
        var composer = VertexTextureBackend.isActive() ? animNode.getControl(AnimComposer.class) : null;
        if (composer != null) for (var clip : composer.getAnimClips()) for (var track : clip.getTracks()) {
            if (track instanceof PoseTrack pose && pose.getTarget() == geometry) {
                return pose.getShownPose();
            }
        }
        return geometry.getMesh();
    }
    /** World poses and markers consume the same bounded, pause-aware presentation time. */
    public static void bindPlaybackClock(Spatial spatial, DoubleSupplier clock, double startTime) {
        var playback = spatial.getControl(AnimationPlayback.class);
        if (playback != null) playback.bindClock(clock,startTime);
    }
    public static double getPlaybackAge(Spatial spatial) {
        var playback = spatial.getControl(AnimationPlayback.class);
        return playback == null ? Double.NaN : playback.age();
    }
    /** Retains the last valid pose when a logical state has no renderable replacement. */
    public static void holdAnimation(Spatial spatial) {
        var playback = spatial.getControl(AnimationPlayback.class);
        if (playback != null) playback.holdCurrentPose();
    }
    /** Holds the first frame of the current animation until it is replaced. */
    public static void resetAndPauseAnimations(Spatial spatial) {
        var playback = spatial.getControl(AnimationPlayback.class);
        if (playback != null) {
            playback.seek(0);
            playback.holdCurrentPose();
        }
    }

    public static double getMainStartDelay(Spatial spatial) {
        var playback = spatial.getControl(AnimationPlayback.class);
        return playback == null ? 0 : playback.startLength();
    }
    /** Zero for static, one-shot or unverified CLAMP/cycle motion. */
    public static double getWrapPeriod(Spatial spatial) {
        var playback = spatial.getControl(AnimationPlayback.class);
        return playback == null ? 0 : playback.wrapPeriod();
    }
    public static boolean isPaused(Spatial spatial) {
        for (Spatial node = spatial; node != null; node = node.getParent())
            if (Boolean.TRUE.equals(node.getUserData(PAUSED))) return true;
        return false;
    }
    public static boolean isHidden(Spatial spatial) {
        for (Spatial node = spatial; node != null; node = node.getParent())
            if (node.getCullHint() == Spatial.CullHint.Always) return true;
        return false;
    }
    public static void refreshPendingPoses(Spatial root) {
        root.depthFirstTraversal(node -> {
            var composer = node.getControl(AnimComposer.class);
            if (composer != null) for (var clip : composer.getAnimClips()) for (var track : clip.getTracks())
                if (track instanceof toniarts.openkeeper.animation.PoseTrack pose) pose.refreshPendingPose();
        });
    }
    /**
     * Finds the nearest model the ray hits, as the models are drawn. Like DK II
     * (0x5992B0), it tests the triangles only where the ray can hit: whole
     * models are skipped by the box around them, and what is left is tested
     * from the nearest box on, until the next box is farther than the hit. Call
     * it only while the scene is updated, a tested geometry may get another
     * mesh (see {@link PoseTrack#materializePose}).
     *
     * @param root the models
     * @param ray the pick ray
     * @param wanted what the ray may hit, it passes through everything else
     * @return the geometry that is hit first, {@code null} if there is none
     */
    public static Geometry pick(Spatial root, Ray ray, Predicate<Geometry> wanted) {
        List<PickCandidate> candidates = new ArrayList<>();
        collectCandidates(root, ray, ray.getDirection().length(), candidates);
        candidates.sort(Comparator.comparingDouble(PickCandidate::distance));
        PickCandidate nearest = null;
        float nearestDistance = Float.POSITIVE_INFINITY;
        for (PickCandidate candidate : candidates) {
            if (candidate.distance() > nearestDistance) {
                break;
            }
            if (!wanted.test(candidate.geometry())) {
                continue;
            }
            float distance = getHitDistance(candidate.geometry(), ray);

            // Of two hits at the same spot the first in the scene counts
            if (distance < nearestDistance || nearest != null && distance == nearestDistance && candidate.order() < nearest.order()) {
                nearest = candidate;
                nearestDistance = distance;
            }
        }
        return nearest == null ? null : nearest.geometry();
    }

    /**
     * A geometry whose box the ray hits
     *
     * @param order the place in the scene
     * @param distance how far the box is
     */
    private record PickCandidate(Geometry geometry, int order, float distance) { }

    private static void collectCandidates(Spatial spatial, Ray ray, float rayLength, List<PickCandidate> candidates) {
        float distance = getBoxDistance(spatial.getWorldBound(), ray, rayLength);
        if (distance == Float.POSITIVE_INFINITY) {
            return;
        }
        if (spatial instanceof Geometry geometry) {
            candidates.add(new PickCandidate(geometry, candidates.size(), distance));
        } else if (spatial instanceof Node node) {
            for (int i = 0; i < node.getQuantity(); i++) {
                collectCandidates(node.getChild(i), ray, rayLength, candidates);
            }
        }
    }

    /** How far the ray goes before it is in the box, infinite if it never is. The box is a bit larger, for the rounding */
    private static float getBoxDistance(BoundingVolume bound, Ray ray, float rayLength) {
        if (!(bound instanceof BoundingBox box)) {
            return 0;
        }
        Vector3f center = box.getCenter();
        float near = 0;
        float far = Float.POSITIVE_INFINITY;
        for (int axis = 0; axis < 3; axis++) {
            float extent = PICK_MARGIN + (axis == 0 ? box.getXExtent() : axis == 1 ? box.getYExtent() : box.getZExtent());
            float offset = center.get(axis) - ray.getOrigin().get(axis);
            float direction = ray.getDirection().get(axis);
            if (direction == 0) {
                if (Math.abs(offset) > extent) {
                    return Float.POSITIVE_INFINITY;
                }
                continue;
            }
            float a = (offset - extent) / direction;
            float b = (offset + extent) / direction;
            near = Math.max(near, Math.min(a, b));
            far = Math.min(far, Math.max(a, b));
        }
        return near > far ? Float.POSITIVE_INFINITY : near * rayLength;
    }

    /**
     * Tests the triangles. A smoothed mesh is drawn as patches and jME finds no
     * hits in those (since 3.10), a patch of three is a triangle to the ray.
     */
    private static float getHitDistance(Geometry geometry, Ray ray) {
        if (VertexTextureBackend.isActive()) {
            materializePose(geometry);
        }
        Mesh mesh = geometry.getMesh();
        boolean patches = mesh.getMode() == Mesh.Mode.Patch;
        if (patches) {
            mesh.setMode(Mesh.Mode.Triangles);
        }
        try {
            CollisionResults results = new CollisionResults();
            geometry.collideWith(ray, results);
            return results.size() == 0 ? Float.POSITIVE_INFINITY : results.getClosestCollision().getDistance();
        } finally {
            if (patches) {
                mesh.setMode(Mesh.Mode.Patch);
            }
        }
    }

    /** On the VERTEX_TEXTURE backend the vertex shader draws the animation, the position buffer isn't kept up to date */
    private static void materializePose(Geometry geometry) {
        for (Spatial node = geometry; node != null; node = node.getParent()) {
            var composer = node.getControl(AnimComposer.class);
            if (composer != null) for (var clip : composer.getAnimClips()) for (var track : clip.getTracks()) {
                if (track instanceof PoseTrack pose && pose.getTarget() == geometry) {
                    pose.materializePose();
                }
            }
        }
    }

    /**
     * Shows the current poses with the current backend, for animations that
     * don't update, e.g. while the game is paused, after the backend was
     * switched
     *
     * @param root the models
     */
    public static void resamplePoses(Spatial root) {
        root.depthFirstTraversal(node -> {
            var composer = node.getControl(AnimComposer.class);
            if (composer != null) for (var clip : composer.getAnimClips()) for (var track : clip.getTracks()) {
                if (track instanceof PoseTrack pose) {
                    pose.resample();
                }
            }
        });
    }
    public static void pauseAnimations(Spatial spatial) {
        spatial.setUserData(PAUSED,true);
        spatial.depthFirstTraversal(node -> {
            var composer = node.getControl(AnimComposer.class);
            if (composer != null && node.getUserData(WAS_ENABLED) == null) {
                node.setUserData(WAS_ENABLED,composer.isEnabled()); composer.setEnabled(false);
            }
        });
    }
    public static void resumeAnimations(Spatial spatial) {
        spatial.depthFirstTraversal(node -> {
            var composer = node.getControl(AnimComposer.class);
            Boolean enabled = node.getUserData(WAS_ENABLED);
            if (composer != null && enabled != null) composer.setEnabled(enabled);
            node.setUserData(WAS_ENABLED,null); node.setUserData(PAUSED,null);
        });
    }
}
