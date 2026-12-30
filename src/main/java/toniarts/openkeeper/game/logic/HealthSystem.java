/*
 * Copyright (C) 2014-2018 OpenKeeper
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
package toniarts.openkeeper.game.logic;

import com.jme3.math.Vector3f;
import com.jme3.util.SafeArrayList;
import com.simsilica.es.Entity;
import com.simsilica.es.EntityData;
import com.simsilica.es.EntityId;
import com.simsilica.es.EntitySet;
import com.simsilica.es.filter.FieldFilter;
import com.simsilica.event.EventBus;
import toniarts.openkeeper.game.component.AttackTarget;
import toniarts.openkeeper.game.component.ChickenAi;
import toniarts.openkeeper.game.component.CombatPitBody;
import toniarts.openkeeper.game.component.CombatPitFighter;
import toniarts.openkeeper.game.component.CreatureAi;
import toniarts.openkeeper.game.component.CreatureComponent;
import toniarts.openkeeper.game.component.CreatureDeathCredit;
import toniarts.openkeeper.game.component.CreatureExperience;
import toniarts.openkeeper.game.component.CreatureFall;
import toniarts.openkeeper.game.component.CreatureImprisoned;
import toniarts.openkeeper.game.component.CreatureMeleeAttack;
import toniarts.openkeeper.game.component.CreatureMood;
import toniarts.openkeeper.game.component.CreatureRecuperating;
import toniarts.openkeeper.game.component.CreatureSpell;
import toniarts.openkeeper.game.component.CreatureSpells;
import toniarts.openkeeper.game.component.CreatureTortured;
import toniarts.openkeeper.game.component.Damage;
import toniarts.openkeeper.game.component.Death;
import toniarts.openkeeper.game.component.DoorComponent;
import toniarts.openkeeper.game.component.FollowTarget;
import toniarts.openkeeper.game.component.Frozen;
import toniarts.openkeeper.game.component.HauledBy;
import toniarts.openkeeper.game.component.Health;
import toniarts.openkeeper.game.component.HealthGain;
import toniarts.openkeeper.game.component.Hypnotised;
import toniarts.openkeeper.game.component.InHand;
import toniarts.openkeeper.game.component.Interaction;
import toniarts.openkeeper.game.component.Mana;
import toniarts.openkeeper.game.component.Navigation;
import toniarts.openkeeper.game.component.ObjectComponent;
import toniarts.openkeeper.game.component.ObjectViewState;
import toniarts.openkeeper.game.component.Owner;
import toniarts.openkeeper.game.component.Poisoned;
import toniarts.openkeeper.game.component.Position;
import toniarts.openkeeper.game.component.Possessed;
import toniarts.openkeeper.game.component.PossessedAbility;
import toniarts.openkeeper.game.component.PrisonEscape;
import toniarts.openkeeper.game.component.Regeneration;
import toniarts.openkeeper.game.component.Stored;
import toniarts.openkeeper.game.component.TrapComponent;
import toniarts.openkeeper.game.component.Unconscious;
import toniarts.openkeeper.game.controller.ObjectsController;
import toniarts.openkeeper.game.controller.ICreaturesController;
import toniarts.openkeeper.game.controller.IGameTimer;
import toniarts.openkeeper.game.controller.ILevelInfo;
import toniarts.openkeeper.game.controller.IMapController;
import toniarts.openkeeper.game.controller.IPlayerController;
import toniarts.openkeeper.game.controller.RoomAttackMessages;
import toniarts.openkeeper.game.controller.ShotsController;
import toniarts.openkeeper.game.controller.creature.CreatureState;
import toniarts.openkeeper.game.controller.creature.DungeonHeartTarget;
import toniarts.openkeeper.game.controller.entity.EntityController;
import toniarts.openkeeper.game.controller.room.AbstractRoomController;
import toniarts.openkeeper.game.controller.room.FiveByFiveRotatedController;
import toniarts.openkeeper.game.controller.room.IRoomController;
import toniarts.openkeeper.game.controller.room.TempleController;
import toniarts.openkeeper.game.data.Keeper;
import toniarts.openkeeper.game.event.CreatureAnger;
import toniarts.openkeeper.game.event.GameEventService;
import toniarts.openkeeper.game.event.GameEventType;
import toniarts.openkeeper.game.event.PlayerCreature;
import toniarts.openkeeper.game.event.KeeperAttacked;
import toniarts.openkeeper.game.event.RoomWanted;
import toniarts.openkeeper.game.event.ServerEvents;
import toniarts.openkeeper.game.map.IMapTileInformation;
import toniarts.openkeeper.tools.convert.map.Creature;
import toniarts.openkeeper.tools.convert.map.GameLevel;
import toniarts.openkeeper.tools.convert.map.Player;
import toniarts.openkeeper.tools.convert.map.Terrain;
import toniarts.openkeeper.tools.convert.map.Variable;
import toniarts.openkeeper.utils.GameTimeCounter;
import toniarts.openkeeper.utils.Utils;
import toniarts.openkeeper.utils.WorldUtils;

import java.util.Collection;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Manages and monitors thing healthiness. Beeb... beeb... beeeeeeeeeeeeeeeeeeeb :)
 *
 * @author Toni Helenius <helenius.toni@gmail.com>
 */
public final class HealthSystem extends GameTimeCounter {

    /**
     * The Frozen Body Explode effect. Not in the creature data: DKII.EXE names
     * it by number where a frozen creature is removed (0x487C70)
     */
    private static final int FROZEN_BODY_EXPLODE_EFFECT_ID = 260;
    private static final int IMP_LEGS_EFFECT_ID = 226;
    private static final int IMP_ARMS_EFFECT_ID = 227;
    private static final int IMP_BLOOD_EFFECT_ID = 229;
    private static final short JACK_EXPLOSION_SHOT_ID = 65;

    /**
     * The Hero Lair terrain, DK II tells it by its id (DKII.EXE 0x488930)
     */
    private static final short HERO_LAIR_TERRAIN_ID = 35;
    /**
     * The Prison takes this many seconds' worth of health from a prisoner at a
     * time (DKII.EXE 0x47B7C0)
     */
    private static final int PRISON_HEALTH_SECONDS = 4;

    /**
     * How long a Dungeon Heart's opening sequence takes, the heart doesn't
     * heal before it is over (DK II 0x4D9A60)
     */
    private static final int DUNGEON_HEART_OPENING_SECONDS = 9;

