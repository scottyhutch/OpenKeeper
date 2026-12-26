/*
 * Copyright (C) 2014-2017 OpenKeeper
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
package toniarts.openkeeper.game.state;

import com.jme3.app.Application;
import com.jme3.app.state.AbstractAppState;
import com.jme3.app.state.AppStateManager;
import com.jme3.math.Vector2f;
import com.simsilica.es.EntityId;
import toniarts.openkeeper.game.data.CampaignLevel;
import toniarts.openkeeper.utils.Point;
import java.lang.System.Logger;
import java.io.IOException;
import java.lang.System.Logger.Level;
import java.nio.file.Path;
import java.util.List;
import java.util.ArrayList;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.locks.ReentrantReadWriteLock;
import java.util.function.Supplier;
import javax.annotation.Nullable;
import toniarts.openkeeper.Main;
import toniarts.openkeeper.game.controller.CheatController;
import toniarts.openkeeper.game.controller.ICheatController;
import toniarts.openkeeper.game.controller.IGameWorldController;
import toniarts.openkeeper.game.controller.IMapController;
import toniarts.openkeeper.game.controller.IPlayerController;
import toniarts.openkeeper.game.controller.NoopCheatController;
import toniarts.openkeeper.game.controller.ObjectsController;
import toniarts.openkeeper.game.data.Keeper;
import toniarts.openkeeper.game.data.SecretLevels;
import toniarts.openkeeper.game.data.Settings;
import toniarts.openkeeper.game.listener.MapListener;
import toniarts.openkeeper.game.listener.PlayerActionListener;
import toniarts.openkeeper.game.listener.SpecialListener;
import toniarts.openkeeper.game.state.loop.GameLoopManager;
import toniarts.openkeeper.game.state.loop.IGameLoopManager;
import toniarts.openkeeper.game.state.loading.LoadingScope;
import toniarts.openkeeper.game.state.session.GameSessionServerService;
import toniarts.openkeeper.game.state.session.GameSessionServiceListener;
import toniarts.openkeeper.game.state.session.SaveGame;
import toniarts.openkeeper.tools.convert.map.IKwdFile;
import toniarts.openkeeper.tools.convert.map.Player;

/**
 * The game state that actually runs the game. Has no relation to visuals.
 *
 * @author Toni Helenius <helenius.toni@gmail.com>
 */
public final class GameServerState extends AbstractAppState {

    private static final Logger logger = System.getLogger(GameServerState.class.getName());

    private static final short CHICKEN_SPELL_ID = 11;

    private Main app;

    private volatile AppStateManager stateManager;
    private final LoadingScope loading;
    private final Supplier<? extends IGameLoopManager> gameFactory;
    private final AtomicBoolean closing = new AtomicBoolean();
    private final AtomicBoolean startRequested = new AtomicBoolean();
    private final CompletableFuture<Void> stopped = new CompletableFuture<>();
    private final ReentrantReadWriteLock commands = new ReentrantReadWriteLock();
    private final List<IPlayerController> listeningPlayers = new ArrayList<>();
    private boolean cleaned, gameStarted;
    private volatile Throwable closeFailure;
    private volatile boolean gameLoaded = false;

    private final IKwdFile kwdFile;
    private final CampaignLevel levelObject;
    private final SaveGame saveGame;

    private final boolean campaign;
    private final boolean multiplayer;
    private final GameSessionServerService gameService;
    private IMapController mapController;
    private final MapListener mapListener = new MapListenerImpl();
    private final GameSessionServiceListener gameSessionListener = new GameSessionServiceListenerImpl();
    private final PlayerActionListener playerActionListener = new PlayerActionListenerImpl();
    private final SpecialListener specialListener = new SpecialListenerImpl();
    private volatile IGameLoopManager game;
    private IGameWorldController gameWorldController;
    private ICheatController cheatController;

    /**
     * Single use game states
     *
     * @param level the level to load
     * @param players players participating in this game
     * @param campaign whether this is a campaign level or not
     * @param gameService the game service
     * @param campaignLevel the campaign level, or {@code null} for non-campaign
     */
    public GameServerState(IKwdFile level, List<Keeper> players, boolean campaign, GameSessionServerService gameService, @Nullable toniarts.openkeeper.game.data.CampaignLevel campaignLevel) {
        this(level, players, campaign, gameService, campaignLevel, null, null);
    }

