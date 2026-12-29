/*
 * Copyright (C) 2014-2025 OpenKeeper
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
package toniarts.openkeeper.game.event;

/**
 * Things that happen in the game, as the game logic tells them. The logic only says what happened, what a client
 * makes of it (a sound, an effect...) is the client's business.
 */
public enum GameEventType {

    // Creatures, the subject is the creature type
    CREATURE_LEVEL_UP,
    CREATURE_LAND,
    CREATURE_TELEPORT_OUT,
    CREATURE_TELEPORT_IN,
    /**
     * A new creature appeared, only its keeper gets this. The Horned Reaper's goes to everyone.
     */
    CREATURE_ARRIVED,
    /**
     * A creature turned on its keeper, only that keeper gets this
     */
    CREATURE_REBELLED,
    /**
     * A Vampire rose in a Graveyard, only the keeper of the Graveyard gets this
     */
    GRAVEYARD_VAMPIRE_RISEN,
    /**
     * A creature left the dungeon for good, only its keeper gets this
     */
    CREATURE_LEFT,
    /**
     * The creature took damage. Not restarted while the previous one of the same creature still goes on.
     */
    CREATURE_HURT,
    CREATURE_DIE,
    /**
     * A prisoner died and rose as a Skeleton, only the keeper of the Prison gets this
     */
    PRISON_SKELETON_RISEN,
    /**
     * Prisoners are on their way out of a Prison, only the keeper of the Prison gets this
     */
    PRISONERS_ESCAPING,
    CREATURE_CLAIM_TILE,
    CREATURE_REINFORCE_WALL,
    /**
     * A creature sulks in its lair
     */
    CREATURE_SULK,
    /**
     * A creature put gold in a Treasury or its Dungeon Heart
     */
    CREATURE_STORE_GOLD,
    /**
     * A worker armed a trap with the crate it brought
     */
    CREATURE_ARM_TRAP,
    /**
     * A worker built a door with the crate it brought
     */
    CREATURE_BUILD_DOOR,
    /**
     * The subject is the attacker's creature type, the target is the victim
     */
    MELEE_HIT,
    /**
     * The Horned Reaper is done picking up the Portal Gem at the end of a won
     * level, the entity is the Reaper
     */
    REAPER_GEM_TAKEN,

    // Hand, the subject is the creature or object type
    PICKED_UP,
    DROPPED,
    SLAPPED,
    /**
     * A hand of a player slapped something, only that player gets this
     */
    HAND_SLAP,
    /**
     * A player tagged tiles, only that player gets this
     */
    TILES_TAGGED,

    // Shots and spells
    /**
     * The subject is a shot type, keeper spell or creature spell
     */
    SHOT_LAUNCH,
    /**
     * The subject is the shot type, the target is the victim
     */
    SHOT_HIT,
    /**
     * A shot bounced off the floor, the subject is the shot type
     */
    SHOT_BOUNCE,
    /**
     * A trap or a Magic Door fired its shot, the subject is the trap type. An Alarm Trap has no place, only its keeper
     * and the keeper of the creature that set it off get this
     */
    TRAP_FIRED,
    IMPS_CREATED,
    /**
     * A Call to Arms banner calls its creatures, the entity is the banner
     */
    CALL_TO_ARMS,
    /**
     * Some creatures can't get to the Call to Arms banner, only its keeper
     * gets this
     */
    CALL_TO_ARMS_UNREACHABLE,
    /**
     * An alarm was raised for a keeper (his Alarm Trap went off), only that
     * keeper gets this
     */
    ALARM_RAISED,
    /**
     * A tremor shook a tile, the subject is the Tremor spell
     */
    TREMOR_SHAKE,
    /**
     * The keeper tried to place a trap or a door without the gold for it, only
     * that keeper gets this
     */
    NOT_ENOUGH_GOLD,

    // The Workshop
    /**
     * A trap or a door was made, the subject is the trap or door type, at its
     * crate
     */
    WORKSHOP_ITEM_MADE,
    /**
     * A trap or a door was made, only the Workshop's keeper gets this. The
     * subject is the object type of its crate
     */
    WORKSHOP_ITEM_MADE_MESSAGE,

    // The Torture Chamber
    /**
     * A victim on the Electric Chair gets a shock, the subject is the chair and the target the victim
     */
    TORTURE_ELECTROCUTED,
    /**
     * A victim on the Torture Wheel, sent on every tick. Not restarted while the previous one of the same victim
     * still goes on.
     */
    TORTURE_WHEEL,
    /**
     * A victim joined the keeper that tortured it, only that keeper gets this
     */
    TORTURE_CONVERTED,
    /**
     * A creature joined the enemy that tortured it, only the keeper it left gets this
     */
    TORTURE_CONVERTED_BY_ENEMY,

