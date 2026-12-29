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
package toniarts.openkeeper.game.controller;

import com.badlogic.gdx.ai.GdxAI;
import com.jme3.util.SafeArrayList;
import com.simsilica.es.EntityData;
import com.simsilica.es.EntityId;
import com.simsilica.es.filter.AndFilter;
import com.simsilica.es.filter.FieldFilter;
import toniarts.openkeeper.game.component.AllianceOffer;
import toniarts.openkeeper.game.component.CreatureExperience;
import toniarts.openkeeper.game.component.CrownHolder;
import toniarts.openkeeper.game.component.GameEnded;
import toniarts.openkeeper.game.component.Gold;
import toniarts.openkeeper.game.component.HauledBy;
import toniarts.openkeeper.game.component.InHand;
import toniarts.openkeeper.game.component.KeeperComponent;
import toniarts.openkeeper.game.component.KeeperResult;
import toniarts.openkeeper.game.component.ObjectComponent;
import toniarts.openkeeper.game.component.TaskComponent;
import toniarts.openkeeper.game.controller.player.PlayerHandControl;
import toniarts.openkeeper.game.controller.player.PlayerResearchControl;
import toniarts.openkeeper.game.controller.player.PlayerStatsControl;
import toniarts.openkeeper.game.data.ActionPoint;
import toniarts.openkeeper.game.data.GameResult;
import toniarts.openkeeper.game.data.GameTimer;
import toniarts.openkeeper.game.data.Keeper;
import toniarts.openkeeper.game.event.GameEventService;
import toniarts.openkeeper.game.event.GameEventType;
import toniarts.openkeeper.game.event.ServerGameEventService;
import toniarts.openkeeper.game.logic.IEntityPositionLookup;
import toniarts.openkeeper.game.logic.IGameLogicUpdatable;
import toniarts.openkeeper.game.logic.PositionSystem;
import toniarts.openkeeper.game.map.IMapTileController;
import toniarts.openkeeper.game.navigation.INavigationService;
import toniarts.openkeeper.game.navigation.NavigationService;
import toniarts.openkeeper.game.state.session.PlayerService;
import toniarts.openkeeper.game.state.session.SaveGame;
import toniarts.openkeeper.game.task.ITaskManager;
import toniarts.openkeeper.game.task.TaskManager;
import toniarts.openkeeper.game.trigger.TriggerControl;
import toniarts.openkeeper.game.trigger.actionpoint.ActionPointTriggerLogicController;
import toniarts.openkeeper.game.trigger.creature.CreatureTriggerLogicController;
import toniarts.openkeeper.game.trigger.door.DoorTriggerLogicController;
import toniarts.openkeeper.game.trigger.object.ObjectTriggerLogicController;
import toniarts.openkeeper.game.trigger.party.PartyTriggerLogicController;
import toniarts.openkeeper.game.trigger.player.PlayerCreatureEventQueue;
import toniarts.openkeeper.game.trigger.player.PlayerTriggerLogicController;
import toniarts.openkeeper.tools.convert.map.GameLevel;
import toniarts.openkeeper.tools.convert.map.GameObject;
import toniarts.openkeeper.tools.convert.map.IKwdFile;
import toniarts.openkeeper.tools.convert.map.KeeperSpell;
import toniarts.openkeeper.tools.convert.map.Player;
import toniarts.openkeeper.tools.convert.map.Room;
import toniarts.openkeeper.tools.convert.map.Thing;
import toniarts.openkeeper.tools.convert.map.TriggerGeneric;
import toniarts.openkeeper.tools.convert.map.Variable;

import java.lang.System.Logger;
import java.lang.System.Logger.Level;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * The game controller, runs the game simulation itself
 *
 * @author Toni Helenius <helenius.toni@gmail.com>
 */
public final class GameController implements IGameLogicUpdatable, IGameController {

    private static final Logger logger = System.getLogger(GameController.class.getName());

    private final LevelInfo levelInfo;
    private final boolean campaign;

    private final Map<Short, IPlayerController> playerControllers = HashMap.newHashMap(6);
    private final Map<Variable.MiscVariable.MiscType, Variable.MiscVariable> gameSettings;
    private final EntityData entityData;
    private final PlayerService playerService;

    private EffectGeneratorsController effectGenerators;
    private TriggerControl triggerControl = null;
    private final List<TriggerControl> triggerControls = new ArrayList<>();
    private PlayerTriggerLogicController playerTriggers;
    private CreatureTriggerLogicController creatureTriggers;
    private final PlayerCreatureEventQueue playerCreatureEvents = new PlayerCreatureEventQueue();
    private final List<IGameLogicUpdatable> controllers = new ArrayList<>();

    private GameWorldController gameWorldController;
    private GameTimeController gameTimer;
    private INavigationService navigationService;
    private PositionSystem positionSystem;
    private GameEventService gameEventService;

    private volatile GameResult gameResult = null;
    private TaskManager taskManager;