    private final EntityData entityData;
    private final IGameTimer gameTimer;
    private final SafeArrayList<EntityId> entityIds;
    private final IEntityPositionLookup entityPositionLookup;
    private final ICreaturesController creaturesController;
    private final RoomAttackMessages roomAttackMessages;
    private final int timeToDeath;
    private final int healthRegeneratePerSecond;
    private final int healthRegeneratePerSecondImprisoned;
    private final int healthWhilePrayingPerSecond;
    private final int deathWhenPossessingManaReduction;
    private final int prisonAnger;
    private final int stunTimeIncreaseWhenHit;
    private final double dungeonHeartHealingStartTime;
    private final ILevelInfo levelInfo;
    private final Map<Short, IPlayerController> playerControllersById;
    private final IMapController mapController;
    private final GameEventService gameEventService;

    private final EntitySet healthEntities;
    private final EntitySet damageEntities;
    private final EntitySet imprisonedEntities;
    private final EntitySet torturedEntities;
    private final EntitySet regeneratedEntities;
    private final EntitySet healthGainEntities;
    private final EntitySet recuperatingEntities;
    private final EntitySet prayingEntities;
    private final EntitySet poisonedEntities;

    public HealthSystem(EntityData entityData, IEntityPositionLookup entityPositionLookup,
            Map<Variable.MiscVariable.MiscType, Variable.MiscVariable> gameSettings,
            ICreaturesController creaturesController, RoomAttackMessages roomAttackMessages, ILevelInfo levelInfo,
            Collection<IPlayerController> playerControllers, IMapController mapController,
            IGameTimer gameTimer, GameEventService gameEventService) {

        this.entityData = entityData;
        this.gameTimer = gameTimer;
        this.entityPositionLookup = entityPositionLookup;
        this.creaturesController = creaturesController;
        this.roomAttackMessages = roomAttackMessages;
        this.levelInfo = levelInfo;
        this.mapController = mapController;
        this.gameEventService = gameEventService;
        entityIds = new SafeArrayList<>(EntityId.class);

        playerControllersById = HashMap.newHashMap(playerControllers.size());
        for (IPlayerController player : playerControllers) {
            playerControllersById.put(player.getKeeper().getId(), player);
        }

        timeToDeath = (int) gameSettings.get(Variable.MiscVariable.MiscType.CREATURE_DYING_STATE_DURATION_SECONDS).getValue();
        healthRegeneratePerSecondImprisoned = (int) gameSettings.get(Variable.MiscVariable.MiscType.PRISON_MODIFY_CREATURE_HEALTH_PER_SECOND).getValue();
        healthRegeneratePerSecond = (int) gameSettings.get(Variable.MiscVariable.MiscType.MODIFY_HEALTH_OF_CREATURE_IN_LAIR_PER_SECOND).getValue();
        Variable.MiscVariable healthWhilePraying = gameSettings.get(Variable.MiscVariable.MiscType.MODIFY_CREATURE_HEALTH_WHILE_PRAYING_PER_SECOND);
        healthWhilePrayingPerSecond = healthWhilePraying != null ? (int) healthWhilePraying.getValue() : 0;
        Variable.MiscVariable manaReduction = gameSettings.get(Variable.MiscVariable.MiscType.DEATH_WHEN_POSSESSING_MANA_REDUCTION);
        deathWhenPossessingManaReduction = manaReduction != null ? (int) manaReduction.getValue() : 0;
        Variable.MiscVariable hatedCompanyAnger = gameSettings.get(Variable.MiscVariable.MiscType.MODIFY_ANGER_IN_COMPANY_OF_HATED_CREATURES_PER_SECOND);
        prisonAnger = hatedCompanyAnger != null ? (int) hatedCompanyAnger.getValue() : 0;
        Variable.MiscVariable stunTimeIncrease = gameSettings.get(Variable.MiscVariable.MiscType.STUN_TIME_PERCENTAGE_INCREASE_WHEN_HIT);
        stunTimeIncreaseWhenHit = stunTimeIncrease != null ? (int) stunTimeIncrease.getValue() : 0;
        Variable.MiscVariable heartConstructionDelay = gameSettings.get(Variable.MiscVariable.MiscType.TIME_BEFORE_DUNGEON_HEART_CONSTRUCTION_BEGINS);
        dungeonHeartHealingStartTime = (heartConstructionDelay != null ? heartConstructionDelay.getValue() : 0) + DUNGEON_HEART_OPENING_SECONDS;

        healthEntities = entityData.getEntities(Health.class);
        processAddedEntities(healthEntities);

        damageEntities = entityData.getEntities(Health.class, Damage.class);

        // Mind the position also here, since the player may move imprisoned entities between jails, kinda still imprisoned but not counting towards death at the time
        // It is read when needed instead of being in the set, a set gets every change of its components, and Position changes with every step of every creature
        imprisonedEntities = entityData.getEntities(CreatureImprisoned.class, Health.class, CreatureComponent.class);

        // The same for the tortured entities the player moves between torture rooms
        torturedEntities = entityData.getEntities(CreatureTortured.class, Health.class, CreatureComponent.class);

        regeneratedEntities = entityData.getEntities(Health.class, Regeneration.class, Owner.class);
        healthGainEntities = entityData.getEntities(Health.class, HealthGain.class);
        recuperatingEntities = entityData.getEntities(CreatureRecuperating.class, Health.class, CreatureComponent.class);
        prayingEntities = entityData.getEntities(PossessedAbility.class, Health.class);
        poisonedEntities = entityData.getEntities(Poisoned.class, Health.class);
    }

