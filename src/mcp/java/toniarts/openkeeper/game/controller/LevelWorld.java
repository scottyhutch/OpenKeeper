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
package toniarts.openkeeper.game.controller;

import com.badlogic.gdx.math.MathUtils;
import com.jme3.math.FastMath;
import com.jme3.math.Vector2f;
import com.jme3.math.Vector3f;
import com.simsilica.es.EntityData;
import com.simsilica.es.EntityId;
import com.simsilica.es.base.DefaultEntityData;
import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import toniarts.openkeeper.game.component.Position;
import toniarts.openkeeper.game.controller.creature.PartyController;
import toniarts.openkeeper.game.data.CampaignLevel;
import toniarts.openkeeper.game.data.GameResult;
import toniarts.openkeeper.game.data.Keeper;
import toniarts.openkeeper.game.data.ResearchableEntity;
import toniarts.openkeeper.game.data.ResearchableType;
import toniarts.openkeeper.game.event.GameEvent;
import toniarts.openkeeper.game.event.GameEvent.ThingFlag;
import toniarts.openkeeper.game.event.GameEventType;
import toniarts.openkeeper.game.logic.GameLogicManager;
import toniarts.openkeeper.game.sound.SoundRng;
import toniarts.openkeeper.game.state.loop.GameLoopManager;
import toniarts.openkeeper.game.state.session.GameSessionServerService;
import toniarts.openkeeper.game.state.session.SaveGame;
import toniarts.openkeeper.game.task.AbstractTask;
import toniarts.openkeeper.mcp.AttackWatcher;
import toniarts.openkeeper.mcp.ProblemLog;
import toniarts.openkeeper.mcp.Steering;
import toniarts.openkeeper.mcp.Vigil;
import toniarts.openkeeper.mcp.WorldSource;
import toniarts.openkeeper.tools.convert.map.AI;
import toniarts.openkeeper.tools.convert.map.IKwdFile;
import toniarts.openkeeper.tools.convert.map.KwdFile;
import toniarts.openkeeper.tools.convert.map.Player;
import toniarts.openkeeper.tools.convert.map.Room;
import toniarts.openkeeper.utils.PathUtils;
import toniarts.openkeeper.game.listener.MapListener;
import toniarts.openkeeper.utils.Point;
import toniarts.openkeeper.utils.Utils;

/**
 * A headless game on a real campaign level, loaded from the user's Dungeon Keeper II files. It runs the real
 * {@link GameController} with the systems of {@link GameLoopManager} and the level's scripts (triggers).
 * Time only moves when {@link #step} is called, on the calling thread. The player is the keeper
 * {@link #KEEPER}. What the game sends to the client (messages, speech, the end of the game) and the changes of
 * the level's flags are kept as an event log.
 */
public final class LevelWorld implements WorldSource, Vigil.Watched {

    /** The player id of the human keeper in the campaign levels */
    public static final short KEEPER = 3;
    /** The number of flags of a level */
    public static final int FLAGS = 128;
    /** How many events the log keeps, the oldest are dropped */
    public static final int MAX_EVENTS = 5000;
    /** How many sound entries ({@link SoundLog}) are kept, apart from the other events, the oldest are dropped */
    public static final int MAX_SOUNDS = 20000;

    /**
     * A thing that happened in the game: a message, a speech, a flag change, the end of the game or the sound of
     * a game event
     *
     * @param fields the structured fields of a sound entry, {@code null} for the other events
     */
    public record Event(long seq, double time, String type, String text, Map<String, Object> fields) {

        public Event(long seq, double time, String type, String text) {
            this(seq, time, type, text, null);
        }
    }

    /** The level can't be loaded or the call can't be done */
    public static final class LevelException extends RuntimeException {

        public LevelException(String message) {
            super(message);
        }

        public LevelException(String message, Throwable cause) {
            super(message, cause);
        }
    }

    /** The levels of the campaign, the other maps are played without what only a campaign level has */
    private static final Pattern CAMPAIGN_LEVEL = Pattern.compile("(?i)level(\\d+)([a-z]?)");