    /**
     * Single use game states
     *
     * @param level the level to load
     * @param players player participating in this game, can be {@code null}
     * @param campaign whether this is a campaign level
     * @param entityData
     * @param gameSettings
     * @param playerService
     */
    public GameController(IKwdFile level, List<Keeper> players, boolean campaign, EntityData entityData,
            Map<Variable.MiscVariable.MiscType, Variable.MiscVariable> gameSettings,
            PlayerService playerService) {
        this(level, players, campaign, entityData, gameSettings, playerService, null);
    }

    /**
     * Loads a saved game
     *
     * @param level the level of the saved game
     * @param saveGame the saved game
     * @param entityData the saved entities, see
     * {@link SaveGame#createEntityData()}
     * @param gameSettings
     * @param playerService
     */
    public GameController(IKwdFile level, SaveGame saveGame, EntityData entityData,
            Map<Variable.MiscVariable.MiscType, Variable.MiscVariable> gameSettings,
            PlayerService playerService) {
        this(level, saveGame.getPlayers(), saveGame.getCampaignLevel() != null, entityData, gameSettings, playerService, saveGame);
    }

    private GameController(IKwdFile level, List<Keeper> players, boolean campaign, EntityData entityData,
            Map<Variable.MiscVariable.MiscType, Variable.MiscVariable> gameSettings,
            PlayerService playerService, SaveGame saveGame) {

        levelInfo = new LevelInfo(level);
        this.campaign = campaign;
        this.entityData = entityData;
        this.gameSettings = gameSettings;
        this.playerService = playerService;
        if (players != null) {
            for (Keeper keeper : players) {
                levelInfo.players.put(keeper.getId(), keeper);
            }
        }
        createNewGame(saveGame);
    }

    @Override
    public void onGuiButtonPressed(short playerId, short category, short buttonId) {
        if (playerTriggers != null) {
            playerTriggers.onGuiButtonPressed(playerId, category, buttonId);
        }
    }

    @Override
    public void onCreatureDropped(short playerId) {
        playerCreatureEvents.enqueueDropped(playerId);
    }

    @Override
    public void onCreaturePickedUp(short playerId) {
        playerCreatureEvents.enqueuePickedUp(playerId);
    }

    @Override
    public void onCreatureSacked(short playerId) {
        if (playerTriggers != null) {
            playerTriggers.onCreatureEvent(playerId, TriggerGeneric.TargetType.PLAYER_CREATURE_SACKED);
        }
    }

    @Override
    public void onEnemyBreached(short playerId) {
        if (playerTriggers != null) {
            playerTriggers.onEnemyBreached(playerId);
        }
    }

    @Override
    public void onDungeonBreached(short playerId) {
        if (playerTriggers != null) {
            playerTriggers.onDungeonBreached(playerId);
        }
    }

    public void createNewGame() {
        createNewGame(null);
    }

    private void createNewGame(SaveGame saveGame) {
        levelInfo.load();
        // The players
        setupPlayers(saveGame == null);

        gameEventService = new ServerGameEventService(entityData, playerService);
        gameTimer = saveGame != null ? new GameTimeController(saveGame.getGameTime()) : new GameTimeController();
        // The world
        gameWorldController = new GameWorldController(this, levelInfo, entityData, gameSettings, playerControllers, gameTimer, gameEventService,
                saveGame);

        positionSystem = new PositionSystem(gameWorldController.getMapController(), entityData,
                gameWorldController.getCreaturesController(), gameWorldController.getDoorsController(),
                gameWorldController.getObjectsController(), levelInfo);
        gameWorldController.setEntityPositionLookup(positionSystem);
        gameWorldController.setRoomAttackMessages(new RoomAttackMessages(entityData, playerService, gameTimer,
                levelInfo.kwdFile.getGameLevel().getTicksPerSec()));

        // Navigation
        navigationService = new NavigationService(gameWorldController.getMapController(), positionSystem);

        // Initialize tasks. The tasks of a loaded game are made anew, so its creatures get theirs back below or pick new
        // ones, and put down what they carried for the old ones
        Map<EntityId, TaskComponent> savedTasks = new TreeMap<>();
        if (saveGame != null) {
            for (EntityId entityId : entityData.findEntities(null, TaskComponent.class)) {
                savedTasks.put(entityId, entityData.getComponent(entityId, TaskComponent.class));
                entityData.removeComponent(entityId, TaskComponent.class);
            }
            for (EntityId entityId : entityData.findEntities(null, HauledBy.class)) {
                entityData.removeComponent(entityId, HauledBy.class);
            }
        }
        taskManager = new TaskManager(entityData, gameWorldController, gameWorldController.getMapController(),
                gameWorldController.getObjectsController(), gameWorldController.getCreaturesController(),
                navigationService, playerControllers.values(), levelInfo, positionSystem, gameSettings, gameTimer);

        // The hero parties of a loaded game, before the party triggers take them
        if (saveGame != null) {
            gameWorldController.getCreaturesController().restoreParties(saveGame);
        }

        // The triggers
        PartyTriggerLogicController partyTriggers = new PartyTriggerLogicController(this, levelInfo, gameTimer,
                gameWorldController.getMapController(), gameWorldController.getCreaturesController(), playerService);
        creatureTriggers = new CreatureTriggerLogicController(this, levelInfo, gameTimer,
                gameWorldController.getMapController(), gameWorldController.getCreaturesController(),
                playerService, entityData);
        ObjectTriggerLogicController objectTriggers = new ObjectTriggerLogicController(this, levelInfo, gameTimer,
                gameWorldController.getMapController(), gameWorldController.getCreaturesController(),
                playerService, entityData, gameWorldController.getObjectsController());
        DoorTriggerLogicController doorTriggers = new DoorTriggerLogicController(this, levelInfo, gameTimer,
                gameWorldController.getMapController(), gameWorldController.getCreaturesController(),
                playerService, entityData, gameWorldController.getDoorsController());
        ActionPointTriggerLogicController actionPointTriggers = new ActionPointTriggerLogicController(this, levelInfo, gameTimer,
                gameWorldController.getMapController(), gameWorldController.getCreaturesController(),
                playerService, positionSystem);
        playerTriggers = new PlayerTriggerLogicController(this, levelInfo, gameTimer,
                gameWorldController.getMapController(), gameWorldController.getCreaturesController(),
                playerService, entityData);
        controllers.add(partyTriggers);
        controllers.add(creatureTriggers);
        controllers.add(objectTriggers);
        controllers.add(doorTriggers);
        controllers.add(actionPointTriggers);
        controllers.add(playerTriggers);
        controllers.add(gameTimer);
        effectGenerators = new EffectGeneratorsController(levelInfo.kwdFile.getThings(Thing.EffectGenerator.class),
                gameWorldController.getMapController(), gameTimer, gameEventService);
        controllers.add(effectGenerators);
        controllers.add(positionSystem);
        controllers.add((IGameLogicUpdatable) navigationService);

        int triggerId = levelInfo.kwdFile.getGameLevel().getTriggerId();
        if (triggerId != 0) {
            triggerControl = new TriggerControl(this, levelInfo, gameTimer, gameWorldController.getMapController(), gameWorldController.getCreaturesController(), playerService, triggerId);
            triggerControls.add(triggerControl);
        }
        triggerControls.addAll(partyTriggers.getTriggerControls());
        triggerControls.addAll(creatureTriggers.getTriggerControls());
        triggerControls.addAll(objectTriggers.getTriggerControls());
        triggerControls.addAll(doorTriggers.getTriggerControls());
        triggerControls.addAll(actionPointTriggers.getTriggerControls());
        triggerControls.addAll(playerTriggers.getTriggerControls());

        if (saveGame != null) {
            taskManager.restoreTasks(savedTasks);
            restore(saveGame);
        }
    }

