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

import com.jme3.material.Material;
import com.jme3.material.MaterialDef;
import com.jme3.material.MatParamOverride;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.Node;
import com.jme3.scene.VertexBuffer;
import com.jme3.shader.VarType;
import com.jme3.texture.Texture2D;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The film's change from one animation to another
 */
class PoseBlendTest {

    private static final String NAME = "PoseBlendTest-Walk";

    @BeforeEach
    void enableBackend() {
        PoseBlend.BODY_POINTS.put(NAME, new int[][]{{0}});
        VertexTextureBackend.setSupported(true);
        VertexTextureBackend.setActive(true);
    }

    @AfterEach
    void restoreBackend() {
        PoseBlend.BODY_POINTS.remove(NAME);
        VertexTextureBackend.setActive(false);
        VertexTextureBackend.setSupported(false);
    }

    @Test
    void aVertexIsFoundByItsPointOfTheBodyWhateverItsNumber() {
        float[][] starts = PoseBlend.match(List.of(vertices(new int[]{7, 8}, new float[]{1, 0, 0, 2, 0, 0}, 0.1f, 0.1f, 0.9f, 0.9f)),
                List.of(vertices(new int[]{8, 7, 8}, new float[]{5, 1, 0, 6, 1, 0, 7, 1, 0}, 0.9f, 0.9f, 0.1f, 0.1f, 0.9f, 0.9f)));

        assertArrayEquals(new float[]{2, 0, 0, 1, 0, 0, 2, 0, 0}, starts[0], 1e-5f);
    }

    @Test
    void whatTheModelBeforeDidNotHaveIsJustThere() {
        float[][] starts = PoseBlend.match(List.of(vertices(new int[]{0}, new float[]{1, 0, 0}, 0.1f, 0.1f)),
                List.of(vertices(new int[]{0}, new float[]{2, 0, 0}, 0.1f, 0.1f), vertices(new int[]{1}, new float[]{9, 0, 0}, 0.1f, 0.1f)));

        assertArrayEquals(new float[]{1, 0, 0}, starts[0], 1e-5f);
        assertNull(starts[1]);
    }

    @Test
    void aBodyWithOtherNumbersIsNotBlended() {
        assertNull(PoseBlend.match(List.of(vertices(new int[]{0, 1}, new float[]{1, 0, 0, 2, 0, 0}, 0.1f, 0.1f, 0.9f, 0.9f)),
                List.of(vertices(new int[]{0, 1}, new float[]{2, 0, 0, 1, 0, 0}, 0.9f, 0.9f, 0.1f, 0.1f)))[0]);
        assertNull(PoseBlend.match(List.of(vertices(null, new float[]{1, 0, 0}, 0.1f, 0.1f)),
                List.of(vertices(null, new float[]{2, 0, 0}, 0.1f, 0.1f)))[0]);
    }

    @Test
    void aFewPointsAtAnotherPlaceOfTheSkinAreStillTheSameBody() {
        float[][] starts = PoseBlend.match(List.of(vertices(new int[]{0, 1}, new float[]{1, 0, 0, 2, 0, 0}, 0.1f, 0.1f, 0.9f, 0.9f)),
                List.of(vertices(new int[]{0, 1}, new float[]{3, 0, 0, 4, 0, 0}, 0.1f, 0.1f, 0.5f, 0.5f)));

        assertArrayEquals(new float[]{1, 0, 0, 2, 0, 0}, starts[0], 1e-5f);
    }

    @Test
    void theModelMovesOverInTheTimeAndThenDrawsItselfAgain() {
        Node model = new Node();
        model.attachChild(model(geometry(1)));
        PoseBlend blend = PoseBlend.from(model, 0.2f);

        model.detachAllChildren();
        Geometry pose = geometry(3);
        model.attachChild(model(pose));
        blend.start(model);
        assertEquals(1, getX(pose), 1e-5f);

        model.updateLogicalState(0.1f);
        assertEquals(2, getX(pose), 1e-5f);

        model.updateLogicalState(0.1f);
        assertTrue(pose.getLocalMatParamOverrides().isEmpty());
        assertEquals(0, model.getNumControls());
    }

    @Test
    void aChangeInTheMiddleOfAnotherGoesOnFromWhatIsShown() {
        Node model = new Node();
        model.attachChild(model(geometry(1)));
        PoseBlend blend = PoseBlend.from(model, 0.2f);
        model.detachAllChildren();
        model.attachChild(model(geometry(3)));
        blend.start(model);
        model.updateLogicalState(0.1f);

        blend = PoseBlend.from(model, 0.2f);
        model.detachAllChildren();
        Geometry last = geometry(9);
        model.attachChild(model(last));
        blend.start(model);

        assertEquals(2, getX(last), 1e-5f);
        assertEquals(1, model.getNumControls());
    }

    private static PoseBlend.Vertices vertices(int[] points, float[] positions, float... texCoords) {
        return new PoseBlend.Vertices(points, positions, texCoords);
    }

    private static Geometry geometry(float x) {
        Mesh mesh = new Mesh();
        mesh.setBuffer(VertexBuffer.Type.Position, 3, new float[]{x, 0, 0});
        mesh.setBuffer(VertexBuffer.Type.TexCoord, 2, new float[]{0.5f, 0.5f});
        MaterialDef def = new MaterialDef(null, "vertex-texture");
        def.addMaterialParam(VarType.Texture2D, VertexTextureBackend.MAP, null);
        Geometry geometry = new Geometry("body", mesh);
        geometry.setMaterial(new Material(def));
        return geometry;
    }

    /** A model like the converted ones, a node with its geometries */
    private static Node model(Geometry geometry) {
        Node model = new Node(NAME);
        model.attachChild(geometry);
        return model;
    }

    /** Where the shader draws the only vertex */
    private static float getX(Geometry geometry) {
        float[] frames = new float[2];
        float weight = 0;
        for (MatParamOverride override : geometry.getLocalMatParamOverrides()) {
            if (override.getName().equals(VertexTextureBackend.MAP)) {
                var texels = ((Texture2D) override.getValue()).getImage().getData(0).duplicate()
                        .order(java.nio.ByteOrder.nativeOrder()).asFloatBuffer();
                frames[0] = texels.get(0);
                frames[1] = texels.get(4);
            } else if (override.getName().equals(VertexTextureBackend.WEIGHT)) {
                weight = (Float) override.getValue();
            }
        }
        return frames[0] + (frames[1] - frames[0]) * weight;
    }
}