    private final EntityData entityData;
    private final String name;
    private final IKwdFile level;
    private final GameController game;
    private final GameLoopManager manager;
    private final LoopDriver driver;
    private final KeeperActions actions;
    private final Map<String, String> errors = new LinkedHashMap<>();
    private final ProblemLog problems = new ProblemLog(this::time);
    private final EventLog events;
    private final AttackWatcher attacks;
    private final Vigil vigil;
    private final Steering steering = new Steering();
    private final int[] flags = new int[FLAGS];
    private final float ticksPerSecond;
    private final int substeps;
    private final long seed;
    private long ticks;

    private final List<BooleanSupplier> tickers = new ArrayList<>();

    /**
     * Loads a level and starts its game logic
     *
     * @param dkIIFolder the Dungeon Keeper II folder
     * @param mapFile the level's .kwd file
     * @param name the name of the level
     * @param textsFolder the converted interface texts, may be {@code null}
     * @param textsName the name of the level's text file without its extension, may be {@code null}
     * @param seed the seed of the game's randoms
     * @param substeps the movement and work of a logic tick is run this many times in smaller steps, 1 is the
     * plain tick, 4 is what the real game's frame rate gives the imps
     */
    public LevelWorld(Path dkIIFolder, Path mapFile, String name, Path textsFolder, String textsName, long seed, int substeps) {
        this(dkIIFolder, mapFile, name, textsFolder, textsName, seed, substeps, null, List.of(), null);
    }

    /**
     * Loads a level and starts its game logic, with the players of a skirmish game
     *
     * @param dkIIFolder the Dungeon Keeper II folder
     * @param mapFile the level's .kwd file
     * @param name the name of the level
     * @param textsFolder the converted interface texts, may be {@code null}
     * @param textsName the name of the level's text file without its extension, may be {@code null}
     * @param seed the seed of the game's randoms
     * @param substeps see the other constructor
     * @param seats the keepers that play, as in a skirmish game where the last one standing wins, {@code null} for
     * all players of the level without that rule, as in the campaign
     * @param computer the keepers that the computer plays
     * @param personality the computer player type of those keepers, {@code null} for the settings that the level
     * itself has for each of them
     */
    public LevelWorld(Path dkIIFolder, Path mapFile, String name, Path textsFolder, String textsName, long seed, int substeps,
            List<Short> seats, List<Short> computer, AI.AIType personality) {
        this(dkIIFolder, mapFile, name, textsFolder, textsName, seed, substeps, seats, computer, personality, null);
    }

    /**
     * Loads a level and goes on with a saved game of it
     *
     * @param dkIIFolder the Dungeon Keeper II folder
     * @param mapFile the level's .kwd file
     * @param name the name of the level
     * @param textsFolder the converted interface texts, may be {@code null}
     * @param textsName the name of the level's text file without its extension, may be {@code null}
     * @param seed the seed of the game's randoms, a save does not keep where they were
     * @param computer the keepers that the computer plays with the settings of the level, a save does not keep them
     * @param saveGame the saved game
     */
    public LevelWorld(Path dkIIFolder, Path mapFile, String name, Path textsFolder, String textsName, long seed, List<Short> computer,
            SaveGame saveGame) {
        this(dkIIFolder, mapFile, name, textsFolder, textsName, seed, 1, null, computer, null, saveGame);
    }

