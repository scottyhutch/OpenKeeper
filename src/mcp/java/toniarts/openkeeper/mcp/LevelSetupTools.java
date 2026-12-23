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

import com.jme3.math.Vector2f;
import com.simsilica.es.EntityId;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import toniarts.openkeeper.game.component.Health;
import toniarts.openkeeper.game.controller.ICreaturesController;
import toniarts.openkeeper.game.controller.LevelWorld;
import toniarts.openkeeper.game.data.Settings;
import toniarts.openkeeper.game.map.IMapTileController;
import toniarts.openkeeper.game.state.CheatState.CheatType;
import toniarts.openkeeper.game.state.session.SaveGame;
import toniarts.openkeeper.tools.convert.map.Creature;
import toniarts.openkeeper.tools.convert.map.Player;
import toniarts.openkeeper.tools.convert.map.Terrain;
import toniarts.openkeeper.utils.Point;
import toniarts.openkeeper.utils.Utils;

/**
 * Tools that set a headless level up for a test, past the rules of the game: a creature out of nothing, gold, mana
 * and health as given, everything unlocked, tiles dug and claimed at once, and the game's own save games. A server
 * only has them when it is started with the system property {@value #PROPERTY}, so that a game that is played has
 * no way around its rules.
 */
final class LevelSetupTools {

    /** The system property that gives the headless server these tools, {@code true} to have them */
    static final String PROPERTY = "mcpWorld.setupTools";
    private static final Map<String, CheatType> UNLOCKS = unlocks();

    private final LevelTools levels;

    private LevelSetupTools(LevelTools levels) {
        this.levels = levels;
    }

    private static Map<String, CheatType> unlocks() {
        Map<String, CheatType> unlocks = new LinkedHashMap<>();
        unlocks.put("rooms", CheatType.UNLOCK_ROOMS);
        unlocks.put("spells", CheatType.UNLOCK_SPELLS);
        unlocks.put("doors_traps", CheatType.UNLOCK_DOORS_TRAPS);
        return unlocks;
    }

    /** Registers the tools, all of the headless server */
    static void register(ToolRegistry r) {
        Map<String, Object> player = Map.of("type", "integer", "description", "The player id, default " + LevelWorld.KEEPER + ", you");
        Map<String, Object> column = Map.of("type", "integer", "minimum", 0, "description", "Tile column");
        Map<String, Object> row = Map.of("type", "integer", "minimum", 0, "description", "Tile row");
        r.tool("setup_spawn", "TEST SET-UP, not a move of the game: puts a new creature on a tile of the loaded level. Returns the "
                + "entity id of the creature, its type, owner and level",
                Map.of("creature", Map.of("type", List.of("string", "integer"), "description", "The creature type, by name such as Goblin or by its id"),
                        "level", Map.of("type", "integer", "minimum", 1, "maximum", Utils.MAX_CREATURE_LEVEL, "description", "Its experience level, default 1"),
                        "owner", player, "x", column, "y", row),
                List.of("creature", "x", "y"), ToolRegistry.HEADLESS_ONLY, env -> new LevelSetupTools(env.level())::spawn);
        r.tool("setup_set", "TEST SET-UP, not a move of the game: sets the gold or the mana of a player, or the health of a creature or "
                + "another entity that has health. Gold is what the player's treasuries then hold, so no more than they have room "
                + "for. Returns the values as they are now",
                Map.of("player", player,
                        "gold", Map.of("type", "integer", "minimum", 0, "description", "The gold of the player"),
                        "mana", Map.of("type", "integer", "minimum", 0, "description", "The mana of the player"),
                        "entity", Map.of("type", "integer", "description", "The entity id for health"),
                        "health", Map.of("type", "integer", "minimum", 0, "description", "The health of the entity, at most its maximum")),
                List.of(), ToolRegistry.HEADLESS_ONLY, env -> new LevelSetupTools(env.level())::set);
        r.tool("setup_unlock", "TEST SET-UP, not a move of the game: makes all rooms, all spells or all doors and traps available to a "
                + "player, as the game's own cheats do. Returns what was unlocked",
                Map.of("player", player,
                        "what", Map.of("type", "string", "enum", List.copyOf(UNLOCKS.keySet()), "description", "Only these, default all three")),
                List.of(), ToolRegistry.HEADLESS_ONLY, env -> new LevelSetupTools(env.level())::unlock);
        r.tool("setup_terrain", "TEST SET-UP, not a move of the game: digs the tiles of a rectangle out at once, or digs them out and "
                + "claims them for a player, without imps and without the gold of a seam. A tile of a room, rock that can't be dug "
                + "and what is already so stay as they are. Returns how many tiles changed",
                Map.of("x1", column, "y1", row, "x2", column, "y2", row,
                        "to", Map.of("type", "string", "enum", List.of("dug", "claimed"), "description", "dug: open floor that nobody owns. "
                                + "claimed: the player's claimed floor"),
                        "player", player),
                List.of("x1", "y1", "x2", "y2", "to"), ToolRegistry.HEADLESS_ONLY, env -> new LevelSetupTools(env.level())::terrain);
        r.tool("setup_save", "TEST SET-UP: writes the loaded level as one of the game's own save games. Returns the file and the game time",
                Map.of("file", Map.of("type", "string", "description", "The file to write, its folder is made if it is not there")),
                List.of("file"), ToolRegistry.HEADLESS_ONLY, env -> new LevelSetupTools(env.level())::save);
        r.tool("setup_load", "TEST SET-UP: loads one of the game's save games and makes it the current level, at the game time of the "
                + "save. A save does not keep where the randoms were, nor which keepers the computer played with the settings of the "
                + "level: give both again. Returns what load_level returns",
                Map.of("file", Map.of("type", "string", "description", "The save game"),
                        "seed", Map.of("type", "integer", "description", "Seed of the randoms from here on, default " + WorldTools.DEFAULT_SEED),
                        "computer", Map.of("type", "array", "items", Map.of("type", "integer"), "description", "The keepers that the "
                                + "computer plays with the level's own settings")),
                List.of("file"), ToolRegistry.HEADLESS_ONLY, env -> new LevelSetupTools(env.level())::load);
    }

