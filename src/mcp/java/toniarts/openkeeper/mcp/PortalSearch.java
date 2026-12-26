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
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import toniarts.openkeeper.game.controller.KeeperActions;
import toniarts.openkeeper.game.controller.LevelWorld;
import toniarts.openkeeper.game.controller.room.IRoomController;
import toniarts.openkeeper.tools.convert.map.KeeperSpell;
import toniarts.openkeeper.tools.convert.map.Player;
import toniarts.openkeeper.utils.Point;

/**
 * Where to look for a Portal, from what the keeper has seen of the map ({@link Explored}): the unclaimed Portals, and while
 * there is none the tunnels that search the ground near the Heart first. What lies in the dark is never read, only that it
 * is dark. To be read inside {@link WorldSource#read}.
 * <p>
 * A Portal is a block of 3 x 3 tiles, so it can only lie where such a block was never seen: a <em>spot</em>. An imp in a
 * tunnel one tile wide sees the tunnel, the walls beside it and what is ahead, so a tunnel clears the spots of five rows, and
 * tunnels five tiles apart leave no Portal between them. The next tunnel is the straight one that clears the most spots for
 * the tiles to dig, where a spot counts the less the farther it is from the Heart: most Portals lie a few tiles from one.
 * Tagged tiles count as dug, so the plan goes on where the orders end.
 */
final class PortalSearch {

