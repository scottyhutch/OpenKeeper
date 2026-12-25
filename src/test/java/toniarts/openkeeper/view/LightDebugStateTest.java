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

import com.jme3.asset.DesktopAssetManager;
import com.jme3.font.BitmapText;
import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector3f;
import com.jme3.renderer.Camera;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import org.junit.jupiter.api.Test;
import toniarts.openkeeper.utils.Point;
import toniarts.openkeeper.view.lighting.LightRules;
import static org.junit.jupiter.api.Assertions.*;

class LightDebugStateTest {

    @Test
    void marksTheLightsOnTheScreenInTheirColour() {
        Camera camera = new Camera(1600, 900);
        camera.setFrustumPerspective(45, 16f / 9, 0.1f, 100);
        camera.lookAtDirection(Vector3f.UNIT_Z, Vector3f.UNIT_Y);
        LightRules lightRules = new LightRules();
        Vector3f near = new Vector3f(0, 1, 5);
        Vector3f far = new Vector3f(0, 1, 50);
        lightRules.addTorchLight(new Point(0, 5), near, 510, 255, 0, 1, 3);
        lightRules.addTorchLight(new Point(0, 50), far, 0, 51, 255, 1, 3);
        lightRules.addTorchLight(new Point(0, -5), new Vector3f(0, 1, -5), 255, 255, 255, 1, 3);

        Node scene = new Node("Scene");
        LightDebugState state = new LightDebugState(new DesktopAssetManager(true), lightRules, camera, scene);
        state.update(0);

        // The one behind the camera isn't there and the far one has no label
        assertEquals(2, ((Node) scene.getChild("Lights")).getQuantity());
        assertMarker(scene, near, new ColorRGBA(1, 0.5f, 0, 1), "TORCH 3.0");
        assertMarker(scene, far, new ColorRGBA(0, 0.2f, 1, 1), "");

        state.cleanup();
        assertNull(scene.getChild("Lights"));
    }

    private static void assertMarker(Node scene, Vector3f position, ColorRGBA color, String text) {
        Node marker = (Node) ((Node) scene.getChild("Lights")).getChildren().stream()
                .filter(child -> child.getLocalTranslation().equals(position)).findFirst().orElseThrow();
        assertEquals(color, ((Geometry) marker.getChild("Marker dot")).getMaterial().getParamValue("Color"));
        assertEquals(text, ((BitmapText) ((Node) marker.getChild("Marker label")).getChild(0)).getText());
    }
}
