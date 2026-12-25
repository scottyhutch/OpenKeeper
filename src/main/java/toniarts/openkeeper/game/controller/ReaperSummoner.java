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

import com.jme3.math.Vector2f;
import com.jme3.math.Vector3f;
import com.simsilica.es.Entity;
import com.simsilica.es.EntityData;
import com.simsilica.es.EntityId;
import com.simsilica.es.EntitySet;
import com.simsilica.es.filter.FieldFilter;
import java.lang.System.Logger;
import java.util.Random;
import java.util.Set;
import toniarts.openkeeper.game.component.AttackTarget;
import toniarts.openkeeper.game.component.CreatureAi;
import toniarts.openkeeper.game.component.CreatureComponent;
import toniarts.openkeeper.game.component.CreatureImprisoned;
import toniarts.openkeeper.game.component.CreatureTortured;
import toniarts.openkeeper.game.component.Death;
import toniarts.openkeeper.game.component.DoorComponent;
import toniarts.openkeeper.game.component.Health;
import toniarts.openkeeper.game.component.InHand;
import toniarts.openkeeper.game.component.Navigation;
import toniarts.openkeeper.game.component.ObjectComponent;
import toniarts.openkeeper.game.component.Opacity;
import toniarts.openkeeper.game.component.Owner;
import toniarts.openkeeper.game.component.PortalGem;
import toniarts.openkeeper.game.component.Position;
import toniarts.openkeeper.game.component.SummonedReaper;
import toniarts.openkeeper.game.component.TrapComponent;
import toniarts.openkeeper.game.component.Unconscious;
import toniarts.openkeeper.game.controller.creature.CreatureState;
import toniarts.openkeeper.game.controller.creature.ICreatureController;
import toniarts.openkeeper.game.data.Keeper;
import toniarts.openkeeper.game.event.GameEventService;
import toniarts.openkeeper.game.event.GameEventType;
import toniarts.openkeeper.game.logic.IEntityPositionLookup;
import toniarts.openkeeper.game.map.IMapInformation;
import toniarts.openkeeper.game.map.IMapTileInformation;
import toniarts.openkeeper.game.navigation.INavigationService;
import toniarts.openkeeper.game.navigation.pathfinding.INavigable;
import toniarts.openkeeper.tools.convert.map.Creature;
import toniarts.openkeeper.tools.convert.map.IKwdFile;
import toniarts.openkeeper.tools.convert.map.KeeperSpell;
import toniarts.openkeeper.tools.convert.map.Room;
import toniarts.openkeeper.utils.Point;
import toniarts.openkeeper.utils.WorldUtils;
import toniarts.openkeeper.tools.convert.map.Shot;

/**
 * Summons the Horned Reaper, what the Summon Reaper shot does. The Reaper
 * appears where the spell was cast. The shot data tells how long it stays: 0
 * means it stays as long as the keeper pays for it, as with the Summon Reaper
 * spell. Otherwise it stays for that many seconds for free, as with the Reaper
 * Talisman.
 * <p>
 * Also sends the Reaper for the Portal Gem when a keeper wins a campaign level,
 * as in DK II (0x4BF410): the keeper's own Reaper goes if it has one, from
 * wherever it is, otherwise a new one. Either way it makes its entrance on a
 * free tile around the gem, from where it can walk to it.</p>
 */
public final class ReaperSummoner {

    /**
     * The Reaper of the Summon Reaper spell is always this strong
     */
    public static final int SPELL_REAPER_LEVEL = 10;

    /**
     * The "Horny Grand Entrance Effect" where the Reaper appears (DKII.EXE
     * 0x474740, 0x4741D0)
     */
    public static final int ENTRANCE_EFFECT_ID = 126;

    /**
     * The "Horny Smoke" where the Reaper starts to disappear (DKII.EXE
     * 0x474CC0, 0x473F80)
     */
    public static final int SMOKE_EFFECT_ID = 122;

    private static final Logger logger = System.getLogger(ReaperSummoner.class.getName());

    private final IKwdFile kwdFile;
    private final EntityData entityData;
    private static final int ENTRANCE_TRIES = 500;
    private static final int TRIES_BEFORE_ANY_DISTANCE = 128;
    private static final int ENTRANCE_OFFSET = 8;
    private static final int MIN_DISTANCE_SQUARED = 25;