    /**
     * Loads a saved game
     *
     * @param level the level of the saved game
     * @param saveGame the saved game
     * @param gameService the game service, its server entities are the saved
     * ones
     */
    public GameServerState(IKwdFile level, SaveGame saveGame, GameSessionServerService gameService) {
        this(level, saveGame.getPlayers(), saveGame.getCampaignLevel() != null, gameService, saveGame.getCampaignLevel(), saveGame, null);
    }

    GameServerState(IKwdFile level, List<Keeper> players, boolean campaign, GameSessionServerService gameService,
            @Nullable CampaignLevel campaignLevel, Supplier<? extends IGameLoopManager> factory) {
        this(level, players, campaign, gameService, campaignLevel, null, factory);
    }

    private GameServerState(IKwdFile level, List<Keeper> players, boolean campaign, GameSessionServerService gameService,
            @Nullable CampaignLevel campaignLevel, @Nullable SaveGame saveGame, @Nullable Supplier<? extends IGameLoopManager> factory) {
        this.kwdFile = level;
        this.levelObject = campaignLevel;
        this.saveGame = saveGame;
        this.campaign = campaign;
        this.gameService = gameService;
        List<Keeper> loadPlayers = players == null ? null : List.copyOf(players);
        if (factory != null) {
            gameFactory = factory;
        } else if (saveGame != null) {
            gameFactory = () -> new GameLoopManager(level, gameService, saveGame);
        } else {
            gameFactory = () -> new GameLoopManager(level, gameService, loadPlayers, campaign);
        }
        loading = new LoadingScope(task -> stateManager.getApplication().enqueue(task), this::loadFailed);

        // Set multiplayer
        int humanPlayers = 0;
        if (players != null) {
            for (Keeper player : players) {
                if (!player.isAi()) {
                    humanPlayers++;
                    if (humanPlayers > 1) {
                        break;
                    }
                }
            }
        } else {
            humanPlayers = 1;
        }
        // Only single player games are saved. The saved players are all of the
        // level's, and the good and neutral players aren't AI ones either
        multiplayer = saveGame == null && humanPlayers > 1;

        // Add the listener
        gameService.addGameSessionServiceListener(gameSessionListener);

    }

    public boolean isMultiplayer() {
        return multiplayer;
    }

    /**
     * Sets the game speed, for all the players
     *
     * @param speed the speed, 1 is the speed the level is made for
     */
    public void setGameSpeed(float speed) {
        withGame(() -> {
            if (game instanceof GameLoopManager manager) {
                manager.setSpeed(speed);
            }
        });
    }

    /**
     * Whether the game has loaded and can be saved
     *
     * @return {@code true} when the game has loaded
     */
    public boolean isGameLoaded() {
        return gameLoaded;
    }

    /**
     * Gets the game time
     *
     * @return the game time in seconds, 0 until the game has loaded
     */
    public double getGameTime() {
        return gameLoaded ? game.getGameController().getGameTimer().getGameTime() : 0;
    }

    /**
     * Saves the game, see
     * {@link GameLoopManager#save(Path, CampaignLevel, Object)}
     *
     * @param file the save file
     * @param client the client's own part of the save, or {@code null} for
     * none
     * @return completes when the file is written, or right away with an
     * exception if the game hasn't loaded yet
     */
    public CompletableFuture<Void> save(Path file, @Nullable Object client) {
        if (!gameLoaded || closing.get() || !(game instanceof GameLoopManager manager)) {
            return CompletableFuture.failedFuture(new IllegalStateException("The game hasn't loaded yet!"));
        }
        return manager.save(file, levelObject, client);
    }

    @Override public void stateAttached(AppStateManager manager) {
        super.stateAttached(manager);
        stateManager = manager;
        if (closing.get()) {
            manager.getApplication().enqueue(() -> manager.detach(this));
            return;
        }
        loading.start("GameDataServerLoader", () -> {
            game = gameFactory.get();
            loading.publish(this::publishGame);
        });
    }