    // Rooms and terrain, the subject is the room or the terrain
    ROOM_TILES_LAID,
    ROOM_TILE_BUILT,
    ROOM_SOLD,
    /** A completed capture of a neutral room, delivered only to its new owner. */
    ROOM_CAPTURED,
    /** A completed capture of an enemy room, delivered only to its new owner. */
    ROOM_TAKEN_OVER,
    /** A room taken by an enemy, delivered only to its old owner. */
    ROOM_LOST,
    /**
     * The keeper has no mana left, only that keeper gets this. The subject is the Dungeon Heart room
     */
    NO_MANA,
    TERRAIN_DESTROYED,

    // Temple
    /**
     * A creature was dropped into the pool, the subject is the creature type
     */
    CREATURE_SACRIFICED,
    /**
     * The sacrifices completed a recipe, the subject is the room, at the reward's tile
     */
    SACRIFICE_REWARD,
    /**
     * The mentor's verdict on a sacrifice, only the temple's owner gets this. The subject id is the speech id of the
     * recipe, or 1 when no recipe matched.
     */
    SACRIFICE_SPEECH,

    /** An eligible Portal has started its creature attraction build-up. */
    PORTAL_PREPARING,

    // The Casino
    /**
     * A gambler became the big winner, the place is the winner's
     */
    CASINO_JACKPOT,
    /**
     * A gambler became the big winner, only its keeper gets this
     */
    CASINO_JACKPOT_ANNOUNCED,
    /**
     * A Casino went into disco mode, the subject is the room and the place its centre
     */
    CASINO_DISCO_START,
    /**
     * The disco of a Casino is over, the subject is the room and the place its centre
     */
    CASINO_DISCO_END,
    /**
     * Fireworks go off over a tile of a Casino that is in disco mode
     */
    CASINO_FIREWORKS,

    /** A special was successfully activated; the subject is its object type. */
    SPECIAL_ACTIVATED,

    /** A creature successfully started pursuing an attack target. */
    CREATURE_CHARGE,

    /** A keeper's Dungeon Heart begins opening; delivered to that keeper at the Heart's tile. */
    DUNGEON_HEART_OPENING,

    /** Terrain reached full health and changed type; the subject is its original terrain type. */
    TERRAIN_CONVERTED,

    /** A worker successfully stored a spellbook or crate; the subject is the worker type. */
    CREATURE_STORED_ITEM,

    /** A chicken was killed by health depletion; the subject is its object type. */
    CHICKEN_KILLED,

    /** A trap was destroyed by health depletion; the subject is its trap type. */
    TRAP_DESTROYED,

    /** A simulated shot was destroyed; the subject is its shot definition and the position its terminal tile. */
    SHOT_DESTROYED,

    /** A chicken is consumed; the subject is the food, at its position or the recipient's when hand-fed. */
    CHICKEN_EATEN,

    /** A possessed worker tried to dig solid rock that cannot be mined. */
    POSSESSED_DIG_BLOCKED,

    /** A Workshop lets off steam; the subject is the room and the place where the steam rises. */
    WORKSHOP_STEAM,

    /** A Workshop Steel Bucket spills lava; the entity is the bucket, the view pours the bucket's own effect. */
    LAVA_SPILL,

    /** A Workshop blows smoke off a wall; the subject is the room and the place where the smoke comes out. */
    WORKSHOP_SMOKE,

    /** A secret room layout attracted a unique creature; the subject is its Portal room type. */
    PORTAL_UNIQUE_ARRIVED,

    /** A creature withdrew a positive amount of its wages from a gold room. */
    CREATURE_COLLECTED_PAY,

    /** A creature withdrew a positive amount of its Casino winnings. */
    CREATURE_COLLECTED_WINNINGS,

    /**
     * Gold a creature received, or was charged for its training, or a keeper paid for a room, only for that keeper;
     * subjectId is the amount and position is the tile it floats up from.
     */
    GOLD_COLLECTED,

    /** A tile of the area a keeper has just marked for a room, before the room is laid, only for that keeper. */
    ROOM_TILE_MARKED,

    /** A worker started repairing a damaged wall. */
    CREATURE_REPAIR_WALL,

    /** A creature started moving away from a threat. */
    CREATURE_FLED,

    /** A creature landed stunned after being dropped from the hand. */
    CREATURE_STUNNED_BY_DROP,

    /** A gambler spun a roulette wheel or reached a gambling reaction interval. */
    CREATURE_GAMBLED,

    /** Summon Horny first became available and affordable; delivered only to that keeper. */
    HORNY_READY,