    private LevelWorld(Path dkIIFolder, Path mapFile, String name, Path textsFolder, String textsName, long seed, int substeps,
            List<Short> seats, List<Short> computer, AI.AIType personality, SaveGame saveGame) {
        if (substeps < 1) {
            throw new IllegalArgumentException("substeps must be at least 1");
        }
        this.name = name;
        this.seed = seed;
        this.substeps = substeps;
        entityData = saveGame != null ? saveGame.createEntityData() : new DefaultEntityData();
        EventLog.Texts eventTexts = EventLog.Texts.load(textsFolder, textsName);
        // All the chance of the game logic: the shared random of jME, the game's own and the one of the AI library.
        // The sounds have theirs, it changes what the sound log shows
        FastMath.rand.setSeed(seed);
        Utils.getRandom().setSeed(seed);
        MathUtils.random.setSeed(seed);
        SoundRng.setRandom(new Random(seed));
        // The numbers that the game hands out per process, a level that is loaded second starts with them like the first
        restart(Position.class, "EPOCHS", 0);
        restart(PartyController.class, "PARTY_ID_GENERATOR", 1);
        restart(AbstractTask.class, "ID_GENENERATOR", 0);
        problems.install();
        try {
            String base = PathUtils.fixFilePath(dkIIFolder.toString());
            level = KwdFile.load(base, mapFile);
            events = new EventLog(level, eventTexts, this::time, () -> ticks);
            ticksPerSecond = level.getGameLevel().getTicksPerSec();
            ticks = saveGame != null ? Math.round(saveGame.getGameTime() * ticksPerSecond) : 0;
            List<Keeper> keepers = keepers(seats, computer, personality);
            manager = saveGame != null ? new GameLoopManager(level, service(), saveGame)
                    : new GameLoopManager(level, service(), keepers, campaign());
            game = (GameController) manager.getGameController();
            // The loops are not started, their logic is run by hand. The manager logs and swallows what its
            // systems throw, this reports it as well
            driver = new LoopDriver(manager, this::error);
            map().addListener(flashListener());
            attacks = new AttackWatcher(this, events, KEEPER);
            vigil = new Vigil(this);
            events.show((type, fields) -> vigil().shows(type, fields));
            // A file that is no level makes the reader take some of its bytes for a length and ask for that much
            // memory at once: that allocation fails with an OutOfMemoryError, which leaves nothing behind
        } catch (LevelException e) {
            problems.uninstall();
            throw e;
        } catch (ReflectiveOperationException | RuntimeException | OutOfMemoryError e) {
            problems.uninstall();
            throw new LevelException("the level '" + name + "' can't be loaded: " + e, e);
        }
        driver.start();
        actions = new KeeperActions(this, clicks(), () -> {
        });
        Arrays.setAll(flags, this::flag);
    }

    /**
     * The players of the game as a lobby would hand them over, {@code null} for the level's own. A keeper that the
     * computer plays with the level's own settings is marked in the level instead, like the keepers a campaign
     * level gives to the computer
     */
    private List<Keeper> keepers(List<Short> seats, List<Short> computer, AI.AIType personality) throws ReflectiveOperationException {
        List<Short> all = level.getPlayers().keySet().stream().filter(id -> id >= Player.KEEPER1_ID).sorted().toList();
        for (Short id : Stream.concat(seats == null ? Stream.<Short>empty() : seats.stream(), computer.stream()).toList()) {
            if (!all.contains(id)) {
                throw new LevelException("the level '" + name + "' has no keeper " + id + ", its keepers are " + all);
            }
        }
        if (seats != null && !seats.containsAll(computer)) {
            throw new LevelException("the computer can only play keepers that are in the game: 'computer' " + computer + ", 'players' " + seats);
        }
        if (personality == null) {
            Method setAi = Player.class.getDeclaredMethod("setAi", boolean.class);
            setAi.setAccessible(true);
            for (Short id : computer) {
                setAi.invoke(level.getPlayer(id), true);
            }
        }
        if (seats == null && (personality == null || computer.isEmpty())) {
            return null;
        }
        List<Keeper> keepers = new ArrayList<>();
        for (Short id : seats == null ? all : seats) {
            Keeper keeper = new Keeper(personality != null && computer.contains(id), id);
            if (keeper.isAi()) {
                keeper.setAiType(personality);
            }
            keepers.add(keeper);
        }
        return keepers;
    }

    /**
     * The computer player of a keeper: the name of its type, {@code level} for the settings of the level itself,
     * {@code null} for a keeper that the computer does not play
     */
    public String computerPlayer(short playerId) {
        Keeper keeper = game.getLevelInfo().getPlayers().get(playerId);
        if (keeper == null || playerId < Player.KEEPER1_ID) {
            return null;
        }
        if (keeper.isAi()) {
            return keeper.getAiType().name();
        }
        return keeper.getPlayer() != null && keeper.getPlayer().isAi() ? "level" : null;
    }

