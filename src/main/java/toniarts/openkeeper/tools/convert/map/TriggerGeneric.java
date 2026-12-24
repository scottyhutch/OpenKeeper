/*
 * Copyright (C) 2014-2015 OpenKeeper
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
package toniarts.openkeeper.tools.convert.map;

import java.util.Map.Entry;
import toniarts.openkeeper.tools.convert.IValueEnum;

/**
 * This the actual trigger, all TriggerActions need to be owned (triggered) by
 * these
 *
 * @see TriggerAction
 * @author Toni Helenius <helenius.toni@gmail.com>
 */
public final class TriggerGeneric extends Trigger {

    public enum ComparisonType implements IValueEnum {

        NONE(0, null),
        LESS_THAN(1, "<"),
        LESS_OR_EQUAL_TO(2, "\u2264"),
        EQUAL_TO(3, "="),
        GREATER_THAN(4, ">"),
        GREATER_OR_EQUAL_TO(5, "\u2265"),
        NOT_EQUAL_TO(6, "!=");

        private ComparisonType(int id, String description) {
            this.id = id;
            this.description = description;
        }

        @Override
        public int getValue() {
            return id;
        }

        @Override
        public String toString() {
            return description;
        }
        private final int id;
        private final String description;
    }

    public enum TargetType implements IValueEnum {