    @Override
    public void processTick(float tpf) {
        super.processTick(tpf);
        // Update the registry of all entities with health
        if (healthEntities.applyChanges()) {
            processAddedEntities(healthEntities.getAddedEntities());
            processDeletedEntities(healthEntities.getRemovedEntities());
        }
        poisonedEntities.applyChanges();
        poison();

        // Update other monitorable sets
        damageEntities.applyChanges();
        imprisonedEntities.applyChanges();
        torturedEntities.applyChanges();
        regeneratedEntities.applyChanges();
        healthGainEntities.applyChanges();
        recuperatingEntities.applyChanges();
        prayingEntities.applyChanges();

        // Process special recuperating... event
        for (Entity entity : recuperatingEntities.getAddedEntities()) {
            entityData.removeComponent(entity.getId(), Unconscious.class);
        }

        double gameTime = gameTimer.getGameTime();

        // Bring death to those unfortunate and increase the health of the fortunate
        for (EntityId entityId : entityIds.getArray()) {
            Unconscious unconscious = entityData.getComponent(entityId, Unconscious.class);

            // From unconsciousness we start the countdown to death. Like DK II, it
            // stops while the creature is carried (DKII.EXE 0x4599D0 skips the
            // tick when 0x4B5DE0 says it is being dragged), and while it sinks into
            // the floor of a Combat Pit and rises again
            if (unconscious != null) {
                Entity damaged = damageEntities.getEntity(entityId);
                if (damaged != null) {
                    // DK II updates attribution even when unconsciousness prevents
                    // a health change (0x4B2CF3 / 0x4B2DEF). Consume the adjustment
                    // now so it cannot be replayed after rescue.
                    setCreatureDeathCredit(entityId, damaged.get(Damage.class).playerId);
                    entityData.removeComponent(entityId, Damage.class);
                }
                if (entityData.getComponent(entityId, HauledBy.class) != null
                        || entityData.getComponent(entityId, CombatPitBody.class) != null) {
                    entityData.setComponent(entityId, new Unconscious(unconscious.startTime + tpf, unconscious.killerId));
                } else if (timeElapsed - unconscious.startTime >= timeToDeath) {
                    processDeath(entityId);
                } else {
                    Health health = entityData.getComponent(entityId, Health.class);
                    if (health != null && health.health > 0) {
                        // Editor START_AS_DYING keeps a positive health budget.
                        // Keep the flower and later rescue in step with the same timer.
                        int ticksPerSecond = levelInfo.getLevelData().getGameLevel().getTicksPerSec();
                        double remaining = timeToDeath - (timeElapsed - unconscious.startTime);
                        int remainingHealth = (int) Math.ceil(remaining * ticksPerSecond - 1e-6);
                        if (remainingHealth < health.health) {
                            entityData.setComponent(entityId, new Health(Math.max(0, remainingHealth), health.maxHealth));
                        }
                    }
                }
                continue;
            }

            // Normal health related routines
            Health health = healthEntities.getEntity(entityId).get(Health.class);
            if (health == null) {
                continue;
            }
            // Recovery cancels credit for a previous knockout.
            if (health.health > 0) {
                entityData.removeComponent(entityId, CreatureDeathCredit.class);
            }
            delayAttacksWhenBadlyHurt(entityId, health, tpf);

            int healthChange = calculateHealthChange(entityId, health, timeElapsed, gameTime);
            if (healthChange == 0) {
                continue;
            }

            // Set new health or death
            if (health.health + healthChange <= 0) {
                Entity damaged = damageEntities.getEntity(entityId);
                Damage damage = damaged == null ? null : damaged.get(Damage.class);
                if (damage != null && damage.damage > 0) {
                    setCreatureDeathCredit(entityId, damage.playerId);
                }
                processHealthDepleted(entityId, health);
            } else {
                int newHealth = Math.min(health.health + healthChange, health.maxHealth);
                entityData.setComponent(entityId, new Health(newHealth, health.maxHealth));
                if (roomAttackMessages != null && DungeonHeartTarget.isDungeonHeart(entityData, entityId)) {
                    Owner owner = entityData.getComponent(entityId, Owner.class);
                    if (owner != null) {
                        roomAttackMessages.heartHealthChanged(owner.ownerId, newHealth, health.maxHealth);
                    }
                }
            }
        }
    }

    /**
     * A poisoned creature takes the poison's damage every tick until the poison
     * runs out. The poison waits while the creature is frozen, and does no harm
     * while the creature is in the hand or knocked out (0x48E160, 0x4B2CE0)
     */
    private void poison() {
        for (Entity entity : poisonedEntities) {
            EntityId entityId = entity.getId();
            if (entityData.getComponent(entityId, Frozen.class) != null) {
                continue;
            }

            Poisoned poisoned = entity.get(Poisoned.class);
            if (entityData.getComponent(entityId, InHand.class) == null
                    && entityData.getComponent(entityId, Unconscious.class) == null) {
                EntityController.setDamage(entityData, entityId, poisoned.damage);
            }
            if (poisoned.ticksLeft > 1) {
                entityData.setComponent(entityId, new Poisoned(poisoned.ticksLeft - 1, poisoned.damage));
            } else {
                entityData.removeComponent(entityId, Poisoned.class);
            }
        }
    }

    /**
     * A creature other than a worker attacks and casts slower below a fifth of
     * its health. DK II pushes its last melee and spell times on by a tick
     * every other tick, so here they are pushed on by half the tick
     *
     * @param entityId the entity
     * @param health its health
     * @param tpf the length of the tick
     */
    private void delayAttacksWhenBadlyHurt(EntityId entityId, Health health, float tpf) {
        CreatureComponent creature = entityData.getComponent(entityId, CreatureComponent.class);
        if (creature == null || creature.worker || health.health >= health.maxHealth * 20 / 100) {
            return;
        }
        double delay = tpf / 2.0;
        CreatureMeleeAttack melee = entityData.getComponent(entityId, CreatureMeleeAttack.class);
        if (melee != null && melee.attactStartTime != null) {
            entityData.setComponent(entityId, new CreatureMeleeAttack(melee, melee.attactStartTime + delay));
        }
        CreatureSpells spells = entityData.getComponent(entityId, CreatureSpells.class);
        if (spells != null) {
            for (EntityId spellId : spells.creatureSpells) {
                CreatureSpell spell = entityData.getComponent(spellId, CreatureSpell.class);
                if (spell != null && spell.attactStartTime != null) {
                    entityData.setComponent(spellId, new CreatureSpell(spell, spell.attactStartTime + delay));
                }
            }
        }
    }