    private static short player(LevelWorld w, ToolArgs args, String name) {
        short id = (short) args.integer(name, Short.MIN_VALUE, Short.MAX_VALUE, LevelWorld.KEEPER);
        if (w.level().getPlayer(id) == null) {
            throw new ToolException("the level has no player " + id + ", its players are " + w.level().getPlayers().keySet().stream().sorted().toList());
        }
        return id;
    }

    private static Point tile(LevelWorld w, ToolArgs args, String x, String y) {
        Point tile = new Point((int) args.integer(x, Integer.MIN_VALUE, Integer.MAX_VALUE), (int) args.integer(y, Integer.MIN_VALUE, Integer.MAX_VALUE));
        if (tile.x < 0 || tile.y < 0 || tile.x >= w.width() || tile.y >= w.height()) {
            throw new ToolException("the tile " + tile.x + ", " + tile.y + " is outside the map, which is " + w.width() + " x " + w.height());
        }
        return tile;
    }

    private Object spawn(ToolArgs args) {
        LevelWorld w = levels.level();
        String wanted = args.text("creature");
        Creature creature = w.level().getCreatureList().stream()
                .filter(c -> c.getName().equalsIgnoreCase(wanted) || String.valueOf(c.getCreatureId()).equals(wanted)).findFirst()
                .orElseThrow(() -> new ToolException("the level has no creature '" + wanted + "', its creatures are "
                + w.level().getCreatureList().stream().map(Creature::getName).toList()));
        Point tile = tile(w, args, "x", "y");
        short owner = player(w, args, "owner");
        int level = (int) args.integer("level", 1, Utils.MAX_CREATURE_LEVEL, 1);
        EntityId entity = w.world().getCreaturesController().spawnCreature(creature.getCreatureId(), owner, level,
                new Vector2f(tile.x, tile.y), ICreaturesController.SpawnType.PLACE);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("entity", entity.getId());
        result.put("creature", creature.getName());
        result.put("owner", owner);
        result.put("level", level);
        result.put("tile", List.of(tile.x, tile.y));
        return result;
    }

    private Object set(ToolArgs args) {
        LevelWorld w = levels.level();
        if (!args.has("gold") && !args.has("mana") && !args.has("health")) {
            throw new ToolException("give what to set: gold, mana or health");
        }
        if (args.has("health") != args.has("entity")) {
            throw new ToolException("'health' is the health of an entity: give 'entity' and 'health' together");
        }
        Map<String, Object> result = new LinkedHashMap<>();
        if (args.has("gold") || args.has("mana")) {
            short player = player(w, args, "player");
            if (w.game().getPlayerController(player) == null) {
                throw new ToolException("player " + player + " is no keeper of this game, it has no gold and no mana");
            }
            var keeper = w.game().getPlayerController(player).getKeeper();
            if (args.has("gold")) {
                int change = (int) args.integer("gold", 0, Integer.MAX_VALUE) - w.gold(player);
                if (change > 0) {
                    w.world().addGold(player, change);
                } else if (change < 0) {
                    w.world().substractGold(-change, player);
                }
            }
            if (args.has("mana")) {
                w.game().getPlayerController(player).getManaControl().addMana((int) args.integer("mana", 0, Integer.MAX_VALUE) - keeper.getMana());
            }
            result.put("player", player);
            result.put("gold", w.gold(player));
            result.put("mana", keeper.getMana());
        }
        if (args.has("health")) {
            EntityId entity = new EntityId(args.integer("entity", Long.MIN_VALUE, Long.MAX_VALUE));
            Health health = w.entityData().getComponent(entity, Health.class);
            if (health == null) {
                throw new ToolException("there is no entity " + entity.getId() + " with health");
            }
            Health set = new Health((int) Math.min(args.integer("health", 0, Integer.MAX_VALUE), health.maxHealth), health.maxHealth);
            w.entityData().setComponent(entity, set);
            result.put("entity", entity.getId());
            result.put("health", set.health);
            result.put("maxHealth", set.maxHealth);
        }
        return result;
    }

