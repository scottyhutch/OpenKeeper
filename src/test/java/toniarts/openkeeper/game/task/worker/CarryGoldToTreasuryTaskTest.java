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
package toniarts.openkeeper.game.task.worker;

import com.simsilica.es.EntityData;
import com.simsilica.es.EntityId;
import com.simsilica.es.base.DefaultEntityData;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import toniarts.openkeeper.game.component.Gold;
import toniarts.openkeeper.game.controller.IGameWorldController;
import toniarts.openkeeper.game.controller.IObjectsController;
import toniarts.openkeeper.game.controller.creature.ICreatureController;
import toniarts.openkeeper.game.controller.room.IRoomController;
import toniarts.openkeeper.game.controller.room.storage.IRoomObjectControl;
import toniarts.openkeeper.tools.convert.map.CasinoVariableFixtures;
import toniarts.openkeeper.tools.convert.map.Variable.MiscVariable;
import toniarts.openkeeper.tools.convert.map.Variable.MiscVariable.MiscType;
import toniarts.openkeeper.utils.Point;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * An Imp hands over to a Dungeon Heart what the Treasury's gold per tile says
 * fits, not what the Heart holds (DKII.EXE 0x466AC0), and the rest of that
 * offer lies loose on the tile (0x4F3C60)
 */
class CarryGoldToTreasuryTaskTest {

    private static final short KEEPER = 3;
    private static final Point TILE = new Point(4, 5);

    private final EntityData entityData = new DefaultEntityData();
    private final EntityId creatureId = entityData.createEntity();
    private final Map<MiscType, MiscVariable> settings = new EnumMap<>(MiscType.class);
    private final List<int[]> loosePiles = new ArrayList<>();
    private int stored;
    private int roomCapacity;
    private boolean heart = true;
    private boolean destroyed;

    CarryGoldToTreasuryTaskTest() {
        setting(MiscType.MAX_GOLD_PILE_OUTSIDE_TREASURY, 2000);
    }

    @Test
    void heartOverflowDropsLoose() {
        setting(MiscType.MAX_GOLD_PER_TREASURY_TILE, 3000);
        stored = 14000;
        roomCapacity = 16000;

        run(5000);

        assertEquals(16000, stored);
        assertEquals(1, loosePiles.size());
        assertEquals(3000, loosePiles.get(0)[2]);
        assertEquals(TILE.x, loosePiles.get(0)[0]);
        assertEquals(TILE.y, loosePiles.get(0)[1]);
        assertEquals(0, gold());
    }

    @Test
    void treasuryPerTileLimitsTheOffer() {
        setting(MiscType.MAX_GOLD_PER_TREASURY_TILE, 500);
        stored = 7000;
        roomCapacity = 16000;

        run(5000);

        assertEquals(8000, stored);
        assertEquals(0, loosePiles.size());
        assertEquals(4000, gold());
    }

    @Test
    void treasuryKeepsWhatDoesNotFit() {
        heart = false;
        stored = 26000;
        roomCapacity = 27000;

        run(5000);

        assertEquals(27000, stored);
        assertEquals(0, loosePiles.size());
        assertEquals(4000, gold());
    }

    @Test
    void ruinedHeartTakesNothing() {
        setting(MiscType.MAX_GOLD_PER_TREASURY_TILE, 3000);
        destroyed = true;

        run(5000);

        assertEquals(0, stored);
        assertEquals(0, loosePiles.size());
        assertEquals(5000, gold());
    }

    private void run(int carried) {
        entityData.setComponent(creatureId, new Gold(carried, 8000));
        new CarryGoldToTreasuryTask(null, null, TILE, KEEPER, room(), gameWorldController(), objectsController(), settings)
                .executeTask(creature(), 0);
    }

    private void setting(MiscType type, int value) {
        settings.put(type, CasinoVariableFixtures.miscVariable(type, value));
    }

    private int gold() {
        return entityData.getComponent(creatureId, Gold.class).gold;
    }

    private IRoomController room() {
        IRoomObjectControl control = (IRoomObjectControl) Proxy.newProxyInstance(IRoomObjectControl.class.getClassLoader(),
                new Class<?>[]{IRoomObjectControl.class}, (proxy, method, args) -> {
                    if ("getCurrentCapacity".equals(method.getName())) {
                        return stored;
                    }
                    throw new UnsupportedOperationException(method.getName());
                });
        return (IRoomController) Proxy.newProxyInstance(IRoomController.class.getClassLoader(), new Class<?>[]{IRoomController.class}, (proxy, method, args) -> {
            return switch (method.getName()) {
                case "isDungeonHeart" ->
                    heart;
                case "canStoreGold" ->
                    !destroyed;
                case "getObjectControl" ->
                    control;
                default ->
                    throw new UnsupportedOperationException(method.getName());
            };
        });
    }

    private IGameWorldController gameWorldController() {
        return (IGameWorldController) Proxy.newProxyInstance(IGameWorldController.class.getClassLoader(), new Class<?>[]{IGameWorldController.class}, (proxy, method, args) -> {
            if ("addGold".equals(method.getName())) {
                int sum = (int) args[2];
                int taken = destroyed ? 0 : Math.min(sum, roomCapacity - stored);
                stored += taken;
                return sum - taken;
            }
            throw new UnsupportedOperationException(method.getName());
        });
    }

    private IObjectsController objectsController() {
        return (IObjectsController) Proxy.newProxyInstance(IObjectsController.class.getClassLoader(), new Class<?>[]{IObjectsController.class}, (proxy, method, args) -> {
            if ("addLooseGold".equals(method.getName())) {
                loosePiles.add(new int[]{(int) args[0], (int) args[1], (int) args[2]});
                return null;
            }
            throw new UnsupportedOperationException(method.getName());
        });
    }

    private ICreatureController creature() {
        return (ICreatureController) Proxy.newProxyInstance(ICreatureController.class.getClassLoader(), new Class<?>[]{ICreatureController.class}, (proxy, method, args) -> {
            Gold gold = entityData.getComponent(creatureId, Gold.class);
            return switch (method.getName()) {
                case "getGold" ->
                    gold.gold;
                case "substractGold" -> {
                    entityData.setComponent(creatureId, new Gold(gold.gold - (int) args[0], gold.maxGold));
                    yield null;
                }
                default ->
                    throw new UnsupportedOperationException(method.getName());
            };
        });
    }

}