    /**
     * Puts back the state of a loaded game that isn't in the entities
     *
     * @param saveGame the loaded game
     */
    private void restore(SaveGame saveGame) {
        saveGame.restoreLevelInfo(levelInfo);
        playerService.setSystemMessagesEnabled(levelInfo.isSystemMessagesEnabled());
        for (short generatorId : levelInfo.getDisabledEffectGenerators()) {
            effectGenerators.setEnabled(generatorId, false);
        }

        // The triggers look at the statistics
        saveGame.restorePlayerStats(playerControllers.values());
        saveGame.restoreTriggers(triggerControls);

        // What the keepers hold in hand, the first one picked up has the highest index
        for (IPlayerController playerController : playerControllers.values()) {
            PlayerHandControl handControl = playerController.getHandControl();
            if (handControl != null) {
                entityData.findEntities(new FieldFilter(InHand.class, "playerId", playerController.getKeeper().getId()), InHand.class).stream()
                        .sorted(Comparator.comparingInt((EntityId entityId) -> entityData.getComponent(entityId, InHand.class).index).reversed())
                        .forEach(entityId -> handControl.push(entityId,
                                entityData.getComponent(entityId, InHand.class).startTime));
            }
        }
    }

    private void setupPlayers(boolean newGame) {
        // Setup players
        boolean addMissingPlayers = levelInfo.players.isEmpty(); // Add all if none is given (campaign...)
        for (Map.Entry<Short, Player> entry : levelInfo.kwdFile.getPlayers().entrySet()) {
            Keeper keeper = null;
            if (levelInfo.players.containsKey(entry.getKey())) {
                keeper = levelInfo.players.get(entry.getKey());
                keeper.setPlayer(entry.getValue());
            } else if (addMissingPlayers || entry.getKey() < Player.KEEPER1_ID) {
                keeper = new Keeper(entry.getValue());
                levelInfo.players.put(entry.getKey(), keeper);
            }

            // Init
            if (keeper != null) {

                // The player's own entity, the player's state is kept in its components. A loaded game has it already
                if (newGame) {
                    entityData.setComponents(entityData.createEntity(), new KeeperComponent(keeper.getId()), new Gold(0, 0));
                }
                PlayerController playerController = new PlayerController(levelInfo.kwdFile, keeper, levelInfo.kwdFile.getImp(), entityData, gameSettings);
                playerControllers.put(entry.getKey(), playerController);

                // Spells are all available for research unless otherwise stated, a loaded player has them already
                for (KeeperSpell spell : levelInfo.kwdFile.getKeeperSpells()) {
                    if (newGame && spell.getBonusRTime() != 0) {
                        playerController.getSpellControl().setTypeAvailable(spell, true, false);
                    }
                }
            }
        }

        // A loaded game has the alliances, availabilities and research in the players already
        if (!newGame) {
            return;
        }

        // Set the alliances
        for (Variable.PlayerAlliance playerAlliance : levelInfo.kwdFile.getPlayerAlliances()) {
            short player1 = (short) playerAlliance.getPlayerIdOne();
            short player2 = (short) playerAlliance.getPlayerIdTwo();
            createAlliance(player1, player2);
        }
        EnumSet<GameLevel.LevFlag> levelFlags = levelInfo.kwdFile.getGameLevel().getLvlFlags();
        if (levelFlags.contains(GameLevel.LevFlag.IS_SKIRMISH_LEVEL) || levelFlags.contains(GameLevel.LevFlag.IS_MULTIPLAYER_LEVEL)) {
            applyStartingAlliances(levelInfo.players);
        }

        // Set player availabilities
        // TODO: the player customized game settings
        for (Variable.Availability availability : levelInfo.kwdFile.getAvailabilities()) {
            if (availability.getPlayerId() == 0) {

                // All players
                for (Keeper player : levelInfo.players.values()) {
                    setAvailability(player, availability);
                }
            } else {
                Keeper player = levelInfo.players.get((short) availability.getPlayerId());

                // Not all the players are participating...
                if (player != null) {
                    setAvailability(player, availability);
                }
            }
        }

        // The Reaper Talisman gives the campaign player one free Reaper on the levels that say so
        IPlayerController campaignPlayer = playerControllers.get(Player.KEEPER1_ID);
        if (campaign && campaignPlayer != null && levelInfo.kwdFile.getGameLevel().getLvlFlags().contains(GameLevel.LevFlag.ONE_SHOT_HORNY)) {
            campaignPlayer.getSpellControl().setTypeAvailable(levelInfo.kwdFile.getKeeperSpellById(ReaperSummoner.ONE_SHOT_REAPER_SPELL_ID), true);
        }

        // Initialize the player research
        for (IPlayerController playerController : playerControllers.values()) {
            PlayerResearchControl researchControl = playerController.getResearchControl();
            if (researchControl != null) {
                researchControl.initialize();
            }
        }
    }

