/*
 * Copyright (C) 2014-2025 OpenKeeper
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
package toniarts.openkeeper.view.shadow;

import com.jme3.material.MatParam;
import com.jme3.material.Material;
import com.jme3.material.RenderState;
import com.jme3.math.Matrix3f;
import com.jme3.math.Transform;
import com.jme3.math.Vector3f;
import com.jme3.renderer.queue.RenderQueue;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.jme3.scene.VertexBuffer;
import com.jme3.scene.mesh.IndexBuffer;
import java.nio.FloatBuffer;
import java.util.Arrays;

/**
 * The silhouette of a model as a {@link #SIZE} square coverage buffer.
 * {@link #collect} gathers the model's opaque triangles in world space as
 * they are posed right now (translucent, additive and alpha-tested parts cast
 * nothing), {@link #draw} projects them and scan converts them at 8x8
 * subsamples per pixel, each covered subsample adding 4 and saturating at 255.
 */
final class Silhouette {

    static final int SIZE = 32;
    private static final int SUBSAMPLES = 8;
    private static final int UNITS = SIZE * SUBSAMPLES;

    /**
     * The bounding sphere covers +-125 of the +-128 raster units
     */
    private static final float EXTENT = 125f;

    private final int[] coverage = new int[SIZE * SIZE];
    private final Matrix3f rotation = new Matrix3f();
    private final Vector3f centre = new Vector3f();
    private float radius;
    private float[] vertices = new float[3 * 1024];
    private float[] projected = new float[2 * 1024];
    private int vertexCount;
    private int[] triangles = new int[3 * 2048];
    private int triangleCount;

    /**
     * Collects the triangles of a model and its bounding sphere
     *
     * @param model the model, with up to date world transforms
     * @return {@code false} if there is nothing to cast a shadow with
     */
    boolean collect(Spatial model) {
        vertexCount = 0;
        triangleCount = 0;
        collectSpatial(model);
        if (triangleCount == 0) {
            return false;
        }

        // The sphere around the bounding box, which does not shrink and grow
        // as much in an animation as the tightest one would
        float minX = Float.MAX_VALUE, minY = Float.MAX_VALUE, minZ = Float.MAX_VALUE;
        float maxX = -Float.MAX_VALUE, maxY = -Float.MAX_VALUE, maxZ = -Float.MAX_VALUE;
        for (int i = 0; i < vertexCount; i++) {
            minX = Math.min(minX, vertices[i * 3]);
            minY = Math.min(minY, vertices[i * 3 + 1]);
            minZ = Math.min(minZ, vertices[i * 3 + 2]);
            maxX = Math.max(maxX, vertices[i * 3]);
            maxY = Math.max(maxY, vertices[i * 3 + 1]);
            maxZ = Math.max(maxZ, vertices[i * 3 + 2]);
        }
        centre.set((minX + maxX) / 2f, (minY + maxY) / 2f, (minZ + maxZ) / 2f);
        radius = new Vector3f(maxX - minX, maxY - minY, maxZ - minZ).length() / 2f;
        return radius > 0f;
    }

    private void collectSpatial(Spatial spatial) {
        if (spatial.getCullHint() == Spatial.CullHint.Always) {
            return; // For example the animations that are not playing
        }
        if (spatial instanceof Node node) {
            for (Spatial child : node.getChildren()) {
                collectSpatial(child);
            }
        } else if (spatial instanceof Geometry geometry && isOpaque(geometry)) {
            collectGeometry(geometry);
        }
    }

    private static boolean isOpaque(Geometry geometry) {
        Material material = geometry.getMaterial();
        RenderQueue.Bucket bucket = geometry.getQueueBucket();
        if (material == null || bucket == RenderQueue.Bucket.Transparent || bucket == RenderQueue.Bucket.Translucent
                || material.getAdditionalRenderState().getBlendMode() != RenderState.BlendMode.Off) {
            return false;
        }
        MatParam alphaDiscard = material.getParam("AlphaDiscardThreshold");
        return !(alphaDiscard != null && alphaDiscard.getValue() instanceof Float threshold && threshold > 0f);
    }