    /** Sets a counter that a class of the game keeps for the whole process, a game without that counter has nothing to set */
    private static void restart(Class<?> type, String counter, long value) {
        try {
            Field field = type.getDeclaredField(counter);
            field.setAccessible(true);
            ((AtomicLong) field.get(null)).set(value);
        } catch (NoSuchFieldException e) {
            // This game does not count it
        } catch (IllegalAccessException e) {
            throw new IllegalStateException(e);
        }
    }

    private static boolean isKeeper(Object player) {
        return Short.valueOf(KEEPER).equals(player);
    }

    /** The game's server side services: what the game tells the keeper's client is logged as events */
    private GameSessionServerService service() {
        return (GameSessionServerService) Proxy.newProxyInstance(LevelWorld.class.getClassLoader(),
                new Class<?>[]{GameSessionServerService.class}, (proxy, method, args) -> {
                    String n = method.getName();
                    switch (n) {
                        case "getServerEntityData":
                            return entityData;
                        case "hashCode":
                            return System.identityHashCode(proxy);
                        case "equals":
                            return proxy == args[0];
                        case "toString":
                            return "LevelWorld game service";
                        case "showMessage":
                            if (isKeeper(args[1])) {
                                events.message((Integer) args[0], args[1]);
                            }
                            break;
                        case "showMentorMessage":
                            if (isKeeper(args[3])) {
                                events.mentor((Integer) args[0], (Vector3f) args[1], (Short) args[2]);
                            }
                            break;
                        case "playSpeech":
                            if (isKeeper(args[4])) {
                                events.speech((Integer) args[0], Boolean.TRUE.equals(args[1]));
                            }
                            break;
                        case "sendEvent":
                            soundLog(args);
                            break;
                        case "endGame":
                            // Every keeper's game ends on its own, the log is the keeper's
                            if (isKeeper(args[1])) {
                                events.end(((GameResult) args[0]).isLevelWon(), args[1]);
                            } else if (!((GameResult) args[0]).isLevelWon()) {
                                // The game tells every player that a keeper is out
                                events.log("defeated", "player " + args[1] + " is defeated");
                            }
                            break;
                        case "setWidescreen":
                            events.widescreen(Boolean.TRUE.equals(args[0]));
                            break;
                        default:
                            // Camera, fog of war, effects and the like are of no use without a screen
                            break;
                    }
                    Class<?> type = method.getReturnType();
                    if (type == boolean.class) {
                        return false;
                    }
                    if (type == int.class) {
                        return 0;
                    }
                    return null;
                });
    }

    /**
     * The map's listener: the tiles the level lets flash are logged. The map tells its listeners, not the game service, which
     * the game server state passes them on to in the running game. The log is the keeper's, a flash for another player is
     * not its business.
     */
    @SuppressWarnings("unchecked")
    private MapListener flashListener() {
        return (MapListener) Proxy.newProxyInstance(LevelWorld.class.getClassLoader(), new Class<?>[]{MapListener.class},
                (proxy, method, args) -> {
                    switch (method.getName()) {
                        case "hashCode":
                            return System.identityHashCode(proxy);
                        case "equals":
                            return proxy == args[0];
                        case "toString":
                            return "LevelWorld map listener";
                        case "onTileFlash":
                            if ((Short) args[2] == KEEPER) {
                                events.flash((List<Point>) args[0], Boolean.TRUE.equals(args[1]), args[2]);
                            }
                            break;
                        default:
                            sight(method.getName(), args);
                            break;
                    }
                    return null;
                });
    }