    private void setAvailability(Keeper player, Variable.Availability availability) {
        IPlayerController playerController = playerControllers.get(player.getId());
        boolean available = availability.getValue() == Variable.Availability.AvailabilityValue.AVAILABLE || availability.getValue() == Variable.Availability.AvailabilityValue.RESEARCHABLE;
        boolean discovered = availability.getValue() == Variable.Availability.AvailabilityValue.AVAILABLE;
        switch (availability.getType()) {
            case CREATURE: {
                playerController.getCreatureControl().setTypeAvailable(levelInfo.kwdFile.getCreature((short) availability.getTypeId()), available);
                break;
            }
            case ROOM: {
                Room room = levelInfo.kwdFile.getRoomById((short) availability.getTypeId());
                if (availability.getValue() == Variable.Availability.AvailabilityValue.UNAVAILABLE_ROOM) {
                    playerController.getRoomControl().setTypeAvailableWhenOwned(room);
                } else {
                    playerController.getRoomControl().setTypeAvailable(room, available, discovered);
                }
                break;
            }
            case SPELL: {
                playerController.getSpellControl().setTypeAvailable(levelInfo.kwdFile.getKeeperSpellById(availability.getTypeId()), available, discovered);
                break;
            }
            case DOOR: {
                playerController.getDoorControl().setTypeAvailable(levelInfo.kwdFile.getDoorById((short) availability.getTypeId()), available, discovered);
                break;
            }
            case TRAP: {
                playerController.getTrapControl().setTypeAvailable(levelInfo.kwdFile.getTrapById((short) availability.getTypeId()), available, discovered);
                break;
            }
        }
    }

    @Override
    public IPlayerController getPlayerController(short playerId) {
        return playerControllers.get(playerId);
    }

    @Override
    public Map<Short, IPlayerController> getPlayerControllers() {
        return playerControllers;
    }

    @Override
    public void processTick(float tpf) {

        gameWorldController.processRoomActions();

        // Update time for AI
        GdxAI.getTimepiece().update(tpf);

        // Time limit is a special timer, it just ticks towards 0 if it is set
        updateTimeLimit(tpf);

        // Advance game timers
        for (GameTimer timer : levelInfo.timers.getArray()) {
            timer.update(tpf);
        }

        playerCreatureEvents.drain(playerTriggers::onCreatureEvent);

        // One failing script trigger or controller must not stop the rest of the tick
        if (triggerControl != null) {
            try {
                triggerControl.update(tpf);
            } catch (RuntimeException ex) {
                logger.log(Level.ERROR, "Level script failed on this tick!", ex);
            }
        }

        controllers.stream().forEach(controller -> {
            try {
                controller.processTick(tpf);
            } catch (RuntimeException ex) {
                logger.log(Level.ERROR, "Controller " + controller.getClass().getSimpleName() + " failed on this tick!", ex);
            }
        });
    }

