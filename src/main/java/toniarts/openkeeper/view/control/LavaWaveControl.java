/*
 * Copyright (C) 2014-2016 OpenKeeper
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

import com.jme3.math.FastMath;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.Spatial;
import com.jme3.scene.VertexBuffer;
import com.jme3.scene.control.AbstractControl;
import com.jme3.scene.control.Control;
import java.nio.FloatBuffer;

/**
 * Animates a lava surface mesh with small traveling sine waves by displacing
 * the vertex heights each frame based on the elapsed time. Like in DK II
 * (0x5A2BE0) there are two waves, one along each side of the map.
 */
public class LavaWaveControl extends AbstractControl {

    private static final float WAVE_AMPLITUDE = 0.04f;
    private static final float WAVE_LENGTH = 2.0f;
    /**
     * DK II moves the waves 1/128 of their length with every picture it draws,
     * here it is that at 30 pictures a second
     */
    private static final float WAVES_PER_SECOND = 30f / 128;

    private Mesh mesh;
    private FloatBuffer positionData;
    private float[] baseY;
    // The two waves together where the vertex is, at the start and a quarter of a wave later
    private float[] startWave;
    private float[] quarterWave;
    private float time;

    @Override
    public Control cloneForSpatial(Spatial spatial) {
        return new LavaWaveControl();
    }

    @Override
    protected void controlUpdate(float tpf) {
        time += tpf;

        if (mesh == null) {
            init();
            if (mesh == null) {
                return;
            }
        }

        float angle = time * WAVES_PER_SECOND * FastMath.TWO_PI;
        float sin = FastMath.sin(angle);
        float cos = FastMath.cos(angle);
        for (int i = 0; i < baseY.length; i++) {
            positionData.put(i * 3 + 1, baseY[i] - WAVE_AMPLITUDE * (startWave[i] * cos + quarterWave[i] * sin));
        }

        // The buffer position must be reset for a full upload
        positionData.rewind();
        mesh.getBuffer(VertexBuffer.Type.Position).setUpdateNeeded();
        mesh.updateBound();
    }

    private void init() {
        if (!(getSpatial() instanceof Geometry)) {
            return;
        }

        mesh = ((Geometry) getSpatial()).getMesh();
        VertexBuffer position = mesh.getBuffer(VertexBuffer.Type.Position);
        if (position == null) {
            mesh = null;
            return;
        }
        position.setUsage(VertexBuffer.Usage.Dynamic);
        positionData = (FloatBuffer) position.getData();
        int count = positionData.limit() / 3;
        FloatBuffer base = positionData.duplicate();
        baseY = new float[count];
        startWave = new float[count];
        quarterWave = new float[count];
        for (int i = 0; i < count; i++) {
            baseY[i] = base.get(i * 3 + 1);

            // The waves start at the corner of the tile
            float x = (base.get(i * 3) + 0.5f) / WAVE_LENGTH * FastMath.TWO_PI;
            float z = (base.get(i * 3 + 2) + 0.5f) / WAVE_LENGTH * FastMath.TWO_PI;
            startWave[i] = FastMath.sin(x) + FastMath.sin(z);
            quarterWave[i] = FastMath.cos(x) + FastMath.cos(z);
        }
    }

    @Override
    protected void controlRender(com.jme3.renderer.RenderManager rm, com.jme3.renderer.ViewPort vp) {
    }
}
