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
package toniarts.openkeeper.view.effect;

import com.jme3.material.RenderState.BlendMode;
import com.jme3.renderer.Camera;
import com.jme3.renderer.queue.GeometryComparator;
import com.jme3.renderer.queue.TransparentComparator;
import com.jme3.scene.Geometry;

/**
 * Sorts the translucent things from back to front, and the glowing ones after
 * all others. A glow is added to the picture, so it shines through the mist
 * around it. Drawn before the mist of its own effect, which is as far away, it
 * would be painted over
 */
final class GlowLastComparator implements GeometryComparator {

    private final TransparentComparator backToFront = new TransparentComparator();

    @Override
    public void setCamera(Camera cam) {
        backToFront.setCamera(cam);
    }

    @Override
    public int compare(Geometry o1, Geometry o2) {
        boolean glow1 = isGlowing(o1);
        boolean glow2 = isGlowing(o2);
        if (glow1 != glow2) {
            return glow1 ? 1 : -1;
        }
        return backToFront.compare(o1, o2);
    }

    private static boolean isGlowing(Geometry geometry) {
        return geometry.getMaterial() != null
                && geometry.getMaterial().getAdditionalRenderState().getBlendMode() == BlendMode.Additive;
    }
}