    /**
     * The Portal, the Dungeon Heart, the Prison, the Temple, the Combat Pit,
     * the hero gates and the Hero Stone Bridge, the Reaper doesn't make its
     * entrance in them
     */
    private static final Set<Short> ROOMS_WITHOUT_ENTRANCE = Set.of((short) 3, (short) 5, (short) 11, (short) 13, (short) 16,
            (short) 18, (short) 19, (short) 20, (short) 21, (short) 22, (short) 23);

    private final IGameTimer gameTimer;
    private final ICreaturesController creaturesController;

    public ReaperSummoner(IKwdFile kwdFile, EntityData entityData, IGameTimer gameTimer, ICreaturesController creaturesController) {
        this.kwdFile = kwdFile;
        this.entityData = entityData;
        this.gameTimer = gameTimer;
        this.creaturesController = creaturesController;
    }

    /**
     * Summons the Horned Reaper
     *
     * @param shotTypeId the Summon Reaper shot
     * @param shotData1 how many seconds the Reaper stays, 0 if he stays for as
     * long as the keeper pays for him
     * @param playerId the summoning keeper
     * @param position where to summon the Reaper
     * @param gameEventService tells of its arrival
     * @return the Reaper, {@code null} if the level has no Reaper
     */
    public EntityId summon(short shotTypeId, int shotData1, short playerId, Vector2f position, GameEventService gameEventService) {
        Creature reaper = getReaper(kwdFile);
        if (reaper == null) {
            logger.log(Logger.Level.WARNING, "No Horned Reaper to summon");
            return null;
        }

        // The Talisman Reaper has the level of the map and no upkeep
        boolean timed = shotData1 > 0;
        int level = timed ? Math.max(1, kwdFile.getGameLevel().getOneShotHornyLev()) : SPELL_REAPER_LEVEL;
        int manaDrain = timed ? 0 : getManaDrain(shotTypeId);

        // The Reaper appears on the floor, unseen at first. It fades in and roars before it hunts (DK II sets state
        // 0xEB, 0x4AFAF0, 0x474740)
        EntityId entityId = creaturesController.spawnCreature(reaper.getId(), playerId, level, position, ICreaturesController.SpawnType.PLACE);
        entityData.setComponents(entityId, new Opacity(0),
                new SummonedReaper(gameTimer.getGameTime(), timed ? shotData1 : 0, manaDrain),
                new CreatureAi(gameTimer.getGameTime(), CreatureState.REAPER_ARRIVE, reaper.getCreatureId()));
        gameEventService.emitEffect(ENTRANCE_EFFECT_ID, new Vector3f(position.x, WorldUtils.FLOOR_HEIGHT, position.y), 0);
        gameEventService.emit(GameEventType.REAPER_SUMMONED, entityId);

        return entityId;
    }