    /** What the map tells the keeper's fog of war, the game's map view passes the same on to the fog of the screen */
    @SuppressWarnings("unchecked")
    private void sight(String told, Object[] args) {
        if (vigil == null) {
            return;
        }
        switch (told) {
            case "onTilesChange" ->
                vigil.tilesChanged(List.copyOf((List<Point>) args[0]));
            case "onTilesReveal" -> {
                if ((Short) args[2] == KEEPER) {
                    vigil.revealed(List.copyOf((List<Point>) args[0]), Boolean.TRUE.equals(args[1]));
                }
            }
            case "onSightOfEvil" -> {
                if ((Short) args[3] == KEEPER) {
                    vigil.sightOfEvil((Point) args[0], (Integer) args[1], (Integer) args[2]);
                }
            }
            case "onFogOfWarDisabled" -> {
                if ((Short) args[0] == KEEPER) {
                    vigil.fog(true);
                }
            }
            case "onFogOfWarReset" -> {
                if ((Short) args[0] == KEEPER) {
                    vigil.fog(false);
                }
            }
            default -> {
            }
        }
    }

    /** The server's game event, as the player service gets it: the sound it would make is logged */
    private void soundLog(Object[] args) {
        GameEvent event = new GameEvent((GameEventType) args[0], (ThingFlag) args[1], (Integer) args[2],
                (ThingFlag) args[3], (Integer) args[4], (EntityId) args[5], (Point) args[6]);
        events.logSounds(event, (Short) args[7]);
    }

    /** The clicks of the keeper arrive at the server's controllers as they do in the game's server state */
    private KeeperActions.Clicks clicks() {
        return new KeeperActions.Clicks() {
            @Override
            public void selectTiles(Vector2f start, Vector2f end, boolean select) {
                map().selectTiles(start, end, select, KEEPER);
            }

            @Override
            public void build(Vector2f start, Vector2f end, short roomId) {
                world().build(start, end, KEEPER, roomId);
            }

            @Override
            public void pickUp(EntityId entity) {
                world().pickUp(entity, KEEPER);
            }

            @Override
            public void drop(EntityId entity, Point tile, Vector2f coordinates) {
                world().drop(entity, tile, coordinates, 0, null, KEEPER);
            }

            @Override
            public void dropOn(EntityId entity, Point tile, Vector2f coordinates, EntityId target) {
                world().drop(entity, tile, coordinates, 0, target, KEEPER);
            }

            @Override
            public void getGold(int amount) {
                world().getGold(amount, KEEPER);
            }

            @Override
            public void castSpell(short keeperSpellId, EntityId target, Point tile, Vector2f position) {
                world().castKeeperSpell(keeperSpellId, target, tile, position, KEEPER);
            }

            @Override
            public void cancelCallToArms() {
                world().getObjectsController().cancelCallToArms(KEEPER);
            }

            @Override
            public void slap(EntityId entity) {
                world().interact(entity, KEEPER);
            }

            @Override
            public void interact(EntityId entity) {
                world().interact(entity, KEEPER);
            }

            @Override
            public void placeDoor(short doorId, Point tile) {
                world().placeDoor(doorId, tile, KEEPER);
            }

            @Override
            public void placeTrap(short trapId, Point tile) {
                world().placeTrap(trapId, tile, KEEPER);
            }

            @Override
            public void sell(Vector2f start, Vector2f end) {
                world().sell(start, end, KEEPER);
            }
        };
    }

    private int flag(int id) {
        return game.getLevelInfo().getFlag(id);
    }

    @Override
    public Steering steering() {
        return steering;
    }

    @Override
    public Vigil vigil() {
        return vigil;
    }

    // ---------------------------------------------------------------- time
    /**
     * Runs logic ticks
     *
     * @param count the number of ticks
     */
    public void step(int count) {
        float tpf = 1f / ticksPerSecond / substeps;
        for (int i = 0; i < count; i++) {
            tickers.removeIf(ticker -> !ticker.getAsBoolean());
            for (int s = 0; s < substeps; s++) {
                driver.step(tpf, this::error);
            }
            ticks++;
            attacks.poll();
            vigil.poll();
            vigil.act();
            for (int f = 0; f < FLAGS; f++) {
                int value = flag(f);
                if (value != flags[f]) {
                    events.log("flag", f + " = " + value + " (was " + flags[f] + ")");
                    flags[f] = value;
                }
            }
        }
    }

    @Override
    public void eachTick(BooleanSupplier ticker) {
        tickers.add(ticker);
    }

