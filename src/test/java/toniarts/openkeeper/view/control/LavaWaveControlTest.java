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

import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.VertexBuffer;
import java.nio.FloatBuffer;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * The waves of the lava, as high, long and fast as in DK II
 */
class LavaWaveControlTest {

    private final LavaWaveControl control = new LavaWaveControl();

    @Test
    void twoWavesOfTwoTilesLiftAndLowerTheLava() {
        FloatBuffer lava = lava(-0.5f, -0.5f, 0, -0.5f, 0, 0, 1, 1, 2, 2, 1, 0);

        control.update(0);

        assertEquals(0.85f, height(lava, 0), 0.0001f);
        assertEquals(0.81f, height(lava, 1), 0.0001f, "one wave at its lowest");
        assertEquals(0.77f, height(lava, 2), 0.0001f, "both");
        assertEquals(0.93f, height(lava, 3), 0.0001f, "both at their highest, a tile on");
        assertEquals(0.77f, height(lava, 4), 0.0001f, "a wave on");
        assertEquals(0.85f, height(lava, 5), 0.0001f, "one high, one low");
    }

    @Test
    void aWavePassesIn128PicturesAt30ASecond() {
        FloatBuffer lava = lava(-0.5f, -0.5f);

        control.update(32 / 30f);
        assertEquals(0.77f, height(lava, 0), 0.0001f);
        control.update(64 / 30f);
        assertEquals(0.93f, height(lava, 0), 0.0001f);
        control.update(32 / 30f);
        assertEquals(0.85f, height(lava, 0), 0.0001f);
    }

    private FloatBuffer lava(float... places) {
        float[] positions = new float[places.length / 2 * 3];
        for (int i = 0; i < places.length / 2; i++) {
            positions[i * 3] = places[i * 2];
            positions[i * 3 + 1] = 0.85f;
            positions[i * 3 + 2] = places[i * 2 + 1];
        }
        Mesh mesh = new Mesh();
        mesh.setBuffer(VertexBuffer.Type.Position, 3, positions);
        new Geometry("Lava", mesh).addControl(control);

        return mesh.getFloatBuffer(VertexBuffer.Type.Position);
    }

    private static float height(FloatBuffer lava, int point) {
        return lava.get(point * 3 + 1);
    }
}
