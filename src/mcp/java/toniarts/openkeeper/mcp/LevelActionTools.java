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
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import toniarts.openkeeper.game.component.CreatureComponent;
import toniarts.openkeeper.game.component.CreatureExperience;
import toniarts.openkeeper.game.component.Death;
import toniarts.openkeeper.game.component.DoorComponent;
import toniarts.openkeeper.game.component.Health;
import toniarts.openkeeper.game.component.Mobile;
import toniarts.openkeeper.game.component.Senses;
import toniarts.openkeeper.game.component.ObjectComponent;
import toniarts.openkeeper.game.component.TaskComponent;
import toniarts.openkeeper.game.component.TrapComponent;
import toniarts.openkeeper.game.controller.IMapController;
import toniarts.openkeeper.game.controller.KeeperActions;
import toniarts.openkeeper.game.controller.LevelWorld;
import toniarts.openkeeper.game.controller.RoomPlacementValidator;
import toniarts.openkeeper.game.controller.room.IRoomController;
import toniarts.openkeeper.game.map.IMapTileInformation;
import toniarts.openkeeper.game.data.Keeper;
import toniarts.openkeeper.tools.convert.map.Creature;
import toniarts.openkeeper.tools.convert.map.Door;
import toniarts.openkeeper.tools.convert.map.KeeperSpell;
import toniarts.openkeeper.tools.convert.map.Player;
import toniarts.openkeeper.tools.convert.map.Room;
import toniarts.openkeeper.tools.convert.map.Terrain;
import toniarts.openkeeper.tools.convert.map.Trap;
import toniarts.openkeeper.tools.convert.map.Variable;
import toniarts.openkeeper.utils.Point;

/**
 * The action tools of a real level: level_tag_tiles, level_build_room, level_pick_up, level_drop, level_slap and
 * level_wait. They
 * work on a {@link WorldSource}, so the headless {@link LevelWorld} and the running game share them, with the same
 * names, arguments and answers, as they do the read tools ({@link LevelReadTools}).
 * <p>
 * The keeper is always {@value LevelWorld#KEEPER}. What the game does not allow is a tool error with the reason
 * (an {@code isError} answer, never an exception over MCP): not enough gold, not the keeper's own land, no such
 * creature and the like. A running game that is paused refuses every action and level_wait.
 */
final class LevelActionTools {

    /** The default wait of level_wait in a running game, in seconds, before it gives up */
    static final int DEFAULT_TIMEOUT_SECONDS = 60;
    static final int MAX_TIMEOUT_SECONDS = 600;

    /** So many things in the way of a room are named */
    private static final int MOST_IN_THE_WAY = 6;

    /** The most tiles one relative move of the camera goes, more than any map is wide */
    static final int MAX_SHIFT = 1000;

    /** level_gather_fighters leaves fighters with this percent of their health or less where they are */
    static final int DEFAULT_MIN_HEALTH = 40;
    /** What a drop says of a creature that is no more: the hand ends none but an imp on the middle of the Dungeon Heart */
    private static final String GONE = "it is no more: an imp dropped on the middle of a Dungeon Heart turns back into the mana that Create Imp costs";
    /** How near the Dungeon Heart an enemy comes for untilEnemyNearHeart, in tiles (diagonals count 1) */
    static final int DEFAULT_HEART_DISTANCE = 12;
    static final int MAX_HEART_DISTANCE = 200;

    private final Supplier<WorldSource> source;
    private final WaitInterrupt interrupt;

    /**
     * @param source the game, throws a {@link ToolException} that says so if there is none
     */
    LevelActionTools(Supplier<WorldSource> source) {
        this(source, WaitInterrupt.fromEnvironment());
    }

    LevelActionTools(Supplier<WorldSource> source, WaitInterrupt interrupt) {
        this.source = source;
        this.interrupt = interrupt;
    }

    private static Map<String, Object> x() {
        return Map.of("type", "integer", "minimum", 0, "description", "Tile column");
    }

    private static Map<String, Object> y() {
        return Map.of("type", "integer", "minimum", 0, "description", "Tile row");
    }

    private static Map<String, Object> id() {
        return Map.of("type", "integer", "minimum", 0, "description", "The entity id of a creature");
    }

    private static Map<String, Object> ids() {
        return Map.of("type", "array", "items", Map.of("type", "integer"), "minItems", 1, "description", "Several creatures instead of 'id'");
    }

    /** Registers the action tools, level_wait last: level_tag_tiles, level_build_room, level_pick_up, level_drop, level_drop_gold, level_drop_chicken, level_drop_all, level_gather_fighters, level_push, level_dismiss, level_slap, level_camera, level_pause, level_resume, level_call_to_arms, level_cancel_call_to_arms and level_wait */
    static void register(ToolRegistry r) {
        define(r);
        camera(r);
        pause(r);
        callToArms(r);
        spells(r);
        placing(r);
        wait(r);
    }

    private static void define(ToolRegistry r) {
        r.tool("level_tag_tiles", "Tags (or untags) a rectangle of tiles for digging, as the keeper does with the dig tool. The corners are "
                + "inclusive. The imps dig tagged tiles when time runs. Returns tagged (how many tiles of the rectangle are tagged), with tag=false untagged (how many tags were taken off) and roomOrdersCancelled, the rectangle, ownWalls (tagged tiles that are your own Reinforced Wall: slow to dig) and "
                + "a warning when it leads to land of the enemy that you see while you have fewer than " + LevelSummary.HOLD_FIGHTERS + " fit fighters",
                Map.of("x1", x(), "y1", y(), "x2", x(), "y2", y(), "tag", Map.of("type", "boolean", "description", "false untags, default true")),
                List.of("x1", "y1", "x2", "y2"), ToolRegistry.LEVEL, env -> env.actions()::tagTiles);
        r.tool("level_build_room", "Builds a room of the keeper on a rectangle of its own claimed floor, paid from its gold, through the "
                + "game's own build. Only a room level_available lists can be built. The corners are inclusive. Tiles that can't take the room are left out. The order is queued: the game builds "
                + "it tile by tile when time runs, and a tile that is blocked at its turn is skipped: check level_status (rooms) after time has run. With dig=true "
                + "the ground need not be yours yet: what is rock of the rectangle is tagged, and the room is built by itself once the imps have dug and claimed all of it and the gold is there "
                + "(row by row when it costs more than your Treasuries hold), so order rooms ahead that way, up to " + RoomOrders.MOST + ". Ground that does not touch your land gets a way to it tagged (way), lava or water between is a warning; the answer is then {room, rect, toDig, toClaim, costs, waitsFor}, roomOrders in level_summary shows how far they are, "
                + "and level_tag_tiles with tag=false takes one back. Without dig: returns room, tilesOrdered (the tiles queued, not built yet), "
                + "tilesLeftOut (only if not 0), cost (of the ordered tiles), gold (left), warning (only when a Library, Training Room or Workshop has no place for its furniture, which takes a block of 3 x 3 or, but for the Library, a straight wall along 3 tiles) and a note",
                Map.of("type", Map.of("type", "string", "description", "Room type name, see load_level, spaces and case don't matter"),
                        "x1", x(), "y1", y(), "x2", x(), "y2", y(), "dig", Map.of("type", "boolean", "description", "true: tag what is not dug and build by itself when it is ready, default false. A bridge has nothing to dig, it is built at once")),
                List.of("type", "x1", "y1", "x2", "y2"), ToolRegistry.LEVEL, env -> env.actions()::buildRoom);
        r.tool("level_pick_up", "Picks a creature of the keeper, or a prisoner it holds, up with the keeper's hand, through the game's own "
                + "pickUp. The creature stays in the hand, also while time runs, until level_drop. Returns the creature as level_creatures lists it. "
                + "With 'ids' several in one call, as many as the hand holds: picked [{id, type, tile}], refused [{id, why}] and hand (what it holds now, the top first)",
                Map.of("id", id(), "ids", ids()), List.of(), ToolRegistry.LEVEL, env -> env.actions()::pickUp);
        r.tool("level_drop", "Drops a creature from the keeper's hand on a tile, by the rules of the hand: own claimed land (workers also on "
                + "unclaimed floor), never on solid ground, water, lava, a door or (for a fighter) the middle 3x3 of the Dungeon Heart; only the creature on top of the hand can be dropped (last in, first out). "
                + "Refused where the creature would be gone for good (the middle of your Portal, which takes no imp either, and the pool of a Temple), see level_dismiss. "
                + "A prisoner is tortured when dropped on a free torture device in a Torture Chamber (a tile without one is refused and the nearest with one named) and held again on the cage tiles of the Prison, "
                + "anywhere else (but in the Combat Pit) it is free again. When the place takes no creature of yours but a tile at most " + DROP_BESIDE + " beside it does, it is dropped there and moved says so; else a refusal names the reason and the nearest tile where it works. Returns the creature as level_creatures lists it. "
                + "With 'ids' several in one call, in any order: they must be the topmost ones of the hand. Returns dropped [{id, type, tile}], refused [{id, why}] and hand (what is left)",
                Map.of("id", id(), "ids", ids(), "x", x(), "y", y()),
                List.of("x", "y"), ToolRegistry.LEVEL, env -> env.actions()::drop);
        LevelGiftTools.register(r);
        r.tool("level_drop_all", "Drops everything in the keeper's hand, the top first (the order of the hand, see hand in level_status), on tile x, y. "
                + "A creature that can't go there (the middle of the Dungeon Heart for a fighter, a door, land that is not the keeper's) goes to the "
                + "nearest tile where a drop works, as the reason of level_drop names it. With 'fighters': true the workers (imps) and prisoners are not dropped; "
                + "the hand gives back last in, first out, so one of them on top of the hand stops the drops: the creatures below it stay in the hand too "
                + "and the answer says so. Only creatures are dropped, gold or an object on top stops it as well. "
                + "Returns dropped [{id, type, worker, tile [x, y] where it landed, moved (true if not on x, y)}], stopped (why it stopped early, null if the hand is empty now) "
                + "and hand (what is left, as in level_status)",
                Map.of("x", x(), "y", y(), "fighters", Map.of("type", "boolean", "description", "true drops fighters only: a worker or prisoner on top stays in the hand and stops the drops, default false")),
                List.of("x", "y"), ToolRegistry.LEVEL, env -> env.actions()::dropAll);
        r.tool("level_gather_fighters", "Picks up all fit fighters of the keeper and drops them on tile x, y, through the same pickUp and drop "
                + "as level_pick_up and level_drop, in as many rounds as the hand needs. Where they would be gone for good (see level_drop) they go to the nearest safe tile. Left out: imps (and other workers), fighters "
                + "at or below minHealth percent of their health, unconscious, captive, fighting or fleeing ones, what is in the hand "
                + "already (it stays there), the types in 'except', and as a home guard the 'guard' fit fighters nearest to the Dungeon Heart. A drop the "
                + "game refuses is tried at the nearest tile where it works, then where the creature was picked up, and no further round "
                + "starts. Returns moved [{id, type, tile}], rounds, leftOut {reason: [ids]}, workers (how many imps), refused "
                + "[{id, type, why, nowAt: [x, y] or 'hand'}] and stopped (why it stopped early, null if all fit fighters were handled). "
                + "Creatures at research stay too (leftOut researching, researchers says how many) unless 'researchers' is true; while your Dungeon Heart or a room is attacked all but one of them come. Those that are just "
                + "making their lair (claimingLair) stay unless the Heart is attacked. nobodyMoved: why, in words, when nobody was moved. The place is checked first: when no tile near it takes a drop, nobody is picked "
                + "up. cutOff: set when they can't walk home from there. fightersAtHome: how many are near your rooms now, with a warning when none is. heart: set when an enemy Dungeon "
                + "Heart the keeper has seen is near and none of the dropped creatures notices it, with how close they must be",
                Map.of("x", x(), "y", y(),
                        "researchers", Map.of("type", "boolean", "description", "true takes the creatures that are researching too, false leaves all that like to research (Warlocks), also those that sleep, eat or walk now; by default only those at their research stay, and while your Dungeon Heart or a room is attacked all but one come"),
                        "minHealth", Map.of("type", "integer", "minimum", 0, "maximum", 100,
                                "description", "Fighters with this percent of their health or less stay, default " + DEFAULT_MIN_HEALTH),
                        "guard", Map.of("type", "integer", "minimum", 0,
                                "description", "How many fit fighters nearest to the Dungeon Heart stay as a home guard, default 0"),
                        "except", Map.of("type", "array", "items", Map.of("type", "string"), "minItems", 1,
                                "description", "Creature types that stay where they are, e.g. [\"Troll\"] so that the Workshop goes on")),
                List.of("x", "y"), ToolRegistry.LEVEL, env -> env.actions()::gatherFighters);
        r.tool("level_push", "One order for a whole attack: until it ends, whenever time runs, your fighters that have gone back to their jobs "
                + "are picked up and dropped again on your foremost tile on the way to the target, all in one group, and that tile moves on as your imps claim. "
                + "What a player does by hand, with the same hand: each regather takes " + (int) Push.ACTION_SECONDS + " game seconds in which your other calls wait. "
                + "With x, y the target, without them the nearest enemy Dungeon Heart you have seen. Healthy fighters only; those asleep, "
                + "the 'guard' nearest to your Heart and 'researchers' of those that like to research stay. While no enemy fighter is near the front, it keeps 'imps' imps "
                + "at work there: new ones by Create Imp, one in " + (int) Push.IMP_SECONDS + " seconds at most, while one costs no more than " + Push.IMP_PRICE + " (or 1/" + Push.IMP_SHARE
                + " of your mana) and " + Push.MANA_RESERVE + " mana is left after it, else some of yours. It ends when your Heart is attacked "
                + "and the guard is not enough (not with 'keepGoing': true), when less than " + Push.BROKEN_PERCENT + " % of the group can still fight, or when the level is over: a push_ended event says why. "
                + "'stop': true ends it. Once you have Call to Arms and the mana (" + Push.MANA_RESERVE + " more than it costs) it leads them with the banner, over the enemy's land too, "
                + Push.BANNER_STEPS + " steps on (" + Push.BANNER_FAR + " where you see no enemy and it is still far, each move costs the spell again) whenever most have caught up and no enemy is beside it (the banner calls the guard too). A banner that you put up it leads on in the same way, "
                + "and it takes the banner down at the end. Returns target, front, stepsToTarget (over open ground you see), "
                + "fighters (how many go now), began (how many it had at its best), stay {guard, researchers}, atFront (without a banner), regathers, waits (your hand is not empty: what is still in it after " + (int) Push.HAND_SECONDS + " seconds is put down, putDown counts it), impsMade, impMana, banner, atBanner (who can fight there), onTheWay {n, last: the tile of the hindmost}, stepsFromBanner, warning (too small a group), and when no open way to the target is seen: leadsTo (the end of the way that is seen, "
                + "they go there and see on) or, at that end, way (the rectangles to tag for level_tag_tiles). level_summary shows it as push",
                Map.of("x", x(), "y", y(),
                        "guard", Map.of("type", "integer", "minimum", 0, "description", "How many fit fighters nearest to the Dungeon Heart stay at home, default 2"),
                        "researchers", Map.of("type", "integer", "minimum", 0, "description", "How many of the creatures that like to research (Warlocks) stay at it, default " + Push.DEFAULT_RESEARCHERS + ": the others fight"),
                        "imps", Map.of("type", "integer", "minimum", 0, "maximum", 10, "description", "How many imps shall work at the front, default " + Push.DEFAULT_IMPS + ", 0 brings and makes none"),
                        "keepGoing", Map.of("type", "boolean", "description", "true: an attack on your Dungeon Heart does not end it and the banner stays up, for a race to the enemy Heart. Default false"),
                        "stop", Map.of("type", "boolean", "description", "true ends the push")),
                List.of(), ToolRegistry.LEVEL, env -> env.actions()::push);
        r.tool("level_dismiss", "Gets rid of one creature for good, on purpose: drops it on the middle of an own Portal (it leaves the "
                + "dungeon) or, with where 'temple', into the pool of an own Temple (sacrifice). Takes one standing somewhere or on top "
                + "of the hand, the tool finds the tile. Own creatures (not an imp for the Portal), for the Temple also prisoners you "
                + "hold. Returns id, type, where, tile and note; it sinks for a moment, so what a sacrifice gives comes once time has run",
                Map.of("id", id(), "where", Map.of("type", "string", "enum", List.of("portal", "temple"), "description", "Default portal")),
                List.of("id"), ToolRegistry.LEVEL, env -> env.actions()::dismiss);
        r.tool("level_slap", "Slaps a creature of the keeper with the keeper's hand, through the game's own slap, as a click of the player "
                + "does. Own creatures and prisoners the keeper holds only; not one in the hand, not one that is unconscious or still falling "
                + "after a drop. The damage and the "
                + "anger come with the next ticks, see level_wait. Returns the creature as level_creatures lists it", Map.of("id", id()),
                List.of("id"), ToolRegistry.LEVEL, env -> env.actions()::slap);
    }

