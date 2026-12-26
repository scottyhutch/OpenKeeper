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

import com.jme3.app.state.AbstractAppState;
import com.jme3.asset.AssetManager;
import com.jme3.font.BitmapFont;
import com.jme3.font.BitmapText;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector3f;
import com.jme3.renderer.queue.RenderQueue;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.scene.control.BillboardControl;
import com.jme3.scene.shape.Box;
import java.util.ArrayList;
import java.util.List;

/**
 * A debug view of dots with a label beside them, drawn over everything else. Client only.
 */
abstract class MarkerDebugState extends AbstractAppState {

    private final AssetManager assetManager;
    private final Node scene;
    private final Node markers;
    private final List<Node> pool = new ArrayList<>();
    private final float dotSize;
    private final float labelSize;
    private final Box dot;
    private final BitmapFont font;
    private final Material labelMaterial;
    private int shown;

    /**
     * Creates the view, without any markers yet
     *
     * @param assetManager the asset manager
     * @param scene where the markers are attached
     * @param name name of the node with the markers
     * @param dotSize half the width of a dot
     * @param labelSize text size of a label
     */
    protected MarkerDebugState(AssetManager assetManager, Node scene, String name, float dotSize, float labelSize) {
        this.assetManager = assetManager;
        this.scene = scene;
        this.dotSize = dotSize;
        this.labelSize = labelSize;
        dot = new Box(dotSize, dotSize, dotSize);
        font = assetManager.loadFont("Interface/Fonts/Default.fnt");
        labelMaterial = font.getPage(0).clone();
        labelMaterial.getAdditionalRenderState().setDepthTest(false);
        markers = new Node(name);
        markers.setQueueBucket(RenderQueue.Bucket.Transparent);
        scene.attachChild(markers);
    }

    @Override
    public void update(float tpf) {
        shown = 0;
        showMarkers();
        for (int i = shown; i < pool.size(); i++) {
            pool.get(i).removeFromParent();
        }
    }

    /**
     * Calls {@link #show(String, Vector3f, ColorRGBA)} for every marker of this frame
     */
    protected abstract void showMarkers();

    /**
     * Shows a marker in this frame
     *
     * @param text the label
     * @param position where the dot is
     * @param color the colour of the dot
     */
    protected void show(String text, Vector3f position, ColorRGBA color) {
        if (shown == pool.size()) {
            pool.add(createMarker());
        }
        Node marker = pool.get(shown++);
        marker.setLocalTranslation(position);
        ((Geometry) marker.getChild(0)).getMaterial().setColor("Color", color);
        BitmapText label = (BitmapText) ((Node) marker.getChild(1)).getChild(0);
        if (!text.equals(label.getText())) {
            label.setText(text);
        }
        if (marker.getParent() == null) {
            markers.attachChild(marker);
        }
    }

    private Node createMarker() {
        Node marker = new Node("Marker");
        Material material = new Material(assetManager, "Common/MatDefs/Misc/Unshaded.j3md");
        material.getAdditionalRenderState().setDepthTest(false);
        Geometry geometry = new Geometry("Marker dot", dot);
        geometry.setMaterial(material);
        marker.attachChild(geometry);

        // The label beside the dot, turned to the camera
        BitmapText label = new BitmapText(font);
        label.setMaterial(labelMaterial);
        label.setSize(labelSize);
        label.setLocalTranslation(dotSize * 2, labelSize, 0);
        Node labelNode = new Node("Marker label");
        labelNode.addControl(new BillboardControl());
        labelNode.attachChild(label);
        marker.attachChild(labelNode);
        return marker;
    }

    @Override
    public void cleanup() {
        super.cleanup();
        scene.detachChild(markers);
    }
}
