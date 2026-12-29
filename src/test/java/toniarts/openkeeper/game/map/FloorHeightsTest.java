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
package toniarts.openkeeper.game.map;

import com.jme3.math.Vector3f;
import com.simsilica.es.EntityId;
import java.lang.reflect.Proxy;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import toniarts.openkeeper.tools.convert.map.BridgeRoomFixtures;
import toniarts.openkeeper.tools.convert.map.IKwdFile;
import toniarts.openkeeper.tools.convert.map.Room;
import toniarts.openkeeper.tools.convert.map.RoomFixtures;
import toniarts.openkeeper.tools.convert.map.Terrain;
import toniarts.openkeeper.tools.convert.map.TerrainFixtures;
import toniarts.openkeeper.tools.convert.map.Tile;
import toniarts.openkeeper.utils.WorldUtils;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * The heights of the floor as DK II has them (DKII.EXE 0x4545C0). The maps are
 * drawn with a letter a tile, north is up
 */
class FloorHeightsTest {

    private static final float DELTA = 0.0005f;
    private static final float LIQUID = 0.65f;
    private static final short WATER = 4;
    private static final short LAVA = 5;

    /** The letters of the rooms, and their ids in the game data */
    private static final Map<Character, Integer> ROOMS = Map.of('O', 3, 'H', 4, 'D', 5, 'L', 2, 'T', 13, 'G', 14, 'P', 16,
            'X', 26);

    private final Map<Short, Terrain> terrains = new HashMap<>();
    private final Map<Short, Room> rooms = new HashMap<>();
    private final IKwdFile kwdFile = (IKwdFile) Proxy.newProxyInstance(getClass().getClassLoader(),
            new Class<?>[]{IKwdFile.class}, (proxy, method, args) -> switch (method.getName()) {
                case "getTerrain" -> terrains.get((Short) args[0]);
                case "getRoomByTerrain" -> rooms.get((Short) args[0]);
                case "getTerrainBridge" -> args[1] == null ? null
                        : terrains.get(args[0] == Tile.BridgeTerrainType.WATER ? WATER : LAVA);
                default -> throw new UnsupportedOperationException(method.getName());
            });
    private FakeMapData mapData;
    private FloorHeights heights;

    @Test
    void theGroundAndAnOrdinaryRoomAreFlat() {
        map("...", ".LL", ".LL");

        assertEquals(1, heights.getFloorHeight(0, 0), DELTA);
        assertEquals(1, heights.getFloorHeight(2, 2), DELTA);
        assertEquals(1, heights.getFloorHeight(1.4f, 1), DELTA);
        assertEquals(1, heights.getFloorHeight(-5, 1), DELTA, "off the map");
    }

    @Test
    void theDeckOfABridgeIsATenthHigher() {
        map("~w~", "~l~");

        assertEquals(WorldUtils.BRIDGE_HEIGHT, heights.getFloorHeight(1, 0), DELTA);
        assertEquals(WorldUtils.BRIDGE_HEIGHT, heights.getFloorHeight(0.51f, 1.49f), DELTA);
    }

    @Test
    void theMiddleOfThePortalIsALevelDown() {
        map("OOO", "OOO", "OOO");

        assertEquals(0, heights.getFloorHeight(1.4f, 0.6f), DELTA);
        assertEquals(1, heights.getFloorHeight(1, 2), DELTA);
        assertEquals(1, heights.getFloorHeight(1.6f, 1), DELTA);
    }

    @Test
    void thePlugOfTheDungeonHeartLiesOnTheGround() {
        map("DDDDD", "DDDDD", "DDDDD", "DDDDD", "DDDDD");

        assertEquals(1, heights.getFloorHeight(2, 2), DELTA);
    }

    @Test
    void eachOfTwoPortalsSideBySideHasItsOwnMiddle() {
        map("OOOOOO", "OOOOOO", "OOOOOO");
        for (int x = 3; x < 6; x++) {
            for (int y = 0; y < 3; y++) {
                mapData.getTile(x, y).roomId = new EntityId(99);
            }
        }

        assertEquals(0, heights.getFloorHeight(1, 1), DELTA);
        assertEquals(1, heights.getFloorHeight(2, 1), DELTA);
        assertEquals(1, heights.getFloorHeight(3, 1), DELTA);
        assertEquals(0, heights.getFloorHeight(4, 1), DELTA);
    }

    @Test
    void theTemplePoolIsALevelDownAndItsEdgeFlat() {
        map("TTT", "TTT", "TTT");

        assertEquals(0, heights.getFloorHeight(1, 1), DELTA);
        assertEquals(0, heights.getFloorHeight(0.5f, 1.49f), DELTA);
        assertEquals(1, heights.getFloorHeight(0.49f, 1), DELTA);
        assertEquals(1, heights.getFloorHeight(0, 0), DELTA);
    }

