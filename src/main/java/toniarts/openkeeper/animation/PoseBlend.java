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
package toniarts.openkeeper.animation;

import com.jme3.anim.AnimComposer;
import com.jme3.math.Transform;
import com.jme3.math.Vector2f;
import com.jme3.math.Vector3f;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.ViewPort;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.jme3.scene.VertexBuffer.Type;
import com.jme3.scene.control.AbstractControl;
import java.lang.System.Logger;
import java.lang.System.Logger.Level;
import java.nio.FloatBuffer;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import toniarts.openkeeper.tools.convert.kmf.AnimVertex;
import toniarts.openkeeper.tools.convert.kmf.KmfFile;
import toniarts.openkeeper.tools.convert.kmf.MeshVertex;
import toniarts.openkeeper.tools.convert.wad.WadFile;
import toniarts.openkeeper.utils.AssetUtils;
import toniarts.openkeeper.utils.PathUtils;

/**
 * Moves a model over from the pose it had to the animation it plays now,
 * instead of changing in one frame. Only for the film, DK II changes in one
 * frame. The property film.blend is the time it takes in seconds, 0 is off.
 * <p>
 * The animations of a creature are models of their own, with other vertices in
 * another order. But they are cut from the same body, and DK II's files number
 * the points of that body the same in all of them. So a vertex starts from
 * where the old model had its point. What the old model didn't have, say the
 * chicken of the eating animation, is just there, and between two different
 * bodies nothing is blended. Needs the VERTEX_TEXTURE backend.
 * <p>
 * A standing pose has no animation and so isn't smoothed like one, it looks
 * lit from elsewhere. Here it is drawn like the animations.
 */
public final class PoseBlend extends AbstractControl {

    private static final Logger LOGGER = System.getLogger(PoseBlend.class.getName());

    public static final float SECONDS = Float.parseFloat(System.getProperty("film.blend", "0"));

    /**
     * How far apart two places on a texture are the same
     */
    private static final float SAME_PLACE = 0.02f;
    /**
     * The share of the points that have to be at their place. The skin is laid
     * out a little differently from file to file: of a creature's animations
     * with the same numbers half the points or more agree, of others under a
     * fifth
     */
    private static final float SAME_BODY = 0.4f;
    /**
     * By model, the numbers of the points of its geometries
     */
    static final Map<String, int[][]> BODY_POINTS = new HashMap<>();
    private static WadFile meshes;

    private final float seconds;
    private final List<Vertices> before;
    private final Map<Geometry, float[]> starts = new IdentityHashMap<>();
    private final Map<Geometry, VertexAnimationTexture> shown = new IdentityHashMap<>();
    private float time;

    private PoseBlend(List<Vertices> before, float seconds) {
        this.before = before;
        this.seconds = seconds;
    }

    /**
     * Remembers the pose a model has, to call before its animation changes
     *
     * @param model the model
     * @param seconds how long the change is to take
     * @return the blend to {@link #start}, {@code null} if there is nothing to
     * blend from
     */
    public static PoseBlend from(Spatial model, float seconds) {
        if (seconds <= 0 || !VertexTextureBackend.isActive() || !(model instanceof Node root)) {
            return null;
        }
        PoseBlend running = root.getControl(PoseBlend.class);
        List<Vertices> pose = new ArrayList<>();
        for (Geometry geometry : getGeometries(root)) {
            float[] positions = getPose(geometry);
            if (running != null && running.shown.get(geometry) != null) {
                running.shown.get(geometry).blend(0, 1, running.getWeight(), positions);
            }
            pose.add(new Vertices(geometry, root, positions));
        }
        return pose.isEmpty() ? null : new PoseBlend(pose, seconds);
    }

    /**
     * Starts to blend, to call after the animation of the model changed
     *
     * @param model the model
     */
    public void start(Spatial model) {
        PoseBlend running = model.getControl(PoseBlend.class);
        if (running != null) {
            running.end();
        }
        model.addControl(this);
        blend();
    }

    @Override
    protected void controlUpdate(float tpf) {
        time += tpf;
        if (time < seconds) {
            blend();
        } else {
            end();
        }
    }

    @Override
    protected void controlRender(RenderManager rm, ViewPort vp) {
    }

    private float getWeight() {
        float x = Math.clamp(time / seconds, 0, 1);
        return x * x * (3 - 2 * x);
    }