    private void processHealthDepleted(EntityId entityId, Health health) {

        // A possessed creature is never knocked out, it dies. The possession
        // ends and its keeper loses mana for it
        boolean possessed = entityData.getComponent(entityId, Possessed.class) != null;
        if (possessed) {
            endPossessionByDeath(entityId);
        }

        // A Vampire comes back in the Graveyard instead
        if (returnToGraveyard(entityId, health)) {
            return;
        }

        // Death or destruction!!!!
        if (DungeonHeartTarget.isDungeonHeart(entityData, entityId)) {
            processHeartDestroyed(entityId);
        }

        // No corpse will enter DEATH_POSE, so play the effect before removal.
        if (!isLeaveDeadBody(entityId)) {
            countDeath(entityId);
            ObjectComponent object = entityData.getComponent(entityId, ObjectComponent.class);
            if (object != null && object.objectId == ObjectsController.OBJECT_CHICKEN_ID) {
                gameEventService.emit(GameEventType.CHICKEN_KILLED, entityId);
            }
            if (entityData.getComponent(entityId, TrapComponent.class) != null) {
                gameEventService.emit(GameEventType.TRAP_DESTROYED, entityId);
            }
            triggerDestroyedEffect(entityId);
            if (entityData.getComponent(entityId, CreatureComponent.class) != null) {
                gameEventService.emit(GameEventType.CREATURE_DIE, entityId);
            }
            entityPositionLookup.getEntityController(entityId).remove();
            return;
        }

        // Some creatures die instantly, skipping the unconscious/dying wait and any skeleton rising, no matter where they are
        if (possessed || isDiesInstantly(entityId)) {
            processDeath(entityId);
            return;
        }

        // Tortured entities just die outright
        boolean onMap = entityData.getComponent(entityId, Position.class) != null;
        if (onMap && torturedEntities.containsId(entityId)) {
            processDeath(entityId);
            return;
        }

        // If there is enough capacity for skeletons, imprisoned enties will rise as skeletons
        if (onMap && imprisonedEntities.containsId(entityId)) {
            Owner owner = entityData.getComponent(entityId, Owner.class);
            Short creatureId = getRoomCreatureId(entityId);
            if (creatureId != null && !damageEntities.containsId(entityId) && canRiseAsSkeleton(owner, creatureId)) {
                // The prisoner still cries out as it dies (0x487C70)
                gameEventService.emit(GameEventType.CREATURE_DIE, entityId);
                countDeath(entityId);
                Position position = entityData.getComponent(entityId, Position.class);
                gameEventService.emitEffect(ShotsController.RAISE_DEAD_EFFECT_ID, position.position, position.rotation);
                creaturesController.turnCreatureIntoAnother(entityId, owner.controlId, creatureId,
                        ICreaturesController.SpawnType.RISE_IN_PRISON);

                // The mentor tells the keeper of the Prison, like DK II (CRoom_sub_4E30F0, message 0x41)
                gameEventService.emitToPlayer(GameEventType.PRISON_SKELETON_RISEN, owner.controlId);
                return;
            }
            processDeath(entityId);
            return;
        }

        // Leave the entity incapacitaded and waiting for death... or rescue
        processUnconscious(entityId, health);
    }

    private void processHeartDestroyed(EntityId heart) {
        Owner owner = entityData.getComponent(heart, Owner.class);
        if (owner == null) {
            return;
        }

        // Whoever hit the heart last destroyed it (0x49B5E0)
        CreatureDeathCredit credit = entityData.getComponent(heart, CreatureDeathCredit.class);
        short destroyerId = credit != null ? credit.playerId : 0;
        Keeper keeper = levelInfo.getPlayer(owner.ownerId);
        if (keeper != null) {
            keeper.setKillerId(destroyerId);
        }
        if (roomAttackMessages == null) {
            return;
        }

        // In a skirmish or multiplayer game (DK II game types 2 and 3) every other player hears of it too (0x4DA560)
        EnumSet<GameLevel.LevFlag> levelFlags = levelInfo.getLevelData().getGameLevel().getLvlFlags();
        roomAttackMessages.heartDestroyed(owner.ownerId, destroyerId,
                levelFlags.contains(GameLevel.LevFlag.IS_SKIRMISH_LEVEL) || levelFlags.contains(GameLevel.LevFlag.IS_MULTIPLAYER_LEVEL)
                ? levelInfo.getPlayers().keySet() : List.of());
    }

    /**
     * The keeper a creature's kill goes to. DK II gives it to the player who
     * hit the creature last (creature +0x36) or, failing that, to the owner of
     * a creature fighting it (+0x504 and +0x514, 0x487C70)
     *
     * @param entityId the creature
     * @return the keeper, 0 for nobody
     */
    private short findKiller(EntityId entityId) {
        CreatureDeathCredit credit = entityData.getComponent(entityId, CreatureDeathCredit.class);
        if (credit != null) {
            return credit.playerId;
        }
        Unconscious unconscious = entityData.getComponent(entityId, Unconscious.class);
        return unconscious != null ? unconscious.killerId : findAttacker(entityId);
    }

    private short findAttacker(EntityId entityId) {
        for (EntityId attacker : entityData.findEntities(new FieldFilter<>(AttackTarget.class, "entityId", entityId), AttackTarget.class, Owner.class)) {
            return entityData.getComponent(attacker, Owner.class).ownerId;
        }

        // A prisoner or torture victim has no attacker, and its kill goes to nobody: DK II names the creature's own
        // keeper as the one behind the damage of the Prison, the torture and the hunger (0x47B7C0, 0x47B590, 0x477C20)
        return 0;
    }

    /**
     * Counts a creature's death for the Player Information window as DK II's
     * 0x487C70 does: a loss to its owner, and a kill to the keeper that killed
     * it
     *
     * @param entityId the creature
     */
    private void countDeath(EntityId entityId) {
        CreatureComponent creatureComponent = entityData.getComponent(entityId, CreatureComponent.class);
        Owner owner = entityData.getComponent(entityId, Owner.class);
        if (creatureComponent == null || owner == null || entityData.getComponent(entityId, Death.class) != null) {
            return;
        }
        Creature creature = levelInfo.getLevelData().getCreature(creatureComponent.creatureId);
        short killerId = findKiller(entityId);
        IPlayerController killer = playerControllersById.get(killerId);
        if (killer != null) {
            killer.getStatsControl().creatureKilled(killerId, owner.ownerId, creature.getFlags().contains(Creature.CreatureFlag.IS_GOOD));
        }
        entityData.removeComponent(entityId, CreatureDeathCredit.class);
        IPlayerController ownerPlayer = playerControllersById.get(owner.ownerId);
        if (ownerPlayer != null) {
            ownerPlayer.getStatsControl().ownCreatureKilled();
        }
    }

