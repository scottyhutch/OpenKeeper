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
import com.jme3.bounding.BoundingSphere;
import com.jme3.math.ColorRGBA;
import com.jme3.renderer.Camera;
import com.jme3.scene.Node;
import java.util.Locale;
import toniarts.openkeeper.view.lighting.LightRules;
import toniarts.openkeeper.view.lighting.LightSource;

/**
 * A debug view that puts a dot in the light's colour at every light on the screen, the near ones with their kind and
 * radius beside it. Toggled from the console.
 */
public final class LightDebugState extends MarkerDebugState {

    private static final float DOT_SIZE = 0.05f;
    private static final float LABEL_SIZE = 0.15f;
    private static final float LABEL_DISTANCE = 12;

    private final LightRules lightRules;
    private final Camera camera;
    private final BoundingSphere bound = new BoundingSphere();

    /**
     * Shows the lights of a loaded map
     *
     * @param assetManager the asset manager
     * @param lightRules the lights of the map
     * @param camera the camera that looks at the map
     * @param scene where the markers are attached
     */
    public LightDebugState(AssetManager assetManager, LightRules lightRules, Camera camera, Node scene) {
        super(assetManager, scene, "Lights", DOT_SIZE, LABEL_SIZE);
        this.lightRules = lightRules;
        this.camera = camera;
        bound.setRadius(DOT_SIZE);
    }

    @Override
    protected void showMarkers() {
        for (LightSource light : lightRules.getActiveSources()) {
            bound.setCenter(light.getPosition());
            camera.setPlaneState(0);
            if (light.isEnabled() && camera.contains(bound) != Camera.FrustumIntersect.Outside) {
                show(getLabel(light), light.getPosition(), getColor(light));
            }
        }
    }

    private String getLabel(LightSource light) {
        return camera.getLocation().distance(light.getPosition()) > LABEL_DISTANCE ? ""
                : String.format(Locale.ROOT, "%s %.1f", light.getKind(), light.getRadius());
    }

    private static ColorRGBA getColor(LightSource light) {

        // The channels go over 255, keep the hue
        float max = Math.max(255, Math.max(light.getRed(), Math.max(light.getGreen(), light.getBlue())));
        return new ColorRGBA(light.getRed() / max, light.getGreen() / max, light.getBlue() / max, 1);
    }
}
