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
import java.util.List;
import java.util.Locale;
import toniarts.openkeeper.game.controller.LevelWorld;
import toniarts.openkeeper.game.controller.player.PlayerHandControl;
import toniarts.openkeeper.game.controller.room.IRoomController;
import toniarts.openkeeper.utils.Point;

/**
 * What the tools may tell the keeper. A server is started in one of three modes ({@value #MODE_PROPERTY}), no call
 * can change it:
 * <ul>
 * <li>{@code open}, the default: every tool tells everything, the map included;</li>
 * <li>{@code fog}: level_map, level_dig_path and the Portal advice leave out what the keeper has not explored
 * (the older switch {@value LevelMapTools#FOG_PROPERTY} is the same);</li>
 * <li>{@code test}: no tool tells more than a player sees on the screen. A tile counts as seen as in the game
 * ({@link Vigil#sees}): explored once, it shows what is on it. Of another player only what stands on a seen tile is
 * told, never its gold, mana, tasks or plans.</li>
 * </ul>
 * In test mode the tools that look behind the game (level_hash, level_errors, level_run and the set-up tools) are only
 * served to a referee, a server started with {@value #REFEREE_PROPERTY}.
 * <p>
 * One instance answers for one game, made inside {@link WorldSource#read}.
 */
final class Sight {

    /** How much the tools tell */
    enum Mode {
        OPEN, FOG, TEST
    }

    /** Set when the server starts: open (default), fog or test */
    static final String MODE_PROPERTY = "mcpWorld.mode";
    /** Set when the server starts: true serves the referee's tools in test mode as well */
    static final String REFEREE_PROPERTY = "mcpWorld.referee";
    /** The tools that look behind the game, in test mode only a referee has them */
    static final List<String> REFEREE_TOOLS = List.of("level_run", "level_errors", "level_hash");
    /** The word of an answer for something the keeper does not see */
    static final String UNSEEN = "unseen";

    private final WorldSource w;
    private final Vigil vigil;
    private final boolean testMode;

    private Sight(WorldSource w, Vigil vigil, boolean testMode) {
        this.w = w;
        this.vigil = vigil;
        this.testMode = testMode;
    }

    /** The mode the server was started in */
    static Mode mode() {
        return mode(System.getProperty(MODE_PROPERTY), System.getProperty(LevelMapTools.FOG_PROPERTY));
    }

    /**
     * @param mode the value of {@value #MODE_PROPERTY}, may be {@code null}
     * @param fog the value of the older fog switch, may be {@code null}
     * @return the mode: an unknown word is open, the fog switch counts when no mode is given
     */
    static Mode mode(String mode, String fog) {
        if (mode != null && !mode.isBlank()) {
            return switch (mode.trim().toLowerCase(Locale.ROOT)) {
                case "test" ->
                    Mode.TEST;
                case "fog" ->
                    Mode.FOG;
                default ->
                    Mode.OPEN;
            };
        }
        return LevelMapTools.fogFromStart(fog) ? Mode.FOG : Mode.OPEN;
    }

    /** Whether the tools tell no more than a player sees */
    static boolean testMode() {
        return mode() == Mode.TEST;
    }

    /** Whether the map tools leave out what is not explored: in fog and in test mode */
    static boolean fog() {
        return mode() != Mode.OPEN;
    }

    /**
     * With the referee's switch on, a call that has this argument set to {@code true} costs no game time. A harness
     * that sits between the player and the server must not pass it on from the player
     */
    static final String REFEREE_ARGUMENT = "_referee";

    /** Whether this server serves a referee, who may look behind the game in test mode too */
    static boolean referee() {
        return Boolean.getBoolean(REFEREE_PROPERTY);
    }

    /** Whether the server serves the tool: in test mode the referee's tools are left to a referee */
    static boolean serves(String tool) {
        return !testMode() || referee() || !(REFEREE_TOOLS.contains(tool) || tool.startsWith("setup_"));
    }

    /** The sight of the keeper in a game, in the mode of the server */
    static Sight of(WorldSource w) {
        return new Sight(w, vigil(w), testMode());
    }

    /** The sight of a referee, who is told everything in every mode: for level_hash and the other tools behind the game */
    static Sight all(WorldSource w) {
        return new Sight(w, null, false);
    }

    /** The eyes of the keeper in a game */
    static Vigil vigil(WorldSource w) {
        return w instanceof Vigil.Watched watched ? watched.vigil() : new Vigil(w);
    }

    /** Whether something is held back at all: test mode */
    boolean limited() {
        return testMode;
    }

    /** Whether a tile may be told */
    boolean tile(Point p) {
        return !testMode || vigil.sees(p);
    }

    /** Whether the keeper has tagged a tile that it does not see */
    boolean taggedBlind(Point p) {
        return vigil.taggedBlind(p);
    }

    /** The eyes of the keeper */
    Vigil vigil() {
        return vigil;
    }

    /** Whether the things of a player may be told that are not on the map: its gold, mana, tasks, research */
    boolean player(short id) {
        return !testMode || id == LevelWorld.KEEPER;
    }

    /**
     * Whether an entity may be told: the keeper's own, what is in the keeper's hand, and what is on a tile the keeper
     * sees
     */
    boolean entity(EntityId id) {
        if (!testMode || w.ownerOf(id) == LevelWorld.KEEPER) {
            return true;
        }
        if (w.inHand(id)) {
            PlayerHandControl hand = w.game().getPlayerController(LevelWorld.KEEPER).getHandControl();
            for (int i = 0; i < hand.getCount(); i++) {
                if (id.equals(hand.peek(i))) {
                    return true;
                }
            }
            return false;
        }
        Point tile = w.tileOf(id);
        return tile != null && vigil.sees(tile);
    }

    /** Whether a room may be told: the keeper's own, or one with a tile the keeper sees */
    boolean room(IRoomController room) {
        return !testMode || room.getRoomInstance().getOwnerId() == LevelWorld.KEEPER
                || room.getRoomInstance().getCoordinates().stream().anyMatch(vigil::sees);
    }

    /** The tiles of a room that may be told: all of the keeper's own, of another only the seen ones */
    List<Point> tiles(IRoomController room) {
        List<Point> tiles = room.getRoomInstance().getCoordinates();
        if (!testMode || room.getRoomInstance().getOwnerId() == LevelWorld.KEEPER) {
            return tiles;
        }
        return tiles.stream().filter(vigil::sees).toList();
    }

}
