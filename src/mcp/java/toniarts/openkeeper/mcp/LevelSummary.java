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

import com.simsilica.es.EntityData;
import com.simsilica.es.EntityId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import toniarts.openkeeper.game.component.CreatureAi;
import toniarts.openkeeper.game.component.CreatureComponent;
import toniarts.openkeeper.game.component.CreatureExperience;
import toniarts.openkeeper.game.component.CreatureImprisoned;
import toniarts.openkeeper.game.component.CreatureMeleeAttack;
import toniarts.openkeeper.game.component.CreatureMood;
import toniarts.openkeeper.game.component.CreatureTortured;
import toniarts.openkeeper.game.component.Death;
import toniarts.openkeeper.game.component.GuardCall;
import toniarts.openkeeper.game.component.Health;
import toniarts.openkeeper.game.component.ObjectComponent;
import toniarts.openkeeper.game.component.Owner;
import toniarts.openkeeper.game.component.PayDayClock;
import toniarts.openkeeper.game.component.PlayerMana;
import toniarts.openkeeper.game.component.TaskComponent;
import toniarts.openkeeper.game.component.Possessed;
import toniarts.openkeeper.game.component.Unconscious;
import toniarts.openkeeper.game.controller.LevelWorld;
import toniarts.openkeeper.game.controller.creature.CreatureState;
import toniarts.openkeeper.game.controller.room.AbstractRoomController;
import toniarts.openkeeper.game.controller.room.ICreatureEntrance;
import toniarts.openkeeper.game.controller.room.IRoomController;
import toniarts.openkeeper.game.controller.room.PrisonController;
import toniarts.openkeeper.game.controller.KeeperActions;
import toniarts.openkeeper.game.logic.CreatureSpawnSystem;
import toniarts.openkeeper.game.logic.PortalCreatureChoice;
import toniarts.openkeeper.tools.convert.map.Variable;
import toniarts.openkeeper.game.data.Keeper;
import toniarts.openkeeper.tools.convert.map.Creature;
import toniarts.openkeeper.tools.convert.map.KeeperSpell;
import toniarts.openkeeper.tools.convert.map.Room;
import toniarts.openkeeper.utils.Point;

/**
 * The tool level_summary: the situation in one short answer. It tells what the keeper can see or read on the
 * screen: its own things, and only the enemies on explored tiles (see {@link Vigil#sees}). What is empty or zero is
 * left out, apart from gold, mana and the heart. It works on a {@link WorldSource}.
 */
final class LevelSummary {

    /** How many enemies on or next to the keeper's land count as near, in tiles */
    static final int NEAR = 6;
    static final int MAX_EVENTS = 5;
    static final int MAX_EVENT_TEXT = 80;
    /** The most open tasks whose reach is asked, it does path finding */
    static final int MAX_TASKS = 100;
    /** The most lines of todo, so that the answer stays short */
    static final int MAX_TODO = 4;
    /** From this many idle imps on todo says so */
    static final int IDLE_IMPS = 2;
    /** Gold in the Treasury from which on todo calls it unspent: nine tiles of the dearest early room */
    static final int UNSPENT_GOLD = 5000;
    /** With this many tagged tiles in the ground that is searched for a Portal the imps have enough to do */
    static final int ENOUGH_ORDERS = 24;
    /** Mana from which on todo calls it unspent: two Thunderbolts and some more */
    static final int UNSPENT_MANA = 20000;
    /** Gold from which on todo tells it with the full Treasuries and the mana */
    static final int HOARD = 20000;
    /** Cheaper spells than this do not use the mana up, such as Possession */
    private static final int WORTH_MANA = 1000;
    /** With this many fit fighters todo advises an attack, with fewer not to open a way to the enemy */
    static final int ATTACKERS = 6;
    /** So many fit fighters hold the home against the first raids of a computer player: with fewer a way to its land is no good idea */
    static final int HOLD_FIGHTERS = 8;
    /** A tag this near to the enemy's land leads there */
    private static final int OPEN_NEAR = 3;
    /** A fighter this near to an attacker takes part, whatever it does at the moment: between two blows it only walks */
    private static final int ENGAGED = 4;
    /** Fewer free beds than this are too few, creatures come faster than a Lair is dug and built */
    static final int FREE_BEDS = 3;
    private static final int[][] LAIR_SIZES = {{4, 4}, {4, 3}, {3, 4}, {3, 3}, {3, 2}, {2, 3}};
    /** From this game time on todo advises the attack also against an army that looks stronger */
    static final int LATE_SECONDS = 1080;
    /** From this game time on todo tells of research that nobody does */
    static final int CALL_TO_ARMS_SECONDS = 360;
    /** What the Horned Reaper needs after his cast to stay long enough */
    private static final int REAPER_MANA = 50000;
    /** With more imps than this one more is of no use */
    private static final int MANY_IMPS = 25;
    /** This many tiles of its land that an enemy took in this many game seconds are worth a line in todo */
    static final int TAKEN = 3;
    static final int TAKEN_SECONDS = 180;
    private static final Set<String> TOLD = Set.of("message", "mentor", "speech", "attack", "end", "defeated", "spell_ready", "reaper_left", "push_ended", "army_coming", "floor_ready", "room_built", "room_incomplete");

    private LevelSummary() {
    }

    static void register(ToolRegistry r) {
        r.tool("level_summary", "The situation in one short answer, use it for orientation instead of several reads. time (game seconds), "
                + "paused, gold, goldCapacity (what the Treasuries and the heart hold: gold over it stays on the floor), payDay {in (game seconds), cost}, mana, manaPerSecond {income, expense: added and taken each game second}, recharging {spell: game seconds until it can be cast again}, heart (health/max, or 'destroyed'), enemyHearts [{owner, tile, health, in test mode looks: '61-80%', how decayed it looks}] that you see, creatures: the keeper's "
                + "fighters by type {n, levels ('1x2 3x1': two of level 1, one of level 3), and how many are idle, working (every other "
                + "activity, also eating and sleeping), fighting, fleeing, unhappy, unconscious, captive, hand}, captured {type: n} (yours that an enemy holds prisoner, not counted above), satisfaction of the "
                + "fighters {angry, unhappy, close: {n, and how many of them by reason: hunger, lair, work, pay, other, general}} "
                + "(close: not unhappy yet, but a reason is at " + Satisfaction.CLOSE_PERCENT + "% of the unhappy threshold or over; "
                + "angry ones leave or turn on you, see level_creatures), imps the same with "
                + "unreachableTasks (open tasks no idle imp can get to), rooms {type: [tiles of each]}, roomUse {'room kind': 'used/capacity'}, workshop (why it stands still while an ordered door or trap waits), prison (only when its door is closed), portal ('creatures/limit'), portalSearch {yours, seen: the unclaimed Portals you see {tile, distance}, mirrored: with one or two Portals and none near in sight, where the next may lie when the map is laid out alike on both sides [{tile, distance, tag: the way there for level_tag_tiles}], and when you see none, or have none and see none near, tunnels: the next ones to dig, near your Heart first and laid so that no Portal can hide between them {tag: [x1, y1, x2, y2] for level_tag_tiles, tiles}, ordered: tagged tiles that search already, far: how many of those lead away from unsearched ground near your Heart, wayOrdered: the way to the nearest seen one is tagged or open already, sightOfEvil: where to cast it, searched: true when your imps can dig to nothing more}, nextCreatureIn (game seconds for each Portal, not when the limit is reached), "
                + "enemies {near: by type and owner on or within " + NEAR + " tiles of our land, elsewhere: the number of the others}, "
                + "strength {ourFighters and knownEnemies: n, health (sum), meleeDamage (sum of one hit of each), levels (sum)}: sums "
                + "only, no prediction, push (the level_push order that is on), roomOrders (the rooms ordered with level_build_room dig=true that are not done: {room, rect, toDig, toClaim, built, costs, waitsFor: imps or gold}), boxes (the special boxes you see), attack (what is attacked now, as level_wait tells it, home: false when it is all away from your rooms), approaching {count, types, tile and steps of the nearest, to: the Dungeon Heart or room it is near, fightersAtHome, home: are they stronger, unclear, weaker or noFighter} (enemy fighters that can walk to the Heart in " + Approach.HEART_STEPS + " steps or to a room in " + Approach.ROOM_STEPS + " over ground you see, also told by an enemies_near event), todo (at most " + MAX_TODO + " lines: what a player would see at a glance and act on, the most urgent first; only when there is something), events since the last "
                + "level_summary (at most " + MAX_EVENTS + ", more: how many older ones are left out), result {won} when the level is "
                + "over. Enemies count only where the keeper sees them (explored tiles). What is empty or zero is left out",
                Map.of(), List.of(), ToolRegistry.LEVEL_READ, env -> args -> summary(env.source().get()));
    }