    private void error(String source, Exception e) {
        errors.merge(source, String.valueOf(e), (a, b) -> a);
        problems.exception(source, e);
    }

    /** The manager of the game logic systems, to put something into its tick in a test */
    public GameLogicManager logicManager() {
        return driver.logicManager();
    }

    /** The events with a number above {@code after}, oldest first, without the sound entries */
    public List<Event> events(long after) {
        return events.events(after);
    }

    /**
     * The events and sound entries with a number above {@code after}, oldest first
     *
     * @param kinds the event types to keep, {@code null} for all but the sound entries like {@link #events(long)}
     */
    public List<Event> events(long after, Set<String> kinds) {
        return events.events(after, kinds);
    }

    @Override
    public void logEvent(String type, String text, Map<String, Object> fields) {
        events.log(type, text, fields);
    }

    /** The number of the last event, 0 if there was none */
    public long lastEvent() {
        return events.lastEvent();
    }

    // ---------------------------------------------------------------- the game
    /** The world is only changed by its caller, so a reader runs as it is */
    @Override
    public <T> T read(Supplier<T> reader) {
        return reader.get();
    }

    public String name() {
        return name;
    }

    /** Whether the level is played as a level of the campaign, with what only the campaign has */
    public boolean campaign() {
        return CAMPAIGN_LEVEL.matcher(name).matches();
    }

    public long seed() {
        return seed;
    }

    public int substeps() {
        return substeps;
    }

    public long ticks() {
        return ticks;
    }

    @Override
    public float ticksPerSecond() {
        return ticksPerSecond;
    }

    public double time() {
        // 0 while the level is loaded, the ticks per second are the level's
        return ticks == 0 ? 0 : ticks / (double) ticksPerSecond;
    }

    public IKwdFile level() {
        return level;
    }

    public GameController game() {
        return game;
    }

    public EntityData entityData() {
        return entityData;
    }

    public GameWorldController world() {
        return (GameWorldController) game.getGameWorldController();
    }

    /**
     * Test set-up: builds a room for any keeper at once and for nothing. The game builds each tile itself, over its own
     * order and queue. The keeper gets what the tile costs just before and has the gold it had before afterwards. The game
     * only builds a room the keeper has, so it has the type for as long as this takes
     *
     * @param roomId the room type
     * @param playerId the keeper that owns it
     * @param tiles the tiles, claimed by that keeper already
     * @return how many of the tiles were built
     */
    public int layRoom(short roomId, short playerId, List<Point> tiles) {
        Room room = level.getRoomById(roomId);
        Map<Room, ResearchableEntity> types = game.getPlayerController(playerId).getRoomControl().getTypes();
        ResearchableEntity had = types.put(room, new ResearchableEntity(roomId, true, ResearchableType.ROOM));
        int before = gold(playerId);
        List<Point> left = new ArrayList<>(tiles);
        // The tiles of a bridge need one that is there already, so another round may do what the last could not
        for (int size = -1; size != left.size();) {
            size = left.size();
            left.removeIf(p -> {
                int missing = room.getCost() - gold(playerId);
                if (missing > 0) {
                    world().addGold(playerId, missing);
                }
                Vector2f tile = new Vector2f(p.x, p.y);
                world().build(tile, tile, playerId, roomId);
                world().processRoomActions();
                return map().getMapData().getTile(p).getTerrainId() == room.getTerrainId();
            });
        }
        int change = before - gold(playerId);
        if (change > 0) {
            world().addGold(playerId, change);
        } else if (change < 0) {
            world().substractGold(-change, playerId);
        }
        if (had != null) {
            types.put(room, had);
        } else if (!game.getPlayerController(playerId).getKeeper().getRoomsAvailableWhenOwned().contains(roomId)) {
            types.remove(room);
        }
        return tiles.size() - left.size();
    }

    public IMapController map() {
        return world().getMapController();
    }

    /** The game's own cheats, for a test that sets a game up */
    public ICheatController cheats() {
        return new CheatController(level, game, entityData, manager.getPayDaySystem());
    }