    /**
     * The game loops, to read the game state through
     * {@link GameLoopManager#readConsistent(java.util.function.Supplier)}
     *
     * @return the game loops, {@code null} until the game has loaded
     */
    public GameLoopManager getGameLoop() {
        return gameLoaded && game instanceof GameLoopManager manager ? manager : null;
    }

    @Override
    public void initialize(final AppStateManager stateManager, final Application app) {
        if (closing.get()) return;
        super.initialize(stateManager, app);
        this.app = (Main) app;
        this.stateManager = stateManager;
        startIfReady();
    }

    /**
     * If you are getting rid of the game state, use this so that all the related states are detached on the
     * same render loop. Otherwise the app might crash.
     */
    public void detach() {
        closeServer();
        if (stateManager != null) stateManager.detach(this);
    }

    @Override public void stateDetached(AppStateManager manager) {
        closeServer();
        if (!isInitialized()) cleanup();
    }

    /**
     * A new game that can't be built is a fault of ours, a saved game may just
     * not fit. That takes the player back to the main menu
     */
    private void loadFailed(Throwable error) {
        if (saveGame == null) {
            ((Main) stateManager.getApplication()).handleError("Failed to load the game server", error);
            return;
        }
        logger.log(Level.ERROR, "Failed to load the saved game!", error);

        // Like quitting to the main menu, the old game is already gone
        GameClientState gameClientState = stateManager.getState(GameClientState.class);
        if (gameClientState != null) {
            gameClientState.detach();
        }
        detach();
        stateManager.getState(MainMenuState.class).showLoadError(error.getMessage() != null ? error.getMessage() : error.toString());
    }

    @Override
    public void cleanup() {
        if (cleaned) return;
        cleaned = true;
        closeServer();
        super.cleanup();
    }

    private void publishGame() {
        gameWorldController = game.getGameController().getGameWorldController();
        mapController = gameWorldController.getMapController();

        // Like DK II (0x50C800), the gold density option counts in skirmish and multiplayer games only. A saved game
        // has the gold it had
        if (!campaign && saveGame == null) {
            mapController.setGoldDensity(Settings.getInstance().getInteger(Settings.Setting.GOLD_DENSITY));
        }
        gameWorldController.addListener(playerActionListener);
        gameWorldController.addSpecialListener(specialListener);
        if (saveGame == null) {
            giveSecretLevelReward();
        }
        cheatController = multiplayer ? new NoopCheatController() : new CheatController(kwdFile, game.getGameController(), gameService.getServerEntityData(),
                game instanceof GameLoopManager manager ? manager.getPayDaySystem() : null);
        mapController.addListener(mapListener);
        for (IPlayerController playerController : game.getGameController().getPlayerControllers().values()) {
            listeningPlayers.add(playerController);
            playerController.addListener(gameService);
        }
        gameLoaded = true;
        gameService.sendGameData(game.getGameController().getLevelInfo().getPlayers().values());
        startIfReady();
    }

    private void startIfReady() {
        if (isInitialized() && gameLoaded && startRequested.get() && !gameStarted && !closing.get()) {
            gameStarted = true;
            game.start();

            // Like DK II (0x50C800), the fog of war option counts in skirmish and multiplayer games only. A saved game
            // has the fog of war it had
            if (!campaign && saveGame == null) {
                boolean fogOfWar = Settings.getInstance().getBoolean(Settings.Setting.FOG_OF_WAR);
                runPlayerAction(() -> mapController.setFogOfWar(fogOfWar));
            }
        }
    }

    /**
     * Queues a player action for the next game logic tick, once the game has
     * loaded and until it closes
     *
     * @param action the player action
     */
    private void runPlayerAction(Runnable action) {
        withGame(() -> {
            if (game instanceof GameLoopManager manager) {
                manager.runPlayerAction(action);
            } else {
                action.run();
            }
        });
    }

    private void withGame(Runnable command) {
        if (closing.get() || !gameLoaded) return;
        var lock = commands.readLock(); lock.lock();
        try { if (!closing.get() && gameLoaded) command.run(); }
        finally { lock.unlock(); }
    }

