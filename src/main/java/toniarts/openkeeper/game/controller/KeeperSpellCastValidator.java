/*
 * Copyright (C) 2014-2024 OpenKeeper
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

import com.simsilica.es.EntityData;
import com.simsilica.es.EntityId;
import com.simsilica.es.filter.AndFilter;
import com.simsilica.es.filter.FieldFilter;
import java.util.Set;
import toniarts.openkeeper.game.component.KeeperSpellCast;
import toniarts.openkeeper.game.data.Keeper;
import toniarts.openkeeper.game.data.ResearchableEntity;
import toniarts.openkeeper.game.map.IMapInformation;
import toniarts.openkeeper.game.map.IMapTileInformation;
import toniarts.openkeeper.tools.convert.map.Creature;
import toniarts.openkeeper.tools.convert.map.IKwdFile;
import toniarts.openkeeper.tools.convert.map.KeeperSpell;
import static toniarts.openkeeper.tools.convert.map.KeeperSpell.CastRule.ANYWHERE;
import static toniarts.openkeeper.tools.convert.map.KeeperSpell.CastRule.ANY_LAND;
import static toniarts.openkeeper.tools.convert.map.KeeperSpell.CastRule.ENEMY_LAND;
import static toniarts.openkeeper.tools.convert.map.KeeperSpell.CastRule.OWN_AND_NEUTRAL_LAND;
import static toniarts.openkeeper.tools.convert.map.KeeperSpell.CastRule.OWN_LAND;
import static toniarts.openkeeper.tools.convert.map.KeeperSpell.TargetRule.ALL;
import static toniarts.openkeeper.tools.convert.map.KeeperSpell.TargetRule.ALL_CREATURES;
import static toniarts.openkeeper.tools.convert.map.KeeperSpell.TargetRule.ENEMY_CREATURES;
import static toniarts.openkeeper.tools.convert.map.KeeperSpell.TargetRule.LAND;
import static toniarts.openkeeper.tools.convert.map.KeeperSpell.TargetRule.NONE;
import static toniarts.openkeeper.tools.convert.map.KeeperSpell.TargetRule.OWN_CREATURES;
import static toniarts.openkeeper.tools.convert.map.KeeperSpell.TargetRule.POSESSION;
import toniarts.openkeeper.tools.convert.map.Player;
import toniarts.openkeeper.tools.convert.map.Room;

/**
 * Simple util class to check whether casting is allowed
 *
 * @author Toni Helenius <helenius.toni@gmail.com>
 */
public final class KeeperSpellCastValidator {

    /**
     * Heal, the one spell DK II refuses on a creature at full health
     * (0x4075E0)
     */
    private static final short HEAL_ID = 10;

    /**
     * The Portal, the Dungeon Heart, the Prison, the Temple and the Combat Pit,
     * no spell lands on the tiles they have all around them
     */
    private static final Set<Short> ROOMS_WITHOUT_SPELLS_INSIDE = Set.of((short) 3, (short) 5, (short) 11, (short) 13, (short) 16);

    /** Why a spell can't be cast, see {@link #castRefusal} */
    public enum Refusal {
        /** The cast is allowed */
        NONE,
        /** The spell can never be cast */
        NEVER,
        /** The keeper has less mana than the cast costs */
        MANA,
        /** Solid terrain (rock, wall) */
        SOLID,
        /** Not the land of the keeper or an ally */
        NOT_OWN_LAND,
        /** The land of an enemy, the spell is for own and neutral land */
        ENEMY_LAND,
        /** Not the land of an enemy, the spell is for that only */
        NOT_ENEMY_LAND,
        /** Inside a Portal, a Dungeon Heart, a Prison, a Temple or a Combat Pit */
        INSIDE_ROOM,
        /** The spell is for creatures and there is none */
        NO_CREATURE,
        /** A creature that belongs to nobody */
        NEUTRAL_CREATURE,
        /** The spell is for enemies and the creature is none */
        NOT_ENEMY_CREATURE,
        /** The spell is for the keeper's creatures and this is none */
        NOT_OWN_CREATURE,
        /** The Horned Reaper takes no such spell */
        HORNED_REAPER,
        /** A creature at full health can't be healed */
        FULL_HEALTH,
        /** A creature that is a chicken can't be possessed */
        CHICKEN,
        /** A creature held in a Prison, Torture Chamber or Combat Pit can't be possessed */
        CAPTIVE
    }

    private KeeperSpellCastValidator() {
        // Nope
    }

    /**
     * Finds the entity that holds when the keeper last cast the spell
     *
     * @param entityData the entity data
     * @param keeperId the keeper
     * @param keeperSpellId the spell
     * @return the entity, or {@code null} if the keeper has never cast the
     * spell
     */
    public static EntityId findLastCast(EntityData entityData, short keeperId, short keeperSpellId) {
        return entityData.findEntity(AndFilter.create(KeeperSpellCast.class,
                new FieldFilter<>(KeeperSpellCast.class, "keeperId", keeperId),
                new FieldFilter<>(KeeperSpellCast.class, "keeperSpellId", keeperSpellId)), KeeperSpellCast.class);
    }

