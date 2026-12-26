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
import io.modelcontextprotocol.json.McpJsonMapper;
import io.modelcontextprotocol.server.McpServerFeatures;
import io.modelcontextprotocol.spec.McpSchema;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;
import toniarts.openkeeper.game.controller.IMapController;
import toniarts.openkeeper.game.controller.LevelWorld;
import toniarts.openkeeper.game.controller.room.AbstractRoomController;
import toniarts.openkeeper.game.controller.room.IRoomController;
import toniarts.openkeeper.game.controller.room.PrisonController;
import toniarts.openkeeper.game.controller.room.storage.IRoomObjectControl;
import toniarts.openkeeper.utils.Point;

/**
 * The tools of one MCP server and their dispatcher. What a server serves is not decided here but by the
 * {@link ToolRegistry}, which lists every tool once with the {@link ToolRegistry.Surface}s that serve it: this class
 * binds the tools of a surface to the game of the server and runs them. Each tool checks its arguments, works on
 * the game and answers with compact JSON. Calls are serialized, the games are not thread safe.
 */
public final class WorldTools {

    private static final Logger LOGGER = Logger.getLogger(WorldTools.class.getName());

    public static final int DEFAULT_WIDTH = 32;
    public static final int DEFAULT_HEIGHT = 24;
    public static final long DEFAULT_SEED = 1;
    /** The most ticks one step runs, 10 minutes of game time */
    public static final int MAX_STEP_TICKS = 2400;

    /**
     * Set when the server starts: what a call costs in game seconds, {@code look,action} such as {@code 1,2}, or one
     * number for both. The headless level runs on by that much before a read or an action of the keeper is carried
     * out, so that thinking in many small calls is not free. Default: 1,2 in test mode ({@link Sight}), else 0
     */
    static final String CALL_COST_PROPERTY = "mcpWorld.callCost";
    /** The answers that say that the server runs in test mode */
    private static final java.util.Set<String> MODE_TOLD = java.util.Set.of("load_level", "level_status", "level_summary");

    private record Bound(McpSchema.Tool definition, java.util.Set<String> arguments, ToolRegistry.Handler handler, double cost) {

    }

    private final McpJsonMapper json;
    private final Map<String, Bound> tools = new LinkedHashMap<>();
    private final LevelTools levelTools;

    /**
     * The tools of the headless server: the synthetic world and the levels that load_level loads
     *
     * @param json the JSON mapper
     */
    public WorldTools(McpJsonMapper json) {
        this(json, LevelConfig::fromEnvironment, Boolean.getBoolean(LevelSetupTools.PROPERTY));
    }

    /**
     * @param json the JSON mapper
     * @param levelConfig where the Dungeon Keeper II files are, asked when a level is loaded
     */
    WorldTools(McpJsonMapper json, Supplier<LevelConfig> levelConfig) {
        this(json, levelConfig, false);
    }

    /**
     * @param json the JSON mapper
     * @param levelConfig where the Dungeon Keeper II files are, asked when a level is loaded
     * @param setup whether the tools that set a game up for a test are served as well
     */
    WorldTools(McpJsonMapper json, Supplier<LevelConfig> levelConfig, boolean setup) {
        this.json = json;
        this.levelTools = new LevelTools(levelConfig);
        ToolRegistry.Env env = new ToolRegistry.Env(levelTools::level, new SyntheticTools(), levelTools);
        bind(ToolRegistry.Surface.HEADLESS, env);
        if (setup) {
            for (ToolRegistry.Tool tool : ToolRegistry.setup().all()) {
                if (Sight.serves(tool.name())) {
                    tools.put(tool.name(), new Bound(definition(tool), tool.arguments(), tool.binder().apply(env), 0));
                }
            }
        }
    }

    private WorldTools(McpJsonMapper json, ToolRegistry.Surface surface, Supplier<WorldSource> source) {
        this.json = json;
        this.levelTools = null;
        bind(surface, new ToolRegistry.Env(source, null, null));
    }

    /**
     * What the calls cost
     *
     * @param value the value of {@value #CALL_COST_PROPERTY}, may be {@code null}
     * @param testMode whether the server runs in test mode
     * @return the game seconds of a read and of an action
     */
    static double[] callCost(String value, boolean testMode) {
        if (value == null || value.isBlank()) {
            return testMode ? new double[]{1, 2} : new double[]{0, 0};
        }
        try {
            String[] parts = value.split(",");
            double look = Double.parseDouble(parts[0].trim());
            double action = parts.length > 1 ? Double.parseDouble(parts[1].trim()) : look;
            return new double[]{Math.max(0, look), Math.max(0, action)};
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(CALL_COST_PROPERTY + " must be game seconds as 'look,action' or one number, was " + value);
        }
    }