    /**
     * A killed creature that can be resurrected, the Vampire, doesn't die while
     * it is above level 1 and its keeper's Graveyards have more places than the
     * keeper has other such creatures alive. It reappears in the middle of the
     * keeper's first Graveyard, one level lower, at full health and with no
     * experience towards the next level, free of any Prison or Torture Chamber
     * and no longer a fighter in the Combat Pit. One killed in the Temple's pool
     * dies. A keeper whose Graveyards have no place left is told that they are
     * too small, for one of level 1 too (DKII.EXE 0x48FFC0, 0x4DDCA0, message
     * 0x2A, 0x48AFA0)
     *
     * @param entityId the entity whose health ran out
     * @param health its health
     * @return true if it came back in the Graveyard
     */
    private boolean returnToGraveyard(EntityId entityId, Health health) {
        CreatureComponent creatureComponent = entityData.getComponent(entityId, CreatureComponent.class);
        CreatureExperience experience = entityData.getComponent(entityId, CreatureExperience.class);
        Owner owner = entityData.getComponent(entityId, Owner.class);
        if (creatureComponent == null || experience == null || owner == null || !isResurrectable(creatureComponent.creatureId)) {
            return false;
        }
        IMapTileInformation tile = entityPositionLookup.getEntityLocation(entityId);
        if (tile != null && mapController.getRoomControllerByCoordinates(tile.getLocation()) instanceof TempleController temple
                && temple.isSacrificePool(tile.getLocation())) {
            return false;
        }

        List<IRoomController> graveyards = mapController.getRoomsByFunction(AbstractRoomController.ObjectType.CORPSE, owner.ownerId);
        int places = 0;
        for (IRoomController graveyard : graveyards) {
            places += graveyard.getObjectControl(AbstractRoomController.ObjectType.CORPSE).getMaxCapacity();
        }
        for (Entity entity : healthEntities) {
            CreatureComponent other = entityData.getComponent(entity.getId(), CreatureComponent.class);
            if (other != null && !entity.getId().equals(entityId) && entity.get(Health.class).health > 0
                    && isResurrectable(other.creatureId)
                    && entityData.getComponent(entity.getId(), Owner.class).ownerId == owner.ownerId) {
                places--;
            }
        }
        if (places <= 0 && !graveyards.isEmpty()) {
            EventBus.publish(ServerEvents.ROOM_TOO_SMALL, new RoomWanted(owner.ownerId, AbstractRoomController.ObjectType.CORPSE));
            if (roomAttackMessages != null) {
                roomAttackMessages.roomTooSmall(owner.ownerId, graveyards.getFirst().getRoom());
            }
        }
        if (places <= 0 || experience.level <= 1) {
            return false;
        }

        // Out of the Prison or the Torture Chamber, the room lets go of it first
        Stored stored = entityData.getComponent(entityId, Stored.class);
        IRoomController room = stored != null ? mapController.getRoomController(stored.room) : null;
        if (room != null && room.getObjectControl(stored.objectType) != null) {
            room.getObjectControl(stored.objectType).removeItem(entityId);
        }
        entityData.removeComponent(entityId, Stored.class);
        entityData.removeComponent(entityId, CreatureImprisoned.class);
        entityData.removeComponent(entityId, PrisonEscape.class);
        entityData.removeComponent(entityId, CreatureTortured.class);
        entityData.removeComponent(entityId, CombatPitFighter.class);
        entityData.removeComponent(entityId, AttackTarget.class);
        entityData.removeComponent(entityId, Navigation.class);
        Position position = entityData.getComponent(entityId, Position.class);
        Vector3f centre = WorldUtils.pointToVector3f(graveyards.getFirst().getRoomInstance().getCenter());
        entityData.setComponents(entityId, new Owner(owner.ownerId, owner.ownerId),
                new Position(position.rotation, new Vector3f(centre.x, position.position.y, centre.z)),
                new Health(health.maxHealth, health.maxHealth));
        creaturesController.levelUpCreature(entityId, experience.level - 1, 0);
        creaturesController.createController(entityId).getStateMachine().changeState(CreatureState.IDLE);
        return true;
    }

    private boolean isResurrectable(short creatureId) {
        return levelInfo.getLevelData().getCreature(creatureId).getFlags().contains(Creature.CreatureFlag.CAN_BE_RESURECTED);
    }

    private boolean isDiesInstantly(EntityId entityId) {
        CreatureComponent creatureComponent = entityData.getComponent(entityId, CreatureComponent.class);
        return creatureComponent != null && creatureComponent.diesInstantly;
    }

    private Short getRoomCreatureId(EntityId entityId) {

        // The room dictates what creatures it creates (by death in this case), so it somewhat makes sense that we look it up here
        // But maybe better to rethink this to somewhere else
        IRoomController roomController = mapController.getRoomControllerByCoordinates(entityPositionLookup.getEntityLocation(entityId).getLocation());
        if (roomController == null) {
            return null;
        }

        short creatureId = roomController.getRoom().getCreatedCreatureId();
        if (creatureId == 0) {
            return null;
        }

        return creatureId;
    }

    /**
     * TODO: maybe better of somewhere else
     *
     * @param owner
     * @param creatureId
     * @return
     */
    private boolean canRiseAsSkeleton(Owner owner, short creatureId) {
        if (owner == null) {
            return false;
        }

        int capacity = mapController.getPlayerSkeletonCapacity(owner.controlId);

        return capacity > playerControllersById.get(owner.controlId).getCreatureControl()
                .getTypeCount(levelInfo.getLevelData().getCreature(creatureId));
    }

    private void processUnconscious(EntityId entityId, Health health) {
        entityData.removeComponent(entityId, AttackTarget.class);

        // A knocked out pit fighter is out of the fight and waits to be carried to its lair.
        // One that was held in the pit is not held anymore, the imps may take it to the Prison again
        CombatPitFighter pitFighter = entityData.getComponent(entityId, CombatPitFighter.class);
        if (pitFighter != null) {
            entityData.removeComponent(entityId, CombatPitFighter.class);
            Owner owner = entityData.getComponent(entityId, Owner.class);
            entityData.setComponent(entityId, new Owner(owner.ownerId, owner.ownerId));

            // With one fighter left standing over it the fight is over, and the
            // mentor tells the keeper of the pit (DKII.EXE 0x4D7A60, message 9)
            if (roomAttackMessages != null && entityData.findEntities(
                    new FieldFilter(CombatPitFighter.class, "pit", pitFighter.pit), CombatPitFighter.class).size() == 1) {
                roomAttackMessages.combatPitOver(mapController.getRoomController(pitFighter.pit).getOwnerId());
            }
        }
        entityData.setComponent(entityId, new Health(0, health.maxHealth));
        entityData.setComponent(entityId, new Unconscious(timeElapsed,
                entityData.getComponent(entityId, CreatureDeathCredit.class) == null ? findAttacker(entityId) : 0));
        //entityData.setComponent(entityId, new CreatureAi(gameTime, CreatureState.UNCONSCIOUS, creatureComponent.creatureId)); // Hmm
        var creature = creaturesController.createController(entityId);
        var party = creature.getParty();
        if (party != null) {
            // The next hit may already be against the newly promoted leader.
            party.onMemberUnconscious(creature);
        }
        creature.getStateMachine().changeState(CreatureState.UNCONSCIOUS);
        entityData.removeComponent(entityId, Navigation.class);
    }

