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
import com.jme3.app.state.AbstractAppState;
import com.jme3.asset.AssetManager;
import com.jme3.material.Material;
import com.jme3.material.RenderState;
import com.jme3.math.ColorRGBA;
import com.jme3.renderer.queue.RenderQueue;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.Node;
import com.jme3.scene.VertexBuffer;
import com.jme3.scene.shape.Box;
import com.jme3.util.BufferUtils;
import com.simsilica.es.Entity;
import com.simsilica.es.EntityData;
import com.simsilica.es.EntityId;
import com.simsilica.es.EntitySet;
import java.nio.FloatBuffer;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import toniarts.openkeeper.game.component.Navigation;
import toniarts.openkeeper.utils.WorldUtils;

/**
 * A debug view that draws the planned path of everything that walks, from where the walk began, with a dot on the target
 * tile. Yellow is an ordinary walk, red one after an attack target. It is the plan only, a walker pushed aside is off
 * its line. Client only, toggled from the console.
 */
public final class PathDebugState extends AbstractAppState {

    private static final float HEIGHT = WorldUtils.FLOOR_HEIGHT + 0.05f;
    private static final float DOT_SIZE = 0.04f;
    private static final float LINE_SIZE = 0.015f;

    private final Node scene;
    private final Node paths = new Node("Paths");
    private final EntitySet walkers;
    private final Map<EntityId, Node> shown = new HashMap<>();
    private final Box dot = new Box(DOT_SIZE, DOT_SIZE, DOT_SIZE);
    private final Material walk;
    private final Material pursuit;

    /**
     * Shows the paths of all the walkers
     *
     * @param assetManager the asset manager
     * @param entityData the client's entity data
     * @param scene where the paths are attached
     */
    public PathDebugState(AssetManager assetManager, EntityData entityData, Node scene) {
        this.scene = scene;
        walk = createMaterial(assetManager, ColorRGBA.Yellow);
        pursuit = createMaterial(assetManager, ColorRGBA.Red);
        walkers = entityData.getEntities(Navigation.class);
        walkers.forEach(this::show);
        paths.setQueueBucket(RenderQueue.Bucket.Transparent);
        scene.attachChild(paths);
    }

    private static Material createMaterial(AssetManager assetManager, ColorRGBA color) {
        Material material = new Material(assetManager, "Common/MatDefs/Misc/Unshaded.j3md");
        material.setColor("Color", color);
        material.getAdditionalRenderState().setDepthTest(false);
        material.getAdditionalRenderState().setFaceCullMode(RenderState.FaceCullMode.Off);
        return material;
    }

    @Override
    public void update(float tpf) {
        if (walkers.applyChanges()) {
            walkers.getRemovedEntities().forEach(this::hide);
            walkers.getAddedEntities().forEach(this::show);
            walkers.getChangedEntities().forEach(this::show);
        }
    }

    private void show(Entity walker) {
        hide(walker);
        Navigation navigation = walker.get(Navigation.class);
        Material material = navigation.pursuingAttackTarget ? pursuit : walk;
        Node path = new Node("Path");

        Geometry target = new Geometry("Path target", dot);
        target.setMaterial(material);
        target.setLocalTranslation(WorldUtils.pointToVector3f(navigation.target).setY(HEIGHT));
        path.attachChild(target);

        // A creature that only turns has no way to go
        if (navigation.navigationPath != null && navigation.navigationPath.size() > 1) {
            Geometry line = new Geometry("Path line", createLine(navigation.navigationPath));
            line.setMaterial(material);
            path.attachChild(line);
        }
        paths.attachChild(path);
        shown.put(walker.getId(), path);
    }

    private static Mesh createLine(List<Vector2> points) {

        // A flat ribbon, the renderer draws all lines one pixel wide
        FloatBuffer positions = BufferUtils.createVector3Buffer((points.size() - 1) * 4);
        for (int i = 1; i < points.size(); i++) {
            Vector2 side = points.get(i).cpy().sub(points.get(i - 1)).rotate90(1).setLength(LINE_SIZE);
            for (Vector2 end : List.of(points.get(i - 1), points.get(i))) {
                positions.put(end.x + side.x).put(HEIGHT).put(end.y + side.y);
                positions.put(end.x - side.x).put(HEIGHT).put(end.y - side.y);
            }
        }
        Mesh mesh = new Mesh();
        mesh.setMode(Mesh.Mode.TriangleStrip);
        mesh.setBuffer(VertexBuffer.Type.Position, 3, positions);
        mesh.updateBound();
        return mesh;
    }

    private void hide(Entity walker) {
        Node path = shown.remove(walker.getId());
        if (path != null) {
            path.removeFromParent();
        }
    }

    @Override
    public void cleanup() {
        super.cleanup();
        walkers.release();
        scene.detachChild(paths);
    }
}