    private void updateTimeLimit(float tpf) {
        Float previous = levelInfo.timeLimit;
        if (previous == null) {
            return;
        }

        levelInfo.timeLimit = advanceTimeLimit(previous, tpf);

        announceTimeLimitWarning(levelInfo.timerSpeechEnabled, previous, levelInfo.timeLimit,
                levelInfo.players.values(), gameEventService);

        // The game itself does nothing more than note that the time is up,
        // the level script is what loses or wins the level
        if (isTimeLimitReached(previous, levelInfo.timeLimit)) {
            logger.log(Level.INFO, "Level time limit reached");
        }
    }

    /** Sends a countdown warning only to human keepers when timer speech is enabled. */
    static void announceTimeLimitWarning(boolean enabled, float previous, float current,
            Collection<Keeper> players, GameEventService events) {
        if (!enabled) {
            return;
        }
        int warning = crossedTimeLimitWarning(previous, current);
        if (warning == 0) {
            return;
        }
        for (Keeper player : players) {
            if (!player.isAi() && player.getId() != 0 && player.getId() != Player.NEUTRAL_PLAYER_ID) {
                events.emitToPlayer(GameEventType.TIME_LIMIT_WARNING, null, warning, player.getId());
            }
        }
    }

    /**
     * Returns the latest countdown warning crossed this tick, in seconds.
     * A delayed tick produces one current warning rather than a backlog.
     */
    static int crossedTimeLimitWarning(float previous, float current) {
        if (current <= 0f || previous <= current) {
            return 0;
        }
        for (int seconds = 1; seconds <= 10; seconds++) {
            if (previous > seconds && current <= seconds) {
                return seconds;
            }
        }
        for (int minutes = 1; minutes <= 30; minutes++) {
            if (minutes > 5 && minutes != 10 && minutes != 20 && minutes != 30) {
                continue;
            }
            int seconds = minutes * 60;
            if (previous > seconds && current <= seconds) {
                return seconds;
            }
        }
        return 0;
    }

    /**
     * Makes the alliances set before a skirmish or multiplayer game mutual, and
     * allies every keeper with the neutral player
     *
     * @param players the participating players by id
     */
    static void applyStartingAlliances(Map<Short, Keeper> players) {
        Keeper neutral = players.get(Player.NEUTRAL_PLAYER_ID);
        for (Keeper keeper : players.values()) {
            if (keeper.getId() < Player.KEEPER1_ID) {
                continue;
            }
            for (Keeper other : players.values()) {
                if (other.getId() >= Player.KEEPER1_ID && other != keeper && other.isAlly(keeper.getId())) {
                    keeper.createAlliance(other.getId());
                }
            }
            if (neutral != null) {
                keeper.createAlliance(Player.NEUTRAL_PLAYER_ID);
                neutral.createAlliance(keeper.getId());
            }
        }
    }

    /**
     * Counts the level time limit down. It rests on zero
     *
     * @param timeLimit the time left
     * @param tpf the time passed
     * @return the time left now
     */
    static float advanceTimeLimit(float timeLimit, float tpf) {
        return Math.max(timeLimit - tpf, 0f);
    }

    /**
     * Tells if the level time limit ran out just now
     *
     * @param previous the time left before
     * @param current the time left now
     * @return true on the tick the time ran out, false before and after
     */
    static boolean isTimeLimitReached(float previous, float current) {
        return previous > 0f && current <= 0f;
    }

    @Override
    public void setEffectGeneratorEnabled(short generatorId, boolean enabled) {
        effectGenerators.setEnabled(generatorId, enabled);
        if (enabled) {
            levelInfo.getDisabledEffectGenerators().remove(generatorId);
        } else {
            levelInfo.getDisabledEffectGenerators().add(generatorId);
        }
    }

    @Override
    public void setCrownHolder(short playerId) {
        EntityId entity = entityData.findEntity(null, CrownHolder.class);
        if (playerId == 0) {
            if (entity != null) {
                entityData.removeEntity(entity);
            }
            return;
        }
        entityData.setComponent(entity != null ? entity : entityData.createEntity(), new CrownHolder(playerId));
    }

    @Override
    public void endGame(short playerId, boolean win) {

        // A player's game ends only once, the first result stands
        Keeper keeper = levelInfo.getPlayer(playerId);
        if (keeper != null && !keeper.claimResult()) {
            return;
        }

        // The player hears its own win or loss, then gets no more messages
        if (gameWorldController.getRoomAttackMessages() != null) {
            gameWorldController.getRoomAttackMessages().gameEnded(playerId, win);
        }
        EntityId playerEntity = entityData.findEntity(new FieldFilter<>(KeeperComponent.class, "playerId", playerId), KeeperComponent.class);
        if (playerEntity != null) {
            entityData.setComponent(playerEntity, new GameEnded(win));
        }

        // Determine what happens to the game & players
        GameResult result = new GameResult();
        result.setData(GameResult.ResultType.LEVEL_WON, win);
        result.setData(GameResult.ResultType.TIME_TAKEN, gameTimer.getGameTime());
        addPlayerStatistics(result, playerId);

        // In DK II each keeper's result is kept apart (DKII.EXE 0x4BE630), so a keeper who loses after the win
        // doesn't take the win away
        if (gameResult == null || !gameResult.isLevelWon()) {
            gameResult = result;

            // The Horned Reaper comes for the Portal Gem of a won campaign level, before the player is told, so
            // the end of the level can wait for him
            if (win && campaign) {
                new ReaperSummoner(levelInfo.getLevelData(), entityData, gameTimer, gameWorldController.getCreaturesController())
                        .sendForPortalGem(playerId, gameWorldController.getObjectsController(),
                                navigationService, positionSystem, gameWorldController.getMapController(),
                                gameEventService, ThreadLocalRandom.current());
            }
        }

        // Enable the end game state on the player (client), with every result so far for a skirmish's debriefing
        entityData.setComponent(entityData.createEntity(), new KeeperResult(playerId, result));
        Map<Short, GameResult> results = new HashMap<>();
        for (EntityId entity : entityData.findEntities(null, KeeperResult.class)) {
            KeeperResult keeperResult = entityData.getComponent(entity, KeeperResult.class);
            results.put(keeperResult.playerId, keeperResult.result);
        }
        playerService.endGame(result.withPlayers(results), playerId);
    }

