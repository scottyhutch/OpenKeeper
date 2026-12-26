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
import com.jme3.font.BitmapText;
import com.jme3.renderer.Camera;
import com.jme3.scene.Node;
import com.simsilica.es.EntityData;
import com.simsilica.es.EntitySet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.stream.Collectors;
import toniarts.openkeeper.game.component.CreatureComponent;
import toniarts.openkeeper.game.component.Death;
import toniarts.openkeeper.game.component.DoorComponent;
import toniarts.openkeeper.game.component.ObjectComponent;
import toniarts.openkeeper.game.component.ShotViewState;
import toniarts.openkeeper.game.component.TrapComponent;

/**
 * A debug view that writes how many things there are at the top of the screen: creatures (C), objects (O), doors (D),
 * traps (T), shots (S) and dead bodies (DB), with DK II's own letters. A body may count as a creature too. Client only,
 * toggled from the console.
 */
public final class ThingCountState extends AbstractAppState {

    private static final float REFRESH_SECONDS = 0.5f;
    private static final float BELOW_TOP_BAR = 0.9f;

    private final Map<String, EntitySet> things = new LinkedHashMap<>();
    private final BitmapText line;
    private float untilRefresh;

    /**
     * Counts all the things
     *
     * @param assetManager the asset manager
     * @param entityData the client's entity data
     * @param camera the camera of the screen
     * @param gui where the line is attached
     */
    public ThingCountState(AssetManager assetManager, EntityData entityData, Camera camera, Node gui) {
        things.put("C", entityData.getEntities(CreatureComponent.class));
        things.put("O", entityData.getEntities(ObjectComponent.class));
        things.put("D", entityData.getEntities(DoorComponent.class));
        things.put("T", entityData.getEntities(TrapComponent.class));
        things.put("S", entityData.getEntities(ShotViewState.class));
        things.put("DB", entityData.getEntities(Death.class));
        line = new BitmapText(assetManager.loadFont("Interface/Fonts/Default.fnt"));
        line.setName("Thing counts");
        line.setLocalTranslation(line.getLineHeight(), camera.getHeight() * BELOW_TOP_BAR, 0);
        gui.attachChild(line);
    }

    @Override
    public void update(float tpf) {
        things.values().forEach(EntitySet::applyChanges);
        untilRefresh -= tpf;
        if (untilRefresh <= 0) {
            untilRefresh = REFRESH_SECONDS;
            line.setText(things.entrySet().stream().map(thing -> thing.getKey() + ": " + thing.getValue().size())
                    .collect(Collectors.joining("  ")));
        }
    }

    @Override
    public void cleanup() {
        super.cleanup();
        things.values().forEach(EntitySet::release);
        line.removeFromParent();
    }
}