    /** Defines level_call_to_arms and level_cancel_call_to_arms */
    private static void callToArms(ToolRegistry r) {
        r.tool("level_call_to_arms", "Sets the keeper's Call to Arms banner on a tile, or moves it there if it is up already, "
                + "as casting the spell does (the same cast: mana is paid, the spell must be researched, recharged, and the tile walkable "
                + "ground that the spell's rule allows). The keeper's creatures that are free (not workers, not fighting, not in a "
                + "room's work) walk to the banner and stay there while it is up; the banner costs mana to keep. While it is up none of them begins a fight "
                + "farther than 5 tiles from it, not even when hit: set it on the enemies on the way first, and on the last target when they lie. Nobody answers your Dungeon Heart's call for help then. Returns tile, cost (mana "
                + "of the cast), mana (left), moved (the banner was up elsewhere) and note. level_status shows the banner as callToArms",
                Map.of("x", x(), "y", y(), "cancel", Map.of("type", "boolean", "description", "true instead of 'x' and 'y': takes it down, as level_cancel_call_to_arms")),
                List.of(), ToolRegistry.LEVEL, env -> env.actions()::setCallToArms);
        r.tool("level_cancel_call_to_arms", "Takes the keeper's Call to Arms banner down, as the cancel button of the player does. "
                + "A tool error if none is up, or if it is still rising from the ground (try again in a moment). Returns cancelled and the tile it stood on",
                Map.of(), List.of(), ToolRegistry.LEVEL, env -> env.actions()::cancelCallToArms);
    }

    /** Defines level_cast_spell */
    private static void spells(ToolRegistry r) {
        r.tool("level_cast_spell", "Casts a spell of the keeper on a tile or on a creature, through the game's own cast, as a click of the player "
                + "with the spell in the hand does: any spell of the level but Call to Arms (that one has level_call_to_arms) and Possession (level_possess): Create Imp, "
                + "Thunderbolt, Heal, Chicken and the like. The game checks what it checks for a player: the spell must be researched, "
                + "recharged, paid with mana, and the ground or creature must fit its cast and target rule (a spell for creatures needs 'id', "
                + "one for land needs 'x' and 'y'). The effect comes with the next ticks, see level_wait. Some spells have no effect in "
                + "OpenKeeper yet, see docs/mcp-world.md. Returns spell, cost (mana of the cast), mana (left), tile, target, stays (Summon Horny only: how long the Reaper stays) and note. With 'ids' a volley in one call: one cast on each that "
                + "the spell can hit now, in this order, the others cost nothing. Returns spell, cast [ids], refused {why: [ids]} and mana",
                Map.of("spell", Map.of("type", "string", "description", "The name of the spell, spaces and case don't matter, e.g. 'Create Imp' or 'thunderbolt'"),
                        "x", x(), "y", y(), "id", Map.of("type", "integer", "minimum", 0, "description", "The entity id of the creature to cast it on, instead of x and y"),
                        "ids", ids()),
                List.of("spell"), ToolRegistry.LEVEL, env -> env.actions()::castSpell);
    }

    /** Defines level_place_door, level_place_trap, level_sell, level_lock_door and level_open_box */
    private static void placing(ToolRegistry r) {
        r.tool("level_place_door", "Places a door of the keeper on a tile, as the keeper does with the door in the hand: it pays "
                + "the gold of the door and puts a blueprint down, which the keeper's Workshop makes into the door and the imps put up when "
                + "time runs. The door must be researched, the tile the keeper's own claimed floor outside of rooms "
                + "without a door or trap, with a wall on two opposite sides (a barricade needs none), and the gold enough. "
                + "Returns door, tile, cost, gold (left) and a note",
                Map.of("door", Map.of("type", "string", "description", "The name of the door, spaces and case don't matter, e.g. 'Wooden Door'"),
                        "x", x(), "y", y()), List.of("door", "x", "y"), ToolRegistry.LEVEL, env -> env.actions()::placeDoor);
        r.tool("level_place_trap", "Places a trap of the keeper on a tile, as the keeper does with the trap in the hand: it pays "
                + "the gold of the trap and puts a blueprint down, which the keeper's Workshop makes into the trap and the imps arm when time "
                + "runs. The trap must be researched, the keeper needs a Workshop, the tile must be its own claimed "
                + "floor outside of rooms without a door or trap, and the gold enough. Returns trap, tile, cost, gold (left) and a note",
                Map.of("trap", Map.of("type", "string", "description", "The name of the trap, spaces and case don't matter, e.g. 'Alarm Trap'"),
                        "x", x(), "y", y()), List.of("trap", "x", "y"), ToolRegistry.LEVEL, env -> env.actions()::placeTrap);
        r.tool("level_sell", "Sells what the keeper has on a rectangle of tiles, as the sell tool does, and gets part of the price "
                + "back. On one tile (x2 and y2 left out) a trap of the keeper is sold, else a door (also a blueprint), else the room tile; on "
                + "a larger rectangle the room tiles of the keeper that can be sold (every room but the Dungeon Heart and the Portal), a "
                + "trap or door is never sold with them. The room tiles are sold by the imps when time runs, a trap or door at once. "
                + "Returns sold (trap, door or room), tiles, the rectangle, gold (now) and a note",
                Map.of("x1", x(), "y1", y(), "x2", x(), "y2", y()), List.of("x1", "y1"), ToolRegistry.LEVEL, env -> env.actions()::sell);
        r.tool("level_lock_door", "Locks or unlocks a door of the keeper, as a click of the player on the door does. A locked door lets "
                + "nobody through, also not the keeper's own creatures and imps; enemies have to break it. 'locked' says the wanted state: "
                + "if the door has it already, nothing happens. Only a built door of the keeper: not a blueprint, and a barricade has no lock. "
                + "Returns door, tile, locked, changed and a note",
                Map.of("x", x(), "y", y(), "locked", Map.of("type", "boolean", "description", "true locks the door, false unlocks it")),
                List.of("x", "y", "locked"), ToolRegistry.LEVEL, env -> env.actions()::lockDoor);
        r.tool("level_open_box", "Opens the special (mystery) box on a tile (x and y) or with an entity id, as a click of the player on it does: the box is used up and does what it does at once. "
                + "Only on your own claimed land, one box a call. boxes in level_status lists the ones you see and what each does. Some are better kept for the right moment "
                + "(Heal All in a fight). Returns opened (what was in it), does and tile",
                Map.of("x", x(), "y", y(), "id", Map.of("type", "integer", "minimum", 0, "description", "The id of the box in level_status, instead of x and y")),
                List.of(), ToolRegistry.LEVEL, env -> env.actions()::openBox);
    }

    /** Defines level_camera. The headless world has no camera: the tool is there, and says so */
    private static void camera(ToolRegistry r) {
        r.tool("level_camera", "The camera of the player in the game that is shown. Without arguments it returns what it really "
                + "shows: 'tile' (the tile in the middle of the screen), 'lookX'/'lookY', 'height' as the zoom, 'view', the 'mode' "
                + "(free, follow or auto), and 'cutscene': true while a camera path plays, when the camera commands do nothing. "
                + "The camera follows your actions by itself ('auto', on by default): it glides to the place of every action of the "
                + "keeper and to a fight on attack, so you need not move it unless the user asks. It moves only if the place is not "
                + "well in view, at most every few seconds, and waits 10 seconds after somebody moved the camera "
                + "('autoPausedSeconds'); 'auto': false switches it off. "
                + "To move it, give 'x' and 'y' to jump to a tile, or 'dx' and/or 'dy' to move that many tiles from the middle of "
                + "the screen (map directions, not screen directions: dy -3 is 3 tiles north, at the map edge it stops; it ends "
                + "following and answers 'endedFollow'; not with 'x', 'y' or 'follow'), or 'follow' with a creature id to keep the "
                + "camera on that creature ('follow': null ends it). A jump ends following. "
                + "To zoom out, give only 'zoom' (whole steps, negative out, positive in) or 'height' (a fixed camera height, smaller "
                + "is closer), both clamped: that keeps the normal view (GAME). 'view' is something else, it changes the camera angle "
                + "(OVERHEAD straight down, FAR oblique) and stays until it is switched back: use it only when the user asks. They go "
                + "with a tile, 'dx'/'dy', 'follow' or 'auto' and are applied first; the answer then has 'height' and 'view'. They do "
                + "nothing while a camera path plays (the answer says 'applied': false). "
                + "The headless world has no camera and answers with an error. Returns the state of the camera",
                Map.of("x", x(), "y", y(),
                        "dx", Map.of("type", "integer", "minimum", -MAX_SHIFT, "maximum", MAX_SHIFT,
                                "description", "Move this many tiles east (negative: west) of the tile in the middle of the screen"),
                        "dy", Map.of("type", "integer", "minimum", -MAX_SHIFT, "maximum", MAX_SHIFT,
                                "description", "Move this many tiles south (negative: north) of the tile in the middle of the screen"),
                        "zoom", Map.of("type", "integer", "minimum", -100, "maximum", 100,
                                "description", "Zoom steps, negative out, positive in, clamped to the range of the camera mode"),
                        "height", Map.of("type", "number", "minimum", 0.01, "maximum", 1000,
                                "description", "A fixed camera height (smaller is closer), clamped to the range of the camera mode"),
                        "view", Map.of("type", "string", "enum", List.of("GAME", "OVERHEAD", "FAR"),
                                "description", "The camera mode of the game"),
                        "follow", Map.of("type", List.of("integer", "null"), "minimum", 0,
                                "description", "The entity id of a creature to follow, null to stop following"),
                        "auto", Map.of("type", "boolean", "description", "Jump to the target of every action of the keeper")),
                List.of(), ToolRegistry.LEVEL, env -> env.actions()::camera);
    }

    /** Defines level_pause and level_resume. The headless world has no pause: the tools are there, and say so */
    private static void pause(ToolRegistry r) {
        r.tool("level_pause", "Pauses the game that is shown, as the pause menu of the player does (the same pause, not a second one), "
                + "so that the game time stands still while you think or wait for the user. Actions and level_wait are refused while it is "
                + "paused, the read tools work. Pausing a paused game changes nothing. Returns 'paused'. The headless world only runs "
                + "when it is stepped, it has no pause and answers with an error", Map.of(), List.of(), ToolRegistry.LEVEL, env -> args -> env.actions().pause(true));
        r.tool("level_resume", "Resumes the game that is shown after level_pause, as closing the pause menu does. Resuming a game "
                + "that runs changes nothing. Returns 'paused'. The headless world has no pause and answers with an error",
                Map.of(), List.of(), ToolRegistry.LEVEL, env -> args -> env.actions().pause(false));
    }

    private Object pause(boolean paused) {
        WorldSource w = source.get();
        PauseControl control = w.pauseControl();
        if (control == null) {
            throw new ToolException("there is no pause: the headless world only runs when it is stepped, level_pause and level_resume work in the game that is shown (runWithMcp)");
        }
        control.request(paused);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("paused", w.paused());
        return result;
    }