    private void blend() {
        List<Geometry> geometries = getGeometries((Node) spatial);
        if (!starts.keySet().containsAll(geometries)) {
            findStarts(geometries);
        }

        // One texture of two frames a geometry: where it started and where the animation is now
        Collection<VertexAnimationTexture> old = List.copyOf(shown.values());
        shown.clear();
        List<Geometry> smooth = new ArrayList<>();
        for (Geometry geometry : geometries) {
            float[] start = starts.get(geometry);
            if (start == null || !VertexTextureBackend.supports(geometry)) {
                continue;
            }
            shown.put(geometry, VertexAnimationTexture.pack(start.length / 3, new float[][]{start, getPose(geometry)},
                    VertexTextureBackend.getMaxTextureSize()));
            if (VertexTextureBackend.isSmoothing() && VertexTextureBackend.canSmooth(geometry)) {
                if (geometry.getMesh().getMode() != Mesh.Mode.Patch) {
                    useSmoothMesh(geometry);
                }
                smooth.add(geometry);
            }
        }
        if (!smooth.isEmpty()) {
            VertexAnimationTexture.packNormals(smooth.stream().map(shown::get).toList(),
                    smooth.stream().map(geometry -> PoseTrack.triangles(geometry.getMesh())).toList(),
                    smooth.stream().map(geometry -> PoseTrack.baseNormals(geometry.getMesh())).collect(Collectors.toList()));
        }
        shown.forEach((geometry, texture) -> VertexTextureBackend.apply(geometry, texture, 0, 1, getWeight()));
        old.forEach(VertexAnimationTexture::dispose);
    }

    private void end() {
        for (Map.Entry<Geometry, VertexAnimationTexture> entry : shown.entrySet()) {
            Geometry geometry = entry.getKey();
            PoseTrack track = getTrack(geometry);
            if (track == null && geometry.getMesh().getMode() == Mesh.Mode.Patch) {
                VertexTextureBackend.apply(geometry, entry.getValue(), 1, 1, 0); // Stays smoothed as long as it stands
                continue;
            }
            VertexTextureBackend.clear(geometry);
            if (track != null) {
                track.showAgain();
            }
            entry.getValue().dispose();
        }
        shown.clear();
        spatial.removeControl(this);
    }

    /**
     * Prepares a pose without an animation for the tessellation shaders
     */
    private static void useSmoothMesh(Geometry geometry) {
        Mesh mesh = geometry.getMesh().clone();
        mesh.setMode(Mesh.Mode.Patch);
        mesh.setPatchVertexCount(3);
        geometry.setMesh(mesh);
        VertexTextureBackend.useSmoothMaterial(geometry, true);
    }

    private void findStarts(List<Geometry> geometries) {
        List<Vertices> after = geometries.stream().map(geometry -> new Vertices(geometry, (Node) spatial, getPose(geometry))).toList();
        float[][] found = match(before, after);
        for (int i = 0; i < found.length; i++) {
            float[] start = found[i];
            if (start != null) {
                Transform transform = after.get(i).transform;
                Vector3f vertex = new Vector3f();
                for (int j = 0; j < start.length; j += 3) {
                    transform.transformInverseVector(vertex.set(start[j], start[j + 1], start[j + 2]), vertex);
                    put(vertex, start, j);
                }
            }
            starts.put(geometries.get(i), start);
        }
    }

    /**
     * Finds where the vertices of a pose were in the pose before it
     *
     * @return per geometry the XYZ of its vertices, {@code null} for one that
     * isn't blended
     */
    static float[][] match(List<Vertices> before, List<Vertices> after) {
        Map<Integer, Vector3f> places = new HashMap<>();
        Map<Integer, List<Vector2f>> skin = new HashMap<>();
        for (Vertices vertices : before) {
            for (int i = 0; i < vertices.points.length; i++) {
                places.put(vertices.points[i], vertices.get(i));
                skin.computeIfAbsent(vertices.points[i], point -> new ArrayList<>()).add(vertices.getTexCoord(i));
            }
        }

        // The numbers are only the same points if the points have the same places on the skin
        int known = 0;
        int same = 0;
        for (Vertices vertices : after) {
            for (int i = 0; i < vertices.points.length; i++) {
                Vector2f texCoord = vertices.getTexCoord(i);
                List<Vector2f> texCoords = skin.get(vertices.points[i]);
                if (texCoords != null) {
                    known++;
                    same += texCoords.stream().anyMatch(other -> other.distance(texCoord) <= SAME_PLACE) ? 1 : 0;
                }
            }
        }
        boolean body = known > 0 && same >= known * SAME_BODY;
        return after.stream().map(vertices -> body ? vertices.from(places) : null).toArray(float[][]::new);
    }

    /**
     * The geometries that are drawn. What stays when the animation changes, say
     * the flower over a creature, isn't one of them
     */
    private static List<Geometry> getGeometries(Node root) {
        List<Geometry> geometries = new ArrayList<>();
        for (Spatial child : root.getChildren()) {
            if (child.getCullHint() != Spatial.CullHint.Always
                    && !Boolean.FALSE.equals(child.getUserData(AssetUtils.USER_DATA_KEY_REMOVABLE))) {
                child.depthFirstTraversal(node -> {
                    if (node instanceof Geometry geometry && node.getParent() != null && geometry.getMesh().getBuffer(Type.TexCoord) != null
                            && geometry.getMesh().getBuffer(Type.Position) != null) {
                        geometries.add(geometry);
                    }
                });
            }
        }
        return geometries;
    }