    /**
     * The spell can be cast again once its recharge time has passed since the
     * last cast (DKII.EXE 0x4BBA40)
     *
     * @param keeperSpell the spell
     * @param entityData the entity data
     * @param keeperId the keeper casting
     * @param gameTime the current game time
     * @return true if the spell has recharged
     */
    public static boolean isRecharged(KeeperSpell keeperSpell, EntityData entityData, short keeperId, double gameTime) {
        EntityId lastCast = findLastCast(entityData, keeperId, keeperSpell.getId());
        return lastCast == null
                || gameTime - entityData.getComponent(lastCast, KeeperSpellCast.class).castTime >= keeperSpell.getRechargeTime();
    }

    /**
     * Checks the cast with the target already resolved. The validator runs on
     * both the server and the client, so it must not read the entity data
     *
     * @param keeperSpell the spell
     * @param kwdFile the level data
     * @param mapInformation the map
     * @param mapTile the tile the spell is cast on
     * @param player the casting keeper
     * @param creature the targeted creature, {@code null} if the target is no
     * creature
     * @param owner the keeper in control of the target, {@code null} if
     * there is no target or it has no owner
     * @param chicken whether the targeted creature is a chicken
     * @param captive whether the targeted creature is held in a Prison, on a
     * torture device or in a Combat Pit
     * @param fullHealth whether the targeted creature is at its full health
     * @param manaCost the mana the cast costs, see {@link KeeperSpellCost}
     * @param availableMana the keeper's mana. Only the mana itself counts, the
     * loss already holds the mana spent this second (as DK II)
     * @return whether the cast is allowed
     */
    public static boolean isValidCast(
            KeeperSpell keeperSpell,
            IKwdFile kwdFile,
            IMapInformation mapInformation,
            IMapTileInformation mapTile,
            Keeper player,
            Creature creature,
            Short owner,
            boolean chicken,
            boolean captive,
            boolean fullHealth,
            int manaCost,
            int availableMana) {
        return castRefusal(keeperSpell, kwdFile, mapInformation, mapTile, player, creature, owner, chicken, captive, fullHealth, manaCost, availableMana) == Refusal.NONE;
    }

    /**
     * Why a cast is not allowed, the rules of {@link #isValidCast} with the same
     * arguments: the mana first, then the ground, then the target
     *
     * @return the reason, {@link Refusal#NONE} if the cast is allowed
     */
    public static Refusal castRefusal(
            KeeperSpell keeperSpell,
            IKwdFile kwdFile,
            IMapInformation mapInformation,
            IMapTileInformation mapTile,
            Keeper player,
            Creature creature,
            Short owner,
            boolean chicken,
            boolean captive,
            boolean fullHealth,
            int manaCost,
            int availableMana) {
        if (manaCost > availableMana) {
            return Refusal.MANA;
        }
        Refusal ground = checkCastRule(kwdFile, mapInformation, mapTile, keeperSpell, player);
        return ground != Refusal.NONE ? ground : checkTargetRule(creature, owner, chicken, captive, fullHealth, keeperSpell, player);
    }

    /**
     * The spell the Reaper Talisman casts: the free one shot Reaper while the
     * keeper still has it, otherwise the Summon Reaper spell once it is
     * researched. The Talisman can't be used while the keeper has a Horned
     * Reaper (DK II 0x424EC0, 0x424F50).
     *
     * @param kwdFile the level
     * @param player the keeper
     * @param hasReaper whether the keeper has a Horned Reaper, see
     * {@link ReaperSummoner#hasReaper}
     * @return the spell, {@code null} if the Talisman can't be used now
     */
    public static KeeperSpell getReaperTalismanSpell(IKwdFile kwdFile, Keeper player, boolean hasReaper) {
        KeeperSpell keeperSpell = null;
        for (ResearchableEntity spell : player.getAvailableSpells()) {
            if (spell.isDiscovered() && (spell.getId() == ReaperSummoner.ONE_SHOT_REAPER_SPELL_ID
                    || (spell.getId() == ReaperSummoner.SUMMON_REAPER_SPELL_ID && keeperSpell == null))) {
                keeperSpell = kwdFile.getKeeperSpellById(spell.getId());
            }
        }

        return hasReaper ? null : keeperSpell;
    }