    private void closeServer() {
        if (!closing.compareAndSet(false, true)) return;
        setEnabled(false);
        try { gameService.removeGameSessionServiceListener(gameSessionListener); }
        catch (RuntimeException | Error failure) { closeFailure = failure; }
        finally {
            loading.close();
            loading.whenStopped().thenRun(() -> Thread.ofVirtual().name("GameServerRetirement").start(this::retireGame));
        }
    }

    private void retireGame() {
        // Wait for admitted commands and loop joins here, never on the render thread.
        var lock = commands.writeLock(); lock.lock();
        Throwable failure = closeFailure;
        try {
            var actions = new ArrayList<Runnable>();
            if (game != null) actions.add(game::stop);
            if (mapController != null) actions.add(() -> mapController.removeListener(mapListener));
            if (gameWorldController != null) {
                actions.add(() -> gameWorldController.removeListener(playerActionListener));
                actions.add(() -> gameWorldController.removeSpecialListener(specialListener));
            }
            for (var player : listeningPlayers) actions.add(() -> player.removeListener(gameService));
            for (Runnable action : actions) {
                try { action.run(); }
                catch (Throwable error) {
                    if (failure == null) failure = error;
                    else if (failure != error) failure.addSuppressed(error);
                }
            }
            listeningPlayers.clear();
        } catch (Throwable error) {
            if (failure == null) failure = error;
            else if (failure != error) failure.addSuppressed(error);
        } finally { lock.unlock(); }
        if (failure == null) stopped.complete(null);
        else {
            stopped.completeExceptionally(failure);
            logger.log(Level.ERROR, "Failed to retire the game server", failure);
        }
    }

    /** Actual loader, admitted-command, simulation-thread and listener retirement. No GPU completion claim. */
    public CompletionStage<Void> whenStopped() { return stopped.minimalCompletionStage(); }

    /**
     * Gives the player the Chicken spell on a campaign or a secret level when
     * the finished secret levels have earned it, whatever the level says about
     * the spell
     */
    private void giveSecretLevelReward() {
        if (levelObject != null && levelObject.getType() != CampaignLevel.LevelType.MPD
                && SecretLevels.isChickenSpellEarned(Main.getUserSettings()::getSecredLevelStatus)) {
            game.getGameController().getPlayerController(Player.KEEPER1_ID).getSpellControl()
                    .setTypeAvailable(kwdFile.getKeeperSpellById(CHICKEN_SPELL_ID), true, true);
        }
    }

    /**
     * Listen for basically clients' requests
     */
    private final class GameSessionServiceListenerImpl implements GameSessionServiceListener {

        // The actions are queued for the next tick, and the client may reuse the points it passed in (the selection
        // area does), so the queued action gets its own copies

        private static Vector2f copy(Vector2f vector) {
            return vector != null ? vector.clone() : null;
        }

        private static Point copy(Point point) {
            return point != null ? new Point(point.x, point.y) : null;
        }

        @Override
        public void onStartGame() {
            startRequested.set(true);
            if (stateManager != null) loading.publish(GameServerState.this::startIfReady);
        }

        @Override
        public void onSelectTiles(Vector2f start, Vector2f end, boolean select, short playerId) {
            Vector2f from = start.clone();
            Vector2f to = end.clone();
            runPlayerAction(() -> mapController.selectTiles(from, to, select, playerId));
        }

        @Override
        public void onBuild(Vector2f start, Vector2f end, short roomId, short playerId) {
            Vector2f from = start.clone();
            Vector2f to = end.clone();
            runPlayerAction(() -> gameWorldController.build(from, to, playerId, roomId));
        }

        @Override
        public void onSell(Vector2f start, Vector2f end, short playerId) {
            Vector2f from = start.clone();
            Vector2f to = end.clone();
            runPlayerAction(() -> gameWorldController.sell(from, to, playerId));
        }

        @Override
        public void onInteract(EntityId entity, short playerId) {
            runPlayerAction(() -> gameWorldController.interact(entity, playerId));
        }

        @Override
        public void onPickUp(EntityId entity, short playerId) {
            runPlayerAction(() -> gameWorldController.pickUp(entity, playerId));
        }