    /**
     * Adds the player's statistics and the Evil Rating to the game result
     *
     * @param result the result to add them to
     * @param playerId the player whose game ends
     */
    private void addPlayerStatistics(GameResult result, short playerId) {
        IPlayerController player = playerControllers.get(playerId);
        if (player == null) {
            return;
        }
        PlayerStatsControl stats = player.getStatsControl();
        result.setData(GameResult.ResultType.ENEMY_CREATURES_KILLED, stats.getEnemyCreaturesKilled());
        result.setData(GameResult.ResultType.HEROES_DESTROYED, stats.getHeroesDestroyed());
        result.setData(GameResult.ResultType.ITEMS_MANUFACTURED, stats.getItemsManufactured());
        result.setData(GameResult.ResultType.CREATURES_CONVERTED, stats.getCreaturesConverted());
        result.setData(GameResult.ResultType.ROOMS_CAPTURED, player.getRoomControl().getRoomsCaptured());
        result.setData(GameResult.ResultType.ROOMS_CAPTURED_VALUE, player.getKeeper().getRoomsCapturedValue());

        // The enemy keepers whose Dungeon Heart the player destroyed, as DK II counts them (0x4DA560)
        int keepersVanquished = 0;
        for (IPlayerController playerController : playerControllers.values()) {
            Keeper keeper = playerController.getKeeper();
            if (keeper.getId() != playerId && keeper.isKilledBy(playerId)) {
                keepersVanquished++;
            }
        }
        result.setData(GameResult.ResultType.ENEMY_KEEPERS_VANQUISHED, keepersVanquished);
        result.setData(GameResult.ResultType.GOLD_MINED, player.getKeeper().getGoldMined());
        result.setData(GameResult.ResultType.MANA_STORED, player.getManaControl() != null ? player.getManaControl().getMana() : 0);

        int landOwned = 0;
        for (IMapTileController tile : gameWorldController.getMapController().getMapData()) {
            if (tile.getOwnerId() == playerId) {
                landOwned++;
            }
        }
        result.setData(GameResult.ResultType.LAND_OWNED, landOwned);

        // The creatures at the end, imps included, and their average experience level
        int creatures = 0;
        int levels = 0;
        for (Set<EntityId> entities : player.getCreatureControl().getAllCreatures().values()) {
            for (EntityId entity : entities) {
                CreatureExperience experience = entityData.getComponent(entity, CreatureExperience.class);
                if (experience != null) {
                    creatures++;
                    levels += experience.level;
                }
            }
        }
        result.setData(GameResult.ResultType.CREATURES_COMMANDED, creatures);
        result.setData(GameResult.ResultType.CREATURE_TRAINING, creatures > 0 ? (float) levels / creatures : 0f);

        // All the specials there were are the ones found by anyone and the ones still left
        int specials = 0;
        for (IPlayerController playerController : playerControllers.values()) {
            specials += playerController.getStatsControl().getSpecialsFound();
        }
        for (EntityId entity : entityData.findEntities(null, ObjectComponent.class)) {
            ObjectComponent object = entityData.getComponent(entity, ObjectComponent.class);
            if (levelInfo.kwdFile.getObject(object.objectId).getFlags().contains(GameObject.ObjectFlag.OBJECT_TYPE_SPECIAL)) {
                specials++;
            }
        }
        result.setData(GameResult.ResultType.SPECIALS_FOUND, stats.getSpecialsFound());
        result.setData(GameResult.ResultType.SPECIALS_MAX, specials);

        result.setData(GameResult.ResultType.TOTAL_RATING, result.calculateEvilRating());

        result.setData(GameResult.ResultType.OWN_CREATURES_KILLED, stats.getOwnCreaturesKilled());
        result.setData(GameResult.ResultType.LEVEL_RATING, result.calculateLevelRating(
                getRatingVariable(Variable.MiscVariable.MiscType.LEVEL_RATING),
                getRatingVariable(Variable.MiscVariable.MiscType.AVERAGE_TIME),
                levelInfo.kwdFile.getGameLevel().getTicksPerSec()));
    }

