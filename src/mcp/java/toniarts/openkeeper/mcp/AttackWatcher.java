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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import toniarts.openkeeper.game.component.CreatureComponent;
import toniarts.openkeeper.game.component.Health;
import toniarts.openkeeper.game.controller.EventLog;

/**
 * Logs the {@code attack} events of level_events: something of the watched player is attacked, or was destroyed while it was
 * attacked. It polls the attack targets, so the owner of the source calls {@link #poll} often: the headless world after every
 * tick, the running game with every read (so also with every tick of a level_wait).
 * <p>
 * Debounced: a target gets at most one event per {@link #DEBOUNCE_SECONDS} of game time, however many attackers it has and
 * however often they change. A destroyed target is reported at once, once. Only attacks by other players count.
 */
public final class AttackWatcher {

    /** The game seconds between two attack events about the same target */
    public static final double DEBOUNCE_SECONDS = 5;

    private final WorldSource source;
    private final EventLog log;
    private final short watched;
    /** When the last attack event of a target was logged, in game time */
    private final Map<EntityId, Double> logged = new HashMap<>();
    /** The targets that were attacked at the last poll, with what the event of them says */
    private final Map<EntityId, Map<String, Object>> attacked = new HashMap<>();

    /**
     * @param source the game, read by {@link #poll}, which must run inside {@link WorldSource#read} or on the thread that owns it
     * @param log the log to write the events to
     * @param watched the player whose things are watched, the keeper
     */
    public AttackWatcher(WorldSource source, EventLog log, short watched) {
        this.source = source;
        this.log = log;
        this.watched = watched;
    }

    /** Looks at the attacks and logs what is new */
    public void poll() {
        double now = source.time();
        Map<EntityId, List<EntityId>> byTarget = new TreeMap<>(java.util.Comparator.comparingLong(EntityId::getId));
        for (Attacks.Pair pair : Attacks.current(source)) {
            short owner = source.ownerOf(pair.target());
            if (owner == watched && source.ownerOf(pair.attacker()) != owner) {
                byTarget.computeIfAbsent(pair.target(), t -> new ArrayList<>()).add(pair.attacker());
            }
        }
        // A target that was attacked and has no health any more is gone
        for (Map.Entry<EntityId, Map<String, Object>> was : new ArrayList<>(attacked.entrySet())) {
            EntityId target = was.getKey();
            if (!byTarget.containsKey(target)) {
                attacked.remove(target);
                if (source.entityData().getComponent(target, Health.class) == null) {
                    logged.remove(target);
                    log(was.getValue(), true);
                }
            }
        }
        for (Map.Entry<EntityId, List<EntityId>> entry : byTarget.entrySet()) {
            EntityId target = entry.getKey();
            Map<String, Object> info = new LinkedHashMap<>(Attacks.describe(source, target));
            CreatureComponent creature = source.entityData().getComponent(target, CreatureComponent.class);
            if (creature != null && Vigil.fighter(source, target)) {
                info.put("fighter", true);
            }
            // An attacker the keeper does not see is only known to be there
            Sight sight = Sight.of(source);
            info.put("attackers", entry.getValue().stream()
                    .map(a -> sight.entity(a) ? Attacks.describe(source, a) : Map.<String, Object>of("kind", Sight.UNSEEN)).toList());
            attacked.put(target, info);
            Double last = logged.get(target);
            if (last == null || now - last >= DEBOUNCE_SECONDS) {
                logged.put(target, now);
                log(info, false);
            }
        }
    }

    @SuppressWarnings("unchecked")
    private void log(Map<String, Object> info, boolean destroyed) {
        // The target's own map holds the attackers once, in the field of the event
        Map<String, Object> target = new LinkedHashMap<>(info);
        target.remove("attackers");
        if (destroyed && target.containsKey("health")) {
            target.put("health", 0);
        }
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("tick", source.ticks());
        fields.put("heart", Boolean.TRUE.equals(info.get("heart")));
        fields.put("destroyed", destroyed);
        // A lone scout that hits an imp is no reason to stop what one does, anything else is
        fields.put("serious", Boolean.TRUE.equals(info.get("heart")) || !"creature".equals(info.get("kind")) || ((List<?>) info.get("attackers")).size() > 1
                || Boolean.TRUE.equals(info.get("fighter")));
        fields.put("target", target);
        fields.put("attackers", info.get("attackers"));
        List<Map<String, Object>> attackers = (List<Map<String, Object>>) info.get("attackers");
        StringBuilder by = new StringBuilder();
        for (Map<String, Object> attacker : attackers) {
            by.append(by.length() == 0 ? "" : ", ").append(Sight.UNSEEN.equals(attacker.get("kind")) ? "something unseen"
                    : attacker.get("type") + " of player " + attacker.get("owner"));
        }
        String what = Boolean.TRUE.equals(info.get("heart")) ? "Dungeon Heart" : info.get("kind") + " " + info.get("type");
        String text = (destroyed ? what + " of player " + info.get("owner") + " at " + info.get("tile") + " destroyed" + " (was attacked by " + by + ")"
                : what + " of player " + info.get("owner") + " at " + info.get("tile") + " under attack by " + by
                + ", health " + info.get("health") + "/" + info.get("maxHealth"));
        log.log("attack", text, fields);
    }
}
