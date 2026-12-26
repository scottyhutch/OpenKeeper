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

import com.jme3.app.SimpleApplication;
import com.jme3.app.state.AppStateManager;
import com.jme3.asset.DesktopAssetManager;
import com.jme3.material.Material;
import com.jme3.math.Vector3f;
import com.jme3.renderer.Camera;
import com.jme3.renderer.ViewPort;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.scene.shape.Box;
import com.simsilica.es.EntityData;
import com.simsilica.es.base.DefaultEntityData;
import java.lang.reflect.Proxy;
import org.junit.jupiter.api.Test;
import toniarts.openkeeper.game.component.ObjectViewState;
import toniarts.openkeeper.game.component.Position;
import toniarts.openkeeper.game.controller.room.TempleController;
import toniarts.openkeeper.tools.convert.map.GameLevel;
import toniarts.openkeeper.tools.convert.map.GameObject;
import toniarts.openkeeper.tools.convert.map.GameObjectFixtures;
import toniarts.openkeeper.tools.convert.map.IKwdFile;
import toniarts.openkeeper.view.lighting.LightRules;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * A model that is swapped by its control, like the plate of the Spike Trap when
 * the spikes are down again, is lit in the same frame
 */
class SwappedModelLightTest {

    @Test
    void modelSwappedAfterTheUpdateIsLitBeforeItIsDrawn() {
        IKwdFile kwdFile = (IKwdFile) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[]{IKwdFile.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "getGameLevel" -> new GameLevel();
                    case "getObject" -> GameObjectFixtures.objectWithEffect(((Number) args[0]).shortValue(), 0);
                    default -> null;
                });
        EntityData entityData = new DefaultEntityData();
        Node rootNode = new Node();
        Camera camera = new Camera(100, 100);
        camera.setLocation(new Vector3f(3, 1, -100));
        SimpleApplication app = new SimpleApplication() {
            {
                viewPort = new ViewPort("View", camera);
            }

            @Override
            public void simpleInitApp() {
            }
        };
        LightRules lightRules = new LightRules();
        PlayerEntityViewState view = new PlayerEntityViewState(kwdFile, null, entityData, (short) 3, null, rootNode) {
            @Override
            protected LightRules getLightRules() {
                return lightRules;
            }
        };
        view.initialize(new AppStateManager(app), app);
        try {
            entityData.setComponents(entityData.createEntity(), new Position(0, new Vector3f(3, 1, 3)),
                    new ObjectViewState(TempleController.OBJECT_TEMPLE_HAND_ID, GameObject.State.NONE,
                            ObjectViewState.GameObjectAnimState.MESH_RESOURCE, true));
            view.update(0.1f);
            Geometry swapped = new Geometry("Swapped", new Box(1, 1, 1));
            swapped.setMaterial(new Material(new DesktopAssetManager(true), "MatDefs/DkLighting/Vertex.j3md"));
            ((Node) ((Node) rootNode.getChild("Objects")).getChild(0)).attachChild(swapped);
            assertNull(swapped.getMaterial().getTextureParam("LightData"));

            // Out of view it is not lit, but in the first frame it is seen in
            view.render(null);
            assertNull(swapped.getMaterial().getTextureParam("LightData"));
            camera.setLocation(new Vector3f(3, 1, 1));
            view.render(null);

            assertNotNull(swapped.getMaterial().getTextureParam("LightData"));
        } finally {
            view.cleanup();
        }
    }
}
