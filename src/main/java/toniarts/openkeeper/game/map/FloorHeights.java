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
import com.simsilica.es.EntityData;
import com.simsilica.es.EntityId;
import java.util.EnumSet;
import java.util.Set;
import toniarts.openkeeper.game.component.CreatureViewState;
import toniarts.openkeeper.game.component.Position;
import toniarts.openkeeper.tools.convert.map.Creature;
import toniarts.openkeeper.tools.convert.map.IKwdFile;
import toniarts.openkeeper.tools.convert.map.Room;
import toniarts.openkeeper.tools.convert.map.Terrain;
import toniarts.openkeeper.utils.WorldUtils;

/**
 * Tells how high the floor is at a point, like DK II does (0x4545C0): the
 * Combat Pit, the pool of the Temple, water and others are lower than the
 * ground. Reads only the map, nothing is remembered.
 * <p>
 * The game keeps everything that stands at the one
 * {@link WorldUtils#FLOOR_HEIGHT}, wherever it is. So a thing at that height is
 * on the floor of its tile, see {@link #getHeight(Vector3f)}
 */
public final class FloorHeights {

    private static final short PORTAL_ROOM_ID = 3;
    private static final short HATCHERY_ROOM_ID = 4;
    private static final short TEMPLE_ROOM_ID = 13;
    private static final short GRAVEYARD_ROOM_ID = 14;
    private static final short COMBAT_PIT_ROOM_ID = 16;
    private static final short CRYPT_ROOM_ID = 26;

    private static final float PIT_HEIGHT = 0.25f * WorldUtils.TILE_HEIGHT;
    private static final float PIT_KERB_HEIGHT = 1.125f * WorldUtils.TILE_HEIGHT;
    private static final float HATCHERY_HEIGHT = 0.875f * WorldUtils.TILE_HEIGHT;
    private static final float GRAVEYARD_HEIGHT = 0.9375f * WorldUtils.TILE_HEIGHT;
    /** The bed of water and lava, 0xA66 of 0x1000 a tile */
    private static final float LIQUID_HEIGHT = 0.65f * WorldUtils.TILE_HEIGHT;

    /** A flyer doesn't fly in these animations (DK II 0x48ED40), a dead one is a body on the floor */
    private static final Set<Creature.AnimationType> GROUNDED_ANIMATIONS = EnumSet.of(Creature.AnimationType.SLEEPING,
            Creature.AnimationType.TORTURED_WHEEL, Creature.AnimationType.TORTURED_CHAIR, Creature.AnimationType.DRINKING,
            Creature.AnimationType.DIE, Creature.AnimationType.DEATH_POSE);

    private final IMapDataInformation<?> mapData;
    private final IKwdFile kwdFile;

    /**
     * @param mapData the map. On the client it changes on the render thread,
     * ask for heights only there
     * @param kwdFile the game data
     */
    public FloorHeights(IMapDataInformation<?> mapData, IKwdFile kwdFile) {
        this.mapData = mapData;
        this.kwdFile = kwdFile;
    }

    /**
     * How high a thing really is
     *
     * @param position the position the game has it at
     * @return the height of the floor there if the thing stands, otherwise its
     * own height: it falls, flies or sinks
     */
    public float getHeight(Vector3f position) {
        return position.y == WorldUtils.FLOOR_HEIGHT ? getFloorHeight(position.x, position.z) : position.y;
    }

    /**
     * How high a creature really is, one that flies hovers over a low floor
     *
     * @param position the position the game has it at
     * @param creature what the creature does, {@code null} for other things
     * @return the height, see {@link #getHeight(Vector3f)}
     */
    public float getHeight(Vector3f position, CreatureViewState creature) {
        float height = getHeight(position);
        if (creature == null || GROUNDED_ANIMATIONS.contains(creature.state)) {
            return height;
        }
        if (creature.state == Creature.AnimationType.ENTRANCE) {
            // DK II pushes who comes through the Portal out of its hole at once (0x4DC9A0)
            return position.y;
        }

        // Like in DK II (0x488930), a flyer hovers half way up to the top of the walls, so it doesn't sink into a pit
        Creature type = kwdFile.getCreature(creature.creatureId);
        return type.getFlags().contains(Creature.CreatureFlag.CAN_FLY)
                ? Math.max(height, (WorldUtils.TOP_HEIGHT - type.getAttributes().getHeight()) / 2) : height;
    }

    /**
     * Where a thing really is. For the server, the view has the components
     * itself.
     *
     * @param entityData the entity data
     * @param entity the thing
     * @return the position with the real height, {@code null} if the thing
     * isn't in the world
     */
    public Vector3f getPosition(EntityData entityData, EntityId entity) {
        Position position = entityData.getComponent(entity, Position.class);
        return position != null ? position.position.clone().setY(getHeight(position.position,
                entityData.getComponent(entity, CreatureViewState.class))) : null;
    }