    /** What a creature does: idle, working, fighting, fleeing, unconscious, captive, possessed or hand */
    static String doing(WorldSource w, EntityId id) {
        EntityData data = w.entityData();
        if (w.inHand(id)) {
            return "hand";
        }
        if (data.getComponent(id, CreatureImprisoned.class) != null || data.getComponent(id, CreatureTortured.class) != null) {
            return "captive";
        }
        if (data.getComponent(id, Unconscious.class) != null) {
            return "unconscious";
        }
        if (data.getComponent(id, Possessed.class) != null) {
            return "possessed";
        }
        CreatureAi ai = data.getComponent(id, CreatureAi.class);
        CreatureState state = ai == null ? null : ai.getCreatureState();
        if (state == null) {
            return "working";
        }
        return switch (state) {
            case UNCONSCIOUS, STUNNED -> "unconscious";
            case IMPRISONED, TORTURED -> "captive";
            case FIGHT, MELEE_ATTACK, CAST_SPELL -> "fighting";
            case FLEE -> "fleeing";
            // A scout that runs to a Guard Room with word of the enemy flees too, a guard that answers doesn't
            case GUARD_CALL -> GuardCall.isReporting(data, id) ? "fleeing" : "working";
            case IDLE, WANDER -> data.getComponent(id, TaskComponent.class) == null ? "idle" : "working";
            default -> "working";
        };
    }

    /** Whether an enemy holds the creature in its Prison or Torture Chamber: it still belongs to its keeper, which can do nothing for it there */
    static boolean heldByEnemy(WorldSource w, EntityId id) {
        Owner owner = w.entityData().getComponent(id, Owner.class);
        return owner != null && owner.controlId != owner.ownerId && doing(w, id).equals("captive");
    }

    static boolean unhappy(WorldSource w, EntityId id) {
        if (heldByEnemy(w, id)) {
            return false;
        }
        CreatureMood mood = w.entityData().getComponent(id, CreatureMood.class);
        CreatureComponent creature = w.entityData().getComponent(id, CreatureComponent.class);
        Creature type = w.level().getCreature(creature.creatureId);
        return !creature.worker && mood != null && type != null
                && mood.getState(CreatureMood.toRuntimeThreshold(type.getAttributes().getUnhappyThreshold())) > 0;
    }

    private static boolean alive(WorldSource w, EntityId id) {
        return w.entityData().getComponent(id, Death.class) == null && w.entityData().getComponent(id, Health.class) != null;
    }

    private static Object summary(WorldSource w) {
        Vigil vigil = w instanceof Vigil.Watched watched ? watched.vigil() : new Vigil(w);
        return w.read(() -> {
            Map<String, Object> result = new LinkedHashMap<>();
            result.put("time", Math.round(w.time()));
            if (w.paused()) {
                result.put("paused", true);
            }
            Keeper keeper = w.game().getLevelInfo().getPlayer(LevelWorld.KEEPER);
            result.put("gold", w.gold(LevelWorld.KEEPER));
            result.put("goldCapacity", w.game().getPlayerController(LevelWorld.KEEPER).getGoldControl().getGoldMax());
            payDay(w, result);
            result.put("mana", w.mana(LevelWorld.KEEPER));
            manaPerSecond(w.playerMana(LevelWorld.KEEPER), result);
            Map<String, Object> recharging = new LinkedHashMap<>();
            for (KeeperSpell spell : SpellWatch.own(w)) {
                double left = SpellWatch.rechargeLeft(w, spell);
                if (left > 0) {
                    recharging.put(spell.getName(), Math.ceil(left));
                }
            }
            if (!recharging.isEmpty()) {
                result.put("recharging", recharging);
            }
            Map<String, Object> heart = new LinkedHashMap<>();
            LevelReadTools.heart(w, heart);
            result.put("heart", heart.get("heartHealth") == null ? "destroyed" : heart.get("heartHealth") + "/" + heart.get("heartMaxHealth"));
            Map<String, Object> search = PortalSearch.of(w, vigil);
            if (search != null) {
                result.put("portalSearch", search);
            }
            enemyHearts(w, vigil, result);
            List<Vigil.Threat> threats = vigil.current();
            creatures(w, vigil, result);
            rooms(w, result);
            Map<String, Object> portal = LevelReadTools.portal(w);
            if ((Integer) portal.get("capacity") > 0 || (Integer) portal.get("attracted") > 0) {
                result.put("portal", portal.get("attracted") + "/" + portal.get("capacity"));
                List<Integer> next = nextCreatures(w);
                if (!next.isEmpty() && !Boolean.TRUE.equals(portal.get("full"))) {
                    result.put("nextCreatureIn", next);
                }
            }
            if (!threats.isEmpty()) {
                Map<String, Object> attack = vigil.describe(threats);
                attack.remove("heart");
                result.put("attack", attack);
                // Shown here, so it wakes no level_wait any more
                vigil.acknowledge(threats);
            }
            Approach.Near near = vigil.approach().now();
            if (near != null) {
                result.put("approaching", vigil.approach().describe(near));
            }
            List<String> boxes = SpecialBoxes.seen(w, vigil);
            if (!boxes.isEmpty()) {
                result.put("boxes", boxes);
            }
            events(w, vigil, result);
            if (vigil.push().on()) {
                result.put("push", vigil.push().describe());
            }
            if (vigil.rooms().size() > 0) {
                result.put("roomOrders", vigil.rooms().describe());
            }
            List<String> todo = todo(w, vigil, keeper, result, threats);
            if (!todo.isEmpty()) {
                result.put("todo", todo);
            }
            Boolean won = w.won();
            if (won != null) {
                result.put("result", Map.of("won", won));
                w.resultDelivered();
            }
            return result;
        });
    }

    /** The nearest enemy Dungeon Heart that the keeper has seen, counted from its own, {@code null} if it knows none */
    static Point enemyHeart(WorldSource w, Vigil vigil) {
        EntityId own = Attacks.heartOf(w, LevelWorld.KEEPER);
        Point home = own == null || w.tileOf(own) == null ? new Point(0, 0) : w.tileOf(own);
        vigil.explored().look();
        return vigil.explored().enemyHeart(home);
    }