    private static PoseTrack getTrack(Geometry geometry) {
        for (Spatial node = geometry; node != null; node = node.getParent()) {
            AnimComposer composer = node.getControl(AnimComposer.class);
            if (composer != null) {
                for (var clip : composer.getAnimClips()) {
                    for (var track : clip.getTracks()) {
                        if (track instanceof PoseTrack pose && pose.getTarget() == geometry) {
                            return pose;
                        }
                    }
                }
            }
        }
        return null;
    }

    private static float[] getPose(Geometry geometry) {
        PoseTrack track = getTrack(geometry);
        Mesh mesh = track != null ? track.getShownPose() : geometry.getMesh();
        return toArray(mesh, Type.Position);
    }

    private static float[] toArray(Mesh mesh, Type type) {
        FloatBuffer buffer = mesh.getFloatBuffer(type);
        float[] values = new float[buffer.limit()];
        buffer.get(0, values);
        return values;
    }

    private static void put(Vector3f vertex, float[] positions, int index) {
        positions[index] = vertex.x;
        positions[index + 1] = vertex.y;
        positions[index + 2] = vertex.z;
    }

    /**
     * The number of the body's point of every vertex, from the file of the
     * model
     */
    private static int[] getPoints(Geometry geometry, Node root) {
        Node model = geometry.getParent();
        int[][] points = BODY_POINTS.computeIfAbsent(getFileName(model, root), PoseBlend::readPoints);
        int index = model.getChildIndex(geometry);
        int count = geometry.getMesh().getVertexCount();
        return index < points.length && points[index].length == count ? points[index] : null;
    }

    /**
     * The start and the end part of an animation are called just that in the
     * scene
     */
    private static String getFileName(Node model, Node root) {
        if (model.getName().equals("Start") || model.getName().equals("End")) {
            for (Spatial child : root.getChildren()) {
                if (child != model && child instanceof Node && !child.getName().equals("Start") && !child.getName().equals("End")
                        && !Boolean.FALSE.equals(child.getUserData(AssetUtils.USER_DATA_KEY_REMOVABLE))) {
                    return child.getName() + model.getName();
                }
            }
        }
        return String.valueOf(model.getName());
    }

    private static int[][] readPoints(String name) {
        try {
            if (meshes == null) {
                meshes = new WadFile(Path.of(PathUtils.getRealFileName(PathUtils.getDKIIFolder(), PathUtils.MESHES_WAD)));
            }
            for (String entry : meshes.getWadFileEntries()) {
                if (entry.equalsIgnoreCase(name + ".kmf")) {
                    KmfFile file = new KmfFile(meshes.getFileData(entry));
                    return file.getAnim() != null
                            ? file.getAnim().getSprites().stream().filter(sprite -> !sprite.getTriangles().getFirst().isEmpty())
                                    .map(sprite -> sprite.getVertices().stream().mapToInt(AnimVertex::getItabIndex).toArray()).toArray(int[][]::new)
                            : file.getMesh() != null
                            ? file.getMesh().getSprites().stream().filter(sprite -> !sprite.getTriangles().getFirst().isEmpty())
                                    .map(sprite -> sprite.getVertices().stream().mapToInt(MeshVertex::getGeomIndex).toArray()).toArray(int[][]::new)
                            : new int[0][];
                }
            }
        } catch (Exception e) {
            LOGGER.log(Level.WARNING, "Can't read the points of " + name, e);
        }
        return new int[0][];
    }

    /**
     * The vertices of a geometry in the space of the whole model
     */
    static final class Vertices {

        private final int[] points;
        private final float[] positions;
        private final float[] texCoords;
        private Transform transform;

        Vertices(int[] points, float[] positions, float[] texCoords) {
            this.points = points == null ? new int[0] : points;
            this.positions = positions;
            this.texCoords = texCoords;
        }

        private Vertices(Geometry geometry, Node root, float[] positions) {
            this(getPoints(geometry, root), positions, toArray(geometry.getMesh(), Type.TexCoord));
            transform = geometry.getLocalTransform().clone();
            for (Node node = geometry.getParent(); node != null && node != root; node = node.getParent()) {
                transform.combineWithParent(node.getLocalTransform());
            }
            Vector3f vertex = new Vector3f();
            for (int i = 0; i < positions.length; i += 3) {
                transform.transformVector(vertex.set(positions[i], positions[i + 1], positions[i + 2]), vertex);
                put(vertex, positions, i);
            }
        }

        private float[] from(Map<Integer, Vector3f> places) {
            boolean found = false;
            float[] from = positions.clone();
            for (int i = 0; i < points.length; i++) {
                Vector3f place = places.get(points[i]);
                if (place != null) {
                    put(place, from, i * 3);
                    found = true;
                }
            }
            return found ? from : null;
        }

        private Vector2f getTexCoord(int index) {
            return new Vector2f(texCoords[index * 2], texCoords[index * 2 + 1]);
        }

        private Vector3f get(int index) {
            return new Vector3f(positions[index * 3], positions[index * 3 + 1], positions[index * 3 + 2]);
        }
    }
}