        NONE(0),
        FLAG(1),
        TIMER(2),
        CREATURE_CREATED(3), // Event, This creature is
        CREATURE_KILLED(4), // Event, This creature is
        /**
         * Event: this creature takes an accepted hand slap.
         * <p>
         * Example: a scripted creature reacts with a message on its first slap.
         * A repeating branch can react to later slaps too, without firing every
         * tick while the efficiency bonus remains active.
         */
        CREATURE_SLAPPED(5),
        /**
         * Event: an attacker picks this creature as its target. DK II notifies
         * the victim when the target is set, before any strike lands. Fighting
         * on with the same target, or losing health, doesn't fire it again;
         * another attacker, or one that comes back, does.
         * <p>
         * Example: an enemy selects a scripted hero as its attack target, and the
         * hero's warning or objective branch runs.
         */
        CREATURE_ATTACKED(6),
        CREATURE_IMPRISONED(7), // Event, This creature is
        CREATURE_TORTURED(8), // Event, This creature is
        /**
         * Event: this creature completes an explicit conversion, such as being
         * converted to a keeper by torture. DK II emits from its torture-room
         * conversion routine after the new owner has been stored. This is not
         * a persistent test against the player who authored the creature script.
         * <p>
         * Generic ownership changes and recruiting a neutral creature do not
         * emit this event. DK II's explicit conversion routine emits even if
         * called with the creature already owned by that room's keeper; the
         * normal torture path only invokes conversion for a different owner.
         * <p>
         * Matching creature-root branches run at conversion time and their
         * nested conditions observe the new owner. Ordinary polling stays false,
         * and an event nested beneath another condition is not independently
         * dispatched. OpenKeeper delivers from its server-side conversion path
         * and retains its existing script repeat counters.
         * <p>
         * Example: when a scripted hero converts in a keeper's Torture Chamber,
         * play a message or advance an objective once. Merely loading that hero
         * with a different owner, or later polling it, does not count.
         */
        CREATURE_CONVERTED(9),
        CREATURE_CLAIMED(10), // Event, This creature is
        /**
         * Fires when a positive mood change moves this creature into the fully
         * angry state. Merely becoming unhappy does not fire it, and staying
         * angry does not repeatedly fire it. After recovery, becoming angry
         * again can fire another event, subject to the script's repeat limits.
         * <p>
         * This event runs its child actions and conditions immediately; it is
         * not a persistent test of the creature's current mood. Emotionless
         * creatures do not generate it. For example, it can warn the player
         * when a particular Warlock becomes fully angry for the first time.
         */
        CREATURE_ANGRY(11),
        /**
         * Fires when this creature passes a qualifying fear evaluation, before
         * the game attempts an escape. It is an immediate creature-script
         * event, not a poll of the current fleeing state. The event can occur
         * even when escape is subsequently suppressed or unavailable.
         * <p>
         * For example, a weak creature confronted by an overwhelming enemy
         * can trigger a warning or reinforcement script. Level4 contains
         * two uses of this event. An active escape suppresses further events;
         * later eligible fear checks can deliver it again, subject to the
         * branch's repeat limit.
         * <p>
         * DKII dispatches matching active root branches synchronously and
         * tests their child conditions at event time. The ordinary script
         * walk does not match this enum, and nested event conditions are not
         * searched recursively. OpenKeeper uses its existing fear evaluation;
         * this condition does not replace fear scoring or flee navigation.
         */
        CREATURE_AFRAID(12),
        CREATURE_STEALS(13), // Event, This creature is
        CREATURE_LEAVES(14), // Event, This creature is
        /**
         * Event: this creature is stunned or knocked down, by Lightning or by a
         * hard landing after a drop. Another accepted knockdown while it is still
         * down fires again, a rejected one doesn't
         * <p>
         * Example: a scripted hero struck by Lightning can advance a branch when
         * knocked down; another accepted hit can emit again while it is down.
         */
        CREATURE_STUNNED(15),
        CREATURE_DYING(16), // Event, This creature is
        DOOR_DESTROYED(17), // Event, This door is
        OBJECT_CLAIMED(18), // Event, This object is
        PLAYER_CREATURES(19), // Player
        /**
         * Compares the current number of this player's happy non-worker
         * creatures with the script's numeric value. Happy means native mood
         * state 0: the largest individual anger reason is strictly below that
         * creature type's unhappy threshold. Some anger is allowed; unhappy
         * and fully angry creatures do not count.
         * <p>
         * Creature type 0 selects all types; a nonzero selector restricts the
         * count to that type. Workers are excluded even when selected directly.
         * Ownership is used rather than a prisoner's captor, and unconscious
         * creatures still in the living roster can count. The count updates as
         * creatures recover, become unhappy, change owner or leave the roster.
         * <p>
         * A map can reward keeping five creatures happy. Level15a checks for
         * at least one happy creature of type 22. This is a polled count, not
         * a happiness-change event. DKII uses the stored numeric threshold and
         * ignores the authored value/player flag and other-player selector.
         */
        PLAYER_HAPPY_CREATURES(20),
        /**
         * Compares the number of this player's fully angry non-worker creatures
         * with a fixed threshold. A creature type of zero includes all types;
         * otherwise only that type counts. An empty matching roster counts as zero.
         * <p>
         * Angry means mood state 2, beyond the unhappy state: merely unhappy
         * creatures do not count. Workers are excluded even with a type filter.
         * Ownership determines the player, rather than who controls a prisoner.
         * This is a current count, so recovery, conversion and death can reduce it.
         * For example, greater than or equal to 3 Warlocks requires three owned
         * Warlocks that are fully angry at the time of the check.
         */
        PLAYER_ANGRY_CREATURES(21),
        PLAYER_CREATURES_KILLED(22), // Player
        PLAYER_KILLS_CREATURES(23), // Player
        PLAYER_ROOM_SLABS(24), // Player
        PLAYER_ROOMS(25), // Player
        /**
         * Compares the tile count of this player's largest individual room with a
         * fixed threshold. The {@code roomId} filter selects one room type; zero
         * considers every type, including nonbuildable rooms. With no matching room,
         * the size is zero.
         * Separate rooms are not added together: two 9-tile rooms have a largest
         * size of 9, not 18. For example, a greater-or-equal comparison with value
         * 25 matches when the player owns a matching room of at least 25 tiles.
         * This measures room area, not its furniture count or creature capacity.
         */
        PLAYER_ROOM_SIZE(26),
        /**
         * Compares the number of this player's placed doors with the script's
         * numeric value. The default count includes built doors and blueprints;
         * type 0 selects all types and a nonzero selector restricts the type.
         * Stored Workshop crates are not placed doors and do not count.
         * <p>
         * Flag bit 8 counts only blueprints and bit 16 only built doors. These
         * two modes count all types regardless of the authored type selector;
         * bit 8 takes precedence if both are set. Other-player comparison
         * options are ignored in favor of the stored numeric threshold.
         * <p>
         * With comparison NONE, this tests whether the selected door type is
         * available and discovered, rather than counting doors. Type 0 means
         * any available, discovered door type in this mode.
         * <p>
         * For example, a map can wait until a door is built before continuing.
         * Level3 uses flag 17 (built-only) with a threshold of at least one.
         * This is a live condition, not a door-construction event.
         */
        PLAYER_DOORS(27),
        /**
         * Compares this player's placed trap count with the script's numeric
         * value. The ordinary count includes built traps and blueprints;
         * type 0 selects all types and a nonzero selector restricts the type.
         * Stored Workshop crates and door-mounted traps do not count.
         * <p>
         * Flag bit 8 counts only blueprints and bit 16 only built traps. Both
         * modes ignore the type selector; bit 8 takes precedence when both
         * are set. Other-player options do not replace the numeric operand.
         * <p>
         * Ordinary typed counts for traps firing shot 26 also include owned
         * rolling boulder objects (object 74). All-type and blueprint/built
         * counts do not include those objects. For example, Secret1 and
         * Secret4 wait until no boulder traps or rolling boulders remain.
         * <p>
         * Comparison NONE tests availability and discovery instead of a count;
         * type 0 means any available, discovered trap type. This is a live
         * condition, not a construction or trap-firing event. Level3 uses
         * blueprint-only and built-only counts to guide trap construction.
         */
        PLAYER_TRAPS(28),
        PLAYER_KEEPER_SPELL(29), // Player
        PLAYER_GOLD(30), // Player
        PLAYER_GOLD_MINED(31), // Player
        PLAYER_MANA(32), // Player
        PLAYER_DESTROYS(33), // Player
        LEVEL_TIME(34), // Attribute, This level's...
        /**
         * Compares the number of living creatures on the whole map with the configured
         * threshold, across all owners, including heroes and neutral creatures.
         * The {@code creatureId} filter selects one creature type; zero counts all types.
         * Unconscious and imprisoned creatures still count; corpses do not.
         * For example, a less-than comparison with value 5 and a Goblin filter matches
         * when fewer than five living Goblins remain. A match enables the child actions.
         */
        LEVEL_CREATURES(35),
        CREATURE_HEALTH(36), // Attribute, This creature's...
        CREATURE_GOLD_HELD(37), // Attribute, This creature's...
        AP_CONGREGATE_IN(39), // Action point
        AP_CLAIM_PART_OF(40), // Action point
        AP_CLAIM_ALL_OF(41), // Action point
        AP_SLAB_TYPES(42), // Action point
        PARTY_CREATED(43), // Party
        PARTY_MEMBERS_KILLED(44), // Party
        /**
         * Defined party size minus the living heroes still carrying its ID.
         * A follower loses the ID on knockout. Imprisonment alone has no effect.
         * Overlapping spawns can produce a negative count.
         */
        PARTY_MEMBERS_CAPTURED(45),
        LEVEL_PAY_DAY(46), // Event, This level's...
        PLAYER_KILLED(47), // Event, This player's...
        CREATURE_EXPERIENCE_LEVEL(49), // Attribute, This creature's...
        /**
         * Compares the number of this player's owned non-worker creatures at
         * or above the requested experience level with the script's numeric
         * value. Creatures of every type count; workers such as Imps do not.
         * This is a live roster count, not a cumulative level-up event.
         * <p>
         * The minimum level is operand byte 3, in the position used by many
         * other conditions for a player selector. The type-selector byte and
         * value/player flag are ignored; the threshold is always numeric.
         * A minimum level of 0 includes all owned non-worker creatures.
         * Unconscious or imprisoned creatures still in the living roster
         * count for their owner, rather than their captor.
         * <p>
         * For example, Level2 waits for at least one creature at level 2 or
         * higher. A level-3 creature also satisfies that requirement, while
         * a level-2 Imp does not. Comparison NONE does not match.
         */
        PLAYER_CREATURES_AT_LEVEL(52),
        /**
         * Event: this player clicks a HUD button with exactly the authored
         * category and ID. Categories are misc (0), room (1), creature (2), door
         * (3), trap (4), and keeper spell (5). ID zero is an exact ID, not "any".
         * Misc IDs use {@link TriggerAction.ButtonType}; other IDs identify the
         * corresponding room, creature, door, trap, or spell definition.
         * <p>
         * DK II dispatches matching root branches at event time, checking nested
         * conditions then. This is neither a persistent selection test nor a
         * historical counter: ordinary polling stays false, and events nested
         * beneath another condition are not independently dispatched. The
         * numeric value field is ignored. OpenKeeper queues client input for
         * the server's simulation tick and dispatches through the shared trigger walk.
         * <p>
         * Example: category 1, ID 7 advances a tutorial when the Training Room
         * button is clicked, even before the player builds a room. Refreshing
         * the HUD or restoring its selection does not emit this event.
         * <p>
         * Buttons for missing gameplay (Horny's talisman and MPD tools/invasions)
         * have no input producer yet. DK II additionally invokes a special
         * callback for misc ID 241 (continuous invasion); that gameplay callback
         * is not implemented by this event dispatcher.
         */
        GUI_BUTTON_PRESSED(53),
        /**
         * Fires when the last required chicken brings hunger to zero. A creature
         * needing three chickens fires on the third meal. Feeding it again while
         * full leaves the script alone. DK II checks hunger before calling its
         * reducer (0x463A1C), and ordinary script polling always returns false.
         */
        CREATURE_HUNGER_SATED(54),
        CREATURE_PICKS_UP_PORTAL_GEM(55), // Event, This creature is
        /**
         * Fires for the wall's owner when another player's tile work destroys
         * a solid, ownable, penetrable wall and changes its terrain type.
         * Delivered before PLAYER_ENEMY_BREACHED and terrain replacement.
         * Matching root branches run synchronously, ignore the authored
         * other-player selector, and are never latched by ordinary polling.
         * Level1 uses this event (trigger 80, Player 3).
         * The separate creature wall-attack source remains outside this path.
         */
        PLAYER_DUNGEON_BREACHED(56),
        /**
         * Fires for the player whose tile work destroys another owner's solid,
         * ownable wall and replaces its terrain type. Partial damage, breaking
         * one's own walls, digging unowned rock and attacking floors do not
         * produce this event. Ownership inequality, rather than alliance state,
         * determines eligibility.
         * <p>
         * For example, an Imp breaking a rival keeper's reinforced wall can
         * trigger a message or advance an objective. Matching player-root
         * branches and their child conditions run before terrain replacement;
         * this is an event, not a persistent record of a past breach. DKII's
         * dispatcher ignores the authored other-player filter for this event.
         * <p>
         * Pressure uses this event (trigger 3, Player 3).
         * This covers DKII's tile-damage event source. A separate native wall
         * attack caller emits additional events with different player routing;
         * OpenKeeper's missing creature wall-attack path does not reproduce it.
         */
        PLAYER_ENEMY_BREACHED(57),
        /**
         * A successful keeper-hand pickup fires for the picking player, even for
         * a captive enemy. DK II ignores the authored creature and room filters.
         * OpenKeeper delivers pickups and drops in order on the simulation tick,
         * so nested conditions see the state at delivery.
         */
        PLAYER_CREATURE_PICKED_UP(58),
        /**
         * Fires when this player releases a creature from the hand or when one
         * of this player's carriers releases a hauled creature. The dropping
         * player receives the event, even when the creature belongs to an enemy.
         * Objects do not generate this creature event.
         * <p>
         * This is an event, not a persistent test that any drop has happened.
         * Matching root branches run their children together at delivery time;
         * nested conditions and repeat limits still apply. DKII ignores the
         * authored creature-type and room-type filters for this event.
         * For example, a one-shot branch can explain creature drops after the
         * player's first drop, without firing again on every following tick.
         */
        PLAYER_CREATURE_DROPPED(59),
        PLAYER_CREATURE_SLAPPED(60), // Event, This player's...
        PLAYER_CREATURE_SACKED(61), // Event, This player's...
        AP_TAG_PART_OF(62), // Action point
        CREATURE_SACKED(63), // Event, This creature is
        PARTY_MEMBERS_INCAPACITATED(64), // Party
        CREATURE_PICKED_UP(65), // Event, This creature is
        LEVEL_PLAYED(67), // Attribute, This level's...
        /**
         * Compares the sum of this player's owned room script counters with
         * the fixed numeric operand. Type 0 selects every room; a nonzero
         * selector restricts the room type. The value/player flag and other
         * player byte are ignored. Comparison NONE does not match.
         * <p>
         * The name is misleading: this reads DKII's room-specific capacity
         * counter, not a general tally of visible furniture or occupied slots.
         * Libraries, Training Rooms, Workshops and Casinos count objects whose
         * types match the room definition's first six object slots, adding one
         * per nonempty room. Torture Chambers use that object count directly.
         * Thus a Training Room with one matching object contributes 2. Level2
         * and Level3 use positive/zero checks to test room readiness.
         * <p>
         * Every Prison contributes 65535 (UINT16_MAX), regardless of its size,
         * gate state or occupancy. Two Prisons contribute 131070. Zero/nonzero
         * therefore tests Prison ownership, not usable cells or prisoner count.
         * This exposes the native generic counter's 0xFFFF value to scripts.
         * <p>
         * Portals contribute zero. Temples and Combat Pits count boundary
         * tiles; Graveyards count interior tiles without a crypt (object 75).
         * Other room types contribute their tile count. An interior tile has
         * all eight neighbors in the same room. Each room counter is unsigned
         * 16-bit; those counters are summed without a 16-bit clamp on the total.
         * OpenKeeper's visible furniture counts and gameplay capacities are
         * independent of this compatibility calculation.
         */
        PLAYER_ROOM_FURNITURE(68),
        AP_TAG_ALL_OF(69), // Action point
        AP_POSESSED_CREATURE_ENTERS(70), // Action point
        /**
         * Compares this player's cumulative slap counter with the script's
         * numeric value. Accepted creature and object hand slaps increase the
         * counter; the target's owner receives credit, including when another
         * keeper slaps a prisoner. Repeated slaps count separately even while
         * the target still has an active slap effect.
         * <p>
         * For example, a map can show a warning after ten slaps. Secret1 uses
         * this condition with a threshold of at least eleven. This is a polled
         * numeric condition, not the creature-specific PLAYER_CREATURE_SLAPPED
         * condition or an event that fires once per slap.
         * <p>
         * DKII always compares against the stored numeric value, ignoring the
         * authored value/player flag and other-player selector. Its manual
         * trap activation paths also write this counter; those interactions
         * still need their own gameplay implementation in OpenKeeper.
         */
        PLAYER_SLAPS(71),
        GUI_TRANSITION_ENDS(72), // GUI
        PLAYER_CREATURES_GROUPED(73), // Player
        /**
         * Compares the number of this player's unconscious creatures with a fixed
         * threshold. The {@code creatureId} filter selects one creature type; zero
         * counts all types. Ownership determines whose count a creature contributes to,
         * independently of its attacker or captor. Low health alone does not qualify,
         * recovered creatures stop counting, and corpses are excluded.
         * For example, a greater-or-equal comparison with value 2 matches while at
         * least two of this player's matching creatures are knocked unconscious.
         */
        PLAYER_CREATURES_DYING(74);