    /** A read of the game costs a look, an action of the keeper an action; what makes or runs a level costs nothing */
    private static double cost(ToolRegistry.Tool tool, double[] costs) {
        if (tool.surfaces().equals(ToolRegistry.LEVEL_READ)) {
            return costs[0];
        }
        return tool.surfaces().equals(ToolRegistry.LEVEL) ? costs[1] : 0;
    }

    private void bind(ToolRegistry.Surface surface, ToolRegistry.Env env) {
        // Only the headless level can be run on by a call, a game on the screen runs by itself
        double[] costs = surface == ToolRegistry.Surface.HEADLESS ? callCost(System.getProperty(CALL_COST_PROPERTY), Sight.testMode()) : new double[2];
        for (ToolRegistry.Tool tool : ToolRegistry.standard().tools(surface)) {
            // In test mode the tools that look behind the game are a referee's
            if (Sight.serves(tool.name())) {
                double cost = cost(tool, costs);
                tools.put(tool.name(), new Bound(definition(tool), tool.arguments(), tool.binder().apply(env), cost));
            }
        }
    }

    /**
     * The tool as it is listed. A referee's server lists the referee's argument in the schema of every tool and in
     * every mode, also where a call costs nothing: the schema is checked before the call gets here
     */
    @SuppressWarnings("unchecked")
    private static McpSchema.Tool definition(ToolRegistry.Tool tool) {
        McpSchema.Tool definition = tool.definition();
        if (!Sight.referee()) {
            return definition;
        }
        Map<String, Object> schema = new LinkedHashMap<>(definition.inputSchema());
        Map<String, Object> properties = new LinkedHashMap<>((Map<String, Object>) schema.getOrDefault("properties", Map.of()));
        properties.put(Sight.REFEREE_ARGUMENT, Map.of("type", "boolean", "description", "For a referee: this call costs no game time"));
        schema.put("properties", properties);
        return McpSchema.Tool.builder(definition.name(), schema).description(definition.description()).build();
    }

    /**
     * The read tools of a running game and nothing else: level_status, level_creatures, level_tile, level_attacks and level_events
     *
     * @param json the JSON mapper
     * @param source the game to read, throws a {@link ToolException} that says so while there is none
     * @return the tools
     */
    public static WorldTools forSource(McpJsonMapper json, Supplier<WorldSource> source) {
        return new WorldTools(json, ToolRegistry.Surface.READ, source);
    }

    /**
     * The tools of a running game: the read tools of {@link #forSource}, the keeper's actions level_tag_tiles,
     * level_build_room, level_pick_up, level_drop, level_call_to_arms and level_cancel_call_to_arms, the camera, speed and
     * pause of the game that is shown, and level_wait, which lets the game run. Headless, level_step does the last one
     *
     * @param json the JSON mapper
     * @param source the game, throws a {@link ToolException} that says so while there is none
     * @return the tools
     */
    public static WorldTools forGame(McpJsonMapper json, Supplier<WorldSource> source) {
        return new WorldTools(json, ToolRegistry.Surface.GAME, source);
    }

    // ---------------------------------------------------------------- the tools
    public List<McpSchema.Tool> definitions() {
        return tools.values().stream().map(Bound::definition).toList();
    }

    public List<McpServerFeatures.SyncToolSpecification> specifications() {
        List<McpServerFeatures.SyncToolSpecification> result = new ArrayList<>();
        for (Bound tool : tools.values()) {
            result.add(McpServerFeatures.SyncToolSpecification.builder().tool(tool.definition())
                    .callHandler((exchange, request) -> call(request.name(), request.arguments())).build());
        }
        return result;
    }

    /** The level that load_level loaded in the headless server, a {@link ToolException} if there is none */
    synchronized LevelWorld level() {
        return levelTools.level();
    }

    /** Stops the real level, if one is loaded */
    public synchronized void close() {
        if (levelTools != null) {
            levelTools.close();
        }
    }

    /** Returns once no call is running, the server waits for that before it exits */
    public synchronized void awaitIdle() {
        // Synchronized with the calls
    }