    /** Defines level_wait */
    private static void wait(ToolRegistry r) {
        r.tool("level_wait", "Lets the game run for a number of ticks, or until a condition holds, and gives up after a timeout. "
                + "Give exactly one of 'ticks' or 'seconds' of game time (at most " + WorldTools.MAX_STEP_TICKS + " ticks a call, more is capped): that is how "
                + "long it waits, or at the most if there is a condition. A running game goes on by itself, this waits for it; the headless "
                + "world is stepped. Conditions, the wait ends when any of them holds: 'untilEvent' (a new event of these kinds, comma "
                + "separated, see level_events), 'untilGold' (the keeper has at least this much gold), 'untilUntagged' with the rectangle "
                + "x1, y1, x2, y2 (none of its tiles is tagged for digging any more, that is: it is dug; it is a tool error if none is tagged when the call starts), "
                + "'untilEnemyNearHeart': true (an enemy the keeper sees is within 'heartDistance' tiles of the Dungeon Heart, before it attacks; holds at once if "
                + "one is there already; the answer then has 'enemiesNearHeart' [{type, owner, count, distance (of the nearest)}]), "
                + "'untilBuildable' (a room type) with the same rectangle: every tile is claimed floor that takes the room (water or lava next to your land for a bridge) "
                + "and, unless 'waitForGold' is false, the gold for the whole rectangle is there. It only waits, it builds nothing. Every answer then has 'buildable' "
                + "{room, rectangle, tiles, cost, gold, ready, missing (what is still missing, e.g. '3 of 16 tiles not claimed yet', '400 gold missing'), "
                + "missingTiles [{why, tiles, rects}]}. If it can never hold (room type not available, a tile already a room, rock or gems that can't be dug, "
                + "solid and not tagged) the call is a tool error at once, and if that happens while waiting the reason is 'impossible'. "
                + "Give 'untilUntagged' or 'untilBuildable', not both: each reads the rectangle in its own way. Actions and this tool fail with a tool error while the game is paused. 'timeoutSeconds' (default "
                + DEFAULT_TIMEOUT_SECONDS + ", at most " + MAX_TIMEOUT_SECONDS + ") is real time and ends the wait of a running game that "
                + "does not tick. EVERY wait also ends early, with reason 'attack' and 'attack' {why, where, attacked, attackers, heart}, when an enemy attacks the "
                + "Dungeon Heart, creatures, rooms or doors of the keeper or enemy fighters come onto its land (not for fights the keeper "
                + "takes on another keeper's land). One fight wakes once, and again for a new place, new kinds of or 3 more attackers, "
                + "the heart being hit, or after 30 game seconds of quiet; 'wakeOnAttack': false switches it off. Returns how many ticks ran, why it ended ('ticks', 'condition', 'impossible', 'attack', 'timeout', 'paused' when the game was paused "
                + "while waiting, or 'stopped' when the game has ended; 'condition' with 'interrupted': true when the user's interrupt flag file was set, see docs/mcp-world.md), the game time and the new events "
                + "(the first " + LevelReadTools.MAX_STEP_EVENTS + ", see level_events for all)",
                Map.ofEntries(Map.entry("ticks", Map.of("type", "integer", "minimum", 1, "description", "Logic ticks to wait")),
                        Map.entry("seconds", Map.of("type", "number", "exclusiveMinimum", 0, "description", "Game seconds to wait")),
                        Map.entry("untilEvent", Map.of("type", "string", "description", "End when a new event of these kinds appears, comma separated")),
                        Map.entry("untilGold", Map.of("type", "integer", "minimum", 0, "description", "End when the keeper has at least this much gold")),
                        Map.entry("untilUntagged", Map.of("type", "boolean", "description", "End when no tile of the rectangle x1, y1, x2, y2 is tagged")),
                        Map.entry("untilEnemyNearHeart", Map.of("type", "boolean", "description", "End when an enemy the keeper sees is near the Dungeon Heart")),
                        Map.entry("heartDistance", Map.of("type", "integer", "minimum", 1, "maximum", MAX_HEART_DISTANCE,
                                "description", "With untilEnemyNearHeart: tiles from the heart, default " + DEFAULT_HEART_DISTANCE)),
                        Map.entry("untilBuildable", Map.of("type", "string", "description", "A room type: end when the whole rectangle x1, y1, x2, y2 can be built, see level_build_room")),
                        Map.entry("waitForGold", Map.of("type", "boolean", "description", "With untilBuildable: also wait for the gold of the whole rectangle, default true")),
                        Map.entry("x1", x()), Map.entry("y1", y()), Map.entry("x2", x()), Map.entry("y2", y()),
                        Map.entry("wakeOnAttack", Map.of("type", "boolean", "description", "End early with reason 'attack' when the keeper is attacked at home, default true")),
                        Map.entry("timeoutSeconds", Map.of("type", "integer", "minimum", 1, "maximum", MAX_TIMEOUT_SECONDS,
                                "description", "Real time before a running game that does not tick gives up, default " + DEFAULT_TIMEOUT_SECONDS))),
                List.of(), ToolRegistry.GAME_ONLY, env -> env.actions()::waitFor);
    }

    // ---------------------------------------------------------------- helpers
    /** The game, if the keeper can act on it */
    private WorldSource acting() {
        WorldSource w = source.get();
        String refusal = w.refusal();
        if (refusal != null) {
            throw new ToolException(refusal);
        }
        return w;
    }

    /** Runs an action, a failure of the game logic to process it is a tool error */
    static <T> T act(Supplier<T> action) {
        try {
            return action.get();
        } catch (LevelWorld.LevelException e) {
            throw new ToolException(e.getMessage());
        }
    }

    static EntityId creature(WorldSource w, ToolArgs args) {
        return creature(w, args, "id");
    }

    private static EntityId creature(WorldSource w, ToolArgs args, String name) {
        return creature(w, args.integer(name, 0, Long.MAX_VALUE));
    }

    private static EntityId creature(WorldSource w, long number) {
        EntityId id = new EntityId(number);
        // A creature the keeper does not see is none to it
        if (!w.read(() -> w.entityData().getComponent(id, CreatureComponent.class) != null && Sight.of(w).entity(id))) {
            throw new ToolException("no creature with id " + id.getId() + ", see level_creatures");
        }
        return id;
    }

    // ---------------------------------------------------------------- the tools
    private Object tagTiles(ToolArgs args) {
        WorldSource w = acting();
        Point a = LevelReadTools.tile(w, args, "x1", "y1");
        Point b = LevelReadTools.tile(w, args, "x2", "y2");
        boolean tag = !args.has("tag") || args.bool("tag");
        List<Integer> rectangle = List.of(Math.min(a.x, b.x), Math.min(a.y, b.y), Math.max(a.x, b.x), Math.max(a.y, b.y));
        if (Sight.testMode()) {
            return tagTilesAsSeen(w, rectangle, tag);
        }
        int before = tag ? 0 : w.read(() -> KeeperActions.countTagged(w, rectangle.get(0), rectangle.get(1), rectangle.get(2), rectangle.get(3)));
        int tagged = act(() -> w.tagTiles(a.x, a.y, b.x, b.y, tag));
        awaitBlock(w, a, b, tag);
        lookAtRectangle(w, a, b);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put(tag ? "tagged" : "untagged", tag ? tagged : before - tagged);
        result.put("rectangle", rectangle);
        if (tag) {
            putOwnWalls(w, rectangle, result);
        } else {
            putCancelled(w, rectangle, before - tagged, result);
        }
        putWarning(w, rectangle, tag, result);
        return result;
    }

    /** Tells of tagged walls of the keeper itself: the imps built them, and digging one out takes several times as long as earth */
    private static void putOwnWalls(WorldSource w, List<Integer> rect, Map<String, Object> into) {
        long walls = w.read(() -> RoomOrders.tiles(rect).stream().filter(p -> Sight.of(w).tile(p) && w.map().getMapData().getTile(p).getOwnerId() == LevelWorld.KEEPER
                && w.map().isSolid(p) && w.map().getMapData().getTile(p).isSelected(LevelWorld.KEEPER)).count());
        if (walls > 0) {
            into.put("ownWalls", walls);
            into.put("ownWallsNote", "ownWalls: these tagged tiles are Reinforced Wall of yours. Imps dig them, but slowly, and what lies behind waits for it:"
                    + " tag a way round through bare earth when there is one");
        }
    }

    /** What an untagging has undone: the tags, and the room orders that waited for them */
    private static void putCancelled(WorldSource w, List<Integer> rect, long untagged, Map<String, Object> into) {
        List<Object> cancelled = w.read(() -> Sight.vigil(w).rooms().cancel(rect));
        if (!cancelled.isEmpty()) {
            into.put("roomOrdersCancelled", cancelled);
        }
        if (untagged == 0 && cancelled.isEmpty()) {
            into.put("note", "no tile of this rectangle was tagged, nothing has changed");
        }
    }

    /** Warns of a tag that leads to the enemy while there are few to meet it */
    private static void putWarning(WorldSource w, List<Integer> rect, boolean tag, Map<String, Object> into) {
        String warning = tag ? w.read(() -> LevelSummary.opensToEnemy(w, Sight.vigil(w), rect)) : null;
        if (warning != null) {
            into.put("warning", warning);
        }
    }

    /** A block that is large enough for a room is told when it is dug and claimed */
    private static void awaitBlock(WorldSource w, Point a, Point b, boolean tag) {
        List<Integer> rect = List.of(Math.min(a.x, b.x), Math.min(a.y, b.y), Math.max(a.x, b.x), Math.max(a.y, b.y));
        List<Point> tiles = new ArrayList<>();
        if (tag && rect.get(2) - rect.get(0) >= 2 && rect.get(3) - rect.get(1) >= 2) {
            for (int y = rect.get(1); y <= rect.get(3); y++) {
                for (int x = rect.get(0); x <= rect.get(2); x++) {
                    tiles.add(new Point(x, y));
                }
            }
        }
        w.read(() -> {
            Sight.vigil(w).floor().want(null, tiles, rect);
            return null;
        });
    }

    /**
     * Tags as a player does who sees no more than its screen shows: the game tags what can be dug, and the answer
     * counts only the tiles the keeper sees. The others are {@code blind}: they look tagged to the keeper whatever is
     * there, and the imps dig what of them turns out to be diggable once they get there
     */
    private static Object tagTilesAsSeen(WorldSource w, List<Integer> r, boolean tag) {
        List<Point> seen = new ArrayList<>();
        List<Point> blind = new ArrayList<>();
        Sight sight = w.read(() -> Sight.of(w));
        w.read(() -> {
            for (int y = r.get(1); y <= r.get(3); y++) {
                for (int x = r.get(0); x <= r.get(2); x++) {
                    Point p = new Point(x, y);
                    (sight.tile(p) ? seen : blind).add(p);
                }
            }
            return null;
        });
        long before = w.read(() -> seen.stream().filter(p -> w.map().getMapData().getTile(p).isSelected(LevelWorld.KEEPER)).count());
        long blindBefore = w.read(() -> blind.stream().filter(sight::taggedBlind).count());
        act(() -> w.tagTiles(r.get(0), r.get(1), r.get(2), r.get(3), tag));
        awaitBlock(w, new Point(r.get(0), r.get(1)), new Point(r.get(2), r.get(3)), tag);
        long after = w.read(() -> {
            sight.vigil().tagBlind(blind, tag);
            return seen.stream().filter(p -> w.map().getMapData().getTile(p).isSelected(LevelWorld.KEEPER)).count();
        });
        Map<String, Object> result = new LinkedHashMap<>();
        result.put(tag ? "tagged" : "untagged", Math.abs(after - before));
        if (tag || blindBefore > 0) {
            result.put("blind", tag ? blind.size() : blindBefore);
        }
        result.put("rectangle", r);
        if (!tag) {
            putCancelled(w, r, before - after + blindBefore, result);
            return result;
        }
        putOwnWalls(w, r, result);
        // What a player sees on the screen after the click: which tiles carry the mark already, and how much is marked in all
        if (before + blindBefore > 0) {
            result.put("alreadyTagged", before + blindBefore);
        }
        if (seen.size() > after) {
            result.put("cannotDig", seen.size() - after);
        }
        int[] orders = w.read(() -> digOrders(w, sight));
        result.put("digOrders", Map.of("open", orders[0], "imps", orders[1]));
        List<String> notes = new ArrayList<>();
        if (!blind.isEmpty()) {
            notes.add("blind: tiles you have not explored. They are tagged without knowing what is there; what can be dug of them is dug when the imps reach it");
        }
        if (after == before && blindBefore == blind.size()) {
            notes.add("nothing new: every tile of this rectangle that takes a tag had it already. The orders stand and wait for imps");
        }
        if (orders[0] >= BUSY_ORDERS && orders[0] > orders[1] * ORDERS_PER_IMP) {
            notes.add(orders[0] + " tiles wait to be dug and you have " + orders[1] + " imps: they take the nearest work first, and gold they dig"
                    + " must be carried home, so far tags wait long. Untag what is not urgent (tag: false), tag tunnels one tile wide, or cast more imps");
        }
        if (!notes.isEmpty()) {
            result.put("note", String.join(". ", notes));
        }
        putWarning(w, r, true, result);
        return result;
    }

