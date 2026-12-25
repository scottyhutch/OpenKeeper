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
package toniarts.openkeeper.view;

import com.jme3.asset.AssetManager;
import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector3f;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import toniarts.openkeeper.tools.convert.KmfModelLoader;
import toniarts.openkeeper.tools.convert.KmfModelMarkers;
import toniarts.openkeeper.view.animation.AnimationLoader;

/**
 * A debug view that puts a small white dot, with its id beside it, at every control point of the shown creatures,
 * objects, doors and traps. DK II has the same view: its engine draws a small white sprite at every point of animated
 * and static meshes (0x59B880, 0x574240) while a flag is on that nothing sets (0x795704). Static meshes only have the
 * points the converter keeps. Client only, toggled from the console.
 */
public final class ControlPointDebugState extends MarkerDebugState {

    private static final float DOT_SIZE = 0.01f;
    private static final float LABEL_SIZE = 0.04f;

    private final Node things;
    private final Vector3f point = new Vector3f();

    /**
     * Shows the control points of the models under the given entity view root
     *
     * @param assetManager the asset manager
     * @param things the entity view root, its children hold the models
     * @param scene where the markers are attached
     */
    public ControlPointDebugState(AssetManager assetManager, Node things, Node scene) {
        super(assetManager, scene, "Control points", DOT_SIZE, LABEL_SIZE);
        this.things = things;
    }

    @Override
    protected void showMarkers() {

        // The models are in groups under the root, nothing is shown once the game's view is gone
        if (things.getParent() != null) {
            for (Spatial group : things.getChildren()) {
                for (Spatial model : ((Node) group).getChildren()) {
                    if (model instanceof Node modelNode && model.getCullHint() != Spatial.CullHint.Always) {
                        showAnimationPoints(modelNode);
                        showStaticPoints(modelNode);
                    }
                }
            }
        }
    }

    private void showAnimationPoints(Node model) {
        for (Spatial animation : model.getChildren()) {
            if (animation.getCullHint() == Spatial.CullHint.Always) {
                continue;
            }
            for (String key : animation.getUserDataKeys()) {
                if (key.startsWith(KmfModelLoader.ANIM_CONTROL_POINT)) {
                    int id = Integer.parseInt(key, KmfModelLoader.ANIM_CONTROL_POINT.length(), key.length(), 10);
                    if (AnimationLoader.getControlPoint(model, id, point) != null) {
                        show(Integer.toString(id), model.localToWorld(point, point), ColorRGBA.White);
                    }
                }
            }
        }
    }

    private void showStaticPoints(Node model) {
        model.depthFirstTraversal(child -> {
            Integer id = child.getUserData(KmfModelMarkers.MARKER_ID);
            if (id != null && child.getCullHint() != Spatial.CullHint.Always) {
                show(Integer.toString(id), child.getWorldTranslation(), ColorRGBA.White);
            }
        });
    }
}