    /**
     * The rating variables have no default in the global variables, a level
     * that doesn't set them has 0 in DK II (0x51CD90)
     */
    private float getRatingVariable(Variable.MiscVariable.MiscType type) {
        Variable.MiscVariable variable = gameSettings.get(type);
        return variable != null ? variable.getValue() : 0;
    }

    @Override
    public ITaskManager getTaskManager() {
        return taskManager;
    }

    /**
     * Get level variable value
     *
     * @param variable the variable type
     * @return variable value
     */
    @Override
    public float getLevelVariable(Variable.MiscVariable.MiscType variable) {
        // TODO: player is able to change these, so need a wrapper and store these to GameState
        return levelInfo.kwdFile.getVariables().get(variable).getValue();
    }

    public <T> T getContoller(Class<T> clazz) {
        return (T) controllers.stream()
                .filter(controller -> controller.getClass().isInstance(clazz))
                .findFirst().orElseThrow(() -> new IndexOutOfBoundsException(
                "Game contoller have not child of class " + clazz));
    }

    /**
     * Creates alliance between two players
     *
     * @param playerOneId player ID 1
     * @param playerTwoId player ID 2
     */
    @Override
    public void createAlliance(short playerOneId, short playerTwoId) {
        if (levelInfo.players.containsKey(playerOneId)) {
            levelInfo.players.get(playerOneId).createAlliance(playerTwoId);
        }
        if (levelInfo.players.containsKey(playerTwoId)) {
            levelInfo.players.get(playerTwoId).createAlliance(playerOneId);
        }
    }

    /**
     * Breaks alliance between two players
     *
     * @param playerOneId player ID 1
     * @param playerTwoId player ID 2
     */
    @Override
    public void breakAlliance(short playerOneId, short playerTwoId) {
        if (levelInfo.players.containsKey(playerOneId)) {
            levelInfo.players.get(playerOneId).breakAlliance(playerTwoId);
        }
        if (levelInfo.players.containsKey(playerTwoId)) {
            levelInfo.players.get(playerTwoId).breakAlliance(playerOneId);
        }
    }

    /**
     * A keeper offers an alliance to another keeper, who is told of it, or
     * takes its offer back (DKII.EXE 0x513EE0)
     *
     * @param playerId the keeper making the offer
     * @param otherPlayerId the keeper it is offered to
     * @param offer {@code false} takes the offer back
     */
    @Override
    public void offerAlliance(short playerId, short otherPlayerId, boolean offer) {
        EntityId existingOffer = findAllianceOffer(playerId, otherPlayerId);
        if (!offer) {
            if (existingOffer != null) {
                entityData.removeEntity(existingOffer);
            }
            return;
        }
        if (otherPlayerId < Player.KEEPER1_ID || otherPlayerId == playerId || !levelInfo.players.containsKey(otherPlayerId)) {
            return;
        }
        if (existingOffer == null) {
            entityData.setComponent(entityData.createEntity(), new AllianceOffer(playerId, otherPlayerId));
        }
        gameEventService.emitToPlayer(GameEventType.ALLIANCE_OFFERED, playerId, otherPlayerId);
    }

    /**
     * A keeper accepts the alliance another keeper has offered to it. The
     * offers between the two are cleared, they become allies of each other and
     * every keeper is told (DKII.EXE 0x513FF0)
     *
     * @param playerId the keeper accepting
     * @param otherPlayerId the keeper who made the offer
     */
    @Override
    public void acceptAlliance(short playerId, short otherPlayerId) {
        EntityId offer = findAllianceOffer(otherPlayerId, playerId);
        if (offer == null) {
            return;
        }
        entityData.removeEntity(offer);
        EntityId ownOffer = findAllianceOffer(playerId, otherPlayerId);
        if (ownOffer != null) {
            entityData.removeEntity(ownOffer);
        }
        createAlliance(playerId, otherPlayerId);
        for (Keeper keeper : levelInfo.players.values()) {
            if (keeper.getId() >= Player.KEEPER1_ID) {
                gameEventService.emitToPlayer(GameEventType.ALLIANCE_FORMED, playerId, otherPlayerId, keeper.getId());
            }
        }
    }

    /**
     * A keeper leaves its alliance with another keeper. It ends both ways and
     * the two are told (DKII.EXE 0x513F60)
     *
     * @param playerId the keeper leaving the alliance
     * @param otherPlayerId the keeper it was allied with
     */
    @Override
    public void leaveAlliance(short playerId, short otherPlayerId) {
        if (otherPlayerId < Player.KEEPER1_ID || !levelInfo.players.get(playerId).isAlly(otherPlayerId)) {
            return;
        }
        breakAlliance(playerId, otherPlayerId);
        gameEventService.emitToPlayer(GameEventType.ALLIANCE_BROKEN, playerId, otherPlayerId, playerId);
        gameEventService.emitToPlayer(GameEventType.ALLIANCE_BROKEN, playerId, otherPlayerId, otherPlayerId);
    }

    private EntityId findAllianceOffer(short offererId, short targetId) {
        return entityData.findEntity(AndFilter.create(AllianceOffer.class,
                new FieldFilter<>(AllianceOffer.class, "offererId", offererId),
                new FieldFilter<>(AllianceOffer.class, "targetId", targetId)), AllianceOffer.class);
    }

