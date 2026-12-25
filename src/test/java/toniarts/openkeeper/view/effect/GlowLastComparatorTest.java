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

import com.jme3.asset.AssetManager;
import com.jme3.material.Material;
import com.jme3.material.RenderState.BlendMode;
import com.jme3.math.Vector3f;
import com.jme3.renderer.Camera;
import com.jme3.scene.Geometry;
import com.jme3.scene.shape.Quad;
import org.junit.jupiter.api.Test;
import toniarts.openkeeper.tools.convert.map.ArtResource;
import toniarts.openkeeper.tools.convert.map.ArtResource.ArtResourceType;
import toniarts.openkeeper.tools.convert.map.PortalGemEffectFixtures;
import toniarts.openkeeper.utils.AssetUtils;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The glow of an effect is added in the colours of the screen and drawn after
 * the mist around it, like the two mists of a rising Vampire (elements 342 and 343)
 */
class GlowLastComparatorTest {

    private final AssetManager assets = PortalGemEffectFixtures.assets();

    @Test
    void glowIsDrawnAfterTheMistInFrontOfIt() {
        GlowLastComparator comparator = comparator();
        Geometry glowBehind = sprite(ArtResourceType.ADDITIVE_ALPHA, 10);
        Geometry mistInFront = sprite(ArtResourceType.ALPHA, 5);

        assertTrue(comparator.compare(mistInFront, glowBehind) < 0);
        assertTrue(comparator.compare(glowBehind, mistInFront) > 0);
    }

    @Test
    void othersAreDrawnFromBackToFront() {
        GlowLastComparator comparator = comparator();
        Geometry behind = sprite(ArtResourceType.ALPHA, 10);
        Geometry inFront = sprite(ArtResourceType.ALPHA, 5);
        Geometry glowBehind = sprite(ArtResourceType.ADDITIVE_ALPHA, 10);
        Geometry glowInFront = sprite(ArtResourceType.ADDITIVE_ALPHA, 5);

        assertTrue(comparator.compare(behind, inFront) < 0);
        assertTrue(comparator.compare(glowBehind, glowInFront) < 0);
    }

    @Test
    void glowIsAddedInTheColoursOfTheScreen() {
        Material glow = AssetUtils.createParticleMaterial(new ArtResource("test-glow", ArtResourceType.ADDITIVE_ALPHA), assets);
        Material mist = AssetUtils.createParticleMaterial(new ArtResource("test-mist", ArtResourceType.ALPHA), assets);

        assertEquals(AssetUtils.SCREEN_ADD_PARTICLE_MATERIAL, glow.getMaterialDef().getAssetName());
        assertEquals(BlendMode.Additive, glow.getAdditionalRenderState().getBlendMode());
        assertEquals("Common/MatDefs/Misc/Particle.j3md", mist.getMaterialDef().getAssetName());
        assertEquals(BlendMode.Alpha, mist.getAdditionalRenderState().getBlendMode());
    }

    private static GlowLastComparator comparator() {
        GlowLastComparator comparator = new GlowLastComparator();
        Camera camera = new Camera(640, 480);
        camera.setLocation(Vector3f.ZERO);
        camera.lookAtDirection(Vector3f.UNIT_Z, Vector3f.UNIT_Y);
        comparator.setCamera(camera);
        return comparator;
    }

    private Geometry sprite(ArtResourceType type, float distance) {
        Geometry sprite = new Geometry("sprite", new Quad(1, 1));
        sprite.setMaterial(AssetUtils.createParticleMaterial(new ArtResource("test-" + type, type), assets));
        sprite.setLocalTranslation(0, 0, distance);
        sprite.updateGeometricState();
        return sprite;
    }
}