        // Player
        private TargetType(int id) {
            this.id = id;
        }

        @Override
        public int getValue() {
            return id;
        }

        @Override
        public String toString() {
            String[] splitted = name().split("_");
            String result = "";
            for (String s : splitted) {
                result = result.concat(" ").concat(s.substring(0, 1).toUpperCase()).concat(s.substring(1).toLowerCase());
            }
            return result.trim();
        }
        private final int id;
    }

    public enum TargetValueType {

        VALUE,
        TERRAIN, // Slab types point to terrain ID
        DOOR,
        TRAP,
        KEEPER_SPELL,
        ROOM,
        CREATURE,
        BUTTON,
        FLAG,
        TIMER;
    }
    //    struct TriggerBlock {
    //        int x00;
    //        int x04;
    //        uint16_t x08;
    //        uint16_t x0a;
    //        uint16_t x0c;
    //        uint8_t x0e;
    //        uint8_t x0f;
    //        };
    private ComparisonType targetValueComparison; // Target comparison type
    private int targetValue; // Target value
    private TargetType target;

    public TriggerGeneric(IKwdFile kwdFile) {
        super(kwdFile);
    }

    public ComparisonType getTargetValueComparison() {
        return targetValueComparison;
    }

    protected void setTargetValueComparison(ComparisonType targetValueComparison) {
        this.targetValueComparison = targetValueComparison;
    }