        @Override
        public void onDrop(EntityId entity, Point tile, Vector2f coordinates, EntityId dropOnEntity, float rotation, short playerId) {
            Point dropTile = copy(tile);
            Vector2f dropCoordinates = copy(coordinates);
            runPlayerAction(() -> gameWorldController.drop(entity, dropTile, dropCoordinates, dropOnEntity, rotation, playerId));
        }

        @Override
        public void onCastKeeperSpell(short keeperSpellId, EntityId target, Point tile, Vector2f position, short playerId) {
            Point castTile = copy(tile);
            Vector2f castPosition = copy(position);
            runPlayerAction(() -> gameWorldController.castKeeperSpell(keeperSpellId, target, castTile, castPosition, playerId));
        }

        @Override
        public void onPlaceDoor(short doorId, Point tile, short playerId) {
            Point doorTile = copy(tile);
            runPlayerAction(() -> gameWorldController.placeDoor(doorId, doorTile, playerId));
        }

        @Override
        public void onPlaceTrap(short trapId, Point tile, short playerId) {
            Point trapTile = copy(tile);
            runPlayerAction(() -> gameWorldController.placeTrap(trapId, trapTile, playerId));
        }

        @Override
        public void onGuiButtonPressed(short category, short buttonId, short playerId) {
            if (gameLoaded) {
                game.getGameController().onGuiButtonPressed(playerId, category, buttonId);
            }
        }

        @Override
        public void onTransitionEnd(short playerId) {
            // We are not really interested in this, the status is also tracked in the local clients
        }

        @Override
        public void onPauseRequest(short playerId) {
            // TODO: We should only allow the server owner etc. to pause, otherwise, send a system message that player x wants to pause?
            withGame(() -> game.pause());

        }

        @Override
        public void onResumeRequest(short playerId) {
            // TODO: We should only allow the server owner etc. to pause, otherwise, send a system message that player x wants to pause?
            withGame(() -> game.resume());
        }

        @Override
        public void onExitGame(short playerId) {
            // The others play on, the game ends when the host's own client leaves it
        }

        @Override
        public void onGetGold(int amount, short playerId) {
            runPlayerAction(() -> gameWorldController.getGold(amount, playerId));
        }

        @Override
        public void onGiveGold(short receiverId, int amount, short playerId) {
            runPlayerAction(() -> {
                int given = gameWorldController.giveGold(playerId, receiverId, amount);
                if (given > 0) {
                    gameService.goldGiven(playerId, receiverId, given);
                }
            });
        }

        @Override
        public void onCancelCallToArms(short playerId) {
            withGame(() -> gameWorldController.getObjectsController().cancelCallToArms(playerId));
        }

        @Override
        public void onCheatTriggered(CheatState.CheatType cheat, short playerId) {
            runPlayerAction(() -> cheatController.onCheat(cheat, playerId));
        }

        @Override
        public void onSpawnCreatureCheatTriggered(short creatureId, int level, int amount, short playerId) {
            runPlayerAction(() -> cheatController.spawnCreature(creatureId, level, amount, playerId));
        }

        @Override
        public void onAddGoldCheatTriggered(int amount, short playerId) {
            runPlayerAction(() -> cheatController.addGold(amount, playerId));
        }

        @Override
        public void onAddManaCheatTriggered(int amount, short playerId) {
            runPlayerAction(() -> cheatController.addMana(amount, playerId));
        }

        @Override
        public void onGiveMana(short receiverId, int amount, short playerId) {
            runPlayerAction(() -> {
                int given = gameWorldController.giveMana(playerId, receiverId, amount);
                if (given > 0) {
                    gameService.manaGiven(playerId, receiverId, given);
                }
            });
        }

        @Override
        public void onSetPossessedMovement(Vector2f direction, float rotation, float pitch, byte speedMode, short playerId) {
            withGame(() -> {
                EntityId possessed = gameWorldController.getCreaturesController().getPossessedCreature(playerId);
                if (possessed != null) {
                    gameWorldController.getCreaturesController().createController(possessed).setPossessedMovement(direction, rotation, pitch, speedMode);
                }
            });
        }