    @Test
    void theCombatPitHasAKerbAlongItsMiddle() {
        map("PPPP", "PPPP", "PPPP");

        // The floor of the pit is flat
        assertEquals(0.25f, heights.getFloorHeight(1, 1), DELTA);
        assertEquals(0.25f, heights.getFloorHeight(2.49f, 0.51f), DELTA);

        // The west edge: the kerb is the quarter of the tile at the pit
        assertEquals(1, heights.getFloorHeight(-0.4f, 1), DELTA);
        assertEquals(1, heights.getFloorHeight(0, 1), DELTA);
        assertEquals(1, heights.getFloorHeight(0.25f, 1), DELTA, "the border is still the middle");
        assertEquals(1.125f, heights.getFloorHeight(0.26f, 1), DELTA);
        assertEquals(1.125f, heights.getFloorHeight(0.4f, 1.4f), DELTA);
        assertEquals(1, heights.getFloorHeight(-0.4f, 1.4f), DELTA);

        // The corner tile touches the pit only with its corner
        assertEquals(1.125f, heights.getFloorHeight(0.4f, 0.4f), DELTA);
        assertEquals(1, heights.getFloorHeight(0.4f, 0), DELTA);
        assertEquals(1, heights.getFloorHeight(0, 0.4f), DELTA);

        // North, east and south
        assertEquals(1.125f, heights.getFloorHeight(1, 0.4f), DELTA);
        assertEquals(1.125f, heights.getFloorHeight(2.6f, 1), DELTA);
        assertEquals(1.125f, heights.getFloorHeight(2, 1.6f), DELTA);
        assertEquals(1, heights.getFloorHeight(2, 2.4f), DELTA);
    }

    @Test
    void thePitsOfTwoKeepersDontMakeOne() {
        map("PPPPPP", "PPPPPP", "PPPPPP");
        for (int x = 3; x < 6; x++) {
            for (int y = 0; y < 3; y++) {
                mapData.getTile(x, y).ownerId = 4;
            }
        }

        assertEquals(0.25f, heights.getFloorHeight(1, 1), DELTA);
        assertEquals(1, heights.getFloorHeight(2, 1), DELTA);
        assertEquals(1, heights.getFloorHeight(2.4f, 1), DELTA, "the pit over there is another one");
        assertEquals(1, heights.getFloorHeight(3, 1), DELTA);
        assertEquals(0.25f, heights.getFloorHeight(4, 1), DELTA);
    }

    @Test
    void theHatcheryIsLowUpToARimAtItsOutside() {
        map(".....", ".HHH.", ".HHH.", ".HHH.", ".....");

        assertEquals(0.875f, heights.getFloorHeight(2, 2), DELTA);

        // The west edge is low, but for its outer quarter
        assertEquals(1, heights.getFloorHeight(0.74f, 2), DELTA);
        assertEquals(1, heights.getFloorHeight(0.74f, 2.4f), DELTA);
        assertEquals(0.875f, heights.getFloorHeight(0.75f, 2), DELTA, "the border is still the middle");
        assertEquals(0.875f, heights.getFloorHeight(1.4f, 2.4f), DELTA);

        // The north west corner
        assertEquals(1, heights.getFloorHeight(1, 0.6f), DELTA);
        assertEquals(1, heights.getFloorHeight(1.4f, 0.6f), DELTA);
        assertEquals(0.875f, heights.getFloorHeight(1.4f, 1.4f), DELTA);
        assertEquals(0.875f, heights.getFloorHeight(1, 1), DELTA);
    }

    @Test
    void aMissingCornerGivesTheHatcheryARimThere() {
        map("HHH", "HHH", "HH.");

        assertEquals(1, heights.getFloorHeight(1.4f, 1.4f), DELTA);
        assertEquals(0.875f, heights.getFloorHeight(1.4f, 1), DELTA);
        assertEquals(0.875f, heights.getFloorHeight(0.6f, 0.6f), DELTA);
    }

    @Test
    void theGraveyardAndTheCryptAreLikeTheHatcheryButHigherInTheMiddle() {
        for (char room : new char[]{'G', 'X'}) {
            String row = String.valueOf(room).repeat(3);
            map(row, row, row);

            assertEquals(0.9375f, heights.getFloorHeight(1, 1), DELTA);
            assertEquals(0.875f, heights.getFloorHeight(0, 1), DELTA);
            assertEquals(1, heights.getFloorHeight(-0.4f, 1), DELTA);
        }
    }

    @Test
    void theOpenWaterIsFlatAndAlsoTheEdgeOfTheMapIsNoBank() {
        map("~~~", "~~~", "~~~");

        assertEquals(LIQUID, heights.getFloorHeight(1, 1), DELTA);
        assertEquals(LIQUID, heights.getFloorHeight(0.6f, 1.4f), DELTA);
        assertEquals(LIQUID, heights.getFloorHeight(-0.5f, -0.5f), DELTA);
    }

    @Test
    void theWaterGetsShallowTowardsABank() {
        map("...", "~~~", "~~~");

        assertEquals(1, heights.getFloorHeight(1, 0.5f), DELTA);
        assertEquals(0.825f, heights.getFloorHeight(1, 0.75f), DELTA);
        assertEquals(0.825f, heights.getFloorHeight(1.4f, 0.75f), DELTA);
        assertEquals(LIQUID, heights.getFloorHeight(1, 1), DELTA);
        assertEquals(LIQUID, heights.getFloorHeight(1, 1.4f), DELTA);
    }