    /** The Dungeon Hearts of the other keepers that the keeper sees, with their health or how decayed they look */
    private static void enemyHearts(WorldSource w, Vigil vigil, Map<String, Object> into) {
        List<Object> hearts = new ArrayList<>();
        for (EntityId object : w.entityData().findEntities(null, ObjectComponent.class).stream()
                .sorted(Comparator.comparingLong(EntityId::getId)).toList()) {
            Point tile = Attacks.isHeart(w, object) && Vigil.enemy(w.ownerOf(object)) ? w.tileOf(object) : null;
            if (tile == null || !vigil.sees(tile)) {
                continue;
            }
            Map<String, Object> heart = new LinkedHashMap<>();
            heart.put("owner", w.ownerOf(object));
            heart.put("tile", List.of(tile.x, tile.y));
            Map<String, Object> health = new LinkedHashMap<>();
            Attacks.health(w, object, health);
            heart.putAll(health.containsKey("looks") ? health : Map.of("health", health.get("health") + "/" + health.get("maxHealth")));
            hearts.add(heart);
        }
        if (!hearts.isEmpty()) {
            into.put("enemyHearts", hearts);
        }
    }

    /** What the game adds to the mana and takes from it each game second, as the HUD shows it */
    private static void manaPerSecond(PlayerMana mana, Map<String, Object> into) {
        Map<String, Object> rate = new LinkedHashMap<>();
        if (mana.manaGain != 0) {
            rate.put("income", mana.manaGain);
        }
        if (mana.manaLoose != 0) {
            rate.put("expense", mana.manaLoose);
        }
        if (!rate.isEmpty()) {
            into.put("manaPerSecond", rate);
        }
    }

    private static void payDay(WorldSource w, Map<String, Object> into) {
        for (EntityId entity : w.entityData().findEntities(null, Owner.class, PayDayClock.class)) {
            PayDayClock clock = w.entityData().getComponent(entity, PayDayClock.class);
            if (w.ownerOf(entity) == LevelWorld.KEEPER && (clock.timeLeft > 0 || clock.cost > 0)) {
                Map<String, Object> payDay = new LinkedHashMap<>();
                if (clock.timeLeft > 0) {
                    payDay.put("in", clock.timeLeft);
                }
                payDay.put("cost", clock.cost);
                into.put("payDay", payDay);
                return;
            }
        }
    }

    /** The counts of one type of the keeper's creatures */
    private static final class Kind {

        int n;
        final Map<Integer, Integer> levels = new TreeMap<>();
        final Map<String, Integer> doing = new TreeMap<>();
    }

    /** The sums of one side */
    static final class Strength {

        int n;
        int health;
        int damage;
        int levels;

        void add(WorldSource w, EntityId id) {
            Health h = w.entityData().getComponent(id, Health.class);
            CreatureMeleeAttack attack = w.entityData().getComponent(id, CreatureMeleeAttack.class);
            CreatureExperience experience = w.entityData().getComponent(id, CreatureExperience.class);
            n++;
            health += h == null ? 0 : h.health;
            damage += attack == null ? 0 : attack.damage;
            levels += experience == null ? 1 : experience.level;
        }

        Map<String, Object> describe() {
            Map<String, Object> result = new LinkedHashMap<>();
            result.put("n", n);
            result.put("health", health);
            result.put("meleeDamage", damage);
            result.put("levels", levels);
            return result;
        }
    }

    private static void creatures(WorldSource w, Vigil vigil, Map<String, Object> result) {
        Map<String, Kind> fighters = new TreeMap<>();
        Map<String, Kind> imps = new TreeMap<>();
        Map<String, Integer> near = new TreeMap<>();
        Map<String, Integer> captured = new TreeMap<>();
        int elsewhere = 0;
        Strength ours = new Strength();
        Strength enemies = new Strength();
        List<Point> land = ownLand(w);
        Map<String, Map<String, Integer>> moods = new LinkedHashMap<>();
        List.of("angry", "unhappy", "close").forEach(group -> moods.put(group, new LinkedHashMap<>()));
        for (EntityId id : w.creatures()) {
            CreatureComponent creature = w.entityData().getComponent(id, CreatureComponent.class);
            Creature type = w.level().getCreature(creature.creatureId);
            String name = type == null ? String.valueOf(creature.creatureId) : type.getName();
            short owner = w.ownerOf(id);
            if (!alive(w, id)) {
                continue;
            }
            if (owner == LevelWorld.KEEPER && heldByEnemy(w, id)) {
                captured.merge(name, 1, Integer::sum);
            } else if (owner == LevelWorld.KEEPER) {
                Kind kind = (creature.worker ? imps : fighters).computeIfAbsent(name, k -> new Kind());
                kind.n++;
                CreatureExperience experience = w.entityData().getComponent(id, CreatureExperience.class);
                kind.levels.merge(experience == null ? 1 : experience.level, 1, Integer::sum);
                String doing = doing(w, id);
                kind.doing.merge(doing, 1, Integer::sum);
                if (unhappy(w, id)) {
                    kind.doing.merge("unhappy", 1, Integer::sum);
                }
                count(Satisfaction.of(w, id), moods);
                if (Vigil.fighter(w, id) && !doing.equals("unconscious") && !doing.equals("captive")) {
                    ours.add(w, id);
                }
            } else if (Vigil.enemy(owner)) {
                Point tile = w.tileOf(id);
                if (tile == null || !vigil.sees(tile) || !Vigil.active(w, id)) {
                    continue;
                }
                if (land.stream().anyMatch(p -> Vigil.distance(p, tile) <= NEAR)) {
                    near.merge(name + " (p" + owner + ")", 1, Integer::sum);
                } else {
                    elsewhere++;
                }
                if (Vigil.fighter(w, id)) {
                    enemies.add(w, id);
                }
            }
        }
        putKinds(result, "creatures", fighters);
        if (!captured.isEmpty()) {
            result.put("captured", captured);
        }
        moods.values().removeIf(Map::isEmpty);
        if (!moods.isEmpty()) {
            result.put("satisfaction", moods);
        }
        putKinds(result, "imps", imps);
        int unreachable = imps.isEmpty() ? 0 : LevelTaskTools.unreachable(w, LevelWorld.KEEPER, MAX_TASKS);
        if (unreachable > 0) {
            result.put("unreachableTasks", unreachable);
        }
        Map<String, Object> seen = new LinkedHashMap<>();
        if (!near.isEmpty()) {
            seen.put("near", near);
        }
        if (elsewhere > 0) {
            seen.put("elsewhere", elsewhere);
        }
        if (!seen.isEmpty()) {
            result.put("enemies", seen);
        }
        Map<String, Object> strength = new LinkedHashMap<>();
        if (ours.n > 0) {
            strength.put("ourFighters", ours.describe());
        }
        if (enemies.n > 0) {
            strength.put("knownEnemies", enemies.describe());
        }
        if (!strength.isEmpty()) {
            result.put("strength", strength);
        }
    }

