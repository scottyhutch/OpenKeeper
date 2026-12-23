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
import java.io.IOException;
import java.io.PrintWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import toniarts.openkeeper.game.component.CreatureAi;
import toniarts.openkeeper.game.component.CreatureComponent;
import toniarts.openkeeper.game.component.Health;
import toniarts.openkeeper.game.component.MapTile;
import toniarts.openkeeper.game.component.Navigation;
import toniarts.openkeeper.game.component.ObjectComponent;
import toniarts.openkeeper.game.component.Owner;
import toniarts.openkeeper.game.data.Keeper;

/**
 * Writes down a run of a game as numbers per player, to compare runs with each other and with recordings of the
 * original game: {@code samples.csv} with the columns {@code tick,player,metric,value}, a sample every so many
 * ticks, and {@code events.csv} with {@code tick,player,event,id,detail}.
 * <p>
 * The metrics of a sample: {@code gold}, {@code mana}, {@code cr_total} and {@code cr_<creature id>} (creatures),
 * {@code tiles_owned} and {@code tile_<terrain id>} (tiles of the player), {@code heart_hp}, and counted from the
 * first tick that was recorded: {@code gold_in}, {@code gold_out}, {@code mana_in}, {@code mana_out} (the sums of
 * the rises and drops per tick), {@code arrivals}, {@code gone} and the creature ticks per state,
 * {@code st_<state>} for the creatures and {@code sti_<state>} for the imps. The events: {@code arrive},
 * {@code gone} and {@code owner_change} of a creature (id: the creature type), {@code gold_drop} and
 * {@code mana_drop} (detail: the amount) and {@code defeat} of a keeper.
 */
final class RunRecorder implements AutoCloseable {

    /** The Dungeon Heart object, the thing that is attacked */
    private static final short HEART_OBJECT_ID = 13;
    /** The creatures that are there in the first second are the level's, not arrivals */
    private static final int START_TICKS = 4;

    private record Creature(short owner, short type) {
    }

    private final WorldSource world;
    private final Path folder;
    private final PrintWriter samples;
    private final PrintWriter events;
    private final short impId;
    private final Map<Short, Map<String, Long>> counted = new TreeMap<>();
    private final Map<Short, Integer> lastGold = new HashMap<>();
    private final Map<Short, Integer> lastMana = new HashMap<>();
    private final Set<Short> defeated = new HashSet<>();
    private Map<EntityId, Creature> known;
    private long observed = -1;
    private long sampled = -1;
    private Map<Short, Map<String, Long>> lastSample;
    private long sampleRows;
    private long eventRows;

    /**
     * @param world the game
     * @param folder where the two files are written, made if it is not there. Files that are there are replaced
     * @throws IOException if the files can't be written
     */
    RunRecorder(WorldSource world, Path folder) throws IOException {
        this.world = world;
        this.folder = folder;
        Files.createDirectories(folder);
        samples = open(folder.resolve("samples.csv"), "tick,player,metric,value");
        events = open(folder.resolve("events.csv"), "tick,player,event,id,detail");
        impId = world.level().getImp().getCreatureId();
    }

    private static PrintWriter open(Path file, String header) throws IOException {
        PrintWriter writer = new PrintWriter(Files.newBufferedWriter(file, StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING));
        writer.println(header);
        return writer;
    }

    Path folder() {
        return folder;
    }

    long sampleRows() {
        return sampleRows;
    }

    long eventRows() {
        return eventRows;
    }

    private Map<String, Long> counted(short player) {
        return counted.computeIfAbsent(player, p -> new TreeMap<>());
    }

    private void event(long tick, short player, String event, long id, long detail) {
        events.printf(Locale.ROOT, "%d,%d,%s,%d,%d%n", tick, player, event, id, detail);
        eventRows++;
    }