    private static Refusal checkTargetRule(Creature creature, Short owner, boolean chicken, boolean captive, boolean fullHealth, KeeperSpell keeperSpell, Keeper player) {
        short playerId = player.getId();

        switch (keeperSpell.getTargetRule()) {
            case ALL, LAND -> {
            }
            case NONE -> {
                return Refusal.NEVER;
            }
            case ALL_CREATURES -> {
                if (creature == null || owner == null) {
                    return Refusal.NO_CREATURE;
                }

                // Spells for all creatures, such as Chicken, can't be cast on neutral creatures
                if (owner == Player.NEUTRAL_PLAYER_ID) {
                    return Refusal.NEUTRAL_CREATURE;
                }
            }
            case ENEMY_CREATURES -> {
                if (creature == null || owner == null) {
                    return Refusal.NO_CREATURE;
                }
                if (!player.isEnemy(owner)) {
                    return Refusal.NOT_ENEMY_CREATURE;
                }
            }
            case OWN_CREATURES -> {

                // A prisoner, a torture victim or a pit fighter is in the room owner's control, so this counts
                // the enemies held in our rooms and not our own held in theirs. Never the Horned Reaper (0x517800)
                Refusal refusal = checkOwnCreature(creature, owner, playerId);
                if (refusal != Refusal.NONE) {
                    return refusal;
                }

                // Like DK II, Heal can't be cast on a creature that is already at full health (0x4075E0)
                if (fullHealth && keeperSpell.getKeeperSpellId() == HEAL_ID) {
                    return Refusal.FULL_HEALTH;
                }
            }
            case POSESSION -> {

                // The Horned Reaper and a chicken can't be possessed. Nor can a prisoner, a torture victim or a
                // pit fighter, whoever holds it (0x517AB0)
                Refusal refusal = checkOwnCreature(creature, owner, playerId);
                if (refusal != Refusal.NONE) {
                    return refusal;
                }
                if (chicken) {
                    return Refusal.CHICKEN;
                }
                if (captive) {
                    return Refusal.CAPTIVE;
                }
            }
        }

        return Refusal.NONE;
    }

    private static Refusal checkOwnCreature(Creature creature, Short owner, short playerId) {
        if (creature == null || owner == null) {
            return Refusal.NO_CREATURE;
        }
        if (owner != playerId) {
            return Refusal.NOT_OWN_CREATURE;
        }
        return creature.getFlags().contains(Creature.CreatureFlag.IS_HORNY) ? Refusal.HORNED_REAPER : Refusal.NONE;
    }

    private static Refusal checkCastRule(IKwdFile kwdFile, IMapInformation mapInformation, IMapTileInformation mapTile, KeeperSpell keeperSpell, Keeper player) {
        short playerId = player.getId();
        short tileOwnerId = mapTile.getOwnerId();
        if (keeperSpell.getCastRule() == KeeperSpell.CastRule.NONE) {
            return Refusal.NEVER;
        }
        if (keeperSpell.getCastRule() != KeeperSpell.CastRule.ANYWHERE && mapInformation.isSolid(mapTile.getLocation())) {
            return Refusal.SOLID;
        }
        switch (keeperSpell.getCastRule()) {
            case OWN_LAND -> {

                // Our own or an ally's land (0x517B80)
                if (tileOwnerId == Player.NEUTRAL_PLAYER_ID || !player.isAlly(tileOwnerId)) {
                    return Refusal.NOT_OWN_LAND;
                }
            }
            case OWN_AND_NEUTRAL_LAND -> {
                if (tileOwnerId != Player.NEUTRAL_PLAYER_ID && !player.isAlly(tileOwnerId)) {
                    return Refusal.ENEMY_LAND;
                }
            }
            case ENEMY_LAND -> {
                if (!player.isEnemy(tileOwnerId)) {
                    return Refusal.NOT_ENEMY_LAND;
                }
            }
            default -> {
            }
        }

        // Like DK II, the spells for own, neutral or enemy land, and the ones aimed at our own ground, don't land
        // inside a Portal, a Dungeon Heart, a Prison, a Temple or a Combat Pit (0x517B80-0x517DE0, 0x5179D0)
        KeeperSpell.CastRule castRule = keeperSpell.getCastRule();
        boolean groundRule = castRule == OWN_LAND || castRule == OWN_AND_NEUTRAL_LAND || castRule == ENEMY_LAND
                || keeperSpell.getTargetRule() == LAND && tileOwnerId == playerId;
        return groundRule && isInsideRoomWithoutSpells(kwdFile, mapInformation, mapTile) ? Refusal.INSIDE_ROOM : Refusal.NONE;
    }

    private static boolean isInsideRoomWithoutSpells(IKwdFile kwdFile, IMapInformation mapInformation, IMapTileInformation mapTile) {
        Room room = kwdFile.getRoomByTerrain(mapTile.getTerrainId());
        return room != null && ROOMS_WITHOUT_SPELLS_INSIDE.contains(room.getRoomId())
                && DropValidator.isInsideRoom(mapInformation.getMapData(), mapTile);
    }

}