    /**
     * Runs a tool
     *
     * @param name the tool
     * @param arguments its arguments, may be {@code null}
     * @return the JSON answer, or a tool error with the reason
     */
    public synchronized McpSchema.CallToolResult call(String name, Map<String, Object> arguments) {
        try {
            Bound tool = tools.get(name);
            if (tool == null) {
                throw new ToolException("unknown tool '" + name + "', the tools are " + tools.keySet());
            }
            boolean free = false;
            if (arguments != null && arguments.containsKey(Sight.REFEREE_ARGUMENT) && Sight.referee()) {
                // The referee's own looks are no moves of the player: they cost no game time
                arguments = new LinkedHashMap<>(arguments);
                free = Boolean.TRUE.equals(arguments.remove(Sight.REFEREE_ARGUMENT));
            }
            if (!free && tool.cost() > 0 && levelTools != null) {
                levelTools.charge(tool.cost());
            }
            Object result = tool.handler().handle(new ToolArgs(arguments, tool.arguments(), ToolRegistry.usage(tool.definition())));
            if (Sight.testMode() && MODE_TOLD.contains(name) && result instanceof Map<?, ?> answer) {
                Map<Object, Object> told = new LinkedHashMap<>(answer);
                told.put("mode", "test");
                result = told;
            }
            return McpSchema.CallToolResult.builder().addTextContent(json.writeValueAsString(result)).isError(false).build();
        } catch (ToolException e) {
            return error(e.getMessage());
        } catch (IOException | RuntimeException e) {
            LOGGER.log(Level.WARNING, "Tool " + name + " failed", e);
            return error("internal error: " + e);
        }
    }

    private static McpSchema.CallToolResult error(String message) {
        return McpSchema.CallToolResult.builder().addTextContent(message).isError(true).build();
    }

    // ---------------------------------------------------------------- shared by the world and level tools
    static long roomId(IMapController map, IRoomController room) {
        EntityId id = map.getMapData().getTile(room.getRoomInstance().getCoordinates().get(0)).getRoomId();
        return id == null ? -1 : id.getId();
    }

    static Map<String, Object> describeRoom(IMapController map, IRoomController room) {
        return describeRoom(map, room, null);
    }

    /**
     * A room for an answer. Of another player's room a keeper that sees no more than a player ({@link Sight}) is told
     * the tiles it sees ({@code partly: true} when those are not all) and not what the room holds
     *
     * @param sight what may be told, {@code null} for everything
     */
    static Map<String, Object> describeRoom(IMapController map, IRoomController room, Sight sight) {
        List<Point> all = room.getRoomInstance().getCoordinates();
        boolean own = sight == null || !sight.limited() || room.getRoomInstance().getOwnerId() == LevelWorld.KEEPER;
        List<Point> tiles = own ? all : sight.tiles(room);
        int x1 = Integer.MAX_VALUE, y1 = Integer.MAX_VALUE, x2 = Integer.MIN_VALUE, y2 = Integer.MIN_VALUE;
        for (Point p : tiles) {
            x1 = Math.min(x1, p.x);
            y1 = Math.min(y1, p.y);
            x2 = Math.max(x2, p.x);
            y2 = Math.max(y2, p.y);
        }
        Map<String, Object> use = new LinkedHashMap<>();
        for (AbstractRoomController.ObjectType type : AbstractRoomController.ObjectType.values()) {
            if (own && room.hasObjectControl(type)) {
                IRoomObjectControl<?> control = room.getObjectControl(type);
                use.put(type.name().toLowerCase(), control.getCurrentCapacity() + "/" + control.getMaxCapacity());
            }
        }
        Map<String, Object> result = map("id", roomId(map, room), "type", room.getRoom().getName(), "owner", room.getRoomInstance().getOwnerId(),
                "tiles", tiles.size(), "bounds", List.of(x1, y1, x2, y2), "use", use);
        if (tiles.size() < all.size()) {
            result.put("partly", true);
        }
        if (room.isDestroyed()) {
            result.put("collapsed", true);
            result.put("note", collapsed(room));
        }
        if (own && room instanceof PrisonController prison) {
            result.put("open", prison.isPrisonOpen());
        }
        return result;
    }

    /** What a room is that lies in ruins: a Hero Gate that the level's script let collapse, or the Heart of a beaten keeper. Both can be claimed only now */
    static String collapsed(IRoomController room) {
        if (room.isDungeonHeart()) {
            return "the ruin of a Dungeon Heart: its keeper is out of the game, and imps on land beside it can claim it";
        }
        return "a ruin: this gate has collapsed and no hero comes out of it any more"
                + (room.getRoomInstance().getOwnerId() == LevelWorld.KEEPER ? ". It is yours because your imps claimed the ruin, which they can't do with a gate that stands" : "");
    }

    static Map<String, Object> map(Object... keysAndValues) {
        Map<String, Object> result = new LinkedHashMap<>();
        for (int i = 0; i < keysAndValues.length; i += 2) {
            result.put((String) keysAndValues[i], keysAndValues[i + 1]);
        }
        return result;
    }
}