    /**
     * Looks at the game at the current tick, once a tick: what came and went since the last look is written to the
     * events and counted
     */
    void observe() {
        long tick = world.ticks();
        if (tick <= observed) {
            return;
        }
        EntityData entityData = world.entityData();
        Map<EntityId, Creature> now = new HashMap<>();
        for (EntityId id : world.creatures()) {
            CreatureComponent creature = entityData.getComponent(id, CreatureComponent.class);
            Owner owner = entityData.getComponent(id, Owner.class);
            if (creature == null || owner == null) {
                continue;
            }
            now.put(id, new Creature(owner.ownerId, creature.creatureId));
            CreatureAi ai = entityData.getComponent(id, CreatureAi.class);
            String state = ai == null ? "NONE" : String.valueOf(ai.getCreatureState());
            // A creature that walks to its work is on its way, the original game has a state of its own for that
            if ("WORK".equals(state)) {
                Navigation navigation = entityData.getComponent(id, Navigation.class);
                if (navigation != null && !navigation.pursuingAttackTarget && navigation.navigationPath != null && !navigation.navigationPath.isEmpty()) {
                    state = "WORK_MOVING";
                }
            }
            counted(owner.ownerId).merge((creature.creatureId == impId ? "sti_" : "st_") + state, 1L, Long::sum);
        }
        if (known != null) {
            for (EntityId id : now.keySet().stream().sorted(Comparator.comparingLong(EntityId::getId)).toList()) {
                Creature creature = now.get(id);
                Creature before = known.get(id);
                if (before == null) {
                    if (tick > START_TICKS) {
                        counted(creature.owner).merge("arrivals", 1L, Long::sum);
                    }
                    event(tick, creature.owner, "arrive", creature.type, id.getId());
                } else if (before.owner != creature.owner) {
                    event(tick, creature.owner, "owner_change", creature.type, before.owner);
                }
            }
            known.entrySet().stream().filter(e -> !now.containsKey(e.getKey())).sorted(Map.Entry.comparingByKey(Comparator.comparingLong(EntityId::getId)))
                    .forEach(e -> {
                        counted(e.getValue().owner).merge("gone", 1L, Long::sum);
                        event(tick, e.getValue().owner, "gone", e.getValue().type, e.getKey().getId());
                    });
        }
        known = now;
        for (Map.Entry<Short, Keeper> entry : new TreeMap<>(world.game().getLevelInfo().getPlayers()).entrySet()) {
            short player = entry.getKey();
            int gold = world.gold(player);
            int mana = entry.getValue().getMana();
            Integer goldBefore = lastGold.put(player, gold);
            Integer manaBefore = lastMana.put(player, mana);
            if (goldBefore != null && gold != goldBefore) {
                counted(player).merge(gold > goldBefore ? "gold_in" : "gold_out", (long) Math.abs(gold - goldBefore), Long::sum);
                if (gold < goldBefore) {
                    event(tick, player, "gold_drop", 0, goldBefore - gold);
                }
            }
            if (manaBefore != null && mana != manaBefore) {
                counted(player).merge(mana > manaBefore ? "mana_in" : "mana_out", (long) Math.abs(mana - manaBefore), Long::sum);
                if (mana < manaBefore) {
                    event(tick, player, "mana_drop", 0, manaBefore - mana);
                }
            }
            if (entry.getValue().isDestroyed() && defeated.add(player)) {
                event(tick, player, "defeat", 0, 0);
            }
        }
        observed = tick;
    }

    /**
     * Writes a sample of the current tick
     *
     * @return the sample: the metrics of each player
     */
    Map<Short, Map<String, Long>> sample() {
        long tick = world.ticks();
        if (tick == sampled) {
            return lastSample;
        }
        EntityData entityData = world.entityData();
        Map<Short, Map<String, Long>> metrics = new TreeMap<>();
        for (Map.Entry<Short, Keeper> entry : world.game().getLevelInfo().getPlayers().entrySet()) {
            Map<String, Long> player = metrics.computeIfAbsent(entry.getKey(), p -> new TreeMap<>());
            player.put("gold", (long) world.gold(entry.getKey()));
            player.put("mana", (long) entry.getValue().getMana());
            player.put("cr_total", 0L);
            player.put("tiles_owned", 0L);
            for (String flow : new String[]{"gold_in", "gold_out", "mana_in", "mana_out"}) {
                player.put(flow, 0L);
            }
        }
        if (known != null) {
            for (Creature creature : known.values()) {
                Map<String, Long> player = metrics.computeIfAbsent(creature.owner, p -> new TreeMap<>());
                player.merge("cr_total", 1L, Long::sum);
                player.merge("cr_" + creature.type, 1L, Long::sum);
            }
        }
        for (EntityId id : entityData.findEntities(null, MapTile.class, Owner.class)) {
            short owner = entityData.getComponent(id, Owner.class).ownerId;
            if (owner != 0) {
                Map<String, Long> player = metrics.computeIfAbsent(owner, p -> new TreeMap<>());
                player.merge("tiles_owned", 1L, Long::sum);
                player.merge("tile_" + entityData.getComponent(id, MapTile.class).terrainId, 1L, Long::sum);
            }
        }
        for (EntityId id : entityData.findEntities(null, ObjectComponent.class, Owner.class, Health.class)) {
            if (entityData.getComponent(id, ObjectComponent.class).objectId == HEART_OBJECT_ID) {
                metrics.computeIfAbsent(entityData.getComponent(id, Owner.class).ownerId, p -> new TreeMap<>())
                        .put("heart_hp", (long) entityData.getComponent(id, Health.class).health);
            }
        }
        counted.forEach((player, values) -> metrics.computeIfAbsent(player, p -> new TreeMap<>()).putAll(values));
        metrics.forEach((player, values) -> values.forEach((metric, value) -> {
            samples.printf(Locale.ROOT, "%d,%d,%s,%d%n", tick, player, metric, value);
            sampleRows++;
        }));
        samples.flush();
        events.flush();
        sampled = tick;
        lastSample = metrics;
        return metrics;
    }

    @Override
    public void close() {
        samples.close();
        events.close();
    }
}