    @Override
    public GameResult getGameResult() {
        return gameResult;
    }

    @Override
    public void setPossession(EntityId target, short playerId) {
        levelInfo.players.get(playerId).setPossession(target != null);
        playerService.setPossession(target, playerId);
    }

    @Override
    public IGameWorldController getGameWorldController() {
        return gameWorldController;
    }

    @Override
    public GameEventService getGameEventService() {
        return gameEventService;
    }

    @Override
    public void start() {

        // The records of the players' creatures are read from the entities once, from here on the events keep them
        for (IPlayerController playerController : playerControllers.values()) {
            playerController.getCreatureControl().start(entityData);
        }
        controllers.stream().forEach(IGameLogicUpdatable::start);
    }

    @Override
    public void stop() {
        playerCreatureEvents.clear();
        gameWorldController.clearRoomActions();
        try {
            toniarts.openkeeper.game.logic.GameLogicManager.stopAll(controllers.toArray(IGameLogicUpdatable[]::new));
        } finally { controllers.clear(); }
        for (IPlayerController playerController : playerControllers.values()) {
            playerController.getCreatureControl().stop();
        }
    }

    @Override
    public INavigationService getNavigationService() {
        return navigationService;
    }

    @Override
    public IEntityPositionLookup getEntityLookupService() {
        return positionSystem;
    }

    @Override
    public ILevelInfo getLevelInfo() {
        return levelInfo;
    }

    @Override
    public IGameTimer getGameTimer() {
        return gameTimer;
    }

    @Override
    public List<TriggerControl> getTriggerControls() {
        return triggerControls;
    }

    private static class LevelInfo implements ILevelInfo {

        private final IKwdFile kwdFile;
        private int levelScore = 0;
        private Float timeLimit = null;

        private final SortedMap<Short, Keeper> players = new TreeMap<>();
        private final List<Integer> flags = new ArrayList<>(FLAG_COUNT);
        private final SafeArrayList<GameTimer> timers = new SafeArrayList<>(GameTimer.class, TIMER_COUNT);
        private final Map<Integer, ActionPoint> actionPointsById = new HashMap<>();
        private final List<ActionPoint> actionPoints = new ArrayList<>();
        private boolean creatureMoodsEnabled = false;
        private boolean systemMessagesEnabled = true; // The original turns them on at the start of every level
        private boolean timerSpeechEnabled = true;
        private final Set<Short> disabledEffectGenerators = new HashSet<>();

        public LevelInfo(IKwdFile kwdFile) {
            this.kwdFile = kwdFile;
            creatureMoodsEnabled = true; // The original turns them on at the start of every level
        }

        public void load() {
            // Action points
            loadActionPoints();
            // Triggers data
            for (short i = 0; i < FLAG_COUNT; i++) {
                flags.add(i, 0);
            }
            // Timers data
            for (byte i = 0; i < TIMER_COUNT; i++) {
                timers.add(i, new GameTimer());
            }
        }

        private void loadActionPoints() {
            for (Thing.ActionPoint thing : kwdFile.getThings(Thing.ActionPoint.class)) {
                ActionPoint ap = new ActionPoint(thing);
                actionPointsById.put(ap.getId(), ap);
                actionPoints.add(ap);
            }
        }

        @Override
        public IKwdFile getLevelData() {
            return kwdFile;
        }

        @Override
        public int getFlag(int id) {
            return flags.get(id);
        }

        @Override
        public void setFlag(int id, int value) {
            flags.set(id, value);
        }

        @Override
        public GameTimer getTimer(int id) {
            return timers.get(id);
        }

        @Override
        public Float getTimeLimit() {
            return timeLimit;
        }

        @Override
        public void setTimeLimit(float time) {
            timeLimit = time;
        }

        /**
         * Get level score, not really a player score... kinda
         *
         * @return the level score
         */
        @Override
        public int getLevelScore() {
            return levelScore;
        }

        @Override
        public void setLevelScore(int score) {
            levelScore = score;
        }

        @Override
        public ActionPoint getActionPoint(int id) {
            return actionPointsById.get(id);
        }

        @Override
        public List<ActionPoint> getActionPoints() {
            return actionPoints;
        }

        @Override
        public boolean isCreatureMoodsEnabled() {
            return creatureMoodsEnabled;
        }

        @Override
        public void setCreatureMoodsEnabled(boolean enabled) {
            this.creatureMoodsEnabled = enabled;
        }

        @Override
        public boolean isSystemMessagesEnabled() {
            return systemMessagesEnabled;
        }

        @Override
        public void setSystemMessagesEnabled(boolean enabled) {
            this.systemMessagesEnabled = enabled;
        }

        @Override
        public boolean isTimerSpeechEnabled() {
            return timerSpeechEnabled;
        }

        @Override
        public void setTimerSpeechEnabled(boolean enabled) {
            this.timerSpeechEnabled = enabled;
        }

        @Override
        public Set<Short> getDisabledEffectGenerators() {
            return disabledEffectGenerators;
        }

        @Override
        public Keeper getPlayer(short playerId) {
            return players.get(playerId);
        }

        @Override
        public Map<Short, Keeper> getPlayers() {
            return players;
        }
    }

}
