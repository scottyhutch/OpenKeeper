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

import com.badlogic.gdx.math.Vector2;
import com.jme3.asset.DesktopAssetManager;
import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector3f;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.scene.VertexBuffer;
import com.simsilica.es.EntityId;
import com.simsilica.es.base.DefaultEntityData;
import java.nio.FloatBuffer;
import java.util.List;
import org.junit.jupiter.api.Test;
import toniarts.openkeeper.game.component.Navigation;
import toniarts.openkeeper.utils.Point;
import toniarts.openkeeper.utils.WorldUtils;
import static org.junit.jupiter.api.Assertions.*;

class PathDebugStateTest {

    private final Node scene = new Node("Scene");
    private final DefaultEntityData entityData = new DefaultEntityData();

    @Test
    void drawsThePathOfEveryWalkerUntilItArrives() {
        EntityId walker = entityData.createEntity();
        entityData.setComponent(walker, new Navigation(new Point(3, 5), null,
                List.of(new Vector2(1, 2), new Vector2(3, 2), new Vector2(3, 5))));
        PathDebugState state = new PathDebugState(new DesktopAssetManager(true), new ClientEntityData(entityData), scene);
        state.update(0);

        // One that already walked when the view came on
        Node path = path(0);
        Geometry line = (Geometry) path.getChild("Path line");
        FloatBuffer points = line.getMesh().getFloatBuffer(VertexBuffer.Type.Position);
        assertEquals(2 * 4 * 3, points.capacity());
        assertPoint(new Vector2(1, 2), points, 0);
        assertPoint(new Vector2(3, 2), points, 2);
        assertPoint(new Vector2(3, 5), points, 6);
        Vector3f target = path.getChild("Path target").getLocalTranslation();
        assertEquals(new Point(3, 5), WorldUtils.vectorToPoint(target));
        assertEquals(ColorRGBA.Yellow, line.getMaterial().getParamValue("Color"));

        // It goes after an enemy, and another one only turns
        entityData.setComponent(walker, new Navigation(new Point(1, 1), null,
                List.of(new Vector2(3, 5), new Vector2(1, 1)), false, true));
        state.update(0);
        assertEquals(1, paths().getQuantity());
        assertEquals(ColorRGBA.Red, ((Geometry) path(0).getChild("Path line")).getMaterial().getParamValue("Color"));
        EntityId turning = entityData.createEntity();
        entityData.setComponent(turning, new Navigation(new Point(7, 7), new Point(7, 8), List.of()));
        state.update(0);
        assertNull(path(1).getChild("Path line"));

        entityData.removeComponent(walker, Navigation.class);
        entityData.removeEntity(turning);
        state.update(0);
        assertEquals(0, paths().getQuantity());

        state.cleanup();
        assertNull(paths());
    }

    /**
     * The path goes through the middle of the two sides of its line
     */
    private static void assertPoint(Vector2 expected, FloatBuffer points, int vertex) {
        assertEquals(expected.x, (points.get(vertex * 3) + points.get(vertex * 3 + 3)) / 2, 0.001f);
        assertEquals(expected.y, (points.get(vertex * 3 + 2) + points.get(vertex * 3 + 5)) / 2, 0.001f);
    }

    private Node paths() {
        return (Node) scene.getChild("Paths");
    }

    private Node path(int index) {
        return (Node) paths().getChild(index);
    }
}