        @Override
        public void onSetPossessedAttack(boolean attacking, int spell, short playerId) {
            runPlayerAction(() -> {
                EntityId possessed = gameWorldController.getCreaturesController().getPossessedCreature(playerId);
                if (possessed != null) {
                    gameWorldController.getCreaturesController().createController(possessed).setPossessedAttack(attacking, spell);
                }
            });
        }

        @Override
        public void onAddPossessedFollower(short playerId) {
            runPlayerAction(() -> {
                EntityId possessed = gameWorldController.getCreaturesController().getPossessedCreature(playerId);
                if (possessed != null) {
                    gameWorldController.getCreaturesController().createController(possessed).addPossessedFollower();
                }
            });
        }

        @Override
        public void onUsePossessedAbility(int ability, short playerId) {
            runPlayerAction(() -> {
                EntityId possessed = gameWorldController.getCreaturesController().getPossessedCreature(playerId);
                if (possessed != null) {
                    gameWorldController.getCreaturesController().createController(possessed).usePossessedAbility(ability);
                }
            });
        }

        @Override
        public void onDismissPossessedGroup(short playerId) {
            runPlayerAction(() -> {
                EntityId possessed = gameWorldController.getCreaturesController().getPossessedCreature(playerId);
                if (possessed != null) {
                    gameWorldController.getCreaturesController().createController(possessed).dismissPossessedGroup();
                }
            });
        }

        @Override
        public void onEndPossession(short playerId) {
            runPlayerAction(() -> {
                EntityId possessed = gameWorldController.getCreaturesController().getPossessedCreature(playerId);
                if (possessed != null) {
                    gameWorldController.getCreaturesController().createController(possessed).setPossession(false);
                }
            });
        }

        @Override
        public void onBreakPrisonOpen(short playerId) {
            runPlayerAction(() -> {
                EntityId possessed = gameWorldController.getCreaturesController().getPossessedCreature(playerId);
                if (possessed != null) {
                    gameWorldController.getCreaturesController().createController(possessed).breakPrisonOpen();
                }
            });
        }
    }

    /**
     * Listen for the map changes
     */
    private final class MapListenerImpl implements MapListener {

        @Override
        public void onTilesChange(List<Point> updatedTiles) {
            gameService.updateTiles(updatedTiles);
        }

        @Override
        public void onTileFlash(List<Point> points, boolean enabled, short keeperId) {
            gameService.flashTiles(points, enabled, keeperId);
        }

        @Override
        public void onTilesReveal(List<Point> points, boolean explore, short keeperId) {
            gameService.revealTiles(points, explore, keeperId);
        }

        @Override
        public void onSightOfEvil(Point centre, int radius, int durationTicks, short keeperId) {
            gameService.revealSightOfEvil(centre, radius, durationTicks, keeperId);
        }

        @Override
        public void onFogOfWarDisabled(short keeperId) {
            gameService.disableFogOfWar(keeperId);
        }

        @Override
        public void onFogOfWarReset(short keeperId) {
            gameService.resetFogOfWar(keeperId);
        }
    }

    /**
     * Locate Hidden Land discovers the secret level of a campaign level. This
     * is stored right away in the user's campaign progress, as in the original.
     */
    private final class SpecialListenerImpl implements SpecialListener {

        @Override
        public void onSpecialActivated(short playerId, short objectId) {
            if (levelObject == null || objectId != ObjectsController.OBJECT_SPECIAL_LOCATE_HIDDEN_LAND_ID) {
                return;
            }

            Settings settings = Main.getUserSettings();
            if (SecretLevels.discover(levelObject, settings::getSecredLevelStatus, settings::setSecredLevelStatus).isPresent()) {
                try {
                    settings.save();
                } catch (IOException ex) {
                    logger.log(Level.ERROR, "Failed to save the discovered secret level!", ex);
                }
            }
        }

    }

    /**
     * Listen for the player actions
     */
    private final class PlayerActionListenerImpl implements PlayerActionListener {

        @Override
        public void onBuild(short keeperId, List<Point> tiles) {
            gameService.onBuild(keeperId, tiles);
        }

        @Override
        public void onSold(short keeperId, List<Point> tiles) {
            gameService.onSold(keeperId, tiles);
        }

    }

}