    /**
     * Writes the game as one of the game's own save games
     *
     * @param file the file
     * @throws IOException if it can't be written
     */
    public void save(Path file) throws IOException {
        Matcher campaignLevel = CAMPAIGN_LEVEL.matcher(name);
        new SaveGame(game.getLevelInfo().getLevelData().getFileName(),
                campaignLevel.matches() ? new CampaignLevel(CampaignLevel.LevelType.Level, Integer.parseInt(campaignLevel.group(1)),
                        campaignLevel.group(2)) : null,
                game.getGameTimer().getGameTime(), game.getLevelInfo(), game.getPlayerControllers().values(), game.getTriggerControls(),
                world().getCreaturesController().getCreatedParties(), map().getRoomControllers(), entityData).write(file);
    }

    public Map<String, String> errors() {
        return Collections.unmodifiableMap(errors);
    }

    /** What went wrong since the level was loaded: the exceptions with their stacks and the warnings and errors of the log */
    public ProblemLog problems() {
        return problems;
    }

    public int width() {
        return level.getMap().getWidth();
    }

    public int height() {
        return level.getMap().getHeight();
    }

    /** The value of a flag of the level */
    public int flagValue(int id) {
        return flag(id);
    }

    /** The flags of the level that are not 0 */
    public Map<Integer, Integer> flags() {
        Map<Integer, Integer> result = new LinkedHashMap<>();
        for (int i = 0; i < FLAGS; i++) {
            int value = flag(i);
            if (value != 0) {
                result.put(i, value);
            }
        }
        return result;
    }

    // ---------------------------------------------------------------- the keeper's actions
    @Override
    public int tagTiles(int x1, int y1, int x2, int y2, boolean tag) {
        return actions.tagTiles(x1, y1, x2, y2, tag);
    }

    @Override
    public RoomPlacementValidator.Result buildRoom(short roomId, int x1, int y1, int x2, int y2) {
        return actions.buildRoom(roomId, x1, y1, x2, y2);
    }

    @Override
    public String pickUp(EntityId creature) {
        return actions.pickUp(creature);
    }

    @Override
    public String openBox(EntityId box) {
        return actions.openBox(box);
    }

    @Override
    public String drop(EntityId creature, int x, int y) {
        return actions.drop(creature, x, y);
    }

    @Override
    public KeeperActions.Dismissal dismiss(EntityId creature, KeeperActions.Loss where) {
        return actions.dismiss(creature, where);
    }

    @Override
    public String dropGold(EntityId target, Point at, int amount) {
        return actions.dropGold(target, at, amount);
    }

    @Override
    public String dropChicken(EntityId target, Point at) {
        return actions.dropChicken(target, at);
    }

    @Override
    public String callToArms(int x, int y) {
        return actions.callToArms(x, y);
    }

    @Override
    public String cancelCallToArms() {
        return actions.cancelCallToArms();
    }

    @Override
    public String slap(EntityId creature) {
        return actions.slap(creature);
    }

    @Override
    public String castSpell(short spellId, EntityId target, int x, int y) {
        return actions.castSpell(spellId, target, x, y);
    }

    @Override
    public String placeDoor(short doorId, int x, int y) {
        return actions.placeDoor(doorId, x, y);
    }

    @Override
    public String placeTrap(short trapId, int x, int y) {
        return actions.placeTrap(trapId, x, y);
    }

    @Override
    public KeeperActions.Lock lockDoor(int x, int y, boolean locked) {
        return actions.lockDoor(x, y, locked);
    }

    @Override
    public KeeperActions.Sale sell(int x1, int y1, int x2, int y2) {
        return actions.sell(x1, y1, x2, y2);
    }

    /** The world runs only when it is asked to, the timeout does not apply */
    @Override
    public Advanced advance(long count, BooleanSupplier until, long timeoutMillis) {
        long done = 0;
        while (done < count && !until.getAsBoolean()) {
            step(1);
            done++;
        }
        return new Advanced(done, until.getAsBoolean() ? Advanced.CONDITION : Advanced.TICKS);
    }

    /** Stops the game logic, the world can't be stepped afterwards */
    public void close() {
        driver.stop();
        problems.uninstall();
    }
}