    public int getTargetValue() {
        return targetValue;
    }

    protected void setTargetValue(int targetValue) {
        this.targetValue = targetValue;
    }

    public TargetType getType() {
        return target;
    }

    protected void setType(TargetType target) {
        this.target = target;
    }

    @Override
    public String toString() {
        String result = "When " + target;
        switch (target) {
            case FLAG:
            case TIMER:
                result += " " + ((Short) getUserData("targetId") + 1);
                break;
        }

        if (targetValueComparison != null) {
            result += " " + targetValueComparison;
        }

        result += " " + getUserData("value");

        if (data != null) {
            for (Entry<String, Number> entry : data.entrySet()) {
                String key = entry.getKey();
                Number value = entry.getValue();

                switch (key) {
                    case "playerId":
                        result += " [ " + (((Short) value == 0) ? "Any" : (kwdFile.getPlayer((short) ((Short) value)).getName())) + " ]";
                        break;

                    case "creatureId":
                        result += " [ " + (((Short) value == 0) ? "Any" : (kwdFile.getCreature((short) ((Short) value)).getName())) + " ]";
                        break;

                    case "roomId":
                        result += " [ " + (((Short) value == 0) ? "Any" : (kwdFile.getRoomById((short) ((Short) value)).getName())) + " ]";
                        break;

                    case "terrainId":
                        result += " [ " + (((Short) value == 0) ? "Any" : (kwdFile.getTerrain((short) ((Short) value)).getName())) + " ]";
                        //if (targetFlagId > 0 && terrain != null && terrain.getFlags().contains(Terrain.TerrainFlag.OWNABLE)) {
                        //    result += " [ " + kwdFile.getPlayer(targetFlagId) + " ]";
                        //}
                        break;
                }
            }
        }

        return result;
    }
}
