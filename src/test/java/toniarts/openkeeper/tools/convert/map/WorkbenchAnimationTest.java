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
package toniarts.openkeeper.tools.convert.map;

import com.jme3.asset.AssetManager;
import com.jme3.asset.DesktopAssetManager;
import com.jme3.asset.ModelKey;
import com.jme3.scene.*;
import com.simsilica.es.base.DefaultEntityData;
import java.util.EnumSet;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import toniarts.openkeeper.animation.ConvertedModelFixtures;
import toniarts.openkeeper.game.component.ObjectViewState;
import toniarts.openkeeper.view.control.ObjectViewControl;
import static org.junit.jupiter.api.Assertions.*;

class WorkbenchAnimationTest {
    ObjectViewState view(short objectId, GameObject.State state) {
        return new ObjectViewState(objectId, state, ObjectViewState.GameObjectAnimState.MESH_RESOURCE, true);
    }
    @ParameterizedTest
    @ValueSource(shorts = {46, 58, 64, 77})
    void workbenchAndWallBookPauseWhenIdleAndResumeOnUse(short objectId) {
        DefaultEntityData data = new DefaultEntityData();
        GameObject object = new GameObject(); object.setObjectId(objectId);
        ArtResource resource = new ArtResource(); resource.setName("SyntheticWorkbenchSpin");
        resource.setType(ArtResource.ArtResourceType.ANIMATING_MESH);
        resource.setFlags(EnumSet.noneOf(ArtResource.ArtResourceFlag.class));
        object.setMeshResource(resource);
        AssetManager assets = new DesktopAssetManager(true) {
            @Override
            public Spatial loadModel(ModelKey key) {
                return ConvertedModelFixtures.animated(this, 31);
            }
        };
        ObjectViewControl control = new ObjectViewControl(data.createEntity(), data, object,
            view(objectId, GameObject.State.NONE), assets, null);
        Node root = new Node(); root.addControl(control);
        for(int i=0;i<5;i++) root.updateLogicalState(.13f);
        if (objectId == 46 || objectId == 58) {
            assertEquals(0, ConvertedModelFixtures.getX(root));
        } else {
            assertTrue(ConvertedModelFixtures.getX(root) > 0);
        }
        control.setTargetState(view(objectId, GameObject.State.ACTIVATE_ANIM));
        for(int i=0;i<3;i++) root.updateLogicalState(.13f);
        assertTrue(ConvertedModelFixtures.getX(root) > 0);
        control.setTargetState(view(objectId, GameObject.State.NONE));
        for(int i=0;i<5;i++) root.updateLogicalState(.13f);
        if (objectId == 46 || objectId == 58) {
            assertEquals(0, ConvertedModelFixtures.getX(root));
        } else {
            assertTrue(ConvertedModelFixtures.getX(root) > 0);
        }
        control.setTargetState(view(objectId, GameObject.State.ACTIVATE_ANIM));
        for(int i=0;i<3;i++) root.updateLogicalState(.13f);
        assertTrue(ConvertedModelFixtures.getX(root) > 0);
        control.cleanup(); data.close();
    }
}
