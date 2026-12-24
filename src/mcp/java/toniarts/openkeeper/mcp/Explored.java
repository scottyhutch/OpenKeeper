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
package toniarts.openkeeper.mcp;

import com.simsilica.es.EntityId;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import toniarts.openkeeper.game.component.ObjectComponent;
import toniarts.openkeeper.game.controller.LevelWorld;
import toniarts.openkeeper.game.controller.room.IRoomController;
import toniarts.openkeeper.tools.convert.map.Terrain;
import toniarts.openkeeper.utils.Point;

/**
 * What the keeper has seen of the map so far. The fog of war forgets: rock and gold near a creature and what Sight of Evil
 * showed get dark again. A player remembers them, so whoever looks for something needs no second look there. To be read
 * inside {@link WorldSource#read}.
 */
final class Explored {

    /**
     * A Portal as the keeper saw it last
     *
     * @param tiles the tiles of it that were seen
     * @param owner whose it was
     */
    record Portal(Set<Point> tiles, short owner) {
    }

    private static final int SEEN = 1;
    private static final int SOLID = 2;
    private static final int BARRED = 4;

    private final WorldSource w;
    private final Vigil vigil;
    /** What each tile was when it was seen last, 0 if it never was */
    private byte[] tiles = new byte[0];
    private final Map<Point, Portal> portals = new HashMap<>();
    /** Where the keeper has seen an enemy Dungeon Heart that stands as far as it knows */
    private final Set<Point> hearts = new HashSet<>();
    private final Set<Point> own = new HashSet<>();
    /** The tiles of the keeper's land that an enemy has claimed, with the game time it was seen */
    private final Map<Point, Double> taken = new HashMap<>();

    Explored(WorldSource w, Vigil vigil) {
        this.w = w;
        this.vigil = vigil;
    }

    /** Takes in what the keeper sees now */
    void look() {
        if (tiles.length != w.width() * w.height()) {
            tiles = new byte[w.width() * w.height()];
        }
        for (int y = 0; y < w.height(); y++) {
            for (int x = 0; x < w.width(); x++) {
                Point p = new Point(x, y);
                if (vigil.sees(p)) {
                    owner(p, w.map().getMapData().getTile(p).getOwnerId());
                    tiles[y * w.width() + x] = (byte) (SEEN | (w.map().isSolid(p) ? SOLID : 0) | (passable(p) ? 0 : BARRED));
                }
            }
        }
        hearts.removeIf(vigil::sees);
        for (EntityId id : w.entityData().findEntities(null, ObjectComponent.class)) {
            if (Attacks.isHeart(w, id) && Vigil.enemy(w.ownerOf(id)) && vigil.sees(w.tileOf(id))) {
                hearts.add(w.tileOf(id));
            }
        }
        for (IRoomController room : w.map().getRoomControllers()) {
            if (!PortalAdvice.isEntrance(w, room.getRoom()) || room.getRoomInstance().getCoordinates().isEmpty()) {
                continue;
            }
            Point key = room.getRoomInstance().getCoordinates().get(0);
            Set<Point> seen = new HashSet<>(room.getRoomInstance().getCoordinates().stream().filter(vigil::sees).toList());
            if (seen.isEmpty()) {
                continue;
            }
            if (room.getRoomInstance().isDestroyed()) {
                portals.remove(key);
                continue;
            }
            Portal before = portals.get(key);
            if (before != null) {
                seen.addAll(before.tiles());
            }
            portals.put(key, new Portal(seen, room.getRoomInstance().getOwnerId()));
        }
    }

    private void owner(Point p, short owner) {
        if (owner == LevelWorld.KEEPER) {
            own.add(p);
            taken.remove(p);
        } else if (own.remove(p) && Vigil.enemy(owner)) {
            taken.put(p, w.time());
        }
    }

    /** The nearest enemy Dungeon Heart that the keeper has ever seen, {@code null} if it has seen none that still stands */
    Point enemyHeart(Point from) {
        return hearts.stream().min(Comparator.comparingInt((Point p) -> Vigil.distance(p, from)).thenComparingInt(p -> p.y).thenComparingInt(p -> p.x)).orElse(null);
    }

    /** The tiles that an enemy took from the keeper in the last game seconds and still holds, the latest first */
    List<Point> taken(double seconds) {
        return taken.entrySet().stream().filter(e -> w.time() - e.getValue() <= seconds)
                .sorted(Map.Entry.<Point, Double>comparingByValue().reversed().thenComparing(e -> e.getKey().y).thenComparing(e -> e.getKey().x))
                .map(Map.Entry::getKey).toList();
    }

    /** The nearest tile of the keeper's land */
    Point nearestOwn(Point to) {
        return own.stream().filter(p -> !w.map().isSolid(p)).min(Comparator.comparingInt((Point p) -> Vigil.distance(p, to)).thenComparingInt(p -> p.y)
                .thenComparingInt(p -> p.x)).orElse(null);
    }

    /** Whether the keeper has ever seen the tile */
    boolean seen(int x, int y) {
        return tiles[y * w.width() + x] != 0;
    }

    /** Whether the tile is to be dug as far as the keeper knows: the dark is taken for earth */
    boolean solid(int x, int y) {
        return !seen(x, y) || (tiles[y * w.width() + x] & SOLID) != 0;
    }

    /** Whether imps get over the tile or through it as far as the keeper knows */
    boolean passable(int x, int y) {
        return (tiles[y * w.width() + x] & BARRED) == 0;
    }

    private boolean passable(Point p) {
        if (!w.map().isSolid(p)) {
            return Steps.carries(w, p, Steps.WALKER);
        }
        Terrain terrain = w.map().getTerrain(w.map().getMapData().getTile(p));
        return !terrain.getFlags().contains(Terrain.TerrainFlag.IMPENETRABLE) && !Vigil.enemy(w.map().getMapData().getTile(p).getOwnerId());
    }

    /** The Portals of the others that the keeper has seen */
    Iterable<Portal> others() {
        return portals.values().stream().filter(portal -> portal.owner() != LevelWorld.KEEPER).toList();
    }
}