    /**
     * How high the floor is
     *
     * @param x the x coordinate in the world
     * @param z the z coordinate in the world
     * @return the height of the floor
     */
    public float getFloorHeight(float x, float z) {

        // The middle of a tile is at its whole coordinates
        int tileX = Math.round(x);
        int tileY = Math.round(z);
        float dx = x - tileX;
        float dy = z - tileY;
        IMapTileInformation tile = mapData.getTile(tileX, tileY);
        if (tile == null) {
            return WorldUtils.FLOOR_HEIGHT;
        }
        Room room = kwdFile.getRoomByTerrain(tile.getTerrainId());
        if (room == null) {
            return getGroundHeight(tile, dx, dy);
        }
        if (!room.getFlags().contains(Room.RoomFlag.PLACEABLE_ON_LAND)) {
            return WorldUtils.BRIDGE_HEIGHT;
        }

        // At a side or a corner of the tile the neighbours there count, in the middle none
        int sideX = getSide(dx);
        int sideY = getSide(dy);
        return switch (room.getRoomId()) {
            case PORTAL_ROOM_ID ->
                isMiddle(tile) ? WorldUtils.UNDERFLOOR_HEIGHT : WorldUtils.FLOOR_HEIGHT;
            case TEMPLE_ROOM_ID ->
                isInside(tile) ? WorldUtils.UNDERFLOOR_HEIGHT : WorldUtils.FLOOR_HEIGHT;
            case COMBAT_PIT_ROOM_ID -> {
                if (isInside(tile)) {
                    yield PIT_HEIGHT;
                }
                yield isInsideAt(tile, sideX, 0) || isInsideAt(tile, 0, sideY) || isInsideAt(tile, sideX, sideY)
                        ? PIT_KERB_HEIGHT : WorldUtils.FLOOR_HEIGHT;
            }
            case GRAVEYARD_ROOM_ID, CRYPT_ROOM_ID ->
                isInside(tile) ? GRAVEYARD_HEIGHT : getRimHeight(tile, sideX, sideY);
            case HATCHERY_ROOM_ID ->
                getRimHeight(tile, sideX, sideY);
            // The Dungeon Heart too, DK II has a hole of a whole level in its middle. But only its plug lies there, over the hole
            default ->
                WorldUtils.FLOOR_HEIGHT;
        };
    }

    private static int getSide(float distance) {
        return Math.abs(distance) > 0.25f ? (int) Math.signum(distance) : 0;
    }

    /**
     * Low floor with a rim as high as the ground where the room ends
     */
    private float getRimHeight(IMapTileInformation tile, int sideX, int sideY) {
        return isSameRoom(tile, sideX, 0) && isSameRoom(tile, 0, sideY) && isSameRoom(tile, sideX, sideY)
                ? HATCHERY_HEIGHT : WorldUtils.FLOOR_HEIGHT;
    }

    /**
     * Water and lava get shallow over the half tile towards a bank
     */
    private float getGroundHeight(IMapTileInformation tile, float dx, float dy) {
        Terrain terrain = kwdFile.getTerrain(tile.getTerrainId());
        if (!terrain.getFlags().contains(Terrain.TerrainFlag.WATER) && !terrain.getFlags().contains(Terrain.TerrainFlag.LAVA)) {
            return WorldUtils.FLOOR_HEIGHT;
        }
        int sideX = dx < 0 ? -1 : 1;
        int sideY = dy < 0 ? -1 : 1;
        boolean bankX = isBank(tile, sideX, 0);
        boolean bankY = isBank(tile, 0, sideY);
        float distance = 0;
        if (bankX || bankY) {
            distance = Math.max(bankX ? Math.abs(dx) : 0, bankY ? Math.abs(dy) : 0);
        } else if (isBank(tile, sideX, sideY)) {
            distance = Math.min(Math.abs(dx), Math.abs(dy));
        }
        return LIQUID_HEIGHT + (WorldUtils.FLOOR_HEIGHT - LIQUID_HEIGHT) * 2 * distance;
    }

    /**
     * Everything but the same liquid is a bank, water for lava too. The liquid
     * goes on under a bridge and at the edge of the map
     */
    private boolean isBank(IMapTileInformation tile, int offsetX, int offsetY) {
        IMapTileInformation neighbour = mapData.getTile(tile.getX() + offsetX, tile.getY() + offsetY);
        if (neighbour == null || neighbour.getTerrainId() == tile.getTerrainId()) {
            return false;
        }
        Terrain liquid = kwdFile.getTerrainBridge(neighbour.getBridgeTerrainType(), kwdFile.getRoomByTerrain(neighbour.getTerrainId()));
        return liquid == null || liquid.getTerrainId() != tile.getTerrainId();
    }

    private boolean isSameRoom(IMapTileInformation tile, int offsetX, int offsetY) {
        IMapTileInformation neighbour = mapData.getTile(tile.getX() + offsetX, tile.getY() + offsetY);
        return neighbour != null && neighbour.getTerrainId() == tile.getTerrainId() && neighbour.getOwnerId() == tile.getOwnerId();
    }

    /**
     * Has the tile its room on all eight sides
     */
    private boolean isInside(IMapTileInformation tile) {
        for (int x = -1; x <= 1; x++) {
            for (int y = -1; y <= 1; y++) {
                if (!isSameRoom(tile, x, y)) {
                    return false;
                }
            }
        }
        return true;
    }

    private boolean isInsideAt(IMapTileInformation tile, int offsetX, int offsetY) {
        return isSameRoom(tile, offsetX, offsetY)
                && isInside(mapData.getTile(tile.getX() + offsetX, tile.getY() + offsetY));
    }

    /**
     * Is the tile the middle of a 3x3 room. Two of them can stand side by
     * side, so it goes by the room and not by the terrain
     */
    private boolean isMiddle(IMapTileInformation tile) {
        EntityId room = tile.getRoomId();
        for (int x = -1; x <= 1; x++) {
            for (int y = -1; y <= 1; y++) {
                IMapTileInformation neighbour = mapData.getTile(tile.getX() + x, tile.getY() + y);
                if (room == null || neighbour == null || !room.equals(neighbour.getRoomId())) {
                    return false;
                }
            }
        }
        return true;
    }

}
