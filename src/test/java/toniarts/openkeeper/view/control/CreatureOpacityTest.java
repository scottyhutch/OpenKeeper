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

import com.jme3.asset.AssetManager;
import com.jme3.asset.DesktopAssetManager;
import com.jme3.asset.plugins.FileLocator;
import com.jme3.material.Material;
import com.jme3.material.RenderState.BlendMode;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.scene.shape.Box;
import com.simsilica.es.EntityData;
import com.simsilica.es.EntityId;
import com.simsilica.es.base.DefaultEntityData;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import toniarts.openkeeper.game.component.Opacity;
import toniarts.openkeeper.tools.convert.map.PortalGemEffectFixtures;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A creature is drawn as opaque as the server says, smoothly between the game
 * ticks
 */
class CreatureOpacityTest {

    private static final float TICK = 0.25f;

    private final EntityData data = new DefaultEntityData();
    private final EntityId id = data.createEntity();
    private final AssetManager assets = new DesktopAssetManager(true);
    private final Node model = new Node();
    private final Geometry body = new Geometry("body", new Box(1, 1, 1));
    private CreatureViewControl control;

    @BeforeEach
    void setUp() {
        assets.registerLocator("assets", FileLocator.class);
        body.setMaterial(new Material(assets, "MatDefs/DkLighting/Vertex.j3md"));
        model.attachChild(body);
        control = new CreatureViewControl(id, data, PortalGemEffectFixtures.creature(), null, null, null, null);
        control.setTicksPerSecond(4);
        model.addControl(control);
    }

    @AfterEach
    void close() {
        control.cleanup();
        data.close();
    }

    @Test
    void creatureIsJustThereWithoutAnOpacity() {
        control.controlUpdate(TICK);

        assertFalse(control.isFadedOut());
        assertTrue(model.getLocalMatParamOverrides().isEmpty());
        assertEquals(BlendMode.Off, blendMode());
    }

    @Test
    void creatureFadesInBetweenTheTicks() {
        data.setComponent(id, new Opacity(0));
        control.controlUpdate(TICK);
        assertTrue(control.isFadedOut());

        data.setComponent(id, new Opacity(51));
        control.controlUpdate(TICK / 2);
        assertFalse(control.isFadedOut());
        assertEquals(0.1f, opacity(), 1e-4f);
        control.controlUpdate(TICK / 2);
        assertEquals(0.2f, opacity(), 1e-4f);
        assertEquals(BlendMode.Alpha, blendMode());

        // All there without it, on the next tick
        data.removeComponent(id, Opacity.class);
        control.controlUpdate(TICK / 2);
        assertEquals(0.6f, opacity(), 1e-4f);
        control.controlUpdate(TICK);
        assertTrue(model.getLocalMatParamOverrides().isEmpty());
        assertEquals(BlendMode.Off, blendMode());
    }

    @Test
    void creatureThatFadesInAlreadyIsNotShownOpaqueFirst() {
        data.setComponent(id, new Opacity(51));
        control.controlUpdate(TICK / 2);

        assertEquals(0.1f, opacity(), 1e-4f);
    }

    @Test
    void creatureFadesOut() {
        data.setComponent(id, new Opacity(51));
        control.controlUpdate(TICK);
        assertEquals(0.2f, opacity(), 1e-4f);

        data.setComponent(id, new Opacity(0));
        control.controlUpdate(TICK / 2);
        assertFalse(control.isFadedOut());
        assertEquals(0.1f, opacity(), 1e-4f);
        control.controlUpdate(TICK);
        assertTrue(control.isFadedOut());
    }

    private float opacity() {
        assertEquals(1, model.getLocalMatParamOverrides().size());
        return (float) model.getLocalMatParamOverrides().get(0).getValue();
    }

    private BlendMode blendMode() {
        return body.getMaterial().getAdditionalRenderState().getBlendMode();
    }

}