    private void collectGeometry(Geometry geometry) {
        Mesh mesh = geometry.getMesh();
        FloatBuffer positions = mesh.getFloatBuffer(VertexBuffer.Type.Position);
        IndexBuffer indices = mesh.getIndexBuffer();
        if (mesh.getMode() != Mesh.Mode.Triangles || positions == null || indices == null) {
            return;
        }
        int meshVertices = mesh.getVertexCount();
        int meshTriangles = indices.size() / 3;
        if (vertices.length < (vertexCount + meshVertices) * 3) {
            vertices = Arrays.copyOf(vertices, (vertexCount + meshVertices) * 6);
        }
        if (triangles.length < (triangleCount + meshTriangles) * 3) {
            triangles = Arrays.copyOf(triangles, (triangleCount + meshTriangles) * 6);
        }

        Transform transform = geometry.getWorldTransform();
        transform.getRotation().toRotationMatrix(rotation);
        Vector3f scale = transform.getScale();
        Vector3f translation = transform.getTranslation();
        for (int i = 0; i < meshVertices; i++) {
            float x = positions.get(i * 3) * scale.x;
            float y = positions.get(i * 3 + 1) * scale.y;
            float z = positions.get(i * 3 + 2) * scale.z;
            int target = (vertexCount + i) * 3;
            vertices[target] = rotation.get(0, 0) * x + rotation.get(0, 1) * y + rotation.get(0, 2) * z + translation.x;
            vertices[target + 1] = rotation.get(1, 0) * x + rotation.get(1, 1) * y + rotation.get(1, 2) * z + translation.y;
            vertices[target + 2] = rotation.get(2, 0) * x + rotation.get(2, 1) * y + rotation.get(2, 2) * z + translation.z;
        }
        for (int i = 0; i < meshTriangles * 3; i++) {
            triangles[triangleCount * 3 + i] = vertexCount + indices.get(i);
        }
        vertexCount += meshVertices;
        triangleCount += meshTriangles;
    }

    /**
     * Replaces the coverage with that of another silhouette
     */
    void copyCoverageFrom(Silhouette other) {
        System.arraycopy(other.coverage, 0, coverage, 0, coverage.length);
    }

    /**
     * The centre of the collected model's bounding sphere, in world space
     */
    Vector3f getCentre() {
        return centre;
    }

    float getRadius() {
        return radius;
    }

    /**
     * Draws the collected triangles, replacing the coverage
     *
     * @see #draw(float[], int, int[], int, Vector3f, float, float, float, float)
     */
    void draw(float ux, float uz, float theta) {
        draw(vertices, vertexCount, triangles, triangleCount, centre, radius, ux, uz, theta);
    }

    /**
     * Replaces the coverage with the triangles, projected orthographically
     * along a view tilted from straight down. The image columns run along
     * {@code v}, the horizontal perpendicular of {@code u}, and the rows along
     * the view's up, which at {@code theta == 0} (straight down) is
     * {@code u}.
     *
     * @param vertices xyz of the world space vertices
     * @param triangles the vertex indices, three per triangle
     * @param centre the centre of the bounding sphere
     * @param radius the radius of the bounding sphere
     * @param ux the horizontal unit vector from the light to the caster (x)
     * @param uz the same (z)
     * @param theta the tilt from straight down in radians, along {@code u}
     */
    void draw(float[] vertices, int vertexCount, int[] triangles, int triangleCount,
            Vector3f centre, float radius, float ux, float uz, float theta) {
        Arrays.fill(coverage, 0);
        if (radius <= 0f) {
            return;
        }
        if (projected.length < vertexCount * 2) {
            projected = new float[vertexCount * 2];
        }
        float scale = EXTENT / radius;
        float cos = (float) Math.cos(theta);
        float sin = (float) Math.sin(theta);
        for (int i = 0; i < vertexCount; i++) {
            float dx = vertices[i * 3] - centre.x;
            float dy = vertices[i * 3 + 1] - centre.y;
            float dz = vertices[i * 3 + 2] - centre.z;
            projected[i * 2] = UNITS / 2f + scale * (-dx * uz + dz * ux);
            projected[i * 2 + 1] = UNITS / 2f + scale * ((dx * ux + dz * uz) * cos + dy * sin);
        }
        for (int i = 0; i < triangleCount; i++) {
            int a = triangles[i * 3] * 2;
            int b = triangles[i * 3 + 1] * 2;
            int c = triangles[i * 3 + 2] * 2;
            triangle(projected[a], projected[a + 1], projected[b], projected[b + 1], projected[c], projected[c + 1]);
        }
    }

