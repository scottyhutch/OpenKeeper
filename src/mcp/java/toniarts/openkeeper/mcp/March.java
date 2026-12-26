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
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import toniarts.openkeeper.game.component.Objective;
import toniarts.openkeeper.game.controller.LevelWorld;
import toniarts.openkeeper.game.controller.creature.IPartyController;
import toniarts.openkeeper.game.data.ActionPoint;
import toniarts.openkeeper.tools.convert.map.Thing;
import toniarts.openkeeper.utils.Point;

/**
 * Sees an army on its way to the keeper's Dungeon Heart long before it is near: {@value #MANY} or more enemy fighters
 * on ground the keeper sees that all came closer over open ground within {@value #LOOK_SECONDS} game seconds, as an
 * army does that follows a Call to Arms. Heroes that only walk the beat of the level do not count, they turn round again
 * (see {@link #comes}). The log gets an {@code army_coming} event. To be read inside
 * {@link WorldSource#read}.
 */
final class March {

    static final int MANY = 4;
    static final int LOOK_SECONDS = 8;
    /** How many steps nearer one must be than at the last look */
    static final int NEARER = 5;
    /** One army is told once in this many game seconds */
    static final int BETWEEN_SECONDS = 90;
    /** A door is only of use this many steps before the first of them */
    private static final int DOOR_AHEAD = 10;

    private final WorldSource w;
    private final Vigil vigil;
    private Map<EntityId, Integer> before = Map.of();
    private double looked = Double.NEGATIVE_INFINITY;
    private double told = Double.NEGATIVE_INFINITY;

    March(WorldSource w, Vigil vigil) {
        this.w = w;
        this.vigil = vigil;
    }

    /** Looks how the enemies in sight have moved since the last look */
    void look() {
        double now = w.time();
        if (now - looked < LOOK_SECONDS) {
            return;
        }
        looked = now;
        List<EntityId> enemies = w.creatures().stream().filter(id -> Vigil.enemy(w.ownerOf(id)) && w.tileOf(id) != null
                && vigil.sees(w.tileOf(id)) && Vigil.active(w, id) && Vigil.fighter(w, id)).toList();
        EntityId object = Attacks.heartOf(w, LevelWorld.KEEPER);
        Point heart = object == null ? null : w.tileOf(object);
        if (enemies.size() < MANY || heart == null) {
            before = Map.of();
            return;
        }
        Steps ways = Steps.from(w, vigil::sees, heart, Steps.WALKER, Integer.MAX_VALUE);
        Map<EntityId, Integer> steps = new HashMap<>();
        enemies.stream().filter(id -> ways.reaches(w.tileOf(id))).forEach(id -> steps.put(id, ways.to(w.tileOf(id))));
        Map<EntityId, Integer> last = before;
        before = steps;
        List<EntityId> army = enemies.stream().filter(id -> steps.containsKey(id) && last.containsKey(id)
                && last.get(id) - steps.get(id) >= NEARER && comes(id, heart)).sorted(java.util.Comparator.comparingInt((EntityId id) -> steps.get(id))
                .thenComparingLong(EntityId::getId)).toList();
        if (army.size() < MANY || now - told < BETWEEN_SECONDS) {
            return;
        }
        told = now;
        EntityId first = army.get(0);
        int away = steps.get(first);
        double speed = army.stream().mapToInt(id -> last.get(id) - steps.get(id)).average().orElse(1) / LOOK_SECONDS;
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("tick", w.ticks());
        fields.put("count", army.size());
        fields.put("types", vigil.approach().types(army));
        fields.put("tile", List.of(w.tileOf(first).x, w.tileOf(first).y));
        fields.put("steps", away);
        fields.put("seconds", Math.round(away / speed));
        List<EntityId> guard = vigil.approach().fightersAtHome();
        fields.put("home", LevelAdviceTools.verdict(vigil.approach().strength(guard), vigil.approach().strength(army), true));
        Point narrow = narrow(ways, w.tileOf(first));
        if (narrow != null) {
            fields.put("narrow", List.of(narrow.x, narrow.y));
        }
        w.logEvent("army_coming", army.size() + " enemies march on your Dungeon Heart: "
                + String.join(", ", vigil.approach().types(army).entrySet().stream().map(e -> e.getKey() + " " + e.getValue()).toList()) + ", the first at "
                + fields.get("tile") + ", " + away + " steps away, there in about " + fields.get("seconds") + " seconds. Gather all fighters at the Heart"
                + (narrow == null ? "" : ". Their way is one tile wide on your land at " + fields.get("narrow") + ": a door or traps there stop the next ones"
                + " (level_place_door, level_place_trap, a Workshop makes them)"), fields);
    }

    /**
     * Whether the way of the enemy ends at the keeper's home. A hero of a level goes from one action point to the next: the
     * route of a raid ends near the Heart, a patrol's goes round in circles far from it, for some steps towards the Heart
     * and then away again. A member of a party without an objective of its own goes where its leader goes
     */
    boolean comes(EntityId id, Point heart) {
        Objective way = w.entityData().getComponent(id, Objective.class);
        IPartyController party = way == null || way.objective == null || way.objective == Thing.HeroParty.Objective.NONE ? w.creatureController(id).getParty() : null;
        if (party != null && party.getLeader() != null) {
            way = w.entityData().getComponent(party.getLeader().getEntityId(), Objective.class);
        }
        if (way == null || way.objective != Thing.HeroParty.Objective.SEND_TO_ACTION_POINT) {
            return true;
        }
        Set<Integer> been = new HashSet<>();
        for (ActionPoint point = w.game().getLevelInfo().getActionPoint(way.actionPointId); point != null && been.add(point.getId());
                point = w.game().getLevelInfo().getActionPoint(point.getNextWaypointId())) {
            if (point.getPoints().stream().anyMatch(p -> Vigil.distance(p, heart) <= Approach.HEART_STEPS || vigil.approach().home(p))) {
                return true;
            }
        }
        return false;
    }

    /** The tile of the keeper's land on their way where a door fits, the one nearest to them that they have not reached yet */
    private Point narrow(Steps ways, Point from) {
        List<Point> way = new ArrayList<>();
        Point p = from;
        while (ways.to(p) > 0) {
            Point next = null;
            for (int[] step : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                Point q = new Point(p.x + step[0], p.y + step[1]);
                if (q.x >= 0 && q.y >= 0 && q.x < w.width() && q.y < w.height() && ways.reaches(q) && ways.to(q) == ways.to(p) - 1) {
                    next = q;
                    break;
                }
            }
            if (next == null) {
                break;
            }
            way.add(p = next);
        }
        return way.stream().filter(q -> ways.to(q) <= ways.to(from) - DOOR_AHEAD && FloorPlan.free(w, q)
                && (solid(q.x - 1, q.y) && solid(q.x + 1, q.y) || solid(q.x, q.y - 1) && solid(q.x, q.y + 1))).findFirst().orElse(null);
    }

    private boolean solid(int x, int y) {
        Point p = new Point(x, y);
        return x >= 0 && y >= 0 && x < w.width() && y < w.height() && vigil.sees(p) && w.map().isSolid(p);
    }
}