    /** How many tiles the keeper sees tagged for digging, the blind ones too, and how many imps it has to dig them */
    private static int[] digOrders(WorldSource w, Sight sight) {
        int open = 0;
        int width = w.map().getMapData().getWidth();
        int height = w.map().getMapData().getHeight();
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                Point p = new Point(x, y);
                if (sight.tile(p) ? w.map().getMapData().getTile(p).isSelected(LevelWorld.KEEPER) : sight.taggedBlind(p)) {
                    open++;
                }
            }
        }
        int imps = 0;
        for (EntityId id : w.creatures()) {
            if (w.ownerOf(id) == LevelWorld.KEEPER && !Vigil.fighter(w, id) && w.entityData().getComponent(id, Death.class) == null) {
                imps++;
            }
        }
        return new int[]{open, imps};
    }

    /** A tile of an action: in test mode nothing but tagging is done where the keeper does not see */
    static Point seenTile(WorldSource w, ToolArgs args, String xName, String yName) {
        Point p = LevelReadTools.tile(w, args, xName, yName);
        if (!w.read(() -> Sight.of(w).tile(p))) {
            throw new ToolException("the tile [" + p.x + ", " + p.y + "] is not explored: to you it is rock in the dark, nothing but level_tag_tiles works there");
        }
        return p;
    }

    private Object buildRoom(ToolArgs args) {
        WorldSource w = acting();
        Room room = room(w, args.string("type"));
        // A bridge goes over what nobody digs
        boolean dig = args.has("dig") && args.bool("dig") && !Approach.bridge(room);
        Point a = dig ? LevelReadTools.tile(w, args, "x1", "y1") : seenTile(w, args, "x1", "y1");
        Point b = dig ? LevelReadTools.tile(w, args, "x2", "y2") : seenTile(w, args, "x2", "y2");
        // The game's build does not ask this, only the room tab of a player does
        List<Room> available = w.read(() -> KeeperActions.availableRooms(w));
        if (!available.contains(room)) {
            throw new ToolException(Rejections.roomNotAvailable(room, available));
        }
        if (dig) {
            return orderRoom(w, room, List.of(Math.min(a.x, b.x), Math.min(a.y, b.y), Math.max(a.x, b.x), Math.max(a.y, b.y)));
        }
        int goldBefore = gold(w);
        // Why a tile takes no room is asked before the order changes the tiles
        Map<Point, String> why = w.read(() -> whyNoRoom(w, room, a, b));
        RoomPlacementValidator.Result placement = act(() -> w.buildRoom(room.getRoomId(), a.x, a.y, b.x, b.y));
        List<Integer> rect = List.of(Math.min(a.x, b.x), Math.min(a.y, b.y), Math.max(a.x, b.x), Math.max(a.y, b.y));
        List<Point> later = placement.failure() == RoomPlacementValidator.Failure.NOT_ENOUGH_GOLD ? List.of() : why.entrySet().stream()
                .filter(e -> List.of("notExplored", "notDug", "notClaimed").contains(e.getValue())).map(Map.Entry::getKey).toList();
        w.read(() -> {
            Sight.vigil(w).floor().want(room.getName(), later, rect);
            return null;
        });
        if (placement.failure() == RoomPlacementValidator.Failure.INVALID_TERRAIN) {
            throw new ToolException(Rejections.noRoomTile(room, leftOut(why, Set.of())) + (later.isEmpty() ? "" : ". " + AGAIN));
        }
        if (placement.failure() == RoomPlacementValidator.Failure.NOT_ENOUGH_GOLD) {
            String dear = w.read(() -> tooDear(w, room, why.size()));
            if (dear != null) {
                throw new ToolException("not enough gold: " + room.getCost() + " a tile, the keeper has " + goldBefore + ". " + dear);
            }
        }
        if (placement.failure() == RoomPlacementValidator.Failure.BRIDGE_NOT_ANCHORED || placement.failure() == RoomPlacementValidator.Failure.BLOCKED_BY_ENTITY) {
            int beside = placement.failure() == RoomPlacementValidator.Failure.BRIDGE_NOT_ANCHORED ? 1 : 0;
            throw new ToolException(w.read(() -> Rejections.blockedRoom(placement.failure(), inTheWay(w, rect, beside), nearestOwn(w, rect))));
        }
        Rejections.requireRoomPlacement(placement.failure(), room, goldBefore);
        // What was ordered here ahead is built now by hand
        w.read(() -> Sight.vigil(w).rooms().cancel(rect));
        lookAtRectangle(w, a, b);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("room", room.getName());
        int ordered = placement.plots().size();
        Map<String, List<Object>> leftOut = leftOut(why, new java.util.HashSet<>(placement.plots()));
        result.put("tilesOrdered", ordered);
        if (!leftOut.isEmpty()) {
            result.put("tilesLeftOut", leftOut.values().stream().mapToInt(List::size).sum());
            result.put("leftOut", leftOut);
        }
        if (!later.isEmpty()) {
            result.put("incomplete", "only " + ordered + " of " + why.size() + " tiles are ordered, " + later.size() + " are not your floor yet and are NOT built later by themselves. " + AGAIN);
        }
        result.put("cost", room.getCost() * ordered);
        result.put("gold", gold(w));
        String warning = w.read(() -> JobRooms.warning(w, room, placement.plots()));
        if (warning != null) {
            result.put("warning", warning);
        }
        result.put("note", "ordered, not built yet: the game builds the tiles when time runs and takes the gold tile by tile, "
                + "a tile that is blocked at its turn is skipped");
        return result;
    }

    /**
     * The things that keep a room off a rectangle: doors, traps and other obstacles, and the rooms of other players,
     * each with its tile
     *
     * @param beside how many tiles around the rectangle count too: a bridge has to come from there
     */
    private static List<String> inTheWay(WorldSource w, List<Integer> rect, int beside) {
        Sight sight = Sight.of(w);
        List<String> result = new ArrayList<>();
        for (int y = Math.max(0, rect.get(1) - beside); y <= Math.min(w.height() - 1, rect.get(3) + beside); y++) {
            for (int x = Math.max(0, rect.get(0) - beside); x <= Math.min(w.width() - 1, rect.get(2) + beside); x++) {
                Point p = new Point(x, y);
                if (!sight.tile(p)) {
                    continue;
                }
                short owner = w.map().getMapData().getTile(p).getOwnerId();
                IRoomController there = w.map().getRoomControllerByCoordinates(p);
                boolean inside = RoomOrders.tiles(rect).contains(p);
                String what = inside && KeeperActions.constructionBlocked(w).test(p) ? obstacle(w, p) : null;
                if (what == null && there != null && owner != LevelWorld.KEEPER) {
                    what = "a " + there.getRoom().getName() + whose(owner);
                }
                if (what != null) {
                    result.add(what + " on [" + x + ", " + y + "]");
                }
            }
        }
        return result.size() <= MOST_IN_THE_WAY ? result : java.util.stream.Stream.concat(result.stream().limit(MOST_IN_THE_WAY),
                java.util.stream.Stream.of((result.size() - MOST_IN_THE_WAY) + " more")).toList();
    }

    /** The door, trap or other thing on a tile that no room goes on */
    private static String obstacle(WorldSource w, Point p) {
        String thing = "a thing";
        for (EntityId id : w.game().getEntityLookupService().getEntitiesInLocation(p)) {
            DoorComponent door = w.entityData().getComponent(id, DoorComponent.class);
            TrapComponent trap = w.entityData().getComponent(id, TrapComponent.class);
            if (door != null) {
                return "a " + w.level().getDoorById(door.doorId).getName() + whose(w.ownerOf(id));
            }
            if (trap != null) {
                return "a " + w.level().getTrapById(trap.trapId).getName() + whose(w.ownerOf(id));
            }
            ObjectComponent object = w.entityData().getComponent(id, ObjectComponent.class);
            if (object != null && RoomPlacementValidator.isConstructionBlockingObject(w.level().getObject(object.objectId))) {
                thing = "a " + w.level().getObject(object.objectId).getName();
            }
        }
        return thing;
    }

    private static String whose(short owner) {
        return owner == LevelWorld.KEEPER ? " of yours" : owner == Player.GOOD_PLAYER_ID ? " of the heroes" : owner >= Player.KEEPER1_ID ? " of keeper " + owner : "";
    }

    /** The keeper's floor, room or bridge tile nearest to a rectangle, {@code null} if it has none */
    static Point nearestOwn(WorldSource w, List<Integer> rect) {
        Point best = null;
        int distance = Integer.MAX_VALUE;
        for (int y = 0; y < w.height(); y++) {
            for (int x = 0; x < w.width(); x++) {
                Point p = new Point(x, y);
                int far = Math.max(Math.max(rect.get(0) - x, x - rect.get(2)), 0) + Math.max(Math.max(rect.get(1) - y, y - rect.get(3)), 0);
                if (far < distance && w.map().getMapData().getTile(p).getOwnerId() == LevelWorld.KEEPER && !w.map().isSolid(p)) {
                    best = p;
                    distance = far;
                }
            }
        }
        return best;
    }

    private static final Set<Terrain.TerrainFlag> BRIDGED = java.util.EnumSet.of(Terrain.TerrainFlag.WATER, Terrain.TerrainFlag.LAVA);

    /** What to do about the tiles of a room order that were no floor yet */
    private static final String AGAIN = "The same order with dig=true does it all: it tags what is not dug, and the room is built by itself when it is claimed";

    /** That a room costs more than the Treasuries hold, {@code null} when it does not */
    private static String tooDear(WorldSource w, Room room, int tiles) {
        int most = w.game().getPlayerController(LevelWorld.KEEPER).getGoldControl().getGoldMax();
        return room.getCost() * tiles <= most ? null : tiles + " tiles of " + room.getName() + " cost " + room.getCost() * tiles + " and your Treasuries hold only " + most
                + ", so you never have it at once: build a Treasury of 3 x 3 first, or order it with dig=true, then it is built row by row as the gold comes in";
    }

    /** level_build_room with dig: tags the ground, and {@link RoomOrders} builds the room when it is ready and paid for */
    private static Object orderRoom(WorldSource w, Room room, List<Integer> rect) {
        int size = RoomOrders.tiles(rect).size();
        RoomOrders rooms = w.read(() -> Sight.vigil(w)).rooms();
        int possible = w.read(() -> rooms.possible(room, rect));
        if (possible == 0) {
            throw new ToolException("no tile of " + rect + " can take a " + room.getName() + ", dug out or not");
        }
        if (rooms.size() >= RoomOrders.MOST) {
            throw new ToolException(RoomOrders.MOST + " rooms are ordered ahead already, more would only wait: see roomOrders in level_summary. level_tag_tiles with tag=false on one of them takes it back");
        }
        String warning = w.read(() -> {
            String enemy = LevelSummary.opensToEnemy(w, Sight.vigil(w), rect);
            String liquid = enemy != null ? null : LevelPathTools.overLiquid(w, Sight.vigil(w), RoomOrders.nearest(w, rect));
            return enemy != null ? enemy : liquid != null ? liquid : JobRooms.warning(w, room, RoomOrders.tiles(rect));
        });
        List<Point> blind = w.read(() -> RoomOrders.tiles(rect).stream().filter(p -> !Sight.vigil(w).sees(p)).toList());
        act(() -> w.tagTiles(rect.get(0), rect.get(1), rect.get(2), rect.get(3), true));
        List<Map<String, Object>> orders = w.read(() -> {
            Sight.vigil(w).tagBlind(blind, true);
            Sight.vigil(w).floor().want(room.getName(), List.of(), rect);
            rooms.begin(room, rect);
            return rooms.describe();
        });
        lookAtRectangle(w, new Point(rect.get(0), rect.get(1)), new Point(rect.get(2), rect.get(3)));
        Map<String, Object> result = new LinkedHashMap<>(orders.get(orders.size() - 1));
        result.put("gold", gold(w));
        if (possible < size) {
            result.put("neverRoom", size - possible);
        }
        if (warning != null) {
            result.put("warning", warning);
        }
        String dear = w.read(() -> tooDear(w, room, size));
        result.put("note", (dear == null ? "" : dear + ". ") + "The order stands: the imps dig and claim it, and it is built by itself when the ground is yours and the gold is there."
                + " A room_built event tells when it is done; nothing to order again");
        return result;
    }

    /**
     * Why each tile of a rectangle takes no room of the keeper, for the tiles that take none: notExplored (test mode),
     * notDug, alreadyThisRoom, otherRoom, notClaimed, notJoined (water that joins no land of the keeper's), or blocked (a thing stands there, or the room does not go on
     * this ground)
     */
    private static Map<Point, String> whyNoRoom(WorldSource w, Room room, Point a, Point b) {
        Sight sight = Sight.of(w);
        IMapController map = w.map();
        Map<Point, String> result = new LinkedHashMap<>();
        for (int y = Math.min(a.y, b.y); y <= Math.max(a.y, b.y); y++) {
            for (int x = Math.min(a.x, b.x); x <= Math.max(a.x, b.x); x++) {
                Point p = new Point(x, y);
                IMapTileInformation tile = map.getMapData().getTile(p);
                Terrain terrain = map.getTerrain(tile);
                IRoomController there = map.getRoomControllerByCoordinates(p);
                String why;
                if (!sight.tile(p)) {
                    why = "notExplored";
                } else if (terrain.getFlags().contains(Terrain.TerrainFlag.SOLID)) {
                    why = "notDug";
                } else if (there != null && tile.getOwnerId() == LevelWorld.KEEPER && there.getRoom().getRoomId() == room.getRoomId()) {
                    why = "alreadyThisRoom";
                } else if (there != null) {
                    why = "otherRoom";
                } else if (tile.getOwnerId() != LevelWorld.KEEPER) {
                    // Nobody claims water: a bridge tile that is left out there joins nothing of the keeper's
                    why = Approach.bridge(room) && terrain.getFlags().stream().anyMatch(BRIDGED::contains)
                            ? KeeperActions.constructionBlocked(w).test(p) ? "blocked" : "notJoined" : "notClaimed";
                } else {
                    why = "blocked";
                }
                result.put(p, why);
            }
        }
        return result;
    }

    /** The tiles that were not ordered, by reason: {@code {notClaimed: [[x, y]]}} */
    private static Map<String, List<Object>> leftOut(Map<Point, String> why, Set<Point> ordered) {
        Map<String, List<Object>> result = new LinkedHashMap<>();
        why.forEach((p, reason) -> {
            if (!ordered.contains(p)) {
                result.computeIfAbsent(reason, k -> new ArrayList<>()).add(List.of(p.x, p.y));
            }
        });
        return result;
    }

    /**
     * How the keeper stands with Call to Arms: {@code have} with {@code mana} and {@code manaPerSecond}, or what it still
     * needs: {@code before} (things researched first), {@code points} left in all, {@code researcherMinutes} (of one
     * creature at work without a break) and {@code needs}; {@code null} when the level has none for the keeper to get
     */
    static Map<String, Object> callToArmsState(WorldSource w) {
        KeeperSpell spell = w.level().getKeeperSpellById(KeeperActions.CALL_TO_ARMS_SPELL_ID);
        if (spell == null) {
            return null;
        }
        Map<String, Object> result = new LinkedHashMap<>();
        if (w.game().getPlayerController(LevelWorld.KEEPER).getSpellControl().isAvailable(spell)) {
            result.put("have", true);
            result.put("mana", KeeperActions.castCost(w, spell.getKeeperSpellId()));
            result.put("manaPerSecond", spell.getManaDrain());
            return result;
        }
        Keeper keeper = keeper(w);
        int before = 0;
        int points = 0;
        boolean listed = false;
        for (Variable.ResearchOrder entry : w.level().getResearchOrder()) {
            // What the level does not offer the keeper is not researched, the game skips it
            if (entry.getType() == null || !offered(keeper, entry) || researched(keeper, entry)) {
                continue;
            }
            points += Math.max(0, entry.getResearchPoints() - progress(keeper, entry));
            if (entry.getType() == Variable.ResearchOrder.ResearchOrderType.SPELL && entry.getTypeId() == spell.getKeeperSpellId()) {
                listed = true;
                break;
            }
            before++;
        }
        if (!listed) {
            return null;
        }
        // Those of the keeper that like to research, the best of them: else the first type that does, the Warlock. The unique ones are far quicker
        int perTick = w.creatures().stream().filter(id -> w.ownerOf(id) == LevelWorld.KEEPER && Vigil.active(w, id) && JobRooms.likesResearch(w, id))
                .mapToInt(id -> w.entityData().getComponent(id, CreatureComponent.class).researchPerTick).max().orElse(0);
        int ticks = Math.max(1, w.level().getGameLevel().getTicksPerSec());
        int perSecond = perTick > 0 ? perTick * ticks : w.level().getCreatureList().stream().filter(JobRooms::likesResearch)
                .min(java.util.Comparator.comparingInt(Creature::getCreatureId)).map(type -> Math.max(1, type.getAttributes().getResearchPerSecond() / ticks) * ticks).orElse(0);
        result.put("have", false);
        result.put("before", before);
        result.put("points", points);
        if (perSecond > 0) {
            result.put("researcherMinutes", (int) Math.ceil(points / 60.0 / perSecond));
        }
        result.put("researchers", JobRooms.researchers(w));
        return result;
    }

    private static int progress(Keeper keeper, Variable.ResearchOrder entry) {
        return available(keeper, entry).stream().filter(e -> e.getId() == entry.getTypeId()).mapToInt(e -> e.getResearch()).findFirst().orElse(0);
    }

    /** Whether the keeper has Call to Arms, the only thing that holds fighters at a place, and what it costs */
    static String callToArmsHint(WorldSource w) {
        Map<String, Object> state = callToArmsState(w);
        if (state == null) {
            return "This level has no Call to Arms for you: level_push does the regathering for you.";
        }
        if (Boolean.TRUE.equals(state.get("have"))) {
            return "Only Call to Arms holds them at a place: " + state.get("mana") + " mana to raise, " + state.get("manaPerSecond")
                    + " a second while it stands (level_call_to_arms).";
        }
        return "Only Call to Arms holds them at a place, and you do not have it yet: it needs a Library and " + (state.containsKey("researcherMinutes")
                ? "about " + state.get("researcherMinutes") + " more minutes of one researcher (" + state.get("researchers") + " at work now)" : state.get("points") + " research points")
                + ", " + state.get("before") + " other things are researched before it. Until then level_push does the regathering for you.";
    }

    private static boolean offered(Keeper keeper, Variable.ResearchOrder entry) {
        return available(keeper, entry).stream().anyMatch(e -> e.getId() == entry.getTypeId());
    }

    private static boolean researched(Keeper keeper, Variable.ResearchOrder entry) {
        return available(keeper, entry).stream().anyMatch(e -> e.getId() == entry.getTypeId() && e.isDiscovered());
    }

    private static List<? extends toniarts.openkeeper.game.data.ResearchableEntity> available(Keeper keeper, Variable.ResearchOrder entry) {
        return switch (entry.getType()) {
            case ROOM ->
                keeper.getAvailableRooms();
            case DOOR ->
                keeper.getAvailableDoors();
            case TRAP ->
                keeper.getAvailableTraps();
            default ->
                keeper.getAvailableSpells();
        };
    }

    /** The room type of a name, spaces and case don't matter */
    static Room room(WorldSource w, String wanted) {
        String name = wanted.replace(" ", "");
        return w.buildableRooms().stream().filter(r -> r.getName().replace(" ", "").equalsIgnoreCase(name)).findFirst()
                .orElseThrow(() -> new ToolException("unknown room type '" + wanted + "', the types are "
                + w.buildableRooms().stream().map(Room::getName).toList()));
    }

    private static int gold(WorldSource w) {
        return w.read(() -> w.gold(LevelWorld.KEEPER));
    }

    private static Keeper keeper(WorldSource w) {
        return w.game().getLevelInfo().getPlayer(LevelWorld.KEEPER);
    }

    /** The creatures of the argument 'ids', {@code null} when it is not given */
    private static List<EntityId> creatures(WorldSource w, ToolArgs args) {
        if (!args.has("ids")) {
            return null;
        }
        if (args.has("id")) {
            throw new ToolException("give 'id' or 'ids', not both");
        }
        return args.integers("ids").stream().distinct().map(id -> creature(w, id)).toList();
    }

    /** What a call for several creatures tells of one of them. {@code type} is read before the call, which may have ended the creature */
    private static Map<String, Object> entry(WorldSource w, EntityId id, String type, String why) {
        Map<String, Object> entry = new LinkedHashMap<>();
        entry.put("id", id.getId());
        entry.put("type", type);
        if (why == null && w.read(() -> gone(w, id))) {
            entry.put("gone", GONE);
        } else if (why == null) {
            entry.put("tile", tileList(w, id));
        } else {
            entry.put("why", why);
        }
        return entry;
    }

    /** Whether the game has taken the creature out of the level */
    private static boolean gone(WorldSource w, EntityId id) {
        return w.entityData().getComponent(id, CreatureComponent.class) == null;
    }

    private Object pickUp(ToolArgs args) {
        WorldSource w = acting();
        List<EntityId> several = creatures(w, args);
        if (several != null) {
            return pickUpAll(w, several);
        }
        EntityId id = creature(w, args);
        Point from = w.read(() -> w.tileOf(id));
        String failure = act(() -> w.pickUp(id));
        if (failure != null) {
            throw new ToolException(failure);
        }
        if (from != null) {
            lookAt(w, from);
        }
        return w.read(() -> LevelReadTools.creatureInfo(w, id));
    }

    private Object pickUpAll(WorldSource w, List<EntityId> ids) {
        Point from = w.read(() -> w.tileOf(ids.get(0)));
        List<Object> picked = new ArrayList<>();
        List<Object> refused = new ArrayList<>();
        for (EntityId id : ids) {
            String type = w.read(() -> type(w, id));
            Map<String, Object> entry = entry(w, id, type, null);
            String failure = act(() -> w.pickUp(id));
            if (failure == null) {
                picked.add(entry);
            } else {
                refused.add(entry(w, id, type, failure));
            }
        }
        return handed(w, from, "picked", picked, refused);
    }

    /** The answer of a call that moved several creatures into the hand or out of it */
    private Object handed(WorldSource w, Point at, String name, List<Object> done, List<Object> refused) {
        if (done.isEmpty()) {
            throw new ToolException(name + " none of them: " + refused.stream().map(r -> (String) ((Map<?, ?>) r).get("why")).distinct().collect(java.util.stream.Collectors.joining("; ")));
        }
        if (at != null) {
            lookAt(w, at);
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put(name, done);
        if (!refused.isEmpty()) {
            result.put("refused", refused);
        }
        result.put("hand", w.read(() -> LevelReadTools.hand(w)));
        return result;
    }

    /** Drops several from the hand: it gives back the top one first, whatever order they are named in */
    private Object dropAll(WorldSource w, List<EntityId> ids, Point p) {
        List<EntityId> left = new ArrayList<>(ids);
        List<Object> dropped = new ArrayList<>();
        List<Object> refused = new ArrayList<>();
        while (!left.isEmpty()) {
            EntityId top = w.read(() -> handOf(w).getCount() == 0 ? null : handOf(w).peek());
            EntityId id = left.contains(top) ? top : left.get(0);
            left.remove(id);
            String type = w.read(() -> type(w, id));
            // The rule of level_drop: only a tile beside the place is as good as the place
            String failure = act(() -> w.drop(id, p.x, p.y));
            if (failure != null && beside(w, id, p, failure)) {
                failure = null;
            }
            (failure == null ? dropped : refused).add(entry(w, id, type, failure));
        }
        return handed(w, p, "dropped", dropped, refused);
    }

    /** Drops the creature on the tile that the refusal of a drop names, when that is one at most {@value #DROP_BESIDE} beside the place */
    private static boolean beside(WorldSource w, EntityId id, Point p, String failure) {
        int[] near = Rejections.nearestTile(failure);
        // A click a step beside the place: the middle of the own Heart, say, takes no fighter, the ring around it does.
        // Where the creature would be gone for good the refusal stands, it names level_dismiss
        return near != null && !Rejections.isDropLoss(failure) && w.read(() -> w.ownerOf(id)) == LevelWorld.KEEPER && Math.abs(near[0] - p.x) <= DROP_BESIDE && Math.abs(near[1] - p.y) <= DROP_BESIDE
                && act(() -> w.drop(id, near[0], near[1])) == null;
    }

    private Object drop(ToolArgs args) {
        WorldSource w = acting();
        List<EntityId> several = creatures(w, args);
        if (several != null) {
            return dropAll(w, several, seenTile(w, args, "x", "y"));
        }
        EntityId id = creature(w, args);
        Point p = seenTile(w, args, "x", "y");
        String type = w.read(() -> type(w, id));
        String failure = act(() -> w.drop(id, p.x, p.y));
        boolean moved = failure != null && beside(w, id, p, failure);
        if (failure != null && !moved) {
            throw new ToolException(failure);
        }
        lookAt(w, p);
        Map<String, Object> result = new LinkedHashMap<>(w.read(() -> gone(w, id) ? Map.of("id", id.getId(), "type", type, "gone", GONE)
                : LevelReadTools.creatureInfo(w, id)));
        if (moved) {
            int[] near = Rejections.nearestTile(failure);
            result.put("moved", "dropped at [" + near[0] + ", " + near[1] + "], the nearest tile that takes it: " + failure);
        }
        return result;
    }

    private Object dismiss(ToolArgs args) {
        WorldSource w = acting();
        EntityId id = creature(w, args);
        String place = args.has("where") ? args.string("where") : "portal";
        KeeperActions.Loss where = switch (place) {
            case "portal" -> KeeperActions.Loss.PORTAL;
            case "temple" -> KeeperActions.Loss.TEMPLE;
            default -> throw new ToolException("'where' is portal or temple");
        };
        String type = w.read(() -> type(w, id));
        KeeperActions.Dismissal done = act(() -> w.dismiss(id, where));
        if (done.refusal() != null) {
            throw new ToolException(done.refusal());
        }
        lookAt(w, done.tile());
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("id", id.getId());
        result.put("type", type);
        result.put("where", place);
        result.put("tile", List.of(done.tile().x, done.tile().y));
        if (where == KeeperActions.Loss.PORTAL) {
            result.put("note", "it is falling through the Portal and leaves your dungeon for good, it is gone once time has run");
            return result;
        }
        result.put("note", "it is sinking into the Temple's pool and is gone for good once time has run. What the sacrifice gives, if anything, "
                + "comes with the last creature of a recipe: a creature or object on the Temple's floor, or gold or mana in level_status");
        return result;
    }

    Object dropAll(ToolArgs args) {
        WorldSource w = acting();
        Point p = seenTile(w, args, "x", "y");
        boolean fightersOnly = args.has("fighters") && args.bool("fighters");
        List<Object> dropped = new ArrayList<>();
        KeeperActions.Loss avoided = null;
        String stopped = null;
        while (stopped == null) {
            List<Object> hand = w.read(() -> LevelReadTools.hand(w));
            if (hand.isEmpty()) {
                break;
            }
            Map<?, ?> top = (Map<?, ?>) hand.get(0);
            if (!"creature".equals(top.get("kind"))) {
                stopped = "the " + top.get("type") + " " + top.get("id") + " on top of the hand is not a creature, level_drop_all drops creatures only";
                break;
            }
            EntityId id = new EntityId(((Number) top.get("id")).longValue());
            // A prisoner in the hand is no fighter of the keeper: dropped on a battlefield it would be free again
            boolean prisoner = ((Number) top.get("owner")).shortValue() != LevelWorld.KEEPER;
            if (fightersOnly && (prisoner || Boolean.TRUE.equals(top.get("worker")))) {
                stopped = "the " + (prisoner ? "prisoner " : "worker ") + top.get("type") + " " + top.get("id")
                        + " is on top of the hand and stays in it (fighters: true), "
                        + "so the " + (hand.size() - 1) + " below it can't be dropped either: the hand gives back last in, first out. "
                        + "Drop it with level_drop or call again without fighters";
                break;
            }
            String failure = act(() -> w.drop(id, p.x, p.y));
            boolean moved = false;
            int[] near = failure == null ? null : Rejections.nearestTile(failure);
            if (near != null) {
                String nearFailure = act(() -> w.drop(id, near[0], near[1]));
                if (nearFailure == null && Rejections.isDropLoss(failure)) {
                    avoided = w.read(() -> KeeperActions.loss(w, id, p));
                }
                failure = nearFailure;
                moved = nearFailure == null;
            }
            if (failure != null) {
                stopped = "creature " + top.get("id") + " can't be dropped: " + failure;
                break;
            }
            Map<String, Object> entry = new LinkedHashMap<>();
            entry.put("id", id.getId());
            entry.put("type", top.get("type"));
            entry.put("worker", top.get("worker"));
            Point landed = w.read(() -> w.tileOf(id));
            entry.put("tile", landed == null ? null : List.of(landed.x, landed.y));
            if (w.read(() -> gone(w, id))) {
                entry.put("gone", GONE);
            }
            entry.put("moved", moved);
            dropped.add(entry);
        }
        if (!dropped.isEmpty()) {
            lookAt(w, p);
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("dropped", dropped);
        if (avoided != null) {
            result.put("note", safeTileNote(p, avoided));
        }
        result.put("stopped", stopped);
        result.put("hand", w.read(() -> LevelReadTools.hand(w)));
        return result;
    }

    /** From this many tagged tiles on, level_tag_tiles says in test mode that the imps are swamped */
    private static final int BUSY_ORDERS = 60;
    /** ... when there are more than this many tagged tiles for each imp */
    private static final int ORDERS_PER_IMP = 8;
    /** level_drop drops on the nearest tile that takes the creature when that is at most so far beside the one asked for */
    private static final int DROP_BESIDE = 2;
    /** level_gather_fighters looks for an enemy Dungeon Heart this many tiles round the place */
    private static final int HEART_NEAR = 10;

    private static String safeTileNote(Point p, KeeperActions.Loss loss) {
        return "not on [" + p.x + ", " + p.y + "], " + (loss == KeeperActions.Loss.PORTAL ? "the middle of your Portal" : "a Temple pool")
                + " where they would be gone for good: put on the nearest safe tile (level_dismiss does it on purpose)";
    }

    /** A creature that level_gather_fighters has in the hand, and where it took it from */
    private record Picked(EntityId id, String type, Point from) {
    }

    Object gatherFighters(ToolArgs args) {
        WorldSource w = acting();
        Point p = seenTile(w, args, "x", "y");
        int minHealth = (int) args.integer("minHealth", 0, 100, DEFAULT_MIN_HEALTH);
        int guard = (int) args.integer("guard", 0, Integer.MAX_VALUE, 0);
        List<Short> except = args.has("except") ? creatureTypes(w, args.strings("except")) : List.of();
        Map<String, List<Object>> leftOut = new LinkedHashMap<>();
        int[] workers = {0};
        // An attack on the Heart or a room is what the researchers are needed for, one on an imp is not worth the research
        Vigil vigil = w.read(() -> Sight.vigil(w));
        boolean homeAttacked = w.read(() -> vigil.current().stream().anyMatch(t -> t.what() == Vigil.What.HEART || t.what() == Vigil.What.ROOM));
        Boolean researchers = args.has("researchers") ? (Boolean) args.bool("researchers") : homeAttacked ? Boolean.TRUE : null;
        boolean heartAttacked = w.read(() -> vigil.current().stream().anyMatch(t -> t.what() == Vigil.What.HEART));
        List<EntityId> fit = new ArrayList<>(w.read(() -> fit(w, minHealth, researchers, heartAttacked, leftOut, workers)));
        boolean keepOne = homeAttacked && !args.has("researchers");
        if (keepOne) {
            // The one that is best at it goes on: without any the next spell never comes
            w.read(() -> fit.stream().filter(id -> researching(w, id)).max(java.util.Comparator.comparingInt((EntityId id) -> w.entityData().getComponent(id, CreatureExperience.class) instanceof CreatureExperience e ? e.level : 0)
                    .thenComparing(EntityId::getId, java.util.Comparator.reverseOrder())))
                    .ifPresent(id -> {
                        fit.remove(id);
                        leftOut.computeIfAbsent("researching", k -> new ArrayList<>()).add(id.getId());
                    });
        }
        List<EntityId> stay = w.read(() -> fit.stream().filter(id -> except.contains(w.entityData().getComponent(id, CreatureComponent.class).creatureId)).toList());
        if (!stay.isEmpty()) {
            fit.removeAll(stay);
            leftOut.put("except", new ArrayList<>(stay.stream().map(id -> (Object) id.getId()).toList()));
        }
        homeGuard(w, fit, guard, leftOut);
        checkDropPlace(w, fit, p, leftOut);

        List<Object> moved = new ArrayList<>();
        KeeperActions.Loss avoided = null;
        List<Object> refused = new ArrayList<>();
        String stopped = null;
        int rounds = 0;
        while (!fit.isEmpty() && stopped == null) {
            List<Picked> picked = new ArrayList<>();
            while (!fit.isEmpty() && !w.read(() -> handOf(w).isFull())) {
                EntityId id = fit.remove(0);
                Picked creature = w.read(() -> new Picked(id, type(w, id), w.tileOf(id)));
                String failure = act(() -> w.pickUp(id));
                if (failure == null) {
                    picked.add(creature);
                } else {
                    leftOut.computeIfAbsent("notPickedUp", k -> new ArrayList<>()).add(Map.of("id", id.getId(), "why", failure));
                }
            }
            if (picked.isEmpty()) {
                if (!fit.isEmpty()) {
                    stopped = "the hand is full of other things, see hand in level_status and empty it with level_drop_all";
                }
                break;
            }
            rounds++;
            // The hand gives back last in, first out
            for (int i = picked.size() - 1; i >= 0; i--) {
                Picked creature = picked.get(i);
                EntityId id = creature.id();
                KeeperActions.Loss loss = w.read(() -> KeeperActions.loss(w, id, p));
                String failure = dropNear(w, id, p);
                if (failure == null) {
                    Map<String, Object> entry = new LinkedHashMap<>();
                    entry.put("id", id.getId());
                    entry.put("type", creature.type());
                    entry.put("tile", tileList(w, id));
                    moved.add(entry);
                    avoided = loss != null ? loss : avoided;
                    continue;
                }
                stopped = "a drop on [" + p.x + ", " + p.y + "] was refused, see refused";
                boolean back = creature.from() != null && dropNear(w, id, creature.from()) == null;
                Map<String, Object> entry = new LinkedHashMap<>();
                entry.put("id", id.getId());
                entry.put("type", creature.type());
                entry.put("why", failure);
                entry.put("nowAt", back ? tileList(w, id) : "hand");
                refused.add(entry);
            }
        }
        if (!fit.isEmpty()) {
            leftOut.put("notTried", new ArrayList<>(fit.stream().map(id -> (Object) id.getId()).toList()));
        }
        if (!moved.isEmpty()) {
            lookAt(w, p);
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("moved", moved);
        if (avoided != null) {
            result.put("note", safeTileNote(p, avoided));
        }
        result.put("rounds", rounds);
        result.put("leftOut", leftOut);
        List<Object> atResearch = leftOut.get("researching");
        if (atResearch != null) {
            result.put("researchers", atResearch.size() + (atResearch.size() == 1 ? " fighter stays at its" : " fighters stay at their") + " research and "
                    + "did not come: researchers=true takes " + (atResearch.size() == 1 ? "it" : "them") + " too"
                    + (keepOne ? ". The others came, because your Dungeon Heart or a room is attacked: drop them on the Library afterwards" : ""));
        }
        if (moved.isEmpty() && refused.isEmpty() && stopped == null) {
            result.put("nobodyMoved", nobodyMoved(leftOut));
        }
        result.put("workers", workers[0]);
        result.put("refused", refused);
        result.put("stopped", stopped);
        if (!moved.isEmpty()) {
            List<EntityId> ids = moved.stream().map(m -> new EntityId(((Number) ((Map<?, ?>) m).get("id")).longValue())).toList();
            result.put("hold", w.read(() -> {
                Sight.vigil(w).gather(p, ids);
                return "A dropped creature fights what is in its reach and walks back to its job when nothing is: drop them next to"
                        + " what they shall attack. A fighters_left event tells when fewer than half are still there. " + callToArmsHint(w);
            }));
            Approach approach = Sight.vigil(w).approach();
            int atHome = w.read(() -> approach.fightersAtHome().size());
            result.put("fightersAtHome", atHome);
            if (atHome == 0) {
                result.put("warning", "nobody is left to defend your home: leave two or more near the Heart with 'guard'");
            }
            String cutOff = w.read(() -> cutOff(w, ids));
            if (cutOff != null) {
                result.put("cutOff", cutOff);
            }
            String heart = w.read(() -> heartSight(w, ids));
            if (heart != null) {
                result.put("heart", heart);
            }
        }
        return result;
    }

    /** The ids of the creature types with these names, spaces and case don't matter */
    private static List<Short> creatureTypes(WorldSource w, List<String> names) {
        return names.stream().map(name -> w.level().getCreatureList().stream().filter(c -> normalized(c.getName()).equals(normalized(name))).findFirst()
                .orElseThrow(() -> new ToolException("no creature type '" + name + "', the names are those that level_creatures shows, e.g. Troll")).getCreatureId()).toList();
    }

    /** Why a gather moved nobody, in words, with what helps */
    private static String nobodyMoved(Map<String, List<Object>> leftOut) {
        if (leftOut.isEmpty()) {
            return "you have no fighter: imps don't count, creatures come through a Portal";
        }
        List<String> why = new ArrayList<>();
        leftOut.forEach((reason, ids) -> why.add(ids.size() + " " + switch (reason) {
            case "fighting" -> ids.size() == 1 ? "fights already or flees" : "fight already or flee";
            case "unconscious" -> ids.size() == 1 ? "lies knocked out (the hand can't lift it, imps carry it to its lair)" : "lie knocked out (the hand can't lift them, imps carry them to their lairs)";
            case "injured" -> "too badly hurt (minHealth=0 takes them all the same)";
            case "researching" -> "at research (researchers=true)";
            case "claimingLair" -> "on the way to a bed of their own (they come while your Dungeon Heart is attacked)";
            case "homeGuard" -> "kept as the guard you asked for (guard=0)";
            case "except" -> "of the types that you excepted";
            case "captive" -> "captive";
            case "possessed" -> "possessed by you (level_release)";
            case "alreadyInHand" -> "in your hand already (level_drop_all)";
            case "noPlaceThere" -> "can't be dropped there";
            default -> reason;
        }));
        return "nobody was moved, all your fighters are busy: " + String.join(", ", why);
    }

    /** level_push: begins, changes or ends the standing attack */
    Object push(ToolArgs args) {
        WorldSource w = acting();
        Push push = w.read(() -> Sight.vigil(w)).push();
        if (args.has("stop") && args.bool("stop")) {
            if (!push.on()) {
                throw new ToolException("no push is on");
            }
            Map<String, Object> last = w.read(push::describe);
            push.end();
            last.put("stopped", true);
            return last;
        }
        if (args.has("x") != args.has("y")) {
            throw new ToolException("give x and y both, or neither for the nearest enemy Dungeon Heart you have seen");
        }
        Point target = args.has("x") ? LevelReadTools.tile(w, args, "x", "y") : w.read(() -> LevelSummary.enemyHeart(w, Sight.vigil(w)));
        if (target == null) {
            throw new ToolException("you have seen no enemy Dungeon Heart yet: give x and y, or look for it first");
        }
        String refusal = w.read(() -> push.begin(target, (int) args.integer("guard", 0, Integer.MAX_VALUE, 2),
                (int) args.integer("researchers", 0, Integer.MAX_VALUE, Push.DEFAULT_RESEARCHERS), (int) args.integer("imps", 0, 10, Push.DEFAULT_IMPS),
                args.has("keepGoing") && args.bool("keepGoing")));
        if (refusal != null) {
            throw new ToolException(refusal);
        }
        return w.read(() -> {
            Map<String, Object> result = push.describe();
            if (push.size() < LevelSummary.ATTACKERS) {
                result.put("warning", "only " + push.size() + " of your fighters go: a small group runs or falls, and the enemy gains levels from it. Wait for "
                        + LevelSummary.ATTACKERS + " that are trained, unless the enemy is as weak");
            }
            result.put("note", "it goes on by itself while time runs, wait 30 to 60 seconds at a time. " + callToArmsHint(w));
            return result;
        });
    }

    /**
     * Asks the rules of the hand about the place before anybody is picked up. Who can't be dropped there or near it
     * goes to {@code leftOut}; when nobody can, the gather is refused and nobody was disturbed
     */
    private static void checkDropPlace(WorldSource w, List<EntityId> fit, Point p, Map<String, List<Object>> leftOut) {
        String[] why = {null};
        List<EntityId> no = w.read(() -> fit.stream().filter(id -> {
            KeeperActions.DropSpot spot = KeeperActions.dropSpot(w, id, p);
            if (spot.tile() == null) {
                why[0] = spot.refusal();
            }
            return spot.tile() == null;
        }).toList());
        if (no.isEmpty()) {
            return;
        }
        if (no.size() == fit.size()) {
            throw new ToolException("nobody was picked up: " + why[0] + ", and no tile near [" + p.x + ", " + p.y + "] takes them. "
                    + "Creatures are dropped on your own claimed land, imps claim it (level_dig_path shows a way there)");
        }
        fit.removeAll(no);
        leftOut.put("noPlaceThere", new ArrayList<>(no.stream().map(id -> (Object) id.getId()).toList()));
    }

    /** That no way on foot leads from where the fighters were dropped to the keeper's Heart, {@code null} if one does */
    private static String cutOff(WorldSource w, List<EntityId> dropped) {
        EntityId heart = Attacks.heartOf(w, LevelWorld.KEEPER);
        Point home = heart == null ? null : w.tileOf(heart);
        if (home == null) {
            return null;
        }
        Sight sight = Sight.of(w);
        Steps ways = Steps.from(w, p -> sight.tile(p) && !LevelPathTools.shutByOwnDoor(w, p), home, Steps.WALKER, Integer.MAX_VALUE);
        List<Long> there = dropped.stream().filter(id -> w.tileOf(id) != null && !ways.reaches(w.tileOf(id))
                && !w.entityData().getComponent(id, Mobile.class).canFly).map(EntityId::getId).toList();
        return there.isEmpty() ? null : "no way on foot that you know leads from there to your Dungeon Heart: " + there.size()
                + " of them can't walk back to eat, sleep or defend (a Barricade of yours stops them too, and a locked door), pick them up again when they are done";
    }

    /**
     * Why the fighters that were just dropped do not go for the enemy Dungeon Heart near them that the keeper has seen.
     * The rule is the one of the creatures themselves ({@code CreatureController.getNearestEnemyHeart} over
     * {@code IEntityPositionLookup.getSensedEntities}): a creature senses what is at most as many steps away over open
     * tiles as it can hear or see, whichever is more. So a way round a corner will do, a wall between does not
     *
     * @return {@code null} when there is no such Heart, or when one of the fighters senses it: the others see it fight
     */
    private static String heartSight(WorldSource w, List<EntityId> dropped) {
        Sight sight = Sight.of(w);
        Point place = dropped.stream().map(w::tileOf).filter(java.util.Objects::nonNull).findFirst().orElse(null);
        if (place == null) {
            return null;
        }
        for (EntityId object : w.entityData().findEntities(null, ObjectComponent.class)) {
            Point heart = Attacks.isHeart(w, object) && Vigil.enemy(w.ownerOf(object)) ? w.tileOf(object) : null;
            if (heart == null || !sight.tile(heart)) {
                continue;
            }
            double distance = Math.hypot(heart.x - place.x, heart.y - place.y);
            if (distance > HEART_NEAR) {
                continue;
            }
            // Through what the keeper has not seen the answer does not go, it would tell what is there
            int farthest = 0;
            int nearest = Integer.MAX_VALUE;
            Steps ways = Steps.from(w, sight::tile, heart, Steps.FLIER, Integer.MAX_VALUE);
            for (EntityId id : dropped) {
                Senses senses = w.entityData().getComponent(id, Senses.class);
                Point at = w.tileOf(id);
                if (senses == null || at == null) {
                    continue;
                }
                int reach = (int) Math.max(senses.distanceCanHear, senses.distanceCanSee);
                farthest = Math.max(farthest, reach);
                if (ways.reaches(at)) {
                    if (ways.to(at) <= reach) {
                        return null;
                    }
                    nearest = Math.min(nearest, ways.to(at));
                }
            }
            return "they do not notice the enemy Dungeon Heart at [" + heart.x + ", " + heart.y + "] from here (" + Math.round(distance) + " tiles, "
                    + (nearest == Integer.MAX_VALUE ? "a wall or rock between" : nearest + " steps over open floor") + "): creatures attack a Heart on their own "
                    + "only from at most " + farthest + " steps over open floor to its centre, a diagonal counts 2. "
                    + "Open the wall of the Heart room (level_tag_tiles) and drop them closer";
        }
        return null;
    }

    /** The keeper's fighters that can go, by id; who can't is added to {@code leftOut} by reason. Read inside the source's read */
    private static List<EntityId> fit(WorldSource w, int minHealth, Boolean researchers, boolean heartAttacked, Map<String, List<Object>> leftOut, int[] workers) {
        List<EntityId> result = new ArrayList<>();
        for (EntityId id : w.creatures()) {
            Health health = w.entityData().getComponent(id, Health.class);
            if (w.ownerOf(id) != LevelWorld.KEEPER || health == null || w.entityData().getComponent(id, Death.class) != null) {
                continue;
            }
            if (!Vigil.fighter(w, id)) {
                workers[0]++;
                continue;
            }
            String doing = LevelSummary.doing(w, id);
            String why = switch (doing) {
                case "hand" -> "alreadyInHand";
                case "unconscious", "captive", "possessed" -> doing;
                case "fighting", "fleeing" -> "fighting";
                default -> health.health * 100L <= (long) health.maxHealth * minHealth ? "injured" : null;
            };
            TaskComponent task = w.entityData().getComponent(id, TaskComponent.class);
            if (why == null && (researchers == null ? researching(w, id) : !researchers && JobRooms.researcher(w, id))) {
                // Research takes many minutes of unbroken work; a gather that pulls the researchers out every time halves it
                why = "researching";
            }
            if (why == null && !heartAttacked && task != null && task.taskType == toniarts.openkeeper.game.task.TaskType.CLAIM_LAIR) {
                // It has no lair yet: taken out now it goes without sleep, and grows angry. Only the Heart is worth that
                why = "claimingLair";
            }
            if (why == null) {
                result.add(id);
            } else {
                leftOut.computeIfAbsent(why, k -> new ArrayList<>()).add(id.getId());
            }
        }
        return result;
    }

    /** Whether the creature is at its research or on the way to it */
    static boolean researching(WorldSource w, EntityId id) {
        TaskComponent task = w.entityData().getComponent(id, TaskComponent.class);
        return task != null && task.taskType == toniarts.openkeeper.game.task.TaskType.RESEARCH;
    }

    /** Takes the {@code guard} fighters nearest to the Dungeon Heart out of {@code fit} */
    private static void homeGuard(WorldSource w, List<EntityId> fit, int guard, Map<String, List<Object>> leftOut) {
        if (guard == 0) {
            return;
        }
        List<EntityId> nearest = w.read(() -> {
            EntityId heart = Attacks.heartOf(w, LevelWorld.KEEPER);
            Point at = heart == null ? null : w.tileOf(heart);
            if (at == null) {
                throw new ToolException("there is no Dungeon Heart to guard, leave 'guard' out");
            }
            return fit.stream().sorted(java.util.Comparator.comparingInt((EntityId id) -> Vigil.distance(w.tileOf(id), at)))
                    .limit(guard).toList();
        });
        fit.removeAll(nearest);
        if (!nearest.isEmpty()) {
            leftOut.put("homeGuard", new ArrayList<>(nearest.stream().map(id -> (Object) id.getId()).toList()));
        }
    }

    /** Drops on the tile, or else on the nearest one that the refusal names; {@code null} if one of them worked */
    static String dropNear(WorldSource w, EntityId id, Point p) {
        String failure = act(() -> w.drop(id, p.x, p.y));
        int[] near = failure == null ? null : Rejections.nearestTile(failure);
        return near == null ? failure : act(() -> w.drop(id, near[0], near[1]));
    }

    private static toniarts.openkeeper.game.controller.player.PlayerHandControl handOf(WorldSource w) {
        return w.game().getPlayerController(LevelWorld.KEEPER).getHandControl();
    }

    private static String type(WorldSource w, EntityId id) {
        Creature type = w.level().getCreature(w.entityData().getComponent(id, CreatureComponent.class).creatureId);
        return type == null ? "unknown" : type.getName();
    }

    private static List<Integer> tileList(WorldSource w, EntityId id) {
        Point tile = w.read(() -> w.tileOf(id));
        return tile == null ? null : List.of(tile.x, tile.y);
    }

    private Object setCallToArms(ToolArgs args) {
        if (args.has("cancel") && args.bool("cancel")) {
            return cancelCallToArms(args);
        }
        WorldSource w = acting();
        Point p = seenTile(w, args, "x", "y");
        boolean moved = w.read(() -> KeeperActions.callToArms(w) != null);
        int cost = w.read(() -> KeeperActions.callToArmsCost(w));
        String failure = act(() -> w.callToArms(p.x, p.y));
        if (failure != null) {
            throw new ToolException(failure);
        }
        lookAt(w, p);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("tile", List.of(p.x, p.y));
        result.put("cost", cost);
        result.put("mana", w.read(() -> w.mana(LevelWorld.KEEPER)));
        result.put("placed", true);
        result.put("moved", moved);
        result.put("note", "the free creatures walk to the banner when time runs and begin a fight only within " + (int) (float) w.read(() -> LevelReadTools.fightDistance(w))
                + " tiles of it: with enemies on the way set it on those first. level_cancel_call_to_arms takes it down"
                + (w.read(() -> Sight.vigil(w).push().on()) ? ". Your push leads it on from there once most have caught up: level_push stop=true first if it shall stay" : ""));
        return result;
    }

    private Object cancelCallToArms(ToolArgs args) {
        WorldSource w = acting();
        KeeperActions.Banner banner = w.read(() -> KeeperActions.callToArms(w));
        String failure = act(w::cancelCallToArms);
        if (failure != null) {
            throw new ToolException(failure);
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("cancelled", true);
        result.put("tile", banner == null || banner.tile() == null ? null : List.of(banner.tile().x, banner.tile().y));
        return result;
    }

    private Object castSpell(ToolArgs args) {
        WorldSource w = acting();
        String wanted = args.string("spell");
        String key = normalized(wanted);
        List<KeeperSpell> spells = w.read(() -> w.level().getKeeperSpells());
        KeeperSpell spell = spells.stream().filter(s -> normalized(s.getName()).equals(key)).findFirst()
                .orElseThrow(() -> new ToolException("unknown spell '" + wanted + "', the spells of this level are "
                + spells.stream().map(KeeperSpell::getName).toList()));
        if (spell.getId() == KeeperActions.CALL_TO_ARMS_SPELL_ID) {
            throw new ToolException("Call to Arms has its own tools: level_call_to_arms and level_cancel_call_to_arms");
        }
        if (spell.getTargetRule() == KeeperSpell.TargetRule.POSESSION) {
            throw new ToolException("Possession has its own tool, so that the creature can be steered: level_possess");
        }
        boolean creature = args.has("id");
        boolean tile = args.has("x") || args.has("y");
        if ((creature || args.has("ids")) && tile || creature && args.has("ids")) {
            throw new ToolException("give a tile ('x' and 'y') or a creature ('id', or 'ids' for several), not both");
        }
        if (args.has("ids")) {
            return volley(w, spell, args.integers("ids").stream().distinct().map(EntityId::new).toList());
        }
        if (!creature && !(args.has("x") && args.has("y"))) {
            throw new ToolException("give the place of the cast: a tile ('x' and 'y') or a creature ('id')");
        }
        EntityId target = creature ? creature(w, args) : null;
        Point p = creature ? null : normalized(spell.getName()).equals("sightofevil") ? LevelReadTools.tile(w, args, "x", "y") : seenTile(w, args, "x", "y");
        int cost = w.read(() -> KeeperActions.castCost(w, spell.getId()));
        boolean blind = !creature && !w.read(() -> Sight.of(w).tile(p));
        String failure = act(() -> w.castSpell(spell.getId(), target, creature ? 0 : p.x, creature ? 0 : p.y));
        if (failure != null) {
            // Why a place in the dark refuses a cast would tell what is there
            throw new ToolException(blind ? spell.getName() + " can't be cast on [" + p.x + ", " + p.y + "], a tile you have not explored" : failure);
        }
        Point at = creature ? w.read(() -> w.tileOf(target)) : p;
        if (at != null) {
            lookAt(w, at);
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("spell", spell.getName());
        result.put("cost", cost);
        result.put("mana", w.read(() -> w.mana(LevelWorld.KEEPER)));
        result.put("tile", at == null ? null : List.of(at.x, at.y));
        result.put("target", creature ? target.getId() : null);
        if (spell.getRechargeTime() > 0) {
            result.put("rechargeSeconds", Math.round(spell.getRechargeTime()));
        }
        if (ReaperWatch.summons(spell)) {
            result.put("stays", ReaperWatch.stay(spell, (Integer) result.get("mana")));
        }
        result.put("note", "the effect comes when time runs, see level_wait. A spell_ready event tells when it can be cast again, if that takes a while");
        return result;
    }

    /** One cast on each of the creatures that takes it */
    private Object volley(WorldSource w, KeeperSpell spell, List<EntityId> targets) {
        List<Object> cast = new ArrayList<>();
        Map<String, List<Object>> refused = new LinkedHashMap<>();
        for (EntityId id : targets) {
            // One that has died since it was listed does not stop the rest
            boolean gone = w.read(() -> w.entityData().getComponent(id, CreatureComponent.class) == null);
            String failure = gone ? "no such creature any more" : act(() -> w.castSpell(spell.getId(), id, 0, 0));
            if (failure == null) {
                cast.add(id.getId());
            } else {
                // The tile differs from one to the next, the rule does not
                refused.computeIfAbsent(failure.replaceAll("\\[\\d+, \\d+\\] ", "its tile "), k -> new ArrayList<>()).add(id.getId());
            }
        }
        if (cast.isEmpty()) {
            throw new ToolException("no " + spell.getName() + " was cast: " + refused);
        }
        Point at = w.read(() -> w.tileOf(new EntityId((Long) cast.get(0))));
        if (at != null) {
            lookAt(w, at);
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("spell", spell.getName());
        result.put("cast", cast);
        result.put("refused", refused);
        result.put("mana", w.read(() -> w.mana(LevelWorld.KEEPER)));
        return result;
    }

    static String normalized(String name) {
        return name.replaceAll("[ _-]", "").toLowerCase(java.util.Locale.ROOT);
    }

    private Object placeDoor(ToolArgs args) {
        WorldSource w = acting();
        String wanted = args.string("door");
        List<Door> doors = w.read(() -> w.level().getDoors());
        Door door = doors.stream().filter(d -> normalized(d.getName()).equals(normalized(wanted))).findFirst()
                .orElseThrow(() -> new ToolException("unknown door '" + wanted + "', the doors of this level are "
                + doors.stream().map(Door::getName).toList()));
        Point p = seenTile(w, args, "x", "y");
        String failure = act(() -> w.placeDoor(door.getDoorId(), p.x, p.y));
        if (failure != null) {
            throw new ToolException(failure);
        }
        lookAt(w, p);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("door", door.getName());
        result.put("tile", List.of(p.x, p.y));
        result.put("cost", door.getGoldCost());
        result.put("gold", gold(w));
        result.put("note", "a blueprint: the Workshop makes the door and the imps put it up when time runs");
        return result;
    }

    private Object placeTrap(ToolArgs args) {
        WorldSource w = acting();
        String wanted = args.string("trap");
        List<Trap> traps = w.read(() -> w.level().getTraps());
        Trap trap = traps.stream().filter(t -> normalized(t.getName()).equals(normalized(wanted))).findFirst()
                .orElseThrow(() -> new ToolException("unknown trap '" + wanted + "', the traps of this level are "
                + traps.stream().map(Trap::getName).toList()));
        Point p = seenTile(w, args, "x", "y");
        String failure = act(() -> w.placeTrap(trap.getTrapId(), p.x, p.y));
        if (failure != null) {
            throw new ToolException(failure);
        }
        lookAt(w, p);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("trap", trap.getName());
        result.put("tile", List.of(p.x, p.y));
        result.put("cost", trap.getGoldCost());
        result.put("gold", gold(w));
        result.put("note", "a blueprint: the Workshop makes the trap and the imps arm it when time runs");
        return result;
    }

    private Object lockDoor(ToolArgs args) {
        WorldSource w = acting();
        Point p = seenTile(w, args, "x", "y");
        boolean locked = args.bool("locked");
        KeeperActions.Lock lock = act(() -> w.lockDoor(p.x, p.y, locked));
        if (lock.refusal() != null) {
            throw new ToolException(lock.refusal());
        }
        if (lock.changed()) {
            lookAt(w, p);
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("door", lock.door());
        result.put("tile", List.of(p.x, p.y));
        result.put("locked", locked);
        result.put("changed", lock.changed());
        result.put("note", lock.changed() ? (locked ? "locked: nobody walks through, enemies have to break it" : "unlocked")
                : "nothing changed, the door was " + (locked ? "locked" : "unlocked") + " already");
        return result;
    }

    private Object openBox(ToolArgs args) {
        WorldSource w = acting();
        EntityId box;
        Point p;
        if (args.has("id")) {
            EntityId id = new EntityId(args.integer("id", 0, Long.MAX_VALUE));
            // One out of sight is not told apart from none
            p = w.read(() -> SpecialBoxes.name(w, id) == null || w.tileOf(id) == null || !Sight.of(w).tile(w.tileOf(id)) ? null : w.tileOf(id));
            if (p == null) {
                throw new ToolException("there is no special box with the id " + id.getId() + ", see boxes in level_status");
            }
            box = id;
        } else {
            Point tile = seenTile(w, args, "x", "y");
            p = tile;
            box = w.read(() -> SpecialBoxes.at(w, tile));
            if (box == null) {
                throw new ToolException("there is no special box on [" + p.x + ", " + p.y + "], see boxes in level_status");
            }
        }
        Map<String, Object> described = w.read(() -> SpecialBoxes.describe(w, box));
        String failure = act(() -> w.openBox(box));
        if (failure != null) {
            throw new ToolException("can't open the box " + described.get("special") + ": " + failure);
        }
        lookAt(w, p);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("opened", described.get("special"));
        result.put("does", described.get("does"));
        result.put("tile", described.get("tile"));
        return result;
    }

    private Object sell(ToolArgs args) {
        WorldSource w = acting();
        if (args.has("x2") != args.has("y2")) {
            throw new ToolException("give both 'x2' and 'y2', or neither for a single tile");
        }
        Point a = seenTile(w, args, "x1", "y1");
        Point b = args.has("x2") ? seenTile(w, args, "x2", "y2") : a;
        KeeperActions.Sale sale = act(() -> w.sell(a.x, a.y, b.x, b.y));
        if (sale.refusal() != null) {
            throw new ToolException(sale.refusal());
        }
        lookAtRectangle(w, a, b);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("sold", sale.kind());
        result.put("tiles", sale.tiles());
        result.put("rectangle", List.of(Math.min(a.x, b.x), Math.min(a.y, b.y), Math.max(a.x, b.x), Math.max(a.y, b.y)));
        result.put("gold", gold(w));
        result.put("note", "room".equals(sale.kind()) ? "the imps sell the room tiles when time runs, and the money comes with it"
                : "sold at once, the money goes to the treasury");
        return result;
    }

    private Object slap(ToolArgs args) {
        WorldSource w = acting();
        EntityId id = creature(w, args);
        String failure = act(() -> w.slap(id));
        if (failure != null) {
            throw new ToolException(failure);
        }
        Point at = w.read(() -> w.tileOf(id));
        if (at != null) {
            lookAt(w, at);
        }
        return w.read(() -> gone(w, id) ? Map.of("id", id.getId(), "gone", "it did not survive the slap")
                : LevelReadTools.creatureInfo(w, id));
    }

    /** With the automatic camera on, looks at the target of an action that went through */
    static void lookAt(WorldSource w, Point tile) {
        CameraControl camera = w.camera();
        if (camera != null && camera.auto()) {
            camera.show(tile);
        }
    }

    private static void lookAtRectangle(WorldSource w, Point a, Point b) {
        lookAt(w, new Point((a.x + b.x) / 2, (a.y + b.y) / 2));
    }

    private Object camera(ToolArgs args) {
        boolean tile = args.has("x") || args.has("y");
        boolean shift = args.has("dx") || args.has("dy");
        boolean follow = args.given("follow");
        boolean zoom = args.has("zoom");
        boolean height = args.has("height");
        boolean view = args.has("view");
        boolean lens = zoom || height || view;
        boolean read = !tile && !shift && !follow && !args.has("auto") && !lens;
        if (shift && (tile || follow)) {
            throw new ToolException("'dx' and 'dy' move from where the camera looks: give them without 'x', 'y' and 'follow'");
        }
        int dx = args.has("dx") ? (int) args.integer("dx", -MAX_SHIFT, MAX_SHIFT) : 0;
        int dy = args.has("dy") ? (int) args.integer("dy", -MAX_SHIFT, MAX_SHIFT) : 0;
        if (zoom && height) {
            throw new ToolException("give 'zoom' or 'height', not both");
        }
        int steps = zoom ? (int) args.integer("zoom", -100, 100) : 0;
        float fixedHeight = height ? (float) args.number("height", 0.01, 1000) : 0f;
        String viewName = null;
        if (view) {
            viewName = args.string("view").toUpperCase(java.util.Locale.ROOT);
            if (!List.of("GAME", "OVERHEAD", "FAR").contains(viewName)) {
                throw new ToolException("'view' must be GAME, OVERHEAD or FAR, was '" + args.string("view") + "'");
            }
        }
        if (tile && !(args.has("x") && args.has("y"))) {
            throw new ToolException("give both 'x' and 'y'");
        }
        if (tile && follow) {
            throw new ToolException("give a tile ('x' and 'y') or 'follow', not both");
        }
        boolean auto = args.has("auto") && args.bool("auto");
        WorldSource w = source.get();
        CameraControl camera = w.camera();
        if (camera == null) {
            throw new ToolException("there is no camera: the headless world has none, level_camera works in the game that is shown (runWithMcp)");
        }
        if (read) {
            return cameraState(camera);
        }
        Point target = tile ? LevelReadTools.tile(w, args, "x", "y") : null;
        EntityId followed = follow && args.has("follow") ? creature(w, args, "follow") : null;
        boolean cutscene = lens && camera.state().cutscene();
        if (lens && !cutscene) {
            if (view) {
                camera.view(viewName);
            }
            if (zoom) {
                camera.zoom(steps);
            } else if (height) {
                camera.height(fixedHeight);
            }
        }
        if (args.has("auto")) {
            camera.auto(auto);
        }
        EntityId ended = shift ? camera.following() : null;
        if (shift) {
            Point centre = camera.state().tile();
            target = new Point(Math.clamp(centre.x + dx, 0, w.width() - 1), Math.clamp(centre.y + dy, 0, w.height() - 1));
        }
        if (target != null) {
            camera.lookAt(target);
        } else if (follow) {
            camera.follow(followed);
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("auto", camera.auto());
        EntityId current = camera.following();
        result.put("following", current == null ? null : current.getId());
        if (target != null) {
            result.put("lookingAt", List.of(target.x, target.y));
        }
        if (ended != null) {
            result.put("endedFollow", ended.getId());
        }
        putAutoPause(camera, result);
        if (lens) {
            CameraControl.State state = camera.state();
            result.put("height", Math.round(state.height() * 100) / 100.0);
            result.put("view", state.view());
            result.put("applied", !cutscene);
            if (cutscene) {
                result.put("note", "a camera path plays (cutscene): zoom, height and view do nothing until it ends");
            }
        }
        return result;
    }

    /** How long the automatic camera still waits because somebody moved the camera, only if it does */
    private static void putAutoPause(CameraControl camera, Map<String, Object> into) {
        double paused = camera.autoPause();
        if (camera.auto() && paused > 0) {
            into.put("autoPausedSeconds", Math.round(paused * 10) / 10.0);
        }
    }

    /** The camera as the render thread reports it, plus the mode that the tools set (free, follow, auto) */
    private static Map<String, Object> cameraState(CameraControl camera) {
        CameraControl.State state = camera.state();
        EntityId followed = camera.following();
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("tile", List.of(state.tile().x, state.tile().y));
        result.put("lookX", Math.round(state.lookX() * 100) / 100.0);
        result.put("lookY", Math.round(state.lookZ() * 100) / 100.0);
        result.put("height", Math.round(state.height() * 100) / 100.0);
        result.put("view", state.view());
        result.put("mode", followed != null ? "follow" : camera.auto() ? "auto" : "free");
        result.put("following", followed == null ? null : followed.getId());
        result.put("auto", camera.auto());
        result.put("cutscene", state.cutscene());
        putAutoPause(camera, result);
        return result;
    }

    Object waitFor(ToolArgs args) {
        if (args.has("ticks") && args.has("seconds")) {
            throw new ToolException("give either 'ticks' or 'seconds', not both");
        }
        if (!args.has("ticks") && !args.has("seconds")) {
            throw new ToolException("give how long to wait: 'ticks' or 'seconds'");
        }
        WorldSource w = acting();
        long ticks;
        if (args.has("seconds")) {
            ticks = Math.max(1, Math.round(args.number("seconds", 0, Double.MAX_VALUE) * w.level().getGameLevel().getTicksPerSec()));
        } else {
            ticks = args.integer("ticks", 1, Long.MAX_VALUE);
        }
        boolean capped = ticks > WorldTools.MAX_STEP_TICKS;
        ticks = Math.min(ticks, WorldTools.MAX_STEP_TICKS);
        long timeout = args.integer("timeoutSeconds", 1, MAX_TIMEOUT_SECONDS, DEFAULT_TIMEOUT_SECONDS) * 1000;
        long lastEvent = w.lastEvent();
        Set<String> kinds = args.has("untilEvent") ? LevelReadTools.eventKinds(args.string("untilEvent")) : null;
        RoomWait buildable = buildable(w, args);
        List<Object> nearHeart = new ArrayList<>();
        BooleanSupplier other = any(condition(w, args, kinds, lastEvent), enemyNearHeart(w, args, nearHeart));
        boolean waitForGold = !args.has("waitForGold") || args.bool("waitForGold");
        boolean[] hopeless = {false};
        BooleanSupplier until = buildable == null ? other : () -> {
            if (other.getAsBoolean()) {
                return true;
            }
            RoomWait.State state = buildable.check();
            hopeless[0] = state.hopeless();
            return state.hopeless() || state.holds(waitForGold);
        };
        boolean wake = !args.has("wakeOnAttack") || args.bool("wakeOnAttack");
        Vigil vigil = wake && w instanceof Vigil.Watched watched ? watched.vigil() : null;
        Map<?, ?>[] alarm = {null};
        BooleanSupplier attacked = () -> {
            if (alarm[0] == null && vigil != null) {
                alarm[0] = vigil.check();
            }
            return alarm[0] != null;
        };
        interrupt.clear();
        boolean[] interrupted = {false};
        BooleanSupplier watch = interrupt.watcher(interrupted);
        WorldSource.Advanced advanced = w.advance(ticks, () -> watch.getAsBoolean() | attacked.getAsBoolean() | until.getAsBoolean(), timeout);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("ticks", advanced.ticks());
        if (interrupted[0]) {
            result.put("interrupted", true);
        }
        if (capped) {
            result.put("capped", true);
        }
        String reason = hopeless[0] && advanced.reason().equals(WorldSource.Advanced.CONDITION) && !interrupted[0]
                ? "impossible" : advanced.reason();
        result.put("reason", alarm[0] == null ? reason : "attack");
        if (alarm[0] != null) {
            result.put("attack", alarm[0]);
        }
        if (!nearHeart.isEmpty()) {
            result.put("enemiesNearHeart", nearHeart);
        }
        result.put("time", w.read(w::time));
        if (buildable != null) {
            result.put("buildable", w.read(buildable::report));
        }
        List<LevelWorld.Event> events = w.read(() -> w.events(lastEvent, null));
        result.put("newEvents", events.size());
        result.put("events", events.stream().limit(LevelReadTools.MAX_STEP_EVENTS).map(LevelReadTools::describe).toList());
        Map<String, String> errors = w.read(w::errors);
        if (!errors.isEmpty()) {
            result.put("errors", errors);
        }
        return result;
    }

    /** The condition untilBuildable, {@code null} without it. A tool error if it can never hold */
    private static RoomWait buildable(WorldSource w, ToolArgs args) {
        boolean untagged = args.has("untilUntagged") && args.bool("untilUntagged");
        if (!args.has("untilBuildable")) {
            if (args.has("waitForGold")) {
                throw new ToolException("'waitForGold' belongs to 'untilBuildable' (a room type, with x1, y1, x2, y2)");
            }
            if (!untagged && (args.has("x1") || args.has("y1") || args.has("x2") || args.has("y2"))) {
                throw new ToolException("x1, y1, x2, y2 are the rectangle of 'untilBuildable' or 'untilUntagged', give one of them or leave the rectangle out");
            }
            return null;
        }
        if (untagged) {
            throw new ToolException("give 'untilBuildable' or 'untilUntagged', not both: they share the rectangle x1, y1, x2, y2 and a dug tile is not yet a claimed one");
        }
        Room room = room(w, args.string("untilBuildable"));
        if (!(args.has("x1") && args.has("y1") && args.has("x2") && args.has("y2"))) {
            throw new ToolException("'untilBuildable' needs the rectangle of the room: x1, y1, x2 and y2");
        }
        RoomWait wait = new RoomWait(w, room, LevelReadTools.tile(w, args, "x1", "y1"), LevelReadTools.tile(w, args, "x2", "y2"),
                !args.has("waitForGold") || args.bool("waitForGold"));
        String refusal = w.read(() -> {
            RoomWait.State state = wait.check();
            return state.hopeless() ? wait.refusal(state) : null;
        });
        if (refusal != null) {
            throw new ToolException(refusal);
        }
        return wait;
    }

    private static BooleanSupplier any(BooleanSupplier a, BooleanSupplier b) {
        return () -> a.getAsBoolean() | b.getAsBoolean();
    }

    /**
     * The condition untilEnemyNearHeart, never holds without it. {@code found} gets the enemies when it holds. A tool
     * error without a Dungeon Heart. To be read inside the source's read, like the other conditions
     */
    private static BooleanSupplier enemyNearHeart(WorldSource w, ToolArgs args, List<Object> found) {
        if (!args.declares("untilEnemyNearHeart")) {
            return () -> false;
        }
        if (!args.has("untilEnemyNearHeart") || !args.bool("untilEnemyNearHeart")) {
            if (args.has("heartDistance")) {
                throw new ToolException("'heartDistance' belongs to 'untilEnemyNearHeart': true");
            }
            return () -> false;
        }
        int distance = (int) args.integer("heartDistance", 1, MAX_HEART_DISTANCE, DEFAULT_HEART_DISTANCE);
        Vigil vigil = w instanceof Vigil.Watched watched ? watched.vigil() : new Vigil(w);
        Point heart = w.read(() -> {
            EntityId id = Attacks.heartOf(w, LevelWorld.KEEPER);
            return id == null ? null : w.tileOf(id);
        });
        if (heart == null) {
            throw new ToolException("there is no Dungeon Heart to watch");
        }
        return () -> {
            found.clear();
            found.addAll(LevelSummary.enemiesWithin(w, vigil, heart, distance));
            return !found.isEmpty();
        };
    }

    /** The conditions the call asked for, any of them ends the wait, none never does. Read inside the source's read */
    private static BooleanSupplier condition(WorldSource w, ToolArgs args, Set<String> kinds, long lastEvent) {
        Long gold = args.has("untilGold") ? args.integer("untilGold", 0, Integer.MAX_VALUE) : null;
        int[] rectangle = null;
        if (args.has("untilUntagged") && args.bool("untilUntagged")) {
            Point a = LevelReadTools.tile(w, args, "x1", "y1");
            Point b = LevelReadTools.tile(w, args, "x2", "y2");
            rectangle = new int[]{Math.min(a.x, b.x), Math.min(a.y, b.y), Math.max(a.x, b.x), Math.max(a.y, b.y)};
            int[] checked = rectangle;
            if (w.read(() -> untagged(w, checked))) {
                // Nothing to wait for: the rectangle was never tagged (rock, or no tag_tiles yet), it is not "dug"
                throw new ToolException("nothing is tagged in the rectangle, so there is nothing to wait for: tag it with level_tag_tiles first");
            }
        }
        int[] area = rectangle;
        return () -> (kinds != null && !w.events(lastEvent, kinds).isEmpty())
                || (gold != null && w.gold(LevelWorld.KEEPER) >= gold)
                || (area != null && untagged(w, area));
    }

    private static boolean untagged(WorldSource w, int[] area) {
        return KeeperActions.countTagged(w, area[0], area[1], area[2], area[3]) == 0;
    }
}