    /**
     * Adds the coverage of a triangle given in raster units (0..256 across)
     */
    void triangle(float x0, float y0, float x1, float y1, float x2, float y2) {
        if (Float.isNaN(x0 + y0 + x1 + y1 + x2 + y2)) {
            return;
        }

        // From the top corner down to the bottom one
        if (y1 < y0) {
            triangle(x1, y1, x0, y0, x2, y2);
            return;
        }
        if (y2 < y1) {
            triangle(x0, y0, x2, y2, x1, y1);
            return;
        }

        // The long side, and across from it first the one short side, then the other
        int top = Math.max(0, getFirstRow(y0));
        int bottom = Math.min(UNITS, getFirstRow(y2));
        if (top >= bottom) {
            return;
        }
        int middle = Math.clamp(getFirstRow(y1), top, bottom);
        double longStep = (double) (x2 - x0) / (y2 - y0);
        double longSide = x0 + (top + 0.5 - y0) * longStep;
        if (middle > top) {
            double step = (double) (x1 - x0) / (y1 - y0);
            rows(top, middle, longSide, longStep, x0 + (top + 0.5 - y0) * step, step);
        }
        if (bottom > middle) {
            double step = (double) (x2 - x1) / (y2 - y1);
            rows(middle, bottom, longSide + (middle - top) * longStep, longStep, x1 + (middle + 0.5 - y1) * step, step);
        }
    }

    /**
     * The first row of subsamples below a height, a subsample is sampled at its centre
     */
    private static int getFirstRow(float y) {
        return (int) Math.ceil(y - 0.5f);
    }

    /**
     * Adds the subsamples between two sides that do not cross
     *
     * @param left where the one side is in the first row
     * @param leftStep how far it goes sideways per row
     */
    private void rows(int row, int end, double left, double leftStep, double right, double rightStep) {
        if (left > right || left == right && leftStep > rightStep) {
            rows(row, end, right, rightStep, left, leftStep);
            return;
        }
        for (; row < end; row++, left += leftStep, right += rightStep) {
            int column = Math.max(0, (int) (left + 0.5));
            int last = Math.min(UNITS, (int) (right + 0.5)) - 1;
            if (column > last) {
                continue;
            }
            int pixel = row / SUBSAMPLES * SIZE + column / SUBSAMPLES;
            int lastPixel = row / SUBSAMPLES * SIZE + last / SUBSAMPLES;
            if (pixel == lastPixel) {
                coverage[pixel] += 4 * (last - column + 1);
                continue;
            }
            coverage[pixel] += 4 * (SUBSAMPLES - column % SUBSAMPLES);
            for (int i = pixel + 1; i < lastPixel; i++) {
                coverage[i] += 4 * SUBSAMPLES;
            }
            coverage[lastPixel] += 4 * (last % SUBSAMPLES + 1);
        }
    }

    /**
     * @return the coverage of a pixel, 0..255
     */
    int get(int column, int row) {
        return Math.min(255, coverage[row * SIZE + column]);
    }

    /**
     * @return the coverage of all pixels, row 0 first
     */
    byte[] toBytes() {
        byte[] bytes = new byte[coverage.length];
        for (int i = 0; i < coverage.length; i++) {
            bytes[i] = (byte) Math.min(255, coverage[i]);
        }
        return bytes;
    }
}