    /**
     * What a player would see at a glance and act on, the most urgent first and no more than {@value #MAX_TODO}: an
     * attack nobody answers, a banner that calls for nothing, angry creatures, a room without furniture, too few beds, no Portal, land that an enemy took, full Treasuries and unspent
     * mana with what they buy, idle imps, gold that lies unspent. Only what is true is said, read from the summary that is told with it
     *
     * @param result the summary so far
     * @param threats what is attacked now
     * @return the lines, empty when there is nothing to do
     */
    @SuppressWarnings("unchecked")
    static List<String> todo(WorldSource w, Vigil vigil, Keeper keeper, Map<String, Object> result, List<Vigil.Threat> threats) {
        List<String> todo = new ArrayList<>();
        Sight sight = Sight.of(w);
        int fighters = 0;
        for (Object kind : ((Map<String, Object>) result.getOrDefault("creatures", Map.of())).values()) {
            fighters += (Integer) ((Map<String, Object>) kind).get("n");
        }
        List<EntityId> guard = vigil.approach().fightersAtHome();
        String defence = defence(w, vigil, fighters, guard, threats);
        if (defence != null) {
            todo.add(defence);
        } else if (result.get("approaching") instanceof Map<?, ?> near && !"stronger".equals(near.get("home"))) {
            todo.add(Approach.text((Map<String, Object>) near) + ". " + (fighters == 0 ? "You have no fighter: keep mana for a spell on them, and get a Portal and a Lair."
                    : fighters > guard.size() ? "Bring the others home now (level_gather_fighters)."
                    : "Gather all you have near the Heart now (level_gather_fighters), cast spells, and keep the Heart in reach."));
        }
        KeeperActions.Banner banner = KeeperActions.callToArms(w);
        List<EntityId> heldBack = banner == null || vigil.push().on() ? List.of() : LevelReadTools.heldBack(w, banner);
        if (!heldBack.isEmpty()) {
            Point at = w.tileOf(heldBack.get(0));
            todo.add(heldBack.size() + " of your fighters have an enemy beside them near [" + at.x + ", " + at.y + "] and do not hit back: under Call to Arms"
                    + " nobody begins a fight farther than " + (int) LevelReadTools.fightDistance(w) + " tiles from the banner [" + banner.tile().x + ", " + banner.tile().y
                    + "]. Move it to them now (level_call_to_arms), and on when the enemies there lie.");
        }
        String fallen = fallen(w);
        if (fallen != null) {
            todo.add(fallen);
        }
        if (heldBack.isEmpty() && banner != null && !vigil.push().on() && banner.tile() != null && enemiesWithin(w, vigil, banner.tile(), Vigil.PLACE_RADIUS).isEmpty()) {
            todo.add("Call to Arms stands at [" + banner.tile().x + ", " + banner.tile().y + "] with no enemy in sight of it and costs mana every"
                    + " second: move it to the enemy or take it down (level_cancel_call_to_arms).");
        }
        Map<String, Map<String, Integer>> moods = (Map<String, Map<String, Integer>>) result.getOrDefault("satisfaction", Map.of());
        int angry = moods.getOrDefault("angry", Map.of()).getOrDefault("n", 0);
        int unhappy = moods.getOrDefault("unhappy", Map.of()).getOrDefault("n", 0);
        if (angry + unhappy > 0) {
            Map<String, Integer> reasons = new TreeMap<>();
            for (String group : List.of("angry", "unhappy")) {
                moods.getOrDefault(group, Map.of()).forEach((reason, n) -> {
                    if (!reason.equals("n")) {
                        reasons.merge(reason, n, Integer::sum);
                    }
                });
            }
            todo.add((angry > 0 ? angry + " angry" : "") + (angry > 0 && unhappy > 0 ? " and " : "") + (unhappy > 0 ? unhappy + " unhappy" : "")
                    + " creatures" + (reasons.isEmpty() ? "" : ", reasons " + reasons) + ": an angry creature leaves or turns on you. Fix the reason"
                    + " (hunger: Hatchery, lair: Lair tiles, pay: gold at pay day, work: its job room).");
        }
        List<String> empty = JobRooms.empty(w);
        if (!empty.isEmpty()) {
            todo.add(empty.get(0));
        }
        String beds = beds(w, vigil);
        if (beds != null) {
            todo.add(beds);
        }
        Map<String, Object> search = (Map<String, Object>) result.get("portalSearch");
        String portal = search == null ? null : portal(search);
        if (portal != null) {
            todo.add(portal);
        }
        String attack = defence != null ? null : attack(w, vigil);
        if (attack != null) {
            todo.add(attack);
        }
        int gold = (Integer) result.get("gold");
        int capacity = (Integer) result.get("goldCapacity");
        List<Point> taken = vigil.explored().taken(TAKEN_SECONDS);
        if (taken.size() >= TAKEN && vigil.explored().nearestOwn(taken.get(0)) instanceof Point beside) {
            todo.add("The enemy has claimed " + taken.size() + " tiles of your land, the last at [" + taken.get(0).x + ", " + taken.get(0).y
                    + "]: you can drop nobody there now. Imps take it back when nobody chases them, so drop two or three fighters and some imps on your own"
                    + " land beside it, at [" + beside.x + ", " + beside.y + "]. " + bannerThere(w));
        }
        String room = BuildPlan.room(w, vigil, fighters, gold);
        if (room != null) {
            todo.add(room);
        }
        String vein = gold >= HOARD ? null : BuildPlan.gold(w, vigil);
        if (vein != null) {
            todo.add(vein);
        }
        int mana = w.mana(LevelWorld.KEEPER);
        int maxMana = w.playerMana(LevelWorld.KEEPER).maxMana;
        boolean manaFull = maxMana > 0 && mana >= maxMana;
        boolean goldFull = capacity > 0 && gold >= capacity;
        boolean hoard = goldFull || gold >= HOARD;
        if (hoard || manaFull || mana >= UNSPENT_MANA) {
            String unspent = unspent(w, vigil, gold, goldFull, mana, manaFull, room != null || vigil.rooms().size() > 0);
            if (!unspent.isEmpty()) {
                todo.add(unspent);
            }
        }
        int idle = 0;
        for (Object kind : ((Map<String, Object>) result.getOrDefault("imps", Map.of())).values()) {
            idle += (Integer) ((Map<String, Object>) kind).getOrDefault("idle", 0);
        }
        int unreachable = (Integer) result.getOrDefault("unreachableTasks", 0);
        if (idle >= IDLE_IMPS && unreachable > 0) {
            todo.add(idle + " imps are idle and " + unreachable + " of your orders can't be reached by them: tag tiles that touch your dug out"
                    + " ground (level_can_dig says which), or untag the ones behind rock.");
        } else if (idle >= IDLE_IMPS && w.taskManager().getTasks(LevelWorld.KEEPER).stream()
                .noneMatch(task -> task.getTaskLocation() == null || sight.tile(task.getTaskLocation()))) {
            todo.add(idle + " imps are idle and nothing is ordered: tag gold or new ground (level_tag_tiles), or build a room.");
        }
        Map<String, Object> call = w.time() < CALL_TO_ARMS_SECONDS ? null : LevelActionTools.callToArmsState(w);
        if (call != null && Boolean.FALSE.equals(call.get("have")) && (Integer) call.get("researchers") == 0) {
            todo.add("Nobody researches, so Call to Arms does not come, the spell that sends the whole army to the enemy Heart and keeps it there: "
                    + (call.containsKey("researcherMinutes") ? "about " + call.get("researcherMinutes") + " minutes of one researcher are missing. " : "")
                    + JobRooms.researchHint(w));
        }
        if (gold >= UNSPENT_GOLD && !hoard && room == null && vigil.rooms().size() == 0) {
            todo.add(gold + " gold lies unspent: gold in the Treasury does nothing." + purchases(w, vigil, gold));
        }
        if (guard.isEmpty() && fighters >= 3) {
            todo.add("None of your " + fighters + " fighters is at home: leave two or more near the Heart when you attack (guard in level_gather_fighters).");
        }
        Vigil.Threat away = defence != null ? null : threats.stream().filter(t -> t.what() != Vigil.What.LAND && !vigil.home(t)).findFirst().orElse(null);
        if (away != null) {
            todo.add(attacked(away) + ", away from your rooms: send fighters, or untag"
                    + " the tiles there so that the imps stay away. Imps do not fight.");
        }
        return todo.subList(0, Math.min(MAX_TODO, todo.size()));
    }