    /**
     * Sends the Horned Reaper for the Portal Gem, if the level has one. The
     * Reaper is marked with the gem, so he is sent only once.
     *
     * @param playerId the keeper who won
     * @param objectsController the objects, to drop a gem still carried
     * @param navigationService finds the way to the gem
     * @param entityPositionLookup tells the creatures on a tile
     * @param mapInformation tells the solid tiles
     * @param gameEventService shows the smoke of an own Reaper that goes there
     * @param random picks the tile the Reaper appears on
     * @return the Reaper, {@code null} if there is no gem, no Reaper or he has
     * been sent already
     */
    public EntityId sendForPortalGem(short playerId, IObjectsController objectsController, INavigationService navigationService,
            IEntityPositionLookup entityPositionLookup, IMapInformation<?> mapInformation,
            GameEventService gameEventService, Random random) {
        Creature reaperCreature = getReaper(kwdFile);
        if (reaperCreature == null || isGemFetched()) {
            return null;
        }

        EntityId gem = findGem(objectsController);
        if (gem == null) {
            return null;
        }

        INavigable navigable = new ReaperNavigable(playerId, reaperCreature);
        Point gemTile = WorldUtils.vectorToPoint(entityData.getComponent(gem, Position.class).position);
        Point entrance = findEntrance(gemTile, navigable, navigationService, entityPositionLookup, mapInformation, random);
        EntityId reaper = findOwnReaper(playerId);
        SummonedReaper summonedReaper;
        if (reaper == null) {

            // It waits there unseen for its entrance
            int level = Math.max(1, kwdFile.getGameLevel().getOneShotHornyLev());
            reaper = creaturesController.spawnCreature(reaperCreature.getId(), playerId, level,
                    WorldUtils.pointToVector2f(entrance), ICreaturesController.SpawnType.PLACE);
            entityData.setComponent(reaper, new Opacity(0));
            summonedReaper = new SummonedReaper(gameTimer.getGameTime(), 0, 0);
        } else {

            // A Reaper of the map is looked after with the summoned ones from now on
            SummonedReaper old = entityData.getComponent(reaper, SummonedReaper.class);
            summonedReaper = old != null ? new SummonedReaper(old.summonTime, old.lifetime, old.manaDrain, old.manaCheckTime, old.leaveTime)
                    : new SummonedReaper(gameTimer.getGameTime(), 0, 0);
            entityData.removeComponent(reaper, AttackTarget.class);
            entityData.removeComponent(reaper, Navigation.class);

            // It goes up in smoke where it stands (DK II state 0xE4, 0x473F80)
            entityData.removeComponent(reaper, Opacity.class);
            ICreatureController reaperController = creaturesController.createController(reaper);
            reaperController.unassingCurrentTask();
            reaperController.getStateMachine().changeState(CreatureState.REAPER_SENT);
            gameEventService.emitEffect(SMOKE_EFFECT_ID, entityData.getComponent(reaper, Position.class).position, 0);
        }
        summonedReaper.gem = gem;
        summonedReaper.sentTime = gameTimer.getGameTime();
        summonedReaper.entrance = WorldUtils.pointToVector3f(entrance).setY(WorldUtils.FLOOR_HEIGHT);
        entityData.setComponents(reaper, summonedReaper,
                new CreatureAi(gameTimer.getGameTime(), CreatureState.REAPER_SENT, reaperCreature.getCreatureId()));

        return reaper;
    }

    private boolean isGemFetched() {
        for (EntityId entityId : entityData.findEntities(null, SummonedReaper.class)) {
            if (entityData.getComponent(entityId, SummonedReaper.class).gem != null) {
                return true;
            }
        }
        return false;
    }

    /**
     * The Portal Gem on the floor, or if it is still carried by a creature,
     * dropped where the creature is
     */
    private EntityId findGem(IObjectsController objectsController) {
        EntityId gem = entityData.findEntity(null, PortalGem.class, ObjectComponent.class, Position.class);
        if (gem != null) {
            return gem;
        }
        EntityId carrier = entityData.findEntity(null, PortalGem.class, CreatureComponent.class, Position.class);
        return carrier != null ? objectsController.dropPortalGem(carrier) : null;
    }

    private EntityId findOwnReaper(short playerId) {
        for (EntityId entityId : entityData.findEntities(null, CreatureComponent.class, Owner.class, Health.class, CreatureAi.class)) {
            if (entityData.getComponent(entityId, Owner.class).ownerId != playerId
                    || entityData.getComponent(entityId, Death.class) != null
                    || entityData.getComponent(entityId, InHand.class) != null
                    || entityData.getComponent(entityId, Unconscious.class) != null
                    || entityData.getComponent(entityId, CreatureImprisoned.class) != null
                    || entityData.getComponent(entityId, CreatureTortured.class) != null) {
                continue;
            }
            Creature creature = kwdFile.getCreature(entityData.getComponent(entityId, CreatureComponent.class).creatureId);
            SummonedReaper summonedReaper = entityData.getComponent(entityId, SummonedReaper.class);
            if (creature != null && creature.getFlags().contains(Creature.CreatureFlag.IS_HORNY)
                    && (summonedReaper == null || !summonedReaper.isLeaving())) {
                return entityId;
            }
        }
        return null;
    }

