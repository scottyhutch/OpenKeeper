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
package toniarts.openkeeper.game.controller;

import com.jme3.math.Vector2f;
import com.simsilica.es.EntityId;
import com.simsilica.es.filter.FieldFilter;
import java.util.List;
import org.junit.jupiter.api.Test;
import toniarts.openkeeper.game.component.Gold;
import toniarts.openkeeper.game.component.KeeperComponent;
import toniarts.openkeeper.game.event.GameEventType;
import toniarts.openkeeper.utils.Point;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * The total cost of a room floats up from the tile where the drag began, once the last tile is laid (DKII.EXE
 * 0x4C7380)
 */
class RoomCostFigureTest {

    private final WorldHarness harness = new WorldHarness();
    private final GameWorldController world = harness.start();

    @Test
    void theWholeCostShowsOnceAtTheStartWhenTheLastTileIsLaid() {
        giveGold(10_000);
        world.build(new Vector2f(4, 3), new Vector2f(2, 2), WorldHarness.KEEPER, WorldHarness.TREASURY_ROOM);

        for (int wave = 0; wave < 3; wave++) {
            world.processRoomActions();
            assertEquals(List.of(), figures());
        }
        harness.drainRoomActions();

        assertEquals(List.of(List.of("emitToPlayer", GameEventType.GOLD_COLLECTED, 6 * WorldHarness.TREASURY_COST,
                new Point(4, 3), WorldHarness.KEEPER)), figures());
    }

    @Test
    void aPlacementThatLaysNothingShowsNothing() {
        giveGold(0);
        harness.build(4, 3, 2, 2, WorldHarness.KEEPER, WorldHarness.TREASURY_ROOM);

        assertEquals(List.of(), figures());
    }

    @Test
    void dustGoesUpFromAllTilesAsTheDragEnds() {
        giveGold(10_000);
        world.build(new Vector2f(4, 3), new Vector2f(2, 2), WorldHarness.KEEPER, WorldHarness.TREASURY_ROOM);

        world.processRoomActions();
        assertEquals(6, markedTiles());
        harness.drainRoomActions();
        assertEquals(6, markedTiles());
    }

    private long markedTiles() {
        return harness.events.stream().map(List::of).filter(event -> event.contains(GameEventType.ROOM_TILE_MARKED)).count();
    }

    private void giveGold(int gold) {
        EntityId player = harness.entityData.findEntity(new FieldFilter<>(KeeperComponent.class, "playerId", WorldHarness.KEEPER), KeeperComponent.class);
        harness.entityData.setComponent(player, new Gold(gold, 10_000));
    }

    private List<List<Object>> figures() {
        return harness.events.stream().map(List::of).filter(event -> event.contains(GameEventType.GOLD_COLLECTED)).toList();
    }
}