    /** The most tunnels that are told, more would only share out the imps */
    private static final int MAX_TUNNELS = 3;
    private static final int MAX_LENGTH = 24;
    /** Every tunnel costs this many tiles more than it has, for the way of the imps to it and the call that tags it */
    private static final int START = 5;
    /** A spot is worth 1/e of one that is this many tiles nearer. Tried on the 27 skirmish maps of the game, 4 needs the least digging */
    private static final double NEAR = 4;
    /** A keeper without a Portal also searches near its Heart when the nearest one that it sees is farther away than this */
    private static final int CLOSE = 10;
    /** Orders that lead this many tiles farther from the Heart than the tunnels here are called far */
    private static final int FAR = 8;
    /**
     * So many Portals are looked for. Each has its own clock, 25 seconds and the square of the creatures that it has brought:
     * one alone has brought ten creatures after nine minutes, whatever else the keeper builds, two bring twenty
     */
    static final int ENOUGH = 3;
    /** How far from the mirror image of a Portal its twin may lie, few maps are exact */
    private static final int INEXACT = 2;
    /** A mirror image farther from the Heart than this is not worth the tunnel */
    private static final int MIRROR_FAR = 40;
    /** How much of what Sight of Evil shows is counted, in tiles from the middle */
    private static final int SIGHT = 5;
    private static final String SIGHT_OF_EVIL = "Sight Of Evil";
    private static final int[][] WAYS = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};

    private final WorldSource w;
    private final Vigil vigil;
    private final Explored explored;
    private final Point heart;
    private final int width;
    private final int height;
    /** What a spot is worth by its middle, 0 for none */
    private final double[] spots;
    /** What the imps get to: open ground, and what will be when the orders are done */
    private final BitSet reach = new BitSet();
    private final BitSet tagged = new BitSet();
    /** The tagged tiles that will show ground nobody has seen */
    private final BitSet searching = new BitSet();

    private PortalSearch(WorldSource w, Vigil vigil, Point heart) {
        this.w = w;
        this.vigil = vigil;
        this.explored = vigil.explored();
        this.heart = heart;
        width = w.width();
        height = w.height();
        spots = new double[width * height];
    }

    /** One straight tunnel, with the first and the last tile to dig */
    private record Tunnel(Point from, Point to, int dig, double worth) {

        List<Integer> tag() {
            return List.of(Math.min(from.x, to.x), Math.min(from.y, to.y), Math.max(from.x, to.x), Math.max(from.y, to.y));
        }
    }

    /**
     * @return {@code yours} and {@code seen [{tile, distance}]}, {@code mirrored [{tile, distance, tag}]} (where the next one may lie, for a
     * keeper with one or two and none nearer in sight), and while none is seen, or none near by a keeper that has none, {@code tunnels [{tag, tiles}]},
     * {@code ordered} (tagged tiles that search already), {@code far} (how many of them lead away from the unsearched ground
     * near the Heart), {@code wayOrdered} (the way to the nearest seen one is tagged or open), {@code sightOfEvil} (where to cast it) and {@code searched} (imps can dig to no more). {@code null}
     * when there is nothing to look for
     */
    static Map<String, Object> of(WorldSource w, Vigil vigil) {
        EntityId object = Attacks.heartOf(w, LevelWorld.KEEPER);
        Point heart = object == null ? null : w.tileOf(object);
        if (heart == null) {
            return null;
        }
        vigil.explored().look();
        List<Point> own = new ArrayList<>();
        for (IRoomController room : w.map().getRoomControllers()) {
            if (PortalAdvice.isEntrance(w, room.getRoom()) && !room.getRoomInstance().isDestroyed()
                    && room.getRoomInstance().getOwnerId() == LevelWorld.KEEPER) {
                own.add(centre(room));
            }
        }
        List<Map<String, Object>> seen = new ArrayList<>();
        for (Explored.Portal portal : vigil.explored().others()) {
            if (portal.owner() == Player.NEUTRAL_PLAYER_ID || portal.owner() == 0) {
                Point p = portal.tiles().stream().min(Comparator.comparingInt((Point q) -> Vigil.distance(q, heart)).thenComparingInt(q -> q.y)
                        .thenComparingInt(q -> q.x)).orElseThrow();
                Map<String, Object> entry = new LinkedHashMap<>();
                entry.put("tile", List.of(p.x, p.y));
                entry.put("distance", Vigil.distance(p, heart));
                seen.add(entry);
            }
        }
        seen.sort(Comparator.comparingInt((Map<String, Object> p) -> (Integer) p.get("distance")).thenComparing(p -> p.get("tile").toString()));
        int yours = own.size();
        int nearest = seen.isEmpty() ? MIRROR_FAR + 1 : (Integer) seen.get(0).get("distance");
        List<Map<String, Object>> mirrored = yours > 0 && yours < ENOUGH ? new PortalSearch(w, vigil, heart).mirrored(own, nearest) : List.of();
        if (seen.isEmpty() && yours > 0 && mirrored.isEmpty()) {
            // Whoever has one Portal and no hint where another lies has better things to dig
            return null;
        }
        if (seen.isEmpty() && yours == 0 && w.map().getRoomControllers().stream()
                .noneMatch(room -> PortalAdvice.isEntrance(w, room.getRoom()) && !room.getRoomInstance().isDestroyed())) {
            // A level without any Portal: the only thing told of what is not seen, or the imps would search for nothing
            return null;
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("yours", yours);
        if (!seen.isEmpty()) {
            result.put("seen", seen);
            if (wayOrdered(w, vigil, (List<?>) seen.get(0).get("tile"))) {
                result.put("wayOrdered", true);
            }
        }
        if (!mirrored.isEmpty()) {
            result.put("mirrored", mirrored);
        }
        if (yours == 0 && (seen.isEmpty() || (Integer) seen.get(0).get("distance") > CLOSE)) {
            new PortalSearch(w, vigil, heart).plan(result);
        }
        return result;
    }

    private static Point centre(IRoomController room) {
        List<Point> tiles = room.getRoomInstance().getCoordinates();
        return new Point((int) Math.round(tiles.stream().mapToInt(p -> p.x).average().orElseThrow()),
                (int) Math.round(tiles.stream().mapToInt(p -> p.y).average().orElseThrow()));
    }

    /**
     * Where another Portal lies on a map that is laid out alike on both sides, as many of the maps for several keepers are:
     * at the mirror images of the keeper's own ones. Only the size of the map and what the keeper has go into it. Those on
     * the enemy's side are left out, and those that have been seen or that a tagged tunnel leads to already
     *
     * @param nearest only those that are nearer to the Heart than this, a level may show a far one from the start
     * @return {@code [{tile, distance, tag}]}, the nearest first, {@code tag} is the way there for level_tag_tiles
     */
    private List<Map<String, Object>> mirrored(List<Point> own, int nearest) {
        Point known = vigil.explored().enemyHeart(heart);
        Point enemy = known == null ? new Point(width - 1 - heart.x, height - 1 - heart.y) : known;
        reach();
        spots();
        List<Point> places = new ArrayList<>();
        for (Point p : own) {
            for (Point q : List.of(new Point(width - 1 - p.x, p.y), new Point(p.x, height - 1 - p.y), new Point(width - 1 - p.x, height - 1 - p.y))) {
                int distance = Vigil.distance(q, heart);
                if (distance <= MIRROR_FAR && distance < nearest && distance <= Vigil.distance(q, enemy) + START && own.stream().allMatch(o -> Vigil.distance(o, q) > INEXACT * 2)
                        && !places.contains(q) && hidden(q) != null) {
                    places.add(q);
                }
            }
        }
        places.sort(Comparator.comparingInt((Point p) -> Vigil.distance(p, heart)).thenComparingInt(p -> p.y).thenComparingInt(p -> p.x));
        return places.stream().map(p -> {
            Map<String, Object> place = new LinkedHashMap<>();
            place.put("tile", List.of(p.x, p.y));
            place.put("distance", Vigil.distance(p, heart));
            place.put("tag", LevelPathTools.tags(w, vigil, hidden(p)));
            return place;
        }).filter(place -> !((List<?>) place.get("tag")).isEmpty()).toList();
    }

    /** The place, or the nearest one a little beside it, where a Portal can lie since nobody has looked and no order leads there, {@code null} for none */
    private Point hidden(Point p) {
        Point best = null;
        for (int y = Math.max(0, p.y - INEXACT); y <= Math.min(height - 1, p.y + INEXACT); y++) {
            for (int x = Math.max(0, p.x - INEXACT); x <= Math.min(width - 1, p.x + INEXACT); x++) {
                Point q = new Point(x, y);
                if (spots[index(x, y)] > 0 && (best == null || Vigil.distance(q, p) < Vigil.distance(best, p))) {
                    best = q;
                }
            }
        }
        return best;
    }

    /** Whether the imps get to the Portal once they have dug what is tagged now */
    private static boolean wayOrdered(WorldSource w, Vigil vigil, List<?> portal) {
        Point to = new Point((Integer) portal.get(0), (Integer) portal.get(1));
        Set<Point> been = new HashSet<>();
        Deque<Point> open = new ArrayDeque<>(LevelSummary.ownLand(w).stream().filter(p -> !w.map().isSolid(p)).toList());
        while (!open.isEmpty()) {
            Point p = open.poll();
            if (p.equals(to)) {
                return true;
            }
            for (int[] way : WAYS) {
                Point q = new Point(p.x + way[0], p.y + way[1]);
                if (q.x < 0 || q.y < 0 || q.x >= w.width() || q.y >= w.height() || been.contains(q)) {
                    continue;
                }
                boolean tagged = vigil.sees(q) ? w.map().getMapData().getTile(q).isSelected(LevelWorld.KEEPER) : vigil.taggedBlind(q);
                if (tagged || vigil.explored().seen(q.x, q.y) && !vigil.explored().solid(q.x, q.y) && vigil.explored().passable(q.x, q.y)) {
                    been.add(q);
                    open.add(q);
                }
            }
        }
        return false;
    }

    private void plan(Map<String, Object> result) {
        reach();
        spots();
        List<Tunnel> tunnels = new ArrayList<>();
        while (tunnels.size() < MAX_TUNNELS) {
            Tunnel next = next();
            if (next == null) {
                break;
            }
            tunnels.add(next);
            line(next).forEach(p -> {
                reach.set(index(p.x, p.y));
                clear(p.x, p.y);
            });
        }
        if (tunnels.isEmpty()) {
            if (searching.isEmpty()) {
                result.put("searched", true);
            }
        } else {
            result.put("tunnels", tunnels.stream().map(t -> {
                Map<String, Object> tunnel = new LinkedHashMap<>();
                tunnel.put("tag", t.tag());
                tunnel.put("tiles", t.dig());
                return tunnel;
            }).toList());
        }
        if (!searching.isEmpty()) {
            result.put("ordered", searching.cardinality());
            double end = tunnels.stream().mapToDouble(t -> away(t.to())).max().orElse(Double.MAX_VALUE);
            long far = searching.stream().filter(i -> away(new Point(i % width, i / width)) > end + FAR).count();
            if (far > 0) {
                result.put("far", (int) far);
            }
        }
        Point sight = sight();
        if (sight != null) {
            result.put("sightOfEvil", List.of(sight.x, sight.y));
        }
    }

    private int index(int x, int y) {
        return y * width + x;
    }

    private boolean inside(int x, int y) {
        return x >= 1 && y >= 1 && x < width - 1 && y < height - 1;
    }

    private double away(Point p) {
        return Math.hypot(p.x - heart.x, p.y - heart.y);
    }

    private boolean ordered(int x, int y) {
        Point p = new Point(x, y);
        return vigil.sees(p) ? w.map().getMapData().getTile(p).isSelected(LevelWorld.KEEPER) : vigil.taggedBlind(p);
    }

    /** From the Heart over open ground and through what is tagged */
    private void reach() {
        Deque<Point> open = new ArrayDeque<>(List.of(heart));
        reach.set(index(heart.x, heart.y));
        while (!open.isEmpty()) {
            Point p = open.poll();
            for (int[] way : WAYS) {
                int x = p.x + way[0];
                int y = p.y + way[1];
                if (!inside(x, y) || reach.get(index(x, y)) || !explored.passable(x, y)) {
                    continue;
                }
                if (explored.solid(x, y)) {
                    if (!ordered(x, y)) {
                        continue;
                    }
                    tagged.set(index(x, y));
                }
                reach.set(index(x, y));
                open.add(new Point(x, y));
            }
        }
    }

    /** Where a Portal can still be hidden, but for what the orders will show */
    private void spots() {
        for (int y = 1; y < height - 1; y++) {
            for (int x = 1; x < width - 1; x++) {
                spots[index(x, y)] = Math.exp(-away(new Point(x, y)) / NEAR);
            }
        }
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                if (!inside(x, y) || explored.seen(x, y)) {
                    around(x, y, 1);
                }
            }
        }
        tagged.stream().forEach(i -> {
            if (clear(i % width, i / width) > 0) {
                searching.set(i);
            }
        });
    }

    /** An imp at the tile sees the tiles around it: what the spots that this clears were worth */
    private double clear(int x, int y) {
        return around(x, y, 2);
    }

    private double around(int x, int y, int distance) {
        double worth = 0;
        for (int cy = Math.max(0, y - distance); cy <= Math.min(height - 1, y + distance); cy++) {
            for (int cx = Math.max(0, x - distance); cx <= Math.min(width - 1, x + distance); cx++) {
                worth += spots[index(cx, cy)];
                spots[index(cx, cy)] = 0;
            }
        }
        return worth;
    }

    /** The tunnel that clears the most for the least digging, {@code null} if none clears a spot */
    private Tunnel next() {
        Tunnel best = null;
        for (int start = reach.nextSetBit(0); start >= 0; start = reach.nextSetBit(start + 1)) {
            for (int[] way : WAYS) {
                Tunnel tunnel = tunnel(start % width, start / width, way[0], way[1]);
                if (tunnel != null && (best == null || tunnel.worth() > best.worth() + 1e-15)) {
                    best = tunnel;
                }
            }
        }
        return best;
    }

    /** The best tunnel from the tile straight on */
    private Tunnel tunnel(int x, int y, int dx, int dy) {
        if (!inside(x + dx, y + dy) || reach.get(index(x + dx, y + dy))) {
            return null;
        }
        Point from = null;
        Tunnel best = null;
        double cleared = 0;
        int dig = 0;
        for (int length = 1; length <= MAX_LENGTH; length++) {
            x += dx;
            y += dy;
            if (!inside(x, y) || !explored.passable(x, y)) {
                break;
            }
            if (explored.solid(x, y)) {
                dig++;
                from = from == null ? new Point(x, y) : from;
            }
            // Of the block that an imp here sees only the row ahead is new, but for the first tile
            for (int ahead = length == 1 ? -2 : 2; ahead <= 2; ahead++) {
                for (int side = -2; side <= 2; side++) {
                    int cx = x + dx * ahead + dy * side;
                    int cy = y + dy * ahead + dx * side;
                    cleared += inside(cx, cy) ? spots[index(cx, cy)] : 0;
                }
            }
            double worth = cleared / (dig + START);
            if (from != null && worth > 0 && (best == null || worth > best.worth())) {
                best = new Tunnel(from, new Point(x, y), dig, worth);
            }
        }
        return best;
    }

    private static List<Point> line(Tunnel t) {
        List<Point> result = new ArrayList<>();
        List<Integer> tag = t.tag();
        for (int y = tag.get(1); y <= tag.get(3); y++) {
            for (int x = tag.get(0); x <= tag.get(2); x++) {
                result.add(new Point(x, y));
            }
        }
        return result;
    }

    /** Where Sight of Evil shows the most of what is left, {@code null} if the keeper can't cast it now */
    private Point sight() {
        KeeperSpell spell = SpellWatch.own(w).stream().filter(s -> s.getName().equalsIgnoreCase(SIGHT_OF_EVIL)).findFirst().orElse(null);
        if (spell == null || SpellWatch.rechargeLeft(w, spell) > 0
                || w.mana(LevelWorld.KEEPER) < KeeperActions.castCost(w, spell.getKeeperSpellId())) {
            return null;
        }
        Point best = null;
        double most = 0;
        for (int y = 1; y < height - 1; y++) {
            for (int x = 1; x < width - 1; x++) {
                double worth = 0;
                for (int cy = Math.max(0, y - SIGHT); cy <= Math.min(height - 1, y + SIGHT); cy++) {
                    for (int cx = Math.max(0, x - SIGHT); cx <= Math.min(width - 1, x + SIGHT); cx++) {
                        worth += spots[index(cx, cy)];
                    }
                }
                if (worth > most) {
                    most = worth;
                    best = new Point(x, y);
                }
            }
        }
        return best;
    }
}