    /**
     * A random free tile around the gem (0x4BF410). Close tiles are taken only
     * when nothing farther has turned up for a while, and the gem tile itself
     * if nothing is found at all.
     */
    private Point findEntrance(Point gemTile, INavigable reaper, INavigationService navigationService,
            IEntityPositionLookup entityPositionLookup, IMapInformation<?> mapInformation, Random random) {
        for (int i = 0; i < ENTRANCE_TRIES; i++) {
            int dx = random.nextInt(ENTRANCE_OFFSET * 2) - ENTRANCE_OFFSET;
            int dy = random.nextInt(ENTRANCE_OFFSET * 2) - ENTRANCE_OFFSET;
            if (i < TRIES_BEFORE_ANY_DISTANCE && dx * dx + dy * dy < MIN_DISTANCE_SQUARED) {
                continue;
            }
            Point tile = new Point(gemTile.x + dx, gemTile.y + dy);
            IMapTileInformation mapTile = mapInformation.getMapData().getTile(tile);

            // The cheap checks first, the search is the expensive part
            if (mapTile != null && !mapInformation.isSolid(tile) && !isInRoomWithoutEntrance(mapTile) && !isTaken(tile, entityPositionLookup)
                    && navigationService.findPath(gemTile, tile, reaper) != null) {
                return tile;
            }
        }
        return gemTile;
    }

    private boolean isInRoomWithoutEntrance(IMapTileInformation tile) {
        Room room = kwdFile.getRoomByTerrain(tile.getTerrainId());
        return room != null && ROOMS_WITHOUT_ENTRANCE.contains(room.getRoomId());
    }

    /**
     * A creature, an object, a trap or a door is on the tile
     */
    private boolean isTaken(Point tile, IEntityPositionLookup entityPositionLookup) {
        for (EntityId entityId : entityPositionLookup.getEntitiesInLocation(tile)) {
            if (entityData.getComponent(entityId, CreatureComponent.class) != null
                    || entityData.getComponent(entityId, ObjectComponent.class) != null
                    || entityData.getComponent(entityId, TrapComponent.class) != null
                    || entityData.getComponent(entityId, DoorComponent.class) != null) {
                return true;
            }
        }
        return false;
    }

    /**
     * How the Reaper moves, before there is a Reaper
     */
    private record ReaperNavigable(short ownerId, Creature creature) implements INavigable {

        @Override
        public short getOwnerId() {
            return ownerId;
        }

        @Override
        public boolean canFly() {
            return creature.getFlags().contains(Creature.CreatureFlag.CAN_FLY);
        }

        @Override
        public boolean canWalkOnWater() {
            return creature.getFlags().contains(Creature.CreatureFlag.CAN_WALK_ON_WATER);
        }

        @Override
        public boolean canWalkOnLava() {
            return creature.getFlags().contains(Creature.CreatureFlag.CAN_WALK_ON_LAVA);
        }

        @Override
        public boolean canMoveDiagonally() {
            return true;
        }

    }

    /**
     * The Summon Reaper spells, also the Talisman's one shot Reaper, can't be
     * cast while the keeper has a Horned Reaper. Checked on the server only,
     * the shared {@link KeeperSpellCastValidator} must not read the entity data
     *
     * @param keeperSpell the spell
     * @param kwdFile the level
     * @param player the casting player
     * @param entityData the entities
     * @return true if the rule allows the cast
     */
    static boolean checkReaperRule(KeeperSpell keeperSpell, IKwdFile kwdFile, Keeper player, EntityData entityData) {
        Shot shot = kwdFile.getShotById(keeperSpell.getShotTypeId());
        if (shot == null || shot.getProcessType() != Shot.ProcessType.SUMMON_REAPER) {
            return true;
        }

        EntitySet creatures = entityData.getEntities(new FieldFilter<>(Owner.class, "ownerId", player.getId()), Owner.class, CreatureComponent.class);
        try {
            for (Entity entity : creatures) {
                Creature creature = kwdFile.getCreature(entity.get(CreatureComponent.class).creatureId);
                if (creature != null && creature.getFlags().contains(Creature.CreatureFlag.IS_HORNY)) {
                    return false;
                }
            }
        } finally {
            creatures.release();
        }

        return true;
    }

    private static Creature getReaper(IKwdFile kwdFile) {
        for (Creature creature : kwdFile.getCreatureList()) {
            if (creature.getFlags().contains(Creature.CreatureFlag.IS_HORNY)) {
                return creature;
            }
        }
        return null;
    }

    /**
     * The upkeep is the mana drain of the spell that summons the Reaper for
     * good
     */
    private int getManaDrain(short shotTypeId) {
        for (KeeperSpell keeperSpell : kwdFile.getKeeperSpells()) {
            if (keeperSpell.getShotTypeId() == shotTypeId && keeperSpell.getShotData1() == 0) {
                return keeperSpell.getManaDrain();
            }
        }
        return 0;
    }

}
