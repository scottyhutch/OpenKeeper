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
import com.jme3.renderer.Camera;
import com.jme3.scene.Node;
import com.simsilica.es.EntityId;
import com.simsilica.es.base.DefaultEntityData;
import org.junit.jupiter.api.Test;
import toniarts.openkeeper.game.component.CreatureComponent;
import toniarts.openkeeper.game.component.Death;
import toniarts.openkeeper.game.component.ShotViewState;
import static org.junit.jupiter.api.Assertions.*;

class ThingCountStateTest {

    @Test
    void countsTheThingsTwiceASecond() {
        DefaultEntityData entityData = new DefaultEntityData();
        EntityId creature = entityData.createEntity();
        entityData.setComponent(creature, new CreatureComponent());
        entityData.setComponent(entityData.createEntity(), new CreatureComponent());

        Node gui = new Node("Gui");
        ThingCountState state = new ThingCountState(new DesktopAssetManager(true), new ClientEntityData(entityData),
                new Camera(1600, 900), gui);
        state.update(0);
        BitmapText line = (BitmapText) gui.getChild("Thing counts");
        assertEquals("C: 2  O: 0  D: 0  T: 0  S: 0  DB: 0", line.getText());

        entityData.removeEntity(creature);
        entityData.setComponent(entityData.createEntity(), new ShotViewState());
        entityData.setComponent(entityData.createEntity(), new Death());
        state.update(0.3f);
        assertEquals("C: 2  O: 0  D: 0  T: 0  S: 0  DB: 0", line.getText());
        state.update(0.3f);
        assertEquals("C: 1  O: 0  D: 0  T: 0  S: 1  DB: 1", line.getText());

        state.cleanup();
        assertNull(gui.getChild("Thing counts"));
    }
}