    private static String bannerThere(WorldSource w) {
        KeeperSpell banner = SpellWatch.own(w).stream().filter(s -> s.getKeeperSpellId() == KeeperActions.CALL_TO_ARMS_SPELL_ID).findFirst().orElse(null);
        return banner == null ? "Untag what lies behind it until it is yours again." : "Or call the army there with level_call_to_arms, the banner stands on any land.";
    }

    /**
     * That the Lair is too small for the creatures that still come: the Portal lets nobody in while one has no bed
     *
     * @return {@code null} when there are beds enough, the keeper has no Portal or its Portals bring no more
     */
    static String beds(WorldSource w, Vigil vigil) {
        Room lair = KeeperActions.availableRooms(w).stream().filter(room -> room.getName().equals("Lair")).findFirst().orElse(null);
        Map<String, Object> portal = LevelReadTools.portal(w);
        int come = (Integer) portal.get("capacity") - (Integer) portal.get("attracted");
        int free = PortalCreatureChoice.getFreeLairSpace(w.game().getPlayerController(LevelWorld.KEEPER), w.game().getGameWorldController().getCreaturesController());
        if (lair == null || (Integer) portal.get("attracted") == 0 || come <= 0 || free + vigil.rooms().ordered("Lair") >= Math.min(FREE_BEDS, come)) {
            return null;
        }
        List<Integer> floor = FloorPlan.free(w, vigil, LAIR_SIZES);
        return (free < 0 ? -free + " of your creatures " + (free == -1 ? "has" : "have") + " no bed, and nobody comes through the Portal while that is so"
                : (free == 0 ? "No bed is" : "Only " + free + (free == 1 ? " bed is" : " beds are")) + " free, and the Portal stops when one creature has none")
                + " (" + come + " more can come): build more Lair now, 2 x 3 tiles or more, " + lair.getCost() + " gold a tile"
                + (floor != null ? ": level_build_room type=Lair x1=" + floor.get(0) + " y1=" + floor.get(1) + " x2=" + floor.get(2) + " y2=" + floor.get(3) + " (the floor is there)."
                : BuildPlan.order(vigil, lair, 4, 3) instanceof String order ? ": " + order : ". It can lie anywhere.");
    }

    /** What the gold would buy now that makes the keeper stronger, whatever stands already: nine tiles have furniture */
    private static String purchases(WorldSource w, Vigil vigil, int gold) {
        Map<String, Integer> costs = new LinkedHashMap<>();
        KeeperActions.availableRooms(w).forEach(room -> costs.put(room.getName(), room.getCost()));
        List<String> buy = new ArrayList<>();
        for (String room : List.of("Treasury", "Training Room", "Library", "Lair")) {
            int cost = costs.getOrDefault(room, 0) * 9;
            if (cost > 0 && cost <= gold) {
                buy.add("a " + room + " of 3 x 3 costs " + cost + (room.equals("Treasury") ? " and holds "
                        + 9 * (int) w.game().getLevelVariable(Variable.MiscVariable.MiscType.MAX_GOLD_PER_TREASURY_TILE) + " more" : ""));
            }
        }
        List<Integer> floor = FloorPlan.free(w, vigil);
        return buy.isEmpty() ? " Spend it (level_available)." : " Spend it now: " + String.join(", ", buy)
                + (floor == null ? "." : ". Free floor for it: " + floor + ".");
    }

    /** What lies about unused, and what it would buy now */
    private static String unspent(WorldSource w, Vigil vigil, int gold, boolean goldFull, int mana, boolean manaFull, boolean planned) {
        List<String> parts = new ArrayList<>();
        if (goldFull && vigil.tellGoldFull()) {
            int minutes = vigil.goldFullFor() / 60;
            parts.add("Your Treasuries are full (" + gold + " gold" + (minutes > 0 ? ", for " + minutes + " minutes now" : "")
                    + "): what is dug now stays on the floor and the imps stand idle with it." + (planned ? "" : purchases(w, vigil, gold)));
        } else if (!goldFull && gold >= HOARD && !planned) {
            parts.add(gold + " gold lies unspent, it wins nothing in the Treasury." + purchases(w, vigil, gold));
        }
        if (manaFull || mana >= UNSPENT_MANA) {
            String best = bestSpell(w, vigil, mana);
            if (best != null) {
                parts.add((manaFull ? "Mana is at its maximum (" + mana + "), what comes in now is lost" : mana + " mana lies unspent") + ". Best use now: " + best);
            }
        }
        return String.join(" ", parts);
    }

    /** A spell that the keeper has, can pay and may cast now with this much left after it, {@code null} if not */
    private static KeeperSpell castable(WorldSource w, String name, int mana, int left) {
        return SpellWatch.own(w).stream().filter(s -> s.getName().equalsIgnoreCase(name) && SpellWatch.rechargeLeft(w, s) <= 0
                && KeeperActions.castCost(w, s.getKeeperSpellId()) + left <= mana).findFirst().orElse(null);
    }

    private static String priced(WorldSource w, KeeperSpell spell) {
        return spell.getName() + " (" + KeeperActions.castCost(w, spell.getKeeperSpellId()) + ")";
    }

    /** What the mana does the most good for now, one spell with its price and place; {@code null} when nothing is worth it */
    static String bestSpell(WorldSource w, Vigil vigil, int mana) {
        EntityId own = Attacks.heartOf(w, LevelWorld.KEEPER);
        Point home = own == null ? null : w.tileOf(own);
        if (home == null) {
            return null;
        }
        Point enemy = enemyHeart(w, vigil);
        EntityId fighter = w.creatures().stream().filter(id -> w.ownerOf(id) == LevelWorld.KEEPER && Vigil.active(w, id) && Vigil.fighter(w, id)).findFirst().orElse(null);
        Push.Front front = enemy == null || fighter == null ? null : vigil.push().front(enemy, fighter);
        KeeperSpell banner = SpellWatch.own(w).stream().filter(s -> s.getKeeperSpellId() == KeeperActions.CALL_TO_ARMS_SPELL_ID
                && KeeperActions.castCost(w, s.getKeeperSpellId()) + UNSPENT_MANA <= mana).findFirst().orElse(null);
        if (banner != null && front != null && front.steps() >= 0 && KeeperActions.callToArms(w) == null && fit(w).size() >= ATTACKERS) {
            return priced(w, banner) + " to lead the army to the enemy Dungeon Heart [" + enemy.x + ", " + enemy.y + "], with level_push, which sets the banner from fight to fight, "
                    + banner.getManaDrain() + " mana a second. Do not set it straight at the Heart while there are enemies on the way: nobody begins a fight farther than "
                    + (int) LevelReadTools.fightDistance(w) + " tiles from it, they walk past and are killed.";
        }
        KeeperSpell bolt = castable(w, "Thunderbolt", mana, 0);
        EntityId target = bolt == null ? null : w.creatures().stream().filter(id -> Vigil.enemy(w.ownerOf(id)) && w.tileOf(id) != null && vigil.sees(w.tileOf(id))
                && Vigil.active(w, id) && Vigil.fighter(w, id) && w.map().getMapData().getTile(w.tileOf(id)).getOwnerId() == LevelWorld.KEEPER)
                .max(Comparator.comparingInt(id -> w.entityData().getComponent(id, Health.class).health)).orElse(null);
        if (target != null) {
            Point at = w.tileOf(target);
            return priced(w, bolt) + " on the enemies on your own land, the strongest is id " + target.getId() + " at [" + at.x + ", " + at.y + "].";
        }
        KeeperSpell sight = castable(w, "Sight Of Evil", mana, 0);

        // Without fog the map tools show where it is
        Point dark = enemy != null || sight == null || !Sight.fog() || !hasEnemyHeart(w) ? null : guess(w, vigil, home);
        if (dark != null) {
            return priced(w, sight) + " at [" + dark.x + ", " + dark.y + "]: you do not know yet where the enemy Dungeon Heart is, and on a map that"
                    + " is laid out alike for both it lies there.";
        }
        KeeperSpell reaper = castable(w, "Summon Horny", mana, REAPER_MANA);
        if (reaper != null && front != null && front.steps() >= 0) {
            return priced(w, reaper) + " at [" + front.tile().x + ", " + front.tile().y + "], " + front.steps() + " open steps from the enemy Dungeon Heart: "
                    + ReaperWatch.stay(reaper, mana - KeeperActions.castCost(w, reaper.getKeeperSpellId()));
        }
        KeeperSpell imp = castable(w, "Create Imp", mana, WORTH_MANA);
        int imps = w.game().getPlayerController(LevelWorld.KEEPER).getCreatureControl().getImpCount();
        long idle = w.creatures().stream().filter(id -> w.ownerOf(id) == LevelWorld.KEEPER && Vigil.active(w, id) && !Vigil.fighter(w, id) && doing(w, id).equals("idle")).count();
        if (imp != null && imps < MANY_IMPS && idle < IDLE_IMPS) {
            return priced(w, imp) + (front == null ? ", near what is to be dug: you have " + imps + " imps and each one more digs, claims and carries."
                    : vigil.push().on() ? ": the push makes them at its front by itself, or cast more at [" + front.tile().x + ", " + front.tile().y + "]."
                    : " at your foremost tile [" + front.tile().x + ", " + front.tile().y + "]: they claim on towards the enemy Dungeon Heart, and fighters can only be dropped on claimed land.");
        }
        return null;
    }