    /** A creature manufactures at an anvil; the subject and entity are the anvil. */
    WORKSHOP_FORGE,

    /** A creature starts to whip a victim in the Torture Chamber; the subject and entity are the one that whips. */
    TORTURE_WHIP,

    /** The keeper opened Prison intake using its bar; the subject is the room, at the bar's tile. */
    PRISON_INTAKE_OPENED,
    /** The keeper closed Prison intake using its bar; the subject is the room, at the bar's tile. */
    PRISON_INTAKE_CLOSED,

    /** A trainee's blow landed on a training dummy; the subject and entity are the dummy. */
    TRAINING_DUMMY_HIT,

    /** A worker reacted to gas at its position. */
    CREATURE_REACTED_TO_GAS,

    // Alliances
    /**
     * A keeper offered an alliance, only the keeper it was offered to gets
     * this. The subject id is the offering keeper
     */
    ALLIANCE_OFFERED,
    /**
     * Two keepers became allies, every keeper gets this. The subject id is the
     * keeper who accepted and the target id the keeper who offered
     */
    ALLIANCE_FORMED,
    /**
     * An alliance ended, only its two keepers get this. The subject id is the
     * keeper who broke it and the target id the other keeper
     */
    ALLIANCE_BROKEN,
    /** A Raise Dead shot hit a corpse, the subject is the shot type. */
    RAISE_DEAD_HIT,

    /** A boulder is rolling, sent every tick it does. */
    BOULDER_ROLLED,

    /** A rolling boulder ran into something that blocks it and turned. */
    BOULDER_TURNED,

    /** A boulder hit a creature without knocking it unconscious. */
    BOULDER_HIT_CREATURE,

    /** A boulder knocked a creature unconscious. */
    BOULDER_CRUSHED_CREATURE,

    /** A boulder hit a door. */
    BOULDER_HIT_DOOR,

    /** A boulder hit a door made of either kind of metal. */
    BOULDER_HIT_METAL_DOOR,

    /** A boulder is in water, sent every tick it is. */
    BOULDER_IN_WATER,

    /** A boulder is on lava, sent every tick it is. */
    BOULDER_ON_LAVA,

    /** A creature begins the standing phase of Guard Room duty. */
    CREATURE_STANDING_GUARD,

    /** Jack explodes after leaving the Jack in the Box. */
    JACK_EXPLODED,

    /** Sent to the keeper who acquired a Mana Vault. */
    MANA_VAULT_CLAIMED,

    /** Sent to the keeper who lost a Mana Vault. */
    MANA_VAULT_LOST,

    /** Sent to the keeper whose pay day it is. */
    PAY_DAY,

    /** A chicken finished moving and flapped; the subject is its object type. */
    CHICKEN_FLAPPED,

    /** A keeper spell or the Reaper Talisman has summoned the Horned Reaper. */
    REAPER_SUMMONED,

    /** The Horned Reaper roars out loud, before he goes for the Portal Gem or as he leaves. */
    REAPER_ROARED,

    REAPER_SUMMONED_FOR_PORTAL_GEM,
    REAPER_PICKED_UP_PORTAL_GEM,

    /** A Dark Angel's Skeleton Army produced skeletons, the subject is the parent shot type. */
    SKELETON_ARMY_CREATED,

    /** A Tremor was initialized; the subject is its keeper-spell definition, at the cast centre. */
    TREMOR_STARTED,

    /** A possessed creature ate a chicken. Only its keeper hears the first-person reaction. */
    POSSESSED_ATE_CHICKEN,

    /** Level countdown warning; subjectId is the remaining time in seconds. */
    TIME_LIMIT_WARNING,

    /** Sent to the keeper whose trap could not afford its shot. */
    TRAP_INSUFFICIENT_MANA,

    /** A creature's corpse decays or is consumed by Raise Dead. */
    CORPSE_REMOVED,

    /** A Fear Trap forced the keeper out of the creature. */
    POSSESSION_BROKEN_BY_FEAR,

    /** A creature told the guards of a Guard Room about an enemy. */
    CREATURE_REPORTED_THREAT,

    /** The gate of a Prison's cage opened or closed for whoever goes through it. */
    PRISON_GATE_OPENED,
    PRISON_GATE_CLOSED,

    /** A live Dungeon Heart has fallen, at the centre of its room. */
    DUNGEON_HEART_DEFEATED,

    /** A deconstructor sends a bolt to another tile of the defeated dungeon. */
    DUNGEON_HEART_STORM,

    /** The summoned Reaper stamps on a chicken at its tile. */
    REAPER_STAMPED_CHICKEN
}