    /**
     * Play the death effect of an entity that disappears immediately.
     *
     * @param entityId the destroyed entity
     */
    private void triggerDestroyedEffect(EntityId entityId) {
        boolean shattered = shatter(entityId);
        Position position = entityData.getComponent(entityId, Position.class);
        CreatureComponent creature = entityData.getComponent(entityId, CreatureComponent.class);
        if (creature != null && creature.creatureId == ShotsController.CREATURE_JACK_ID) {
            // DK II (0x4B3108) plays Jack's fireworks only after spawning the explosion
            // shot. This shot has no processing, just its creation effect.
            var level = levelInfo.getLevelData();
            var shot = level.getShotById(JACK_EXPLOSION_SHOT_ID);
            if (position != null && shot != null && shot.getCreationEffectId() != 0
                    && level.getEffect(shot.getCreationEffectId()) != null) {
                gameEventService.emitEffect(shot.getCreationEffectId(), position.position, 0);
                gameEventService.emit(GameEventType.JACK_EXPLODED, entityId);
            }
            return;
        }

        // DK II plays the creature's effect before checking GENERATE_DEAD_BODY (0x487ED5).
        // Frozen creatures shatter instead.
        if (position == null || (creature != null && shattered)) {
            return;
        }
        int effectId = creature == null ? getDestroyedEffectId(entityId)
                : levelInfo.getLevelData().getCreature(creature.creatureId).getDeathEffectId();
        if (creature != null && effectId == IMP_LEGS_EFFECT_ID
                && creature.creatureId == levelInfo.getLevelData().getImp().getCreatureId()) {
            // DK II assigns only the legs. OpenKeeper also uses the arms and blood (#2107).
            // Roll once on the server. Both limb effects already chain the mana burst (228).
            int limbs = Utils.getRandom().nextBoolean() ? IMP_ARMS_EFFECT_ID : IMP_LEGS_EFFECT_ID;
            gameEventService.emitEffect(limbs, position.position, position.rotation);
            gameEventService.emitEffect(IMP_BLOOD_EFFECT_ID, position.position, position.rotation);
        } else if (effectId != 0) {
            gameEventService.emitEffect(effectId, position.position, creature == null ? 0 : position.rotation);
        }
    }

    private int getDestroyedEffectId(EntityId entityId) {
        TrapComponent trapComponent = entityData.getComponent(entityId, TrapComponent.class);
        if (trapComponent != null) {
            return levelInfo.getLevelData().getTrapById(trapComponent.trapId).getDeathEffectId();
        }
        DoorComponent doorComponent = entityData.getComponent(entityId, DoorComponent.class);
        if (doorComponent != null) {
            return levelInfo.getLevelData().getDoorById(doorComponent.doorId).getDeathEffectId();
        }
        ObjectComponent objectComponent = entityData.getComponent(entityId, ObjectComponent.class);
        if (objectComponent != null) {
            return levelInfo.getLevelData().getObject(objectComponent.objectId).getDeathEffectId();
        }

        return 0;
    }

    private void endPossessionByDeath(EntityId entityId) {
        Owner owner = entityData.getComponent(entityId, Owner.class);
        IPlayerController player = owner != null ? playerControllersById.get(owner.ownerId) : null;
        if (player != null && player.getManaControl() != null) {
            player.getManaControl().addMana(-deathWhenPossessingManaReduction);
        }
        creaturesController.createController(entityId).setPossession(false);
    }

    private boolean isLeaveDeadBody(EntityId entityId) {
        CreatureComponent creatureComponent = entityData.getComponent(entityId, CreatureComponent.class);
        return creatureComponent != null && levelInfo.getLevelData()
                .getCreature(creatureComponent.creatureId)
                .getFlags().contains(Creature.CreatureFlag.GENERATE_DEAD_BODY);
    }

    private boolean isHorny(EntityId entityId) {
        CreatureComponent creatureComponent = entityData.getComponent(entityId, CreatureComponent.class);
        return creatureComponent != null && levelInfo.getLevelData()
                .getCreature(creatureComponent.creatureId)
                .getFlags().contains(Creature.CreatureFlag.IS_HORNY);
    }