    /** Whether another keeper has a Dungeon Heart at all, on many levels only heroes are there: the one thing told of what is not seen */
    private static boolean hasEnemyHeart(WorldSource w) {
        return w.map().getRoomControllers().stream().anyMatch(room -> room.isDungeonHeart() && !room.getRoomInstance().isDestroyed()
                && Vigil.enemy(room.getRoomInstance().getOwnerId()));
    }

    /**
     * Where a player looks first for the enemy: opposite its own Heart, as most maps for several keepers are laid out
     * alike for all. Only the size of the map and the own place go into it. {@code null} when it has all been seen
     */
    private static Point guess(WorldSource w, Vigil vigil, Point home) {
        int x = w.width() - 1 - home.x;
        int y = w.height() - 1 - home.y;
        for (Point p : List.of(new Point(x, y), new Point(x, home.y), new Point(home.x, y))) {
            if (Vigil.distance(p, home) > NEAR * 2 && !vigil.explored().seen(p.x, p.y)) {
                return p;
            }
        }
        return null;
    }

    /** The keeper's fighters that are healthy enough for an attack */
    private static List<EntityId> fit(WorldSource w) {
        return w.creatures().stream().filter(id -> w.ownerOf(id) == LevelWorld.KEEPER && Vigil.active(w, id) && Vigil.fighter(w, id)
                && w.entityData().getComponent(id, Health.class).health * 100L > (long) w.entityData().getComponent(id, Health.class).maxHealth
                * LevelActionTools.DEFAULT_MIN_HEALTH).toList();
    }

    /** That it is time to attack, or too early to break through to the enemy, {@code null} for neither */
    private static String attack(WorldSource w, Vigil vigil) {
        if (vigil.push().on() || KeeperActions.callToArms(w) != null) {
            return null;
        }
        List<EntityId> fit = fit(w);
        if (fit.size() < ATTACKERS) {
            Point through = breakThrough(w, vigil);
            return through == null ? null : "Your tunnel is about to open to the enemy's land at [" + through.x + ", " + through.y + "] and you have " + fit.size()
                    + " fit fighters: their whole army comes through it. Untag the last two tiles until you have " + ATTACKERS + " that are trained, then dig the last stretch three tiles wide.";
        }
        Point enemy = enemyHeart(w, vigil);
        Push.Front front = enemy == null ? null : vigil.push().front(enemy, fit.get(0));
        if (front == null) {
            return null;
        }
        List<EntityId> seen = w.creatures().stream().filter(id -> Vigil.enemy(w.ownerOf(id)) && w.tileOf(id) != null && vigil.sees(w.tileOf(id))
                && Vigil.active(w, id) && Vigil.fighter(w, id)).toList();
        String verdict = seen.isEmpty() ? "" : LevelAdviceTools.verdict(vigil.approach().strength(fit), vigil.approach().strength(seen), true);
        if (verdict.equals("weaker") && w.time() < LATE_SECONDS) {
            return null;
        }
        List<List<Integer>> tags = front.steps() < 0 ? LevelPathTools.tags(w, vigil, enemy) : List.of();
        return "You have " + fit.size() + " fit fighters and know the enemy Dungeon Heart at [" + enemy.x + ", " + enemy.y + "]"
                + (front.steps() < 0 && tags.isEmpty() ? ", but no way there that can be dug: level_dig_path to it says what lies between (water and lava need a bridge)."
                : front.steps() < 0 ? ", but no open way there: tag " + tags + " (level_tag_tiles), then attack with level_push."
                : ", " + front.steps() + " open steps from your land: attack it now with level_push (guard=2), one order that keeps the whole group at the front.");
    }

    /**
     * That a tag leads to the enemy's land while the keeper has too few fighters for what comes through
     *
     * @param rect the rectangle of the tag
     * @return {@code null} when no land of the enemy that the keeper sees is near it, or there are fighters enough
     */
    static String opensToEnemy(WorldSource w, Vigil vigil, List<Integer> rect) {
        int fit = fit(w).size();
        if (fit >= HOLD_FIGHTERS) {
            return null;
        }
        Point enemy = null;
        int nearest = OPEN_NEAR + 1;
        for (int y = Math.max(0, rect.get(1) - OPEN_NEAR); y <= Math.min(w.height() - 1, rect.get(3) + OPEN_NEAR); y++) {
            for (int x = Math.max(0, rect.get(0) - OPEN_NEAR); x <= Math.min(w.width() - 1, rect.get(2) + OPEN_NEAR); x++) {
                Point p = new Point(x, y);
                int away = Math.max(Math.max(rect.get(0) - x, x - rect.get(2)), Math.max(rect.get(1) - y, y - rect.get(3)));
                if (away < nearest && enemyFloor(w, vigil, p)) {
                    enemy = p;
                    nearest = away;
                }
            }
        }
        return enemy == null ? null : "this leads to the enemy's land at [" + enemy.x + ", " + enemy.y + "], " + Math.max(1, nearest) + " tiles from it, and you have " + fit
                + " fit fighters: what you open lets their army in, and it comes for your Heart. Untag it (tag: false) and dig there when " + HOLD_FIGHTERS
                + " fighters stand at home";
    }

    /** Whether a tile is floor of an enemy that the keeper sees. The ruin of a fallen Dungeon Heart keeps its owner, but nobody comes out of it */
    private static boolean enemyFloor(WorldSource w, Vigil vigil, Point p) {
        IRoomController room = w.map().getRoomControllerByCoordinates(p);
        return Vigil.enemy(w.map().getMapData().getTile(p).getOwnerId()) && vigil.sees(p) && !w.map().isSolid(p) && (room == null || !room.isDestroyed());
    }

