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
package toniarts.openkeeper.animation;

import com.jme3.anim.AnimClip;
import com.jme3.anim.AnimComposer;
import com.jme3.asset.AssetManager;
import com.jme3.asset.TextureKey;
import com.jme3.material.Material;
import com.jme3.math.Vector3f;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.Node;
import com.jme3.scene.VertexBuffer;
import com.jme3.texture.Texture2D;
import java.nio.FloatBuffer;
import toniarts.openkeeper.tools.convert.KmfModelLoader;

/** Synthetic models built like the converted ones: one looping clip of pose tracks with 30 keys a second. */
public final class ConvertedModelFixtures {

    private ConvertedModelFixtures() {
    }

    /**
     * A model whose only vertex moves from 0 to 1 along x
     *
     * @param assets loads the material definition
     * @param frames the number of key frames
     * @return the model in its wrapper, as the loader gives it
     */
    public static Node animated(AssetManager assets, int frames) {
        Mesh mesh = new Mesh();
        mesh.setBuffer(VertexBuffer.Type.Position, 3, new float[]{0, 0, 0});
        mesh.setBuffer(VertexBuffer.Type.BindPosePosition, 3, new float[]{0, 0, 0});
        Geometry geometry = new Geometry("vertex", mesh);
        Texture2D texture = new Texture2D(1, 1, com.jme3.texture.Image.Format.RGBA8);
        texture.setKey(new TextureKey("Textures/synthetic.png"));
        Material material = new Material(assets, "Common/MatDefs/Light/Lighting.j3md");
        material.setTexture("DiffuseMap", texture);
        geometry.setMaterial(material);

        Pose first = new Pose("first", new Vector3f[]{new Vector3f()}, new int[]{0});
        Pose last = new Pose("last", new Vector3f[]{new Vector3f(1, 0, 0)}, new int[]{0});
        float[] times = new float[frames];
        PoseTrack.PoseFrame[] poses = new PoseTrack.PoseFrame[frames];
        for (int i = 0; i < frames; i++) {
            times[i] = i / 30f;
            poses[i] = new PoseTrack.PoseFrame(new Pose[]{first, last}, new float[]{i / (frames - 1f)});
        }
        AnimClip clip = new AnimClip(KmfModelLoader.DUMMY_ANIM_CLIP_NAME);
        clip.setTracks(new PoseTrack[]{new PoseTrack(geometry, times, poses)});
        AnimComposer composer = new AnimComposer();
        composer.addAnimClip(clip);
        Node model = new Node("model");
        model.setUserData(KmfModelLoader.FRAME_FACTOR_FUNCTION, "WRAP");
        model.addControl(composer);
        model.attachChild(geometry);
        Node wrapper = new Node("wrapper");
        wrapper.attachChild(model);
        return wrapper;
    }

    /**
     * @param model a shown model of {@link #animated}
     * @return where its vertex is now
     */
    public static float getX(Node model) {
        Mesh mesh = ((Geometry) model.getChild("vertex")).getMesh();
        return ((FloatBuffer) mesh.getBuffer(VertexBuffer.Type.Position).getData()).get(0);
    }
}