    private int calculateHealthChange(EntityId entityId, Health health, double elapsedTime, double gameTime) {
        int delta = 0;

        // Damage (or healing)
        Entity entity = damageEntities.getEntity(entityId);
        if (entity != null) {
            Damage damage = entity.get(Damage.class);

            // The Horned Reaper can't be hurt, only healed
            if (damage.damage < 0 || !isHorny(entityId)) {
                delta -= damage.damage;
                if (damage.damage > 0) {
                    // DK II suppresses the Heart's damage sound while the game clock is still zero.
                    if (gameTime != 0 || !DungeonHeartTarget.isDungeonHeart(entityData, entityId)) {
                        gameEventService.emit(GameEventType.CREATURE_HURT, entityId);
                    }
                    extendStun(entityId, gameTime);
                    tellHeartHit(entityId);
                }
            }

            // Remove the damage
            entityData.removeComponent(entityId, Damage.class);

            // The keeper hears of the damage to his Dungeon Heart
            if (damage.damage > 0 && roomAttackMessages != null && DungeonHeartTarget.isDungeonHeart(entityData, entityId)) {
                Owner owner = entityData.getComponent(entityId, Owner.class);
                Position position = entityData.getComponent(entityId, Position.class);
                if (owner != null && position != null) {
                    roomAttackMessages.heartAttacked(owner.ownerId, WorldUtils.vectorToPoint(position.position));
                }
            }
        }

        // Imprisonment. DK II takes four seconds' worth of health at a time. It counts down from four times the ticks
        // per second to 0 and only then takes it, so the Prison takes it every 4 seconds and a tick (DKII.EXE 0x47B7C0).
        // It is hunger that wears a prisoner down, the ones that don't eat, such as a Skeleton or a Vampire, are fine
        entity = imprisonedEntities.getEntity(entityId);
        if (entity != null && entity.get(CreatureComponent.class).hungerFill > 0
                && entityData.getComponent(entityId, Position.class) != null) {
            CreatureImprisoned imprisoned = entity.get(CreatureImprisoned.class);
            int ticksPerSecond = levelInfo.getLevelData().getGameLevel().getTicksPerSec();
            double interval = (PRISON_HEALTH_SECONDS * ticksPerSecond + 1) / (double) ticksPerSecond;
            if (elapsedTime - imprisoned.healthCheckTime >= interval) {
                entityData.setComponent(entity.getId(), new CreatureImprisoned(imprisoned.startTime, imprisoned.healthCheckTime + interval));
                delta += PRISON_HEALTH_SECONDS * healthRegeneratePerSecondImprisoned;

                // The same step angers the prisoner with the hated company value, taken as it is
                CreatureMood mood = entityData.getComponent(entityId, CreatureMood.class);
                if (mood != null) {
                    CreatureAnger.set(entityData, entityId, mood, mood.add(CreatureMood.REASON_GENERAL, prisonAnger));
                }

                return delta; // Assume no other states can be
            }
        }

        // Torture
        entity = torturedEntities.getEntity(entityId);
        if (entity != null && entityData.getComponent(entityId, Position.class) != null) {
            CreatureTortured tortured = entity.get(CreatureTortured.class);
            double interval = CreatureTorturingSystem.getTortureInterval(levelInfo.getLevelData().getGameLevel().getTicksPerSec());
            if (elapsedTime - tortured.healthCheckTime >= interval) {
                int tortureHealthRegeneratePerSecond = levelInfo.getLevelData().getCreature(entity.get(CreatureComponent.class).creatureId).getAttributes().getTortureHpChange();
                entityData.setComponent(entity.getId(), new CreatureTortured(tortured.timeTortured, tortured.tortureCheckTime, tortured.healthCheckTime + interval, tortured.device));
                delta += tortureHealthRegeneratePerSecond;

                return delta; // Assume no other states can be
            }
        }

        // A hero on the Hero Lair heals every turn, instead of regenerating on its own land (DK II 0x488930)
        int heroLairHealing = health.health != health.maxHealth ? getHeroLairHealing(entityId) : 0;
        delta += heroLairHealing;

        // The terrain under a creature hurts or heals it every turn. The Horned Reaper can't be hurt (DK II 0x4B2CE0)
        int terrainDamage = getTerrainDamage(entityId);
        if ((terrainDamage < 0 && health.health != health.maxHealth) || (terrainDamage > 0 && !isHorny(entityId))) {
            delta -= terrainDamage;
        }

        // Regeneration (with little bit optimization if already at full health). A Dungeon Heart doesn't heal until
        // its opening sequence is over (DK II 0x4D9A60)
        if (health.health != health.maxHealth && heroLairHealing == 0
                && (gameTime > dungeonHeartHealingStartTime || !DungeonHeartTarget.isDungeonHeart(entityData, entityId))) {
            entity = regeneratedEntities.getEntity(entityId);
            if (entity != null) {
                Regeneration regeneration = entity.get(Regeneration.class);
                IMapTileInformation tile = entityPositionLookup.getEntityLocation(entityId);
                Owner owner = entity.get(Owner.class);
                if (tile != null && owner != null && tile.getOwnerId() == owner.ownerId) {

                    // In own land. Hits don't hold it up (DKII.EXE's creature tick 0x488930)
                    Double lastTimeOnOwnLand = regeneration.timeOnOwnLand;
                    if (entityData.getComponent(entityId, CreatureComponent.class) != null) {

                        // A creature regains it on every tick. DK II turns the value per second into one per tick,
                        // rounded down, when it loads the creature (0x492320)
                        delta += regeneration.ownLandHealthIncrease / levelInfo.getLevelData().getGameLevel().getTicksPerSec();
                    } else if (lastTimeOnOwnLand == null) {
                        setTimeOwnOwnLand(regeneration, entityId, elapsedTime);
                    } else if (elapsedTime - lastTimeOnOwnLand >= 1) {
                        setTimeOwnOwnLand(regeneration, entityId, elapsedTime);
                        delta += regeneration.ownLandHealthIncrease;
                    }
                } else {

                    // At someones elses land, reset counter
                    setTimeOwnOwnLand(regeneration, entityId, null);
                }
            }
        }

        // Health gain, every second on a fixed beat that hits don't hold up (DKII.EXE's trap tick 0x4A84E0)
        entity = healthGainEntities.getEntity(entityId);
        if (entity != null) {
            HealthGain healthGain = entity.get(HealthGain.class);
            if (healthGain.nextGainTime == null) {
                entityData.setComponent(entityId, new HealthGain(healthGain.healthGain, gameTime + 1));
            } else if (gameTime >= healthGain.nextGainTime) {
                entityData.setComponent(entityId, new HealthGain(healthGain.healthGain, healthGain.nextGainTime + 1));
                if (health.health != health.maxHealth) {
                    delta += healthGain.healthGain;
                }
            }
        }

        // Recuperating
        entity = recuperatingEntities.getEntity(entityId);
        if (entity != null) {
            CreatureRecuperating creatureRecuperating = entity.get(CreatureRecuperating.class);
            // Recovery uses the shared gameTime, matching lair mood recovery.
            // The local elapsedTime used above is one update ahead in the loop.
            if (gameTime - creatureRecuperating.healthCheckTime >= 1) {
                entityData.setComponent(entity.getId(), new CreatureRecuperating(
                        creatureRecuperating.startTime,
                        creatureRecuperating.healthCheckTime + 1,
                        creatureRecuperating.moodCheckTime));
                delta += healthRegeneratePerSecond;
            }
        }

        // A possessed creature heals as it prays. DK II heals the health per second divided by the ticks per
        // second on every tick, rounded down (0x499840), so 32 a second for the 33 of the levels at 4 ticks
        entity = prayingEntities.getEntity(entityId);
        if (entity != null) {
            PossessedAbility praying = entity.get(PossessedAbility.class);
            if (praying.ability == Creature.SpecialAbility.PRAY && gameTime - praying.checkTime >= 1) {
                entityData.setComponent(entityId, new PossessedAbility(praying.ability, praying.checkTime + 1));
                int ticksPerSecond = levelInfo.getLevelData().getGameLevel().getTicksPerSec();
                delta += healthWhilePrayingPerSecond / ticksPerSecond * ticksPerSecond;
            }
        }

        return delta;
    }

    /**
     * Tells a keeper that its Dungeon Heart was hit, as DK II does with its
     * message 1 (0x4DA200)
     */
    private void tellHeartHit(EntityId entityId) {
        ObjectComponent object = entityData.getComponent(entityId, ObjectComponent.class);
        if (object == null || object.objectId != FiveByFiveRotatedController.OBJECT_HEART_ID) {
            return;
        }
        Owner owner = entityData.getComponent(entityId, Owner.class);
        Position position = entityData.getComponent(entityId, Position.class);
        if (owner != null && position != null) {
            EventBus.publish(ServerEvents.KEEPER_ATTACKED, new KeeperAttacked(owner.ownerId, KeeperAttacked.Target.HEART,
                    WorldUtils.vectorToPoint(position.position)));
        }
    }

    /**
     * A creature hit while it lies stunned stays down longer, if a creature
     * other than an Imp is fighting it. The stun time left grows by the level's
     * percentage, but never past a full stun.
     */
    private void extendStun(EntityId entityId, double gameTime) {
        CreatureAi ai = entityData.getComponent(entityId, CreatureAi.class);
        CreatureComponent creatureComponent = entityData.getComponent(entityId, CreatureComponent.class);
        if (ai == null || creatureComponent == null
                || (ai.getCreatureState() != CreatureState.FALLEN && ai.getCreatureState() != CreatureState.STUNNED)) {
            return;
        }

        double timeStunned = gameTime - ai.stateStartTime;
        double stunLeft = creatureComponent.stunDuration - timeStunned;
        if (stunLeft <= 0 || !isFoughtByNonImp(entityId)) {
            return;
        }

        double extension = Math.min(stunLeft * stunTimeIncreaseWhenHit / 100, timeStunned);
        entityData.setComponent(entityId, new CreatureAi(ai.stateStartTime + extension, ai.getCreatureState(),
                ai.creatureId, ai.getTargetState()));
    }