    /** A tagged tile next to the enemy's land */
    private static Point breakThrough(WorldSource w, Vigil vigil) {
        for (int y = 1; y < w.height() - 1; y++) {
            for (int x = 1; x < w.width() - 1; x++) {
                Point p = new Point(x, y);
                if (!enemyFloor(w, vigil, p)) {
                    continue;
                }
                for (int[] way : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                    for (int i = 1; i <= 2; i++) {
                        Point q = new Point(x + way[0] * i, y + way[1] * i);
                        if (q.x > 0 && q.y > 0 && q.x < w.width() && q.y < w.height()
                                && (vigil.sees(q) ? w.map().isSolid(q) && w.map().getMapData().getTile(q).isSelected(LevelWorld.KEEPER) : vigil.taggedBlind(q))) {
                            return q;
                        }
                    }
                }
            }
        }
        return null;
    }

    /** The keeper's fighters that lie knocked out, and how the imps save them, {@code null} when none does */
    private static String fallen(WorldSource w) {
        List<EntityId> down = w.creatures().stream().filter(id -> w.ownerOf(id) == LevelWorld.KEEPER && w.tileOf(id) != null
                && w.entityData().getComponent(id, Unconscious.class) != null && w.entityData().getComponent(id, Death.class) == null
                && w.entityData().getComponent(id, CreatureImprisoned.class) == null && Vigil.fighter(w, id)).toList();
        if (down.isEmpty()) {
            return null;
        }
        double most = w.game().getLevelVariable(Variable.MiscVariable.MiscType.CREATURE_DYING_STATE_DURATION_SECONDS);
        long left = Math.round(Math.max(0, down.stream().mapToDouble(id -> most - (w.time() - w.entityData().getComponent(id, Unconscious.class).startTime)).min().orElse(0)));
        List<EntityId> onLand = down.stream().filter(id -> w.map().getMapData().getTile(w.tileOf(id)).getOwnerId() == LevelWorld.KEEPER).toList();
        Point at = w.tileOf((onLand.isEmpty() ? down : onLand).get(0));
        return down.size() + (down.size() == 1 ? " of your fighters lies" : " of your fighters lie") + " knocked out, the first at [" + at.x + ", " + at.y + "]: it dies in "
                + left + " seconds. The hand can't lift them. Imps carry those on your own land (" + onLand.size() + ") to their lairs"
                + (onLand.isEmpty() ? ": the land under them must be claimed first, drop imps beside it once no enemy is there." : ": drop two imps beside them once no enemy is there.");
    }

    /**
     * What to do about an attack at home: nothing when the fighters that fight there are a match for the attackers.
     * Fighters that fight elsewhere, at the enemy's Heart, say, do not count
     */
    private static String defence(WorldSource w, Vigil vigil, int fighters, List<EntityId> guard, List<Vigil.Threat> threats) {
        List<Vigil.Threat> home = threats.stream().filter(vigil::home).toList();
        List<EntityId> attackers = home.stream().flatMap(t -> t.attackers().stream()).distinct().filter(id -> vigil.sees(w.tileOf(id))).toList();
        if (home.isEmpty()) {
            return null;
        }
        List<EntityId> fighting = guard.stream().filter(id -> doing(w, id).equals("fighting") || !doing(w, id).equals("fleeing") && !asleep(w, id)
                && attackers.stream().anyMatch(enemy -> Vigil.distance(w.tileOf(enemy), w.tileOf(id)) <= ENGAGED)).toList();
        String verdict = LevelAdviceTools.verdict(vigil.approach().strength(fighting), vigil.approach().strength(attackers), true);
        if (!fighting.isEmpty() && !verdict.equals("weaker")) {
            return null;
        }
        Vigil.Threat first = home.get(0);
        String who = String.join(", ", vigil.approach().types(attackers).entrySet().stream().map(e -> e.getKey() + " " + e.getValue()).toList());
        String attack = attacked(first) + (who.isEmpty() ? "" : " by " + who);
        if (fighters == 0) {
            return attack + ", and you have no fighter: cast a spell on them (level_available), and take the imps away from there.";
        }
        return attack + ", and " + (guard.isEmpty() ? "none of your " + fighters + " fighters is at home"
                : fighting.isEmpty() ? "none of your " + guard.size() + " fighters at home fights"
                : "the " + fighting.size() + " that fight there are weaker") + (attackers.isEmpty() || attackers.stream().anyMatch(id -> Vigil.fighter(w, id))
                ? ": drop all you have on the attackers (level_gather_fighters with that tile) or cast a spell on them."
                : ": they are only imps, one or two fighters dropped there (level_pick_up, level_drop) drive them off.");
    }

    private static boolean asleep(WorldSource w, EntityId id) {
        CreatureAi ai = w.entityData().getComponent(id, CreatureAi.class);
        return ai != null && (ai.getCreatureState() == CreatureState.SLEEPING || ai.getCreatureState() == CreatureState.RECUPERATING);
    }

    /** The next step to a Portal: to one that is seen, or for a keeper without any where to look for one */
    @SuppressWarnings("unchecked")
    private static String portal(Map<String, Object> search) {
        int yours = (Integer) search.get("yours");
        if (search.get("mirrored") instanceof List<?> mirrored) {
            Map<String, Object> place = (Map<String, Object>) mirrored.get(0);
            String tags = String.join(", ", ((List<?>) place.get("tag")).stream().map(Object::toString).toList());
            return (yours == 1 ? "One Portal is too few for an army: the more it has brought the longer the next one takes, the tenth creature comes after 9 minutes. A second"
                    + " doubles what comes, whatever else you build" : "Two Portals bring 20 creatures at most, a third brings more and sooner")
                    + ". None is in sight near you, but many maps are laid out alike on both sides: one may lie at " + place.get("tile") + ", the mirror image of one you know, "
                    + place.get("distance") + " tiles from your Heart. Tag " + tags + " (level_tag_tiles) and drop two imps at its beginning.";
        }
        if (search.get("seen") instanceof List<?> seen) {
            Map<String, Object> nearest = (Map<String, Object>) seen.get(0);
            if (search.containsKey("wayOrdered") && !search.containsKey("tunnels")) {
                return null;
            }
            return (yours == 0 ? "You have no Portal and no creature comes without one" : "One more Portal brings creatures faster and raises their limit")
                    + ": there is an unclaimed one at " + nearest.get("tile") + ", " + nearest.get("distance") + " tiles from your Heart. Tag a way to it"
                    + " (level_dig_path), your imps claim it." + (search.get("tunnels") instanceof List<?> tunnels && !tunnels.isEmpty() && (Integer) search.getOrDefault("ordered", 0) < ENOUGH_ORDERS
                    ? " It is far and others may be faster: search near your Heart too, tag " + tags(tunnels) + "." : "");
        }
        if (yours > 0) {
            return null;
        }
        String none = "You have no Portal and no creature comes without one";
        String sight = search.containsKey("sightOfEvil") ? " Sight of Evil at " + search.get("sightOfEvil") + " shows the most of what is left." : "";
        if (search.containsKey("searched")) {
            return none + ", and all the ground that your imps can dig to is searched." + (sight.isEmpty()
                    ? " What is left lies behind water, lava or rock: look at level_map for a way round or a bridge." : sight);
        }
        int ordered = (Integer) search.getOrDefault("ordered", 0);
        int far = (Integer) search.getOrDefault("far", 0);
        if (!(search.get("tunnels") instanceof List<?> tunnels) || tunnels.isEmpty() || far == 0 && ordered >= ENOUGH_ORDERS) {
            // The imps are at it
            return sight.isEmpty() ? null : none + "." + sight;
        }
        return none + (far > 0 ? ": " + far + " of your dig orders lead far away while ground near your Heart is not searched. Untag them, and tag " : ": search the ground near your Heart, tag ")
                + tags(tunnels) + " (level_tag_tiles), and the next ones named here until a Portal shows: these leave no place for one between them." + sight;
    }

