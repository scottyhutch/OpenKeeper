/* Copyright (C) 2026 OpenKeeper, licensed under GPL-3.0-or-later. */
package toniarts.openkeeper.view;

import com.jme3.renderer.Camera;
import com.jme3.renderer.Limits;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.Renderer;
import com.jme3.renderer.queue.GeometryComparator;
import com.jme3.renderer.queue.GeometryList;
import com.jme3.renderer.queue.RenderQueue;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import java.lang.reflect.Proxy;
import java.util.EnumMap;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class RenderQueueLifecycleTest {
    private static GeometryList opaque(RenderQueue queue) throws Exception {
        var field = RenderQueue.class.getDeclaredField("opaqueList"); field.setAccessible(true);
        return (GeometryList) field.get(queue);
    }
    /** jME 3.10's RenderManager reads the renderer's limits when it is made, so it needs a renderer. */
    private static RenderManager renderManager() {
        Renderer renderer = (Renderer) Proxy.newProxyInstance(Renderer.class.getClassLoader(), new Class<?>[]{Renderer.class},
                (proxy, method, args) -> method.getName().equals("getLimits") ? new EnumMap<Limits, Integer>(Limits.class) : null);
        return new RenderManager(renderer);
    }
    private static GeometryComparator comparator() {
        return new GeometryComparator() {
            @Override public void setCamera(Camera camera) { }
            @Override public int compare(Geometry a, Geometry b) { return a.getName().compareTo(b.getName()); }
        };
    }

    @Test void emptyPreMainAndPostQueuesDropPinnedEnginesRetainedWorldWithoutChangingSortPolicy() throws Exception {
        var renderer = renderManager();
        var views = List.of(renderer.createPreView("pre", new Camera(32, 32)),
                renderer.createMainView("main", new Camera(32, 32)), renderer.createPostView("post", new Camera(32, 32)));
        for (var view : views) {
            var queue = view.getQueue(); var policy = comparator();
            queue.setGeometryComparator(RenderQueue.Bucket.Opaque, policy);
            var old = opaque(queue); var world = new Node("retired-world");
            for (int i = 0; i < 128; i++) {
                var geometry = new Geometry(String.format("%03d", i * 73 % 128));
                world.attachChild(geometry); queue.addToQueue(geometry, RenderQueue.Bucket.Opaque);
            }
            old.sort(); old.clear();
            // jME 3.9 kept the old geometries in ListSort's scratch here; jME 3.10 no longer does, the release stays harmless
            RenderQueueLifecycle.releaseEmptySortStorage(renderer);
            assertNotSame(old, opaque(queue));
            assertSame(policy, queue.getGeometryComparator(RenderQueue.Bucket.Opaque));
            assertTrue(queue.isQueueEmpty(RenderQueue.Bucket.Opaque));
        }
    }

    @Test void pendingDrawWorkIsPreservedAndAnUninitializedRendererNeedsNoCleanup() throws Exception {
        var renderer = renderManager();
        var view = renderer.createMainView("pending", new Camera(32, 32));
        var queue = view.getQueue(); var old = opaque(queue);
        var geometry = new Geometry("pending"); queue.addToQueue(geometry, RenderQueue.Bucket.Opaque);
        RenderQueueLifecycle.releaseEmptySortStorage(renderer);
        assertSame(old, opaque(queue)); assertSame(geometry, old.get(0));
        RenderQueueLifecycle.releaseEmptySortStorage(null);
    }
}