    @Test
    void theBankOfTwoSidesIsAsHighAsTheNearerOne() {
        map(".~~", "~~~", "~.~");
        // West of the tile (1, 1) is water, north too, their corner and the south are ground
        assertEquals(1, heights.getFloorHeight(1, 1.5f - 0.0001f), DELTA);
        assertEquals(LIQUID + 0.7f * 0.25f, heights.getFloorHeight(1.4f, 1.25f), DELTA);

        // Only the corner is a bank there
        assertEquals(1, heights.getFloorHeight(0.5f, 0.5f), DELTA);
        assertEquals(0.825f, heights.getFloorHeight(0.75f, 0.75f), DELTA);
        assertEquals(LIQUID + 0.7f * 0.1f, heights.getFloorHeight(0.6f, 0.9f), DELTA);
        assertEquals(LIQUID, heights.getFloorHeight(1.4f, 0.6f), DELTA);
    }

    @Test
    void aPondOfOneTileHasBanksAllRound() {
        map("...", ".~.", "...");

        assertEquals(LIQUID, heights.getFloorHeight(1, 1), DELTA);
        assertEquals(0.825f, heights.getFloorHeight(1.25f, 1), DELTA);
        assertEquals(0.825f, heights.getFloorHeight(0.9f, 0.75f), DELTA);
        assertEquals(1, heights.getFloorHeight(1.4999f, 1), DELTA);
    }

    @Test
    void lavaIsABankForWaterAndTheOtherWayRound() {
        map("~~!!", "~~!!");

        assertEquals(1, heights.getFloorHeight(1.4999f, 0), DELTA);
        assertEquals(1, heights.getFloorHeight(1.5f, 0), DELTA);
        assertEquals(LIQUID, heights.getFloorHeight(2.6f, 0), DELTA);
        assertEquals(LIQUID, heights.getFloorHeight(3, 0), DELTA);
    }

    @Test
    void underABridgeTheWaterGoesOn() {
        map("~w", "~w");
        assertEquals(LIQUID, heights.getFloorHeight(0.4f, 0), DELTA);

        // The bridge over there stands in lava
        map("~l", "~l");
        assertEquals(LIQUID + 0.7f * 0.4f, heights.getFloorHeight(0.4f, 0), DELTA);
    }

    @Test
    void atTheHeightOfTheFloorAThingStandsAndElsewhereItIsInTheAir() {
        map("PPP", "PPP", "PPP");

        assertEquals(0.25f, heights.getHeight(new Vector3f(1, WorldUtils.FLOOR_HEIGHT, 1)), DELTA);
        assertEquals(1, heights.getHeight(new Vector3f(0, WorldUtils.FLOOR_HEIGHT, 1)), DELTA);
        assertEquals(2.5f, heights.getHeight(new Vector3f(1, 2.5f, 1)), DELTA);
        assertEquals(0.1f, heights.getHeight(new Vector3f(1, 0.1f, 1)), DELTA);
    }

    /**
     * Makes the map: {@code .} ground, {@code ~} water, {@code !} lava, {@code w}
     * and {@code l} a bridge over water and lava, the rest are rooms
     */
    private void map(String... rows) {
        terrains.put((short) 0, terrain(0));
        terrains.put(WATER, terrain(WATER, Terrain.TerrainFlag.WATER));
        terrains.put(LAVA, terrain(LAVA, Terrain.TerrainFlag.LAVA));
        rooms.put(BridgeRoomFixtures.WOODEN_BRIDGE_TERRAIN_ID, BridgeRoomFixtures.woodenBridge());
        mapData = new FakeMapData(rows[0].length(), rows.length);
        for (FakeMapTile tile : mapData) {
            char letter = rows[tile.getY()].charAt(tile.getX());
            switch (letter) {
                case '.' -> tile.terrainId = 0;
                case '~' -> tile.terrainId = WATER;
                case '!' -> tile.terrainId = LAVA;
                case 'w', 'l' -> {
                    tile.terrainId = BridgeRoomFixtures.WOODEN_BRIDGE_TERRAIN_ID;
                    tile.bridgeTerrainType = letter == 'w' ? Tile.BridgeTerrainType.WATER : Tile.BridgeTerrainType.LAVA;
                }
                default -> {
                    int roomId = ROOMS.get(letter);
                    tile.terrainId = (short) (100 + roomId);
                    tile.roomId = new EntityId(roomId);
                    tile.ownerId = 3;
                    rooms.put(tile.terrainId, RoomFixtures.room((short) roomId, 0, Room.RoomFlag.PLACEABLE_ON_LAND));
                }
            }
        }
        heights = new FloorHeights(mapData, kwdFile);
    }

    private static Terrain terrain(int id, Terrain.TerrainFlag... flags) {
        EnumSet<Terrain.TerrainFlag> set = TerrainFixtures.flags(flags);
        return TerrainFixtures.terrain((short) id, set, 0, 0, 0, (short) 0);
    }

}