    private static String tags(List<?> tunnels) {
        return String.join(", ", tunnels.stream().map(t -> ((Map<?, ?>) t).get("tag").toString()).toList());
    }

    /** {@code Your Imp is attacked at [20, 14]} */
    private static String attacked(Vigil.Threat t) {
        return (switch (t.what()) {
            case HEART -> "Your Dungeon Heart is attacked";
            case LAND -> "Enemies stand on your land";
            default -> "Your " + t.name().replaceFirst("^(creature|room) ", "") + " is attacked";
        }) + " at [" + t.tile().x + ", " + t.tile().y + "]";
    }

    /** Counts a fighter that is not content, by its state and by each reason that put it there */
    private static void count(Satisfaction satisfaction, Map<String, Map<String, Integer>> into) {
        if (satisfaction == null || satisfaction.content()) {
            return;
        }
        Map<String, Integer> group = into.get(satisfaction.close() ? "close" : satisfaction.word());
        group.merge("n", 1, Integer::sum);
        int from = satisfaction.close() ? Satisfaction.CLOSE_PERCENT : 100;
        satisfaction.anger().forEach((reason, percent) -> {
            if (percent >= from) {
                group.merge(reason, 1, Integer::sum);
            }
        });
    }

    /**
     * The enemies the keeper sees within {@code distance} tiles of a place, as level_summary counts enemies, by type
     * and owner: {@code {type, owner, count, distance}} with the distance of the nearest. Read inside the source's read
     */
    static List<Map<String, Object>> enemiesWithin(WorldSource w, Vigil vigil, Point place, int distance) {
        Map<String, Map<String, Object>> found = new TreeMap<>();
        for (EntityId id : w.creatures()) {
            short owner = w.ownerOf(id);
            Point tile = w.tileOf(id);
            if (!Vigil.enemy(owner) || tile == null || Vigil.distance(tile, place) > distance || !vigil.sees(tile)
                    || !Vigil.active(w, id)) {
                continue;
            }
            Creature type = w.level().getCreature(w.entityData().getComponent(id, CreatureComponent.class).creatureId);
            String name = type == null ? "unknown" : type.getName();
            Map<String, Object> entry = found.computeIfAbsent(name + " " + owner, k -> {
                Map<String, Object> result = new LinkedHashMap<>();
                result.put("type", name);
                result.put("owner", owner);
                result.put("count", 0);
                result.put("distance", Integer.MAX_VALUE);
                return result;
            });
            entry.put("count", (Integer) entry.get("count") + 1);
            entry.put("distance", Math.min((Integer) entry.get("distance"), Vigil.distance(tile, place)));
        }
        return List.copyOf(found.values());
    }

    private static void putKinds(Map<String, Object> result, String key, Map<String, Kind> kinds) {
        if (kinds.isEmpty()) {
            return;
        }
        Map<String, Object> all = new LinkedHashMap<>();
        kinds.forEach((name, kind) -> {
            Map<String, Object> entry = new LinkedHashMap<>();
            entry.put("n", kind.n);
            entry.put("levels", String.join(" ", kind.levels.entrySet().stream().map(e -> e.getKey() + "x" + e.getValue()).toList()));
            entry.putAll(kind.doing);
            all.put(name, entry);
        });
        result.put(key, all);
    }

    static List<Point> ownLand(WorldSource w) {
        List<Point> result = new ArrayList<>();
        for (int y = 0; y < w.height(); y++) {
            for (int x = 0; x < w.width(); x++) {
                if (w.map().getMapData().getTile(x, y).getOwnerId() == LevelWorld.KEEPER) {
                    result.add(new Point(x, y));
                }
            }
        }
        return result;
    }

    private static void rooms(WorldSource w, Map<String, Object> result) {
        Map<String, List<Integer>> rooms = new TreeMap<>();
        Map<String, int[]> use = new TreeMap<>();
        boolean prisonClosed = false;
        for (IRoomController room : w.map().getRoomControllers()) {
            List<Point> tiles = List.copyOf(room.getRoomInstance().getCoordinates());
            if (!room.getRoomInstance().isDestroyed() && !tiles.isEmpty()
                    && w.map().getMapData().getTile(tiles.get(0)).getOwnerId() == LevelWorld.KEEPER) {
                rooms.computeIfAbsent(room.getRoom().getName(), k -> new ArrayList<>()).add(tiles.size());
                for (AbstractRoomController.ObjectType type : AbstractRoomController.ObjectType.values()) {
                    if (room.hasObjectControl(type) && room.getObjectControl(type).getMaxCapacity() > 0) {
                        int[] sum = use.computeIfAbsent(room.getRoom().getName() + " " + type.name().toLowerCase(), k -> new int[2]);
                        // The game's Library only counts who stands in it, not who is on the way
                        sum[0] += type == AbstractRoomController.ObjectType.RESEARCHER ? JobRooms.researchers(w, room)
                                : room.getObjectControl(type).getCurrentCapacity();
                        sum[1] += room.getObjectControl(type).getMaxCapacity();
                    }
                }
                prisonClosed |= room instanceof PrisonController prison && !prison.isPrisonOpen();
            }
        }
        rooms.values().forEach(sizes -> sizes.sort(Comparator.reverseOrder()));
        if (!rooms.isEmpty()) {
            result.put("rooms", rooms);
        }
        if (!use.isEmpty()) {
            Map<String, String> room = new LinkedHashMap<>();
            use.forEach((name, sum) -> room.put(name, sum[0] + "/" + sum[1]));
            result.put("roomUse", room);
        }
        String workshop = JobRooms.workshopBlocked(w);
        if (workshop != null) {
            result.put("workshop", workshop);
        }
        if (prisonClosed) {
            result.put("prison", "closed: it takes no new prisoners");
        }
    }

    /**
     * In how many game seconds each of the keeper's Portals lets its next creature in, the soonest first: the wait
     * grows with every creature a Portal has brought (the level's pause plus the square of that number). A creature
     * only comes when one of the pool has what it needs, see level_portal_creatures
     */
    static List<Integer> nextCreatures(WorldSource w) {
        int pause = (int) w.game().getLevelVariable(Variable.MiscVariable.MiscType.ENTRANCE_GENERATION_SPEED_SECONDS);
        List<Integer> result = new ArrayList<>();
        for (IRoomController room : w.map().getRoomControllers()) {
            if (room instanceof ICreatureEntrance entrance && !room.isDungeonHeart() && !room.getRoomInstance().isDestroyed()
                    && room.getRoomInstance().getOwnerId() == LevelWorld.KEEPER) {
                double wait = CreatureSpawnSystem.getPortalCooldown(pause, entrance.getGeneratedCount());
                result.add((int) Math.max(0, Math.ceil(wait - (w.time() - entrance.getLastSpawnTime()))));
            }
        }
        result.sort(Comparator.naturalOrder());
        return result;
    }

    private static void events(WorldSource w, Vigil vigil, Map<String, Object> result) {
        List<LevelWorld.Event> events = w.events(vigil.summaryEvent, TOLD);
        vigil.summaryEvent = w.lastEvent();
        if (events.isEmpty()) {
            return;
        }
        int skipped = Math.max(0, events.size() - MAX_EVENTS);
        result.put("events", events.stream().skip(skipped).map(e -> {
            String text = e.text().length() > MAX_EVENT_TEXT ? e.text().substring(0, MAX_EVENT_TEXT - 1) + "…" : e.text();
            return text.startsWith(e.type()) ? text : e.type() + ": " + text;
        }).toList());
        if (skipped > 0) {
            result.put("more", skipped);
        }
    }
}