    private boolean isFoughtByNonImp(EntityId entityId) {
        short impId = levelInfo.getLevelData().getImp().getCreatureId();
        for (EntityId attacker : entityData.findEntities(new FieldFilter<>(AttackTarget.class, "entityId", entityId),
                AttackTarget.class, CreatureComponent.class)) {
            if (entityData.getComponent(attacker, CreatureComponent.class).creatureId != impId) {
                return true;
            }
        }
        return false;
    }

    /**
     * Gets how much a hero standing on the Hero Lair heals in a turn. The
     * terrain's damage is negative there, a short in the level data
     *
     * @param entityId the entity
     * @return the health gained, 0 if not a hero on the Hero Lair
     */
    private int getHeroLairHealing(EntityId entityId) {
        Owner owner = entityData.getComponent(entityId, Owner.class);
        if (owner == null || owner.ownerId != Player.GOOD_PLAYER_ID || entityData.getComponent(entityId, CreatureComponent.class) == null) {
            return 0;
        }
        IMapTileInformation tile = entityPositionLookup.getEntityLocation(entityId);
        if (tile == null || tile.getTerrainId() != HERO_LAIR_TERRAIN_ID) {
            return 0;
        }
        return -(short) levelInfo.getLevelData().getTerrain(HERO_LAIR_TERRAIN_ID).getDamage();
    }

    /**
     * Gets the damage the terrain under a creature does to it in a turn (DK II
     * 0x488930). Water and lava spare the creatures that can walk on them, a
     * flying creature is out of reach and a creature still falling takes half.
     * The Hero Lair's damage is negative, it heals whoever stands on it, on
     * top of what a hero gets there
     *
     * @param entityId the entity
     * @return the damage, negative for healing, 0 if the terrain does nothing
     */
    private int getTerrainDamage(EntityId entityId) {
        CreatureComponent creatureComponent = entityData.getComponent(entityId, CreatureComponent.class);
        if (creatureComponent == null || entityData.getComponent(entityId, Position.class) == null) {
            return 0;
        }
        IMapTileInformation tile = entityPositionLookup.getEntityLocation(entityId);
        Terrain terrain = tile != null ? levelInfo.getLevelData().getTerrain(tile.getTerrainId()) : null;
        int damage = terrain != null ? (short) terrain.getDamage() : 0;
        if (damage == 0 || entityData.getComponent(entityId, InHand.class) != null) {
            return 0;
        }
        Set<Creature.CreatureFlag> flags = levelInfo.getLevelData().getCreature(creatureComponent.creatureId).getFlags();
        if (flags.contains(Creature.CreatureFlag.CAN_FLY)
                || (terrain.getFlags().contains(Terrain.TerrainFlag.LAVA) && flags.contains(Creature.CreatureFlag.CAN_WALK_ON_LAVA))
                || (terrain.getFlags().contains(Terrain.TerrainFlag.WATER) && flags.contains(Creature.CreatureFlag.CAN_WALK_ON_WATER))) {
            return 0;
        }
        return entityData.getComponent(entityId, CreatureFall.class) != null ? damage / 2 : damage;
    }

    private void processDeath(EntityId entityId) {
        countDeath(entityId);
        if (entityData.getComponent(entityId, Death.class) == null
                && entityData.getComponent(entityId, CreatureComponent.class) != null) {
            gameEventService.emit(GameEventType.CREATURE_DIE, entityId);
        }
        if (shatter(entityId)) {
            entityPositionLookup.getEntityController(entityId).remove();
            return;
        }
        PlayerCreature.publish(ServerEvents.PLAYER_CREATURE_REMOVED, entityData, entityId);
        entityData.removeComponent(entityId, Health.class);
        entityData.removeComponent(entityId, CreatureAi.class);
        entityData.removeComponent(entityId, ChickenAi.class);
        entityData.removeComponent(entityId, ObjectViewState.class);
        entityData.removeComponent(entityId, Navigation.class);
        entityData.removeComponent(entityId, Interaction.class);
        entityData.removeComponent(entityId, Unconscious.class);
        entityData.removeComponent(entityId, Mana.class);
        entityData.removeComponent(entityId, Hypnotised.class);
        entityData.removeComponent(entityId, FollowTarget.class);
        entityData.removeComponent(entityId, CreatureImprisoned.class);
        entityData.removeComponent(entityId, CreatureTortured.class);
        entityData.removeComponent(entityId, CreatureMood.class);
        entityData.removeComponent(entityId, Poisoned.class);
        entityData.setComponent(entityId, new Death(timeElapsed));
    }

    private void setCreatureDeathCredit(EntityId entityId, Short playerId) {
        if (playerId == null) {
            entityData.removeComponent(entityId, CreatureDeathCredit.class);
        } else {
            entityData.setComponent(entityId, new CreatureDeathCredit(playerId));
        }
    }

    /**
     * A creature that dies frozen shatters: DK II plays the Frozen Body Explode
     * effect and leaves no body (DKII.EXE 0x487C70)
     *
     * @param entityId the dying entity
     * @return whether it was frozen
     */
    private boolean shatter(EntityId entityId) {
        if (entityData.getComponent(entityId, Frozen.class) == null) {
            return false;
        }
        Position position = entityData.getComponent(entityId, Position.class);
        if (position != null) {
            gameEventService.emitEffect(FROZEN_BODY_EXPLODE_EFFECT_ID, position.position, 0);
        }
        return true;
    }

    private void processAddedEntities(Set<Entity> entities) {
        for (Entity entity : entities) {
            int index = Collections.binarySearch(entityIds, entity.getId());
            entityIds.add(~index, entity.getId());
        }
    }

    private void processDeletedEntities(Set<Entity> entities) {
        for (Entity entity : entities) {
            int index = Collections.binarySearch(entityIds, entity.getId());
            entityIds.remove(index);
        }
    }

    private void setTimeOwnOwnLand(Regeneration regeneration, EntityId entityId, Double time) {
        regeneration = new Regeneration(regeneration);
        regeneration.timeOnOwnLand = time;
        entityData.setComponent(entityId, regeneration);
    }

    @Override
    public void start() {

    }

    @Override
    public void stop() {
        healthEntities.release();
        damageEntities.release();
        imprisonedEntities.release();
        torturedEntities.release();
        regeneratedEntities.release();
        healthGainEntities.release();
        recuperatingEntities.release();
        prayingEntities.release();
        poisonedEntities.release();
        entityIds.clear();
    }

}
