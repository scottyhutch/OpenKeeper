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

import com.jme3.asset.DesktopAssetManager;
import com.jme3.asset.ModelKey;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import toniarts.openkeeper.tools.convert.map.ArtResource.ArtResourceType;
import toniarts.openkeeper.view.effect.EffectManagerState;
import toniarts.openkeeper.view.effect.VisualEffect;
import toniarts.openkeeper.view.lighting.LightRules;
import toniarts.openkeeper.view.lighting.LightSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Effects that set off one another like those of the dungeon heart's start: a
 * plug that is generated again every effect tick, then the cracked plug, then
 * the slabs
 */
class EffectChainTest {

    private static final float FRAME = 1 / 60f;
    private static final String INTACT = "intact";
    private static final String CRACKED = "cracked";
    private static final String SLABS = "slabs";
    private static final String BAT = "bat";
    private static final String ROCK = "no_such_rock";

    private final Node root = new Node();
    private final LightRules lightRules = new LightRules();
    private EffectManagerState manager;
    private VisualEffect effect;

    @BeforeEach
    void setUp() {
        Map<Integer, Effect> effects = Map.of(
                1, effect(25, 2, 11),
                2, effect(30, 3, 12),
                3, effect(20, 0, 13),
                4, effect(10, 0, 14, 15),
                5, effect(10, 0, 14, 15));
        effects.get(4).setElementsPerTurn((short) 3);
        effects.get(5).setElementsPerTurn((short) 3);
        effects.get(5).getFlags().add(Effect.EffectFlag.RANDOM_DISTRIBUTION);
        Map<Integer, EffectElement> elements = Map.of(
                11, element(11, INTACT, 1),
                12, element(12, CRACKED, 1),
                13, element(13, SLABS, 1),
                14, element(14, BAT, 100),
                15, element(15, ROCK, 100));
        var data = (IKwdFile) Proxy.newProxyInstance(IKwdFile.class.getClassLoader(),
                new Class<?>[]{IKwdFile.class}, (proxy, method, args) -> switch (method.getName()) {
                    case "getEffect" -> effects.get((int) args[0]);
                    case "getEffectElement" -> elements.get((int) args[0]);
                    default -> throw new UnsupportedOperationException(method.getName());
                });
        var assets = new DesktopAssetManager() {
            @Override
            public Spatial loadModel(ModelKey key) {
                return new Node(key.getName());
            }
        };
        var light = new Light();
        light.setmKPos(0, 0, 0);
        light.setRadius(1);
        light.setFlags(EnumSet.noneOf(Light.LightFlag.class));
        light.setColor(200, 100, 0, 0);
        effects.get(1).setLight(light);
        effects.get(1).setFadeDuration(20);
        effects.get(1).getFlags().add(Effect.EffectFlag.FADE_IN);
        manager = new EffectManagerState(data, assets);
        manager.setLightRulesSupplier(() -> lightRules);
        effect = manager.load(root, null, 1, false);
        effect.generateThroughoutLifetime();
    }

    @Test
    void everyEffectOfTheChainLastsItsAuthoredLifetime() {
        int intact = 0;
        int cracked = 0;
        int slabs = 0;
        int frames = 0;
        while (count(INTACT) + count(CRACKED) + count(SLABS) > 0) {
            intact += count(INTACT);
            cracked += count(CRACKED);
            slabs += count(SLABS);
            frames++;
            root.updateLogicalState(FRAME);
            effect.update(FRAME);
        }

        // 25, 30 and 20 effect ticks, twenty a second, one after the other without a gap
        assertEquals(1.25f, intact * FRAME, 0.05f);
        assertEquals(1.5f, cracked * FRAME, 0.05f);
        assertEquals(1f, slabs * FRAME, 0.05f);
        assertEquals(3.75f, frames * FRAME, 0.05f);
        assertNull(effect.getEffectNode().getParent());
    }

    @Test
    void aMeshOfOneTickStaysTheSameMesh() {
        // A new one every tick has no light in its first frame, the plug would flash black
        List<Spatial> first = find(INTACT);
        for (int frame = 0; frame < 60; frame++) {
            effect.update(FRAME);
            root.updateLogicalState(FRAME);
            assertEquals(first, find(INTACT));
        }
    }

    @Test
    void theLightOfAnEffectFadesInOverItsFadeDuration() {
        LightSource light = lightRules.getThingLight(effect);
        assertEquals(0, light.getRed());
        assertTrue(light.isEffectLight());

        // 20 effect ticks, twenty a second
        lightRules.update(0.51f, null);
        assertEquals(100, light.getRed());
        lightRules.update(0.51f, null);
        assertEquals(200, light.getRed());
        assertEquals(100, light.getGreen());
    }

    @Test
    void aSlowFrameDoesNotSkipTheNextEffect() {
        effect.update(2f);
        root.updateLogicalState(2f);

        // 0.75 of the 1.5 seconds of the second effect are over
        for (int frame = 0; frame < 7; frame++) {
            assertEquals(1, count(CRACKED));
            assertEquals(0, count(SLABS));
            effect.update(0.1f);
            root.updateLogicalState(0.1f);
        }
        effect.update(0.1f);
        assertEquals(1, count(SLABS));
    }

    @Test
    void everyMeshComesElementsPerTurnTimesOnEveryTick() {
        play(4);

        assertEquals(30, count(BAT));
        assertEquals(30, count(ROCK));
    }

    @Test
    void aRandomDistributionSharesElementsPerTurnBetweenTheMeshes() {
        play(5);

        assertEquals(30, count(BAT) + count(ROCK));
        assertTrue(count(BAT) > 0);
        assertTrue(count(ROCK) > 0);
    }

    private void play(int effectId) {
        VisualEffect played = manager.load(root, null, effectId, false);
        played.generateThroughoutLifetime();

        // A second, the effect lasts half of it
        for (int frame = 0; frame < 60; frame++) {
            played.update(FRAME);
            root.updateLogicalState(FRAME);
        }
    }

    private int count(String mesh) {
        return find(mesh).size();
    }

    private List<Spatial> find(String mesh) {
        List<Spatial> found = new ArrayList<>();
        root.depthFirstTraversal(spatial -> {
            if (spatial.getName() != null && spatial.getName().contains(mesh)) {
                found.add(spatial);
            }
        });
        return found;
    }

    private static Effect effect(int hp, int deathEffectId, Integer... elementIds) {
        var effect = new Effect();
        effect.setName("effect");
        effect.setFlags(EnumSet.of(Effect.EffectFlag.GENERATE_EFFECT_ELEMENTS));
        effect.setGenerationType(Effect.GenerationType.CUBE_GEN);
        effect.setGenerateIds(List.of(elementIds));
        effect.setElementsPerTurn((short) 1);
        effect.setMinHp(hp);
        effect.setMaxHp(hp);
        effect.setMinScale(1f);
        effect.setMaxScale(1f);
        effect.setDeathEffectId(deathEffectId);
        return effect;
    }

    private static EffectElement element(int id, String mesh, int hp) {
        var resource = new ArtResource(mesh, ArtResourceType.MESH);
        resource.setData(ArtResource.KEY_SCALE, 1f);
        var element = new EffectElement();
        element.setEffectElementId(id);
        element.setName("element");
        element.setArtResource(resource);
        element.setFlags(EnumSet.noneOf(EffectElement.EffectElementFlag.class));
        element.setMinHp(hp);
        element.setMaxHp(hp);
        element.setMinScale(1f);
        element.setMaxScale(1f);
        return element;
    }
}