    private Object unlock(ToolArgs args) {
        LevelWorld w = levels.level();
        short player = player(w, args, "player");
        if (w.game().getPlayerController(player) == null) {
            throw new ToolException("player " + player + " is no keeper of this game, nothing is locked for it");
        }
        List<String> what = new ArrayList<>(UNLOCKS.keySet());
        if (args.has("what")) {
            String only = args.string("what").toLowerCase(Locale.ROOT);
            if (!UNLOCKS.containsKey(only)) {
                throw new ToolException("'what' must be one of " + UNLOCKS.keySet() + ", was " + args.string("what"));
            }
            what = List.of(only);
        }
        for (String unlock : what) {
            w.cheats().onCheat(UNLOCKS.get(unlock), player);
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("player", player);
        result.put("unlocked", what);
        return result;
    }

    private Object terrain(ToolArgs args) {
        LevelWorld w = levels.level();
        Point from = tile(w, args, "x1", "y1");
        Point to = tile(w, args, "x2", "y2");
        String target = args.string("to").toLowerCase(Locale.ROOT);
        if (!List.of("dug", "claimed").contains(target)) {
            throw new ToolException("'to' must be dug or claimed, was " + args.string("to"));
        }
        short player = player(w, args, "player");
        int changed = 0;
        int unchanged = 0;
        for (int y = Math.min(from.y, to.y); y <= Math.max(from.y, to.y); y++) {
            for (int x = Math.min(from.x, to.x); x <= Math.max(from.x, to.x); x++) {
                Point p = new Point(x, y);
                boolean change = false;
                Terrain terrain = terrain(w, p);
                // What an imp leaves of a wall that it has dug out
                if (terrain.getFlags().contains(Terrain.TerrainFlag.SOLID) && !terrain.getFlags().contains(Terrain.TerrainFlag.IMPENETRABLE)
                        && terrain.getDestroyedTypeTerrainId() != 0 && terrain.getDestroyedTypeTerrainId() != terrain.getTerrainId()) {
                    w.world().alterTerrain(p, terrain.getDestroyedTypeTerrainId(), Player.NEUTRAL_PLAYER_ID);
                    terrain = terrain(w, p);
                    change = true;
                }
                // What an imp makes of a floor that it has claimed
                if (target.equals("claimed") && !terrain.getFlags().contains(Terrain.TerrainFlag.SOLID)
                        && !terrain.getFlags().contains(Terrain.TerrainFlag.ROOM) && w.map().getMapData().getTile(p).getOwnerId() != player
                        && terrain.getMaxHealthTypeTerrainId() != 0) {
                    w.world().alterTerrain(p, terrain.getMaxHealthTypeTerrainId(), player);
                    change = w.map().getMapData().getTile(p).getOwnerId() == player || change;
                }
                if (change) {
                    changed++;
                } else {
                    unchanged++;
                }
            }
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("to", target);
        result.put("changed", changed);
        result.put("unchanged", unchanged);
        return result;
    }

    private static Terrain terrain(LevelWorld w, Point p) {
        IMapTileController tile = w.map().getMapData().getTile(p);
        return w.level().getTerrain(tile.getTerrainId());
    }

    private Object save(ToolArgs args) {
        LevelWorld w = levels.level();
        Path file = Path.of(args.string("file")).toAbsolutePath().normalize();
        try {
            w.save(file);
        } catch (IOException | RuntimeException e) {
            throw new ToolException("the game can't be saved to " + file + ": " + e);
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("file", file.toString());
        result.put("level", w.name());
        result.put("time", w.time());
        return result;
    }

    private Object load(ToolArgs args) {
        Path file = Path.of(args.string("file")).toAbsolutePath().normalize();
        long seed = args.integer("seed", Long.MIN_VALUE, Long.MAX_VALUE, WorldTools.DEFAULT_SEED);
        List<Short> computer = args.has("computer") ? LevelTools.seats(args, "computer") : List.of();
        SaveGame saveGame;
        try {
            saveGame = SaveGame.read(file);
        } catch (IOException | RuntimeException e) {
            throw new ToolException("the save game " + file + " can't be read: " + e);
        }
        LevelConfig.Source source = levels.config().resolve(saveGame.getLevel());
        if (!computer.isEmpty()) {
            Settings.getInstance().setSetting(Settings.Setting.COMPUTER_PLAYER, true);
        }
        return levels.open(seed, 1, () -> new LevelWorld(source.dk2(), source.mapFile(), source.name(), source.textsFolder(), source.textsName(),
                seed, computer, saveGame));
    }
}
