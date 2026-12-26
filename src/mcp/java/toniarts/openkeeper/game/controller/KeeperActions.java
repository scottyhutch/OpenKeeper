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
import com.simsilica.es.EntityData;
import com.simsilica.es.EntityId;
import java.util.List;
import java.util.function.Predicate;
import java.util.stream.Stream;
import toniarts.openkeeper.game.component.CallToArms;
import toniarts.openkeeper.game.component.CreatureComponent;
import toniarts.openkeeper.game.component.CreatureImprisoned;
import toniarts.openkeeper.game.component.CreatureTortured;
import toniarts.openkeeper.game.component.DoorComponent;
import toniarts.openkeeper.game.component.Gold;
import toniarts.openkeeper.game.component.Health;
import toniarts.openkeeper.game.component.InHand;
import toniarts.openkeeper.game.component.Interaction;
import toniarts.openkeeper.game.component.KeeperSpellCast;
import toniarts.openkeeper.game.component.ObjectComponent;
import toniarts.openkeeper.game.component.Owner;
import toniarts.openkeeper.game.component.Position;
import toniarts.openkeeper.game.component.Slapped;
import toniarts.openkeeper.game.component.Stored;
import toniarts.openkeeper.game.component.TaskComponent;
import toniarts.openkeeper.game.component.TrapComponent;
import toniarts.openkeeper.game.component.Unconscious;
import toniarts.openkeeper.game.controller.player.PlayerHandControl;
import toniarts.openkeeper.game.controller.player.PlayerRoomControl;
import toniarts.openkeeper.game.controller.room.IRoomController;
import toniarts.openkeeper.game.controller.room.TempleController;
import toniarts.openkeeper.game.controller.room.ThreeByThreeController;
import toniarts.openkeeper.game.controller.room.TortureChamberController;
import toniarts.openkeeper.game.data.Keeper;
import toniarts.openkeeper.game.data.ResearchableEntity;
import toniarts.openkeeper.game.map.IMapTileInformation;
import toniarts.openkeeper.game.task.TaskType;
import toniarts.openkeeper.mcp.Rejections;
import toniarts.openkeeper.mcp.WorldSource;
import toniarts.openkeeper.tools.convert.map.Door;
import toniarts.openkeeper.tools.convert.map.GameObject;
import toniarts.openkeeper.tools.convert.map.KeeperSpell;
import toniarts.openkeeper.tools.convert.map.Room;
import toniarts.openkeeper.tools.convert.map.Trap;
import toniarts.openkeeper.tools.convert.map.Variable;
import toniarts.openkeeper.utils.Point;
import toniarts.openkeeper.utils.WorldUtils;

/**
 * The keeper's actions on a game, the same for the headless {@link LevelWorld} and the running game: tag tiles
 * for digging, build a room, pick a creature up, drop it and slap it. Each action is checked on the game the way the
 * rules of the game (and the client of a player) check it, then sent through {@link Clicks}, which is the path a click
 * of the player takes to the server, and then the result is read from the game.
 * <p>
 * The keeper is always {@value LevelWorld#KEEPER}. The checks and the reading of the result run inside
 * {@link WorldSource#read}; the action itself is sent between them, and {@link #settle} runs after it, outside of
 * the read, to let the game process what was sent.
 */
public final class KeeperActions {

    /**
     * What a click of the keeper sends to the server, the actions of the {@code GameSession} of a client without
     * the player (which is the keeper)
     */
    public interface Clicks {

        void selectTiles(Vector2f start, Vector2f end, boolean select);

        void build(Vector2f start, Vector2f end, short roomId);

        void pickUp(EntityId entity);

        void drop(EntityId entity, Point tile, Vector2f coordinates);

        /** Drops a thing of the hand on a creature */
        void dropOn(EntityId entity, Point tile, Vector2f coordinates, EntityId target);

        /** Takes gold from the keeper's treasury into the hand */
        void getGold(int amount);

        /** Casts a spell on a tile, the cursor at {@code position}, on a creature if {@code target} is not {@code null} */
        void castSpell(short keeperSpellId, EntityId target, Point tile, Vector2f position);

        /** Takes the Call to Arms of the keeper down */
        void cancelCallToArms();

        /** Slaps a creature (the hand interacts with it) */
        void slap(EntityId entity);

        /** The hand clicks a thing of the keeper, which locks or unlocks a door */
        void interact(EntityId entity);

        /** Places a door blueprint */
        void placeDoor(short doorId, Point tile);

        /** Places a trap blueprint */
        void placeTrap(short trapId, Point tile);

        /** Sells a rectangle (ordered corners) */
        void sell(Vector2f start, Vector2f end);
    }

    /** The id of the Call to Arms spell, in every level */
    public static final short CALL_TO_ARMS_SPELL_ID = 3;

    /**
     * The Call to Arms banner of the keeper, as it stands in the game
     *
     * @param tile the tile it stands on, {@code null} while the keeper carries it
     * @param calls how many times it has called the creatures
     */
    public record Banner(Point tile, int calls) {
    }

    /** How far from a refused tile the drop looks for a tile where it works */
    private static final int DROP_SEARCH_RADIUS = 4;
    /** What stands under the wheels on the wall of a Torture Chamber */
    private static final short TORTURE_COALS_OBJECT_ID = 62;
    private static final short TORTURE_WATER_OBJECT_ID = 63;

    /** The same if the tile would take the creature for good: the pool of a large Temple reaches further */
    private static final int LOSS_SEARCH_RADIUS = 16;

    /** Where a dropped creature is gone for good */
    public enum Loss {
        PORTAL, TEMPLE
    }

    /**
     * What {@link #dismiss} did
     *
     * @param refusal why the creature was not dismissed, {@code null} if it was
     * @param tile where it was dropped
     */
    public record Dismissal(String refusal, Point tile) {
    }

    private final WorldSource source;
    private final Clicks clicks;
    private final Runnable settle;

    /**
     * @param source the game
     * @param clicks the path an action takes to the server
     * @param settle returns when the game has processed what was sent, never called inside a read
     */
    public KeeperActions(WorldSource source, Clicks clicks, Runnable settle) {
        this.source = source;
        this.clicks = clicks;
        this.settle = settle;
    }

    private GameWorldController world() {
        return (GameWorldController) source.game().getGameWorldController();
    }

    /**
     * Whether something stands on a tile that a room can't be built on: the check of the game's own room building.
     * Ask it inside {@link WorldSource#read}
     */
    public static java.util.function.Predicate<Point> constructionBlocked(WorldSource source) {
        return ((GameWorldController) source.game().getGameWorldController())::isConstructionBlocked;
    }

    /**
     * The room types the keeper can build now, as the room tab of a player offers them: buildable, available and
     * researched. A type that is still to be researched is not among them. Ask it inside {@link WorldSource#read}
     */
    public static List<Room> availableRooms(WorldSource source) {
        PlayerRoomControl rooms = source.game().getPlayerController(LevelWorld.KEEPER).getRoomControl();
        return rooms.getTypesAvailable().stream()
                .filter(room -> room.getFlags().contains(Room.RoomFlag.BUILDABLE) && rooms.getTypes().get(room).isDiscovered())
                .toList();
    }

    /**
     * Tags or untags a rectangle of tiles for digging
     *
     * @return the number of tiles of the rectangle that are tagged afterwards
     */
    public int tagTiles(int x1, int y1, int x2, int y2, boolean tag) {
        // selectTiles only loops from the start to the end, so the corners are put in order
        int minX = Math.min(x1, x2);
        int maxX = Math.max(x1, x2);
        int minY = Math.min(y1, y2);
        int maxY = Math.max(y1, y2);
        clicks.selectTiles(new Vector2f(minX, minY), new Vector2f(maxX, maxY), tag);
        settle.run();
        return source.read(() -> countTagged(source, minX, minY, maxX, maxY));
    }

    /** The number of tiles of a rectangle (ordered corners) that the keeper has tagged */
    public static int countTagged(WorldSource source, int minX, int minY, int maxX, int maxY) {
        int count = 0;
        for (int y = minY; y <= maxY; y++) {
            for (int x = minX; x <= maxX; x++) {
                IMapTileInformation tile = source.map().getMapData().getTile(new Point(x, y));
                if (tile != null && tile.isSelected(LevelWorld.KEEPER)) {
                    count++;
                }
            }
        }
        return count;
    }

    /**
     * Builds a room like the keeper does: validated, and paid tile by tile when the game builds it
     *
     * @return what the game's validator says: why the room can't be built there, or the tiles that were ordered
     */
    public RoomPlacementValidator.Result buildRoom(short roomId, int x1, int y1, int x2, int y2) {
        Vector2f start = new Vector2f(x1, y1);
        Vector2f end = new Vector2f(x2, y2);
        RoomPlacementValidator.Result placement = source.read(() -> RoomPlacementValidator.validate(source.level(), source.map(),
                world()::isConstructionBlocked, start, end, LevelWorld.KEEPER, roomId,
                source.gold(LevelWorld.KEEPER)));
        if (placement.isValid()) {
            clicks.build(start, end, roomId);
            settle.run();
        }
        return placement;
    }

    /**
     * Picks a creature of the keeper, or a prisoner it holds, up with its hand
     *
     * @return why it can't be picked up, {@code null} if it is in the hand now
     */
    public String pickUp(EntityId creature) {
        String refusal = source.read(() -> {
            EntityData data = source.entityData();
            if (data.getComponent(creature, CreatureComponent.class) == null) {
                return "no such creature";
            }
            Owner owner = data.getComponent(creature, Owner.class);
            // The rule of the game: who controls the creature counts, which is the keeper for a prisoner it holds
            if (!EntityPickupValidator.isValidOwner(null, owner, LevelWorld.KEEPER, GameWorldController.isTool(creature, data))) {
                return "only the keeper's own creatures can be picked up, or a prisoner it holds";
            }
            if (data.getComponent(creature, InHand.class) != null) {
                return "the creature is in the hand already";
            }
            return null;
        });
        if (refusal != null) {
            return refusal;
        }
        clicks.pickUp(creature);
        settle.run();
        return source.read(() -> source.inHand(creature) ? null
                : "the keeper can't pick the creature up (busy, incapacitated or not on its own land)");
    }

    /**
     * Drops a creature from the hand on a tile, by the rules of the hand
     *
     * @return why it can't be dropped, {@code null} if it was
     */
    public String drop(EntityId creature, int x, int y) {
        Point tile = new Point(x, y);
        String refusal = source.read(() -> {
            CreatureComponent component = source.entityData().getComponent(creature, CreatureComponent.class);
            if (component == null || !source.inHand(creature)) {
                return Rejections.dropNotOnTop(null);
            }
            EntityId top = source.game().getPlayerController(LevelWorld.KEEPER).getHandControl().peek();
            if (top != null && !top.equals(creature)) {
                return Rejections.dropNotOnTop(top.getId());
            }
            IMapTileInformation mapTile = source.map().getMapData().getTile(tile);
            if (mapTile == null) {
                return "the tile is outside the map";
            }
            DropSpot spot = dropSpot(source, creature, tile);
            return spot.refusal() == null || spot.tile() == null ? spot.refusal()
                    : Rejections.withNearby(spot.refusal(), spot.tile().x, spot.tile().y);
        });
        if (refusal != null) {
            return refusal;
        }
        clicks.drop(creature, tile, WorldUtils.pointToVector2f(tile));
        settle.run();
        return source.read(() -> source.inHand(creature) ? "the drop was refused by the game, the creature is still in the hand" : null);
    }

    /**
     * Where a creature lands that is dropped on a tile
     *
     * @param tile the tile itself, or the nearest one that takes the creature when it does not; {@code null} if none near does
     * @param refusal why the tile itself does not take it, {@code null} if it does
     */
    public record DropSpot(Point tile, String refusal) {
    }

    /**
     * Where a creature would land, whether it is in the hand already or not, so that it can be asked before it is
     * picked up. To be read inside {@link WorldSource#read}
     *
     * @param source the game
     * @param creature the creature
     * @param tile the tile it is dropped on, a tile of the map
     * @return where it lands and why not on the tile
     */
    public static DropSpot dropSpot(WorldSource source, EntityId creature, Point tile) {
        String reason = dropRefusal(source, creature, source.map().getMapData().getTile(tile));
        if (reason == null) {
            return new DropSpot(tile, null);
        }
        Point near = nearestDropTile(source, creature, tile, DROP_SEARCH_RADIUS);
        if (near == null && Rejections.isDropLoss(reason)) {
            near = nearestDropTile(source, creature, tile, LOSS_SEARCH_RADIUS);
        }
        if (near == null && prisonersChamber(source, creature, tile) != null) {
            reason += ". No device in this Torture Chamber is free";
        }
        return new DropSpot(near, reason);
    }

    /**
     * Where a creature dropped on the tile is gone for good, {@code null} if the game keeps it. The rooms are asked
     * the same way the game's own drop asks them. To be read inside {@link WorldSource#read}
     */
    public static Loss loss(WorldSource source, EntityId creature, Point tile) {
        CreatureComponent component = source.entityData().getComponent(creature, CreatureComponent.class);
        Owner owner = source.entityData().getComponent(creature, Owner.class);
        if (component == null || owner == null) {
            return null;
        }
        IRoomController room = source.map().getRoomControllerByCoordinates(tile);
        if (room instanceof TempleController temple && temple.isSacrificePool(tile)) {
            return Loss.TEMPLE;
        }
        boolean imp = component.creatureId == source.level().getImp().getCreatureId();
        if (room instanceof ThreeByThreeController portal && portal.isLeavingDungeon(tile, owner.ownerId, imp)) {
            return Loss.PORTAL;
        }
        return null;
    }

    /**
     * Drops a creature where it is gone for good, on purpose: on the middle of an own Portal it leaves the dungeon, in
     * the pool of an own Temple it is sacrificed. The creature is picked up unless it is on top of the hand. Everything
     * is checked before it is picked up
     */
    public Dismissal dismiss(EntityId creature, Loss where) {
        Point[] at = new Point[1];
        Point[] from = new Point[1];
        boolean[] held = new boolean[1];
        String refusal = source.read(() -> {
            EntityData data = source.entityData();
            CreatureComponent component = data.getComponent(creature, CreatureComponent.class);
            if (component == null) {
                return "no such creature";
            }
            Owner owner = data.getComponent(creature, Owner.class);
            if (!EntityPickupValidator.isValidOwner(null, owner, LevelWorld.KEEPER, GameWorldController.isTool(creature, data))) {
                return "only your own creatures (in a Temple also prisoners you hold) can be dismissed";
            }
            if (where == Loss.PORTAL && owner.ownerId != LevelWorld.KEEPER) {
                return "only your own creatures leave through your Portal, a prisoner does not";
            }
            if (where == Loss.PORTAL && component.creatureId == source.level().getImp().getCreatureId()) {
                return "an imp does not leave through the Portal, the hand can't drop it there";
            }
            held[0] = source.inHand(creature);
            if (held[0]) {
                EntityId top = hand().peek();
                if (top != null && !top.equals(creature)) {
                    return Rejections.dropNotOnTop(top.getId());
                }
            } else if (hand().isFull()) {
                return "the hand is full, empty it with level_drop_all";
            }
            from[0] = held[0] ? null : source.tileOf(creature);
            at[0] = lossTile(creature, where, from[0]);
            if (at[0] == null) {
                return where == Loss.PORTAL
                        ? "you have no Portal whose middle the hand can drop it on"
                        : "you have no Temple with a sacrifice pool (a tile with Temple on all 8 sides) the hand can drop it in";
            }
            return null;
        });
        if (refusal != null) {
            return new Dismissal(refusal, null);
        }
        if (!held[0]) {
            String failure = pickUp(creature);
            if (failure != null) {
                return new Dismissal(failure, null);
            }
        }
        clicks.drop(creature, at[0], WorldUtils.pointToVector2f(at[0]));
        settle.run();
        if (!source.read(() -> source.inHand(creature))) {
            return new Dismissal(null, at[0]);
        }
        if (from[0] != null && source.read(() -> loss(source, creature, from[0]) == null)) {
            clicks.drop(creature, from[0], WorldUtils.pointToVector2f(from[0]));
            settle.run();
        }
        return new Dismissal("the game did not take the drop, the creature is "
                + (source.read(() -> source.inHand(creature)) ? "still in the hand" : "back where it was"), null);
    }

    /** The tile of the keeper's own Portal or Temple that takes the creature, the nearest to {@code near} */
    private Point lossTile(EntityId creature, Loss where, Point near) {
        Point best = null;
        int bestDistance = Integer.MAX_VALUE;
        for (int y = 0; y < source.height(); y++) {
            for (int x = 0; x < source.width(); x++) {
                Point tile = new Point(x, y);
                int distance = near == null ? 0 : (x - near.x) * (x - near.x) + (y - near.y) * (y - near.y);
                if (distance >= bestDistance || loss(source, creature, tile) != where
                        || source.map().getRoomControllerByCoordinates(tile).getRoomInstance().getOwnerId() != LevelWorld.KEEPER
                        || handRefusal(source, source.entityData().getComponent(creature, Interaction.class), creature,
                                source.map().getMapData().getTile(tile)) != null) {
                    continue;
                }
                best = tile;
                bestDistance = distance;
            }
        }
        return best;
    }

    // ---------------------------------------------------------------- gold and chickens from the hand
    /**
     * Takes gold into the hand and drops it on a creature of the keeper, which pays it, or on a tile. Everything is
     * checked before the gold is taken. Gold that is on top of the hand already is dropped if {@code amount} is 0
     *
     * @param target the creature to pay, {@code null} to drop on {@code at}
     * @param at the tile, {@code null} with a target
     * @param amount the gold to take from the treasury
     * @return why it can't be done, {@code null} if it was
     */
    public String dropGold(EntityId target, Point at, int amount) {
        String refusal = source.read(() -> goldRefusal(target, at, amount));
        if (refusal != null) {
            return refusal;
        }
        EntityId gold = source.read(() -> amount == 0 ? heldGold() : null);
        if (gold == null) {
            EntityId before = source.read(() -> hand().peek());
            clicks.getGold(amount);
            settle.run();
            gold = source.read(() -> {
                EntityId top = hand().peek();
                return top == null || top.equals(before) ? null : top;
            });
            if (gold == null) {
                return "the game did not give the gold into the hand";
            }
        }
        Point home = source.game().getLevelInfo().getPlayer(LevelWorld.KEEPER).getDungeonHeartLocation();
        return place(gold, target, at, home, "the gold went to your Dungeon Heart", "the gold is still in the hand");
    }

    /**
     * Takes a chicken of one of the keeper's Hatcheries (or the one on top of the hand) and drops it on a creature, which
     * eats it, or on a tile. Everything is checked before the chicken is taken
     *
     * @param target the creature to feed, {@code null} to drop on {@code at}
     * @param at the tile, {@code null} with a target
     * @return why it can't be done, {@code null} if it was
     */
    public String dropChicken(EntityId target, Point at) {
        EntityId[] found = new EntityId[1];
        Point[] from = new Point[1];
        String refusal = source.read(() -> {
            String reason = target == null ? null : feedRefusal(target);
            if (reason != null) {
                return reason;
            }
            Point tile = target == null ? at : source.tileOf(target);
            EntityId held = hand().peek();
            found[0] = held != null && isChicken(held) ? held : hatcheryChicken(tile);
            if (found[0] == null) {
                return "there is no chicken in a Hatchery of yours";
            }
            if (found[0] != held && hand().isFull()) {
                return "the hand is full, empty it with level_drop_all";
            }
            from[0] = found[0] == held ? null : source.tileOf(found[0]);
            return tileRefusal(source.entityData().getComponent(found[0], Interaction.class), found[0], tile, target != null);
        });
        if (refusal != null) {
            return refusal;
        }
        EntityId chicken = found[0];
        if (!source.read(() -> source.inHand(chicken))) {
            clicks.pickUp(chicken);
            settle.run();
            if (!source.read(() -> source.inHand(chicken))) {
                return "the keeper can't pick the chicken up";
            }
        }
        return place(chicken, target, at, from[0], "the chicken went back", "the chicken is still in the hand");
    }

    /**
     * Drops the thing on top of the hand on the creature (where it stands now) or the tile. If the game does not take
     * it there, it is put on {@code back}, so that nothing stays in the hand
     */
    private String place(EntityId thing, EntityId target, Point at, Point back, String returned, String stuck) {
        Point tile = target == null ? at : source.read(() -> source.tileOf(target));
        if (tile != null) {
            if (target == null) {
                clicks.drop(thing, tile, WorldUtils.pointToVector2f(tile));
            } else {
                clicks.dropOn(thing, tile, WorldUtils.pointToVector2f(tile), target);
            }
            settle.run();
            if (!source.read(() -> source.inHand(thing))) {
                return null;
            }
        }
        if (back != null) {
            clicks.drop(thing, back, WorldUtils.pointToVector2f(back));
            settle.run();
        }
        return "the game did not take the drop (the creature or the land changed meanwhile), "
                + (source.read(() -> source.inHand(thing)) ? stuck : returned);
    }

    private String goldRefusal(EntityId target, Point at, int amount) {
        EntityData data = source.entityData();
        Point tile = at;
        if (target != null) {
            CreatureComponent creature = data.getComponent(target, CreatureComponent.class);
            Owner owner = data.getComponent(target, Owner.class);
            if (creature == null || data.getComponent(target, Health.class) == null) {
                return "no such living creature";
            }
            if (owner == null || owner.ownerId != LevelWorld.KEEPER) {
                return "only your own creatures are paid";
            }
            if (creature.pay <= 0) {
                return "this creature takes no pay";
            }
            if (source.inHand(target)) {
                return "the creature is in the hand, put it down first";
            }
            tile = source.tileOf(target);
        }
        if (amount == 0) {
            if (heldGold() == null) {
                return "give 'amount': there is no gold on top of the hand";
            }
        } else {
            int most = (int) source.level().getVariables().get(Variable.MiscVariable.MiscType.MAX_GOLD_PILE_OUTSIDE_TREASURY).getValue();
            int has = source.gold(LevelWorld.KEEPER);
            if (amount > most) {
                return "the hand takes at most " + most + " gold at once";
            }
            if (has < amount) {
                return "not enough gold: " + amount + " wanted, you have " + has;
            }
            if (hand().isFull()) {
                return "the hand is full, empty it with level_drop_all";
            }
        }
        Interaction interaction = ObjectsController.interactionOf(source.level().getObject(ObjectsController.OBJECT_GOLD_ID));
        return tileRefusal(interaction, EntityId.NULL_ID, tile, target != null);
    }

    private String feedRefusal(EntityId target) {
        EntityData data = source.entityData();
        CreatureComponent creature = data.getComponent(target, CreatureComponent.class);
        Owner owner = data.getComponent(target, Owner.class);
        if (creature == null || data.getComponent(target, Health.class) == null) {
            return "no such living creature";
        }
        if (!EntityPickupValidator.isValidOwner(null, owner, LevelWorld.KEEPER, false)) {
            return "only your own creatures and prisoners you hold are fed";
        }
        if (creature.hungerFill <= 0) {
            return "this creature eats no chickens";
        }
        if (source.inHand(target)) {
            return "the creature is in the hand, put it down first";
        }
        if (data.getComponent(target, Unconscious.class) != null) {
            return "the creature is unconscious, it can't eat";
        }
        if (!world().getCreaturesController().createController(target).isHungry()) {
            return "the creature is not hungry, the chicken would be gone for nothing";
        }
        return null;
    }

    /** Why the tile does not take a thing from the hand, with the nearest one that does for a drop on a tile */
    private String tileRefusal(Interaction interaction, EntityId thing, Point tile, boolean creature) {
        IMapTileInformation mapTile = tile == null ? null : source.map().getMapData().getTile(tile);
        if (mapTile == null) {
            return "the tile is outside the map";
        }
        String reason = dropRefusal(source, interaction, thing, mapTile);
        if (reason == null) {
            return null;
        }
        if (creature) {
            return "nothing can be dropped where the creature stands (" + tile.x + ", " + tile.y + "): " + reason;
        }
        Point near = nearestTile(source, tile, DROP_SEARCH_RADIUS, other -> dropRefusal(source, interaction, thing, other) == null);
        return near == null ? reason : Rejections.withNearby(reason, near.x, near.y);
    }

    private PlayerHandControl hand() {
        return source.game().getPlayerController(LevelWorld.KEEPER).getHandControl();
    }

    /** The gold on top of the hand, {@code null} if there is none there */
    private EntityId heldGold() {
        EntityId top = hand().peek();
        return top != null && source.entityData().getComponent(top, ObjectComponent.class) != null
                && source.entityData().getComponent(top, Gold.class) != null ? top : null;
    }

    private boolean isChicken(EntityId thing) {
        ObjectComponent object = source.entityData().getComponent(thing, ObjectComponent.class);
        return object != null && object.objectId == ObjectsController.OBJECT_CHICKEN_ID;
    }

    /**
     * The chicken of the keeper's Hatcheries nearest to a tile, {@code null} if there is none. Found by what the
     * chickens say they are stored in, the rooms' own lists are not kept by the tile the chicken is on
     */
    private EntityId hatcheryChicken(Point near) {
        EntityData data = source.entityData();
        EntityId best = null;
        int bestDistance = Integer.MAX_VALUE;
        for (EntityId chicken : data.findEntities(null, ObjectComponent.class, Stored.class, Position.class, Owner.class)) {
            if (!isChicken(chicken) || data.getComponent(chicken, Owner.class).ownerId != LevelWorld.KEEPER
                    || data.getComponent(chicken, Interaction.class) == null) {
                continue;
            }
            Point p = source.tileOf(chicken);
            int distance = near == null || p == null ? 0 : (p.x - near.x) * (p.x - near.x) + (p.y - near.y) * (p.y - near.y);
            if (distance < bestDistance) {
                best = chicken;
                bestDistance = distance;
            }
        }
        return best;
    }

    /** Why a creature can't be dropped on a tile, {@code null} if it can. To be read inside {@link WorldSource#read} */
    private static String dropRefusal(WorldSource source, EntityId creature, IMapTileInformation mapTile) {
        String reason = dropRefusal(source, source.entityData().getComponent(creature, Interaction.class), creature, mapTile);
        if (reason != null) {
            return reason;
        }
        Point tile = new Point(mapTile.getX(), mapTile.getY());
        IRoomController chamber = prisonersChamber(source, creature, tile);
        return chamber != null && !freeDevice(source, chamber, tile)
                ? "no free torture device stands on that tile: a prisoner dropped there walks free" : null;
    }

    /** Why a thing is not dropped on a tile: the hand does not put it there, or it would be gone for good */
    private static String dropRefusal(WorldSource source, Interaction interaction, EntityId thing, IMapTileInformation mapTile) {
        String reason = handRefusal(source, interaction, thing, mapTile);
        if (reason != null) {
            return reason;
        }
        Loss loss = loss(source, thing, new Point(mapTile.getX(), mapTile.getY()));
        return loss == null ? null : Rejections.dropLoss(loss);
    }

    /** Why the game's hand does not put a thing on a tile, {@code null} if it does */
    private static String handRefusal(WorldSource source, Interaction interaction, EntityId creature, IMapTileInformation mapTile) {
        DropValidator.LandRefusal land = DropValidator.landRefusal(interaction, GameWorldController.isTool(creature, source.entityData()),
                mapTile, source.map().getTerrain(mapTile), LevelWorld.KEEPER);
        if (land != DropValidator.LandRefusal.NONE) {
            return Rejections.dropLand(land);
        }
        return Rejections.dropBlocker(((GameWorldController) source.game().getGameWorldController())
                .dropBlocker(creature, new Point(mapTile.getX(), mapTile.getY()), LevelWorld.KEEPER));
    }

    /** The keeper's Torture Chamber on a tile if the creature is a prisoner, {@code null} otherwise */
    private static IRoomController prisonersChamber(WorldSource source, EntityId creature, Point tile) {
        return source.ownerOf(creature) != LevelWorld.KEEPER && source.map().getRoomControllerByCoordinates(tile) instanceof TortureChamberController chamber ? chamber : null;
    }

    /**
     * Whether a device that takes a prisoner stands on the tile and nobody is tortured on it. A creature that only stands
     * there is no matter to the game. The coals and the water beside the wheels take none
     */
    private static boolean freeDevice(WorldSource source, IRoomController chamber, Point tile) {
        return Stream.concat(chamber.getFloorFurniture().stream(), chamber.getWallFurniture().stream())
                .filter(id -> tile.equals(source.tileOf(id))).map(id -> source.entityData().getComponent(id, ObjectComponent.class).objectId)
                .anyMatch(id -> id != TORTURE_COALS_OBJECT_ID && id != TORTURE_WATER_OBJECT_ID)
                && source.creatures().stream().noneMatch(id -> tile.equals(source.tileOf(id)) && onDevice(source, id));
    }

    /** Whether a creature is tortured, by its keeper or because it likes to be */
    private static boolean onDevice(WorldSource source, EntityId creature) {
        TaskComponent task = source.entityData().getComponent(creature, TaskComponent.class);
        return source.entityData().getComponent(creature, CreatureTortured.class) != null
                || task != null && task.taskType == TaskType.TORTURE && task.taskStarted;
    }

    /**
     * The tile nearest to a tile (up to {@code radius} tiles away) where a creature can be dropped, {@code null} if there
     * is none. For a prisoner over a Torture Chamber only one in there will do, however far in there
     */
    private static Point nearestDropTile(WorldSource source, EntityId creature, Point from, int radius) {
        IRoomController chamber = prisonersChamber(source, creature, from);
        return nearestTile(source, from, chamber != null ? LOSS_SEARCH_RADIUS : radius, mapTile -> dropRefusal(source, creature, mapTile) == null
                && (chamber == null || source.map().getRoomControllerByCoordinates(new Point(mapTile.getX(), mapTile.getY())) == chamber));
    }

    /** The tile nearest to a tile (up to {@code radius} tiles away) that is allowed, {@code null} if there is none */
    private static Point nearestTile(WorldSource source, Point from, int radius, Predicate<IMapTileInformation> allowed) {
        Point best = null;
        int bestDistance = Integer.MAX_VALUE;
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dy = -radius; dy <= radius; dy++) {
                IMapTileInformation mapTile = source.map().getMapData().getTile(from.x + dx, from.y + dy);
                int distance = dx * dx + dy * dy;
                if (mapTile != null && distance < bestDistance && allowed.test(mapTile)) {
                    best = new Point(from.x + dx, from.y + dy);
                    bestDistance = distance;
                }
            }
        }
        return best;
    }

    // ---------------------------------------------------------------- special boxes
    /** The type of a special (mystery) box that lies on the map, {@code null} if the entity is none. To be read inside {@link WorldSource#read} */
    public static GameObject specialBox(WorldSource source, EntityId id) {
        ObjectComponent object = source.entityData().getComponent(id, ObjectComponent.class);
        GameObject type = object == null ? null : source.level().getObject(object.objectId);
        return type != null && type.getFlags().contains(GameObject.ObjectFlag.OBJECT_TYPE_SPECIAL) ? type : null;
    }

    /**
     * Why the hand can't open a special box now, by the rules of a player's click: a box is only clicked with room in
     * the hand, when it can be picked up where it is ({@link EntityPickupValidator}: on the keeper's own land). To be
     * read inside {@link WorldSource#read}
     *
     * @return the reason, {@code null} if a click opens it
     */
    public static String boxRefusal(WorldSource source, EntityId box) {
        EntityData data = source.entityData();
        if (specialBox(source, box) == null) {
            return "this is no special box";
        }
        ObjectComponent object = data.getComponent(box, ObjectComponent.class);
        if (object.objectId == ObjectsController.OBJECT_SPECIAL_KILL_CREATURES_ID || object.objectId == ObjectsController.OBJECT_SPECIAL_TRANSFER_CREATURE_ID) {
            return "this one is not opened: the hand carries it and drops it on a creature, which no tool does";
        }
        if (!EntityPickupValidator.isValidLocation(object, data.getComponent(box, Owner.class), data.getComponent(box, Position.class), LevelWorld.KEEPER, source.map().getMapData())) {
            return "a box is only opened on your own claimed land: let the imps claim the floor under it first";
        }
        Interaction interaction = data.getComponent(box, Interaction.class);
        if (source.inHand(box) || interaction == null || !interaction.pickUppable) {
            return "the hand can't take this box";
        }
        if (source.game().getPlayerController(LevelWorld.KEEPER).getHandControl().isFull()) {
            return "the hand is full: drop something first (level_drop)";
        }
        return null;
    }

    /**
     * Opens a special box with the click that picks things up: on the keeper's own land the game uses the box up
     * instead of taking it into the hand
     *
     * @return why it can't be opened, {@code null} if it was
     */
    public String openBox(EntityId box) {
        String refusal = source.read(() -> boxRefusal(source, box));
        if (refusal != null) {
            return refusal;
        }
        clicks.pickUp(box);
        settle.run();
        return source.read(() -> specialBox(source, box) == null ? null : "the game did not open the box");
    }

    // ---------------------------------------------------------------- Call to Arms
    /**
     * The banner of the keeper that is up (not sinking, not slapped away), to be read inside {@link WorldSource#read}
     *
     * @return the banner, {@code null} if the keeper has none up
     */
    public static Banner callToArms(WorldSource source) {
        EntityData data = source.entityData();
        for (EntityId id : data.findEntities(null, CallToArms.class, Owner.class)) {
            Owner owner = data.getComponent(id, Owner.class);
            CallToArms banner = data.getComponent(id, CallToArms.class);
            if (owner.ownerId == LevelWorld.KEEPER && banner.isUp() && data.getComponent(id, Slapped.class) == null) {
                Position position = data.getComponent(id, Position.class);
                return new Banner(position == null ? null : WorldUtils.vectorToPoint(position.position), banner.calls);
            }
        }
        return null;
    }

    /** The mana a cast of Call to Arms costs the keeper, to be read inside {@link WorldSource#read} */
    public static int callToArmsCost(WorldSource source) {
        return castCost(source, CALL_TO_ARMS_SPELL_ID);
    }

    /**
     * Why the banner can't be set on a tile now, {@code null} if it can. To be read inside {@link WorldSource#read}
     *
     * @param source the game
     * @param tile the tile
     * @return the reason
     */
    public static String callToArmsRefusal(WorldSource source, Point tile) {
        return castRefusal(source, CALL_TO_ARMS_SPELL_ID, "Call to Arms", tile, null);
    }

    /** The mana a cast of a spell costs the keeper, 0 if the level has no such spell. To be read inside {@link WorldSource#read} */
    public static int castCost(WorldSource source, short spellId) {
        KeeperSpell spell = source.level().getKeeperSpellById(spellId);
        if (spell == null) {
            return 0;
        }
        return KeeperSpellCost.getManaCost(spell, source.game().getPlayerController(LevelWorld.KEEPER).getCreatureControl().getImpCount(),
                (int) source.level().getVariables().get(Variable.MiscVariable.MiscType.MINIMUM_IMP_THRESHOLD).getValue());
    }

    /**
     * Why the keeper can't cast a spell on a tile or a creature now, by the checks of the game: the spell is in the
     * level and researched, the tile is on the map, the mana is enough, the game's own rules
     * ({@link GameWorldController#castRefusal} for the ground and the target, and the Horned Reaper rule) allow it and
     * it has recharged. The game drops a cast that fails these checks without a word, so they are asked first. To be
     * read inside {@link WorldSource#read}
     *
     * @param source the game
     * @param spellId the id of the spell
     * @param name how the spell is called in the reasons
     * @param tile the tile, the one the target stands on if there is a target
     * @param target the creature the spell is cast on, {@code null} for a cast on a tile
     * @return the reason, {@code null} if the cast is possible
     */
    public static String castRefusal(WorldSource source, short spellId, String name, Point tile, EntityId target) {
        KeeperSpell spell = source.level().getKeeperSpellById(spellId);
        if (spell == null) {
            return "this level has no " + name;
        }
        if (!source.game().getPlayerController(LevelWorld.KEEPER).getSpellControl().isAvailable(spell)) {
            return name + " is not available to the keeper yet (it is not researched)";
        }
        IMapTileInformation mapTile = source.map().getMapData().getTile(tile);
        if (mapTile == null) {
            return "the tile is outside the map";
        }
        Keeper keeper = source.game().getLevelInfo().getPlayer(LevelWorld.KEEPER);
        int cost = castCost(source, spellId);
        int mana = source.mana(LevelWorld.KEEPER);
        if (cost > mana) {
            return "not enough mana: " + name + " costs " + cost + ", the keeper has " + mana;
        }
        GameWorldController world = (GameWorldController) source.game().getGameWorldController();
        KeeperSpellCastValidator.Refusal rule = world.castRefusal(spell, target, mapTile, keeper, cost);
        if (rule != KeeperSpellCastValidator.Refusal.NONE || !world.isCastValid(spell, target, mapTile, keeper, cost)) {
            return "can't cast " + name + (target == null ? " there: " : " on this creature: ") + Rejections.spellCast(rule, name, tile.x, tile.y);
        }
        if (!KeeperSpellCastValidator.isRecharged(spell, source.entityData(), LevelWorld.KEEPER, source.game().getGameTimer().getGameTime())) {
            return name + " is recharging, try again in a moment";
        }
        return null;
    }

    /**
     * Sets the Call to Arms on a tile, or moves it there if it is up already: the cast of the spell, checked the way
     * the game checks it (the game drops a cast that fails silently)
     *
     * @return why it can't be cast, {@code null} if it was
     */
    public String callToArms(int x, int y) {
        Point tile = new Point(x, y);
        Double[] lastCast = new Double[1];
        String refusal = source.read(() -> {
            String castRefusal = callToArmsRefusal(source, tile);
            if (castRefusal != null) {
                return castRefusal;
            }
            Banner banner = callToArms(source);
            if (banner != null && banner.tile() == null) {
                return "the Call to Arms is in the keeper's hand: the cast would be lost";
            }
            lastCast[0] = lastCastTime(CALL_TO_ARMS_SPELL_ID);
            return null;
        });
        if (refusal != null) {
            return refusal;
        }
        clicks.castSpell(CALL_TO_ARMS_SPELL_ID, null, tile, new Vector2f(x, y));
        settle.run();
        return source.read(() -> {
            Double now = lastCastTime(CALL_TO_ARMS_SPELL_ID);
            return now != null && !now.equals(lastCast[0]) ? null : "the game did not take the cast";
        });
    }

    /** When the keeper cast a spell last, {@code null} if it never did. Read inside {@link WorldSource#read} */
    private Double lastCastTime(short spellId) {
        EntityId last = KeeperSpellCastValidator.findLastCast(source.entityData(), LevelWorld.KEEPER, spellId);
        return last == null ? null : source.entityData().getComponent(last, KeeperSpellCast.class).castTime;
    }

    /**
     * Casts any spell of the keeper but Call to Arms (which has its own, see {@link #callToArms(int, int)}) on a tile,
     * or on a creature: the cast of the spell, checked the way the game checks it (the game drops a cast that fails
     * silently). The effect comes with the next ticks
     *
     * @param spellId the id of the spell
     * @param target the creature to cast it on, {@code null} for a cast on a tile
     * @param x the tile column, ignored with a target (its own tile is the place of the cast)
     * @param y the tile row, ignored with a target
     * @return why it can't be cast, {@code null} if it was
     */
    public String castSpell(short spellId, EntityId target, int x, int y) {
        Double[] lastCast = new Double[1];
        int[] manaBefore = new int[1];
        Vector2f[] where = new Vector2f[1];
        String refusal = source.read(() -> {
            KeeperSpell spell = source.level().getKeeperSpellById(spellId);
            String name = spell == null ? "spell " + spellId : spell.getName();
            Point tile = new Point(x, y);
            if (target != null) {
                EntityData data = source.entityData();
                if (data.getComponent(target, CreatureComponent.class) == null) {
                    return "no such creature";
                }
                if (source.inHand(target)) {
                    return "the creature is in the hand, " + name + " can't be cast on it";
                }
                // Where the game looks for it: the place of its last turn, a tile behind one that walks
                IMapTileInformation at = source.game().getEntityLookupService().getEntityLocation(target);
                if (at == null) {
                    return "the creature has no place on the map, " + name + " can't be cast on it";
                }
                tile = new Point(at.getX(), at.getY());
                Position position = data.getComponent(target, Position.class);
                where[0] = new Vector2f(position.position.x, position.position.z);
            } else {
                where[0] = new Vector2f(x, y);
            }
            String castRefusal = castRefusal(source, spellId, name, tile, target);
            if (castRefusal != null) {
                return castRefusal;
            }
            lastCast[0] = lastCastTime(spellId);
            manaBefore[0] = source.mana(LevelWorld.KEEPER);
            return null;
        });
        if (refusal != null) {
            return refusal;
        }
        Point clicked = target == null ? new Point(x, y) : source.read(() -> source.tileOf(target));
        clicks.castSpell(spellId, target, clicked, where[0]);
        settle.run();
        // The cast went through if the game noted it, or took the mana of a spell that costs some (a spell without a
        // recharge can be cast twice in one tick, which leaves the same time)
        return source.read(() -> {
            Double now = lastCastTime(spellId);
            boolean noted = now != null && !now.equals(lastCast[0]);
            boolean paid = source.mana(LevelWorld.KEEPER) < manaBefore[0];
            return noted || paid ? null : "the game did not take the cast";
        });
    }

    /**
     * Takes the Call to Arms of the keeper down, as the cancel button of the player does
     *
     * @return why it can't be taken down, {@code null} if the banner goes down
     */
    public String cancelCallToArms() {
        String refusal = source.read(() -> callToArms(source) == null ? "no Call to Arms is up" : null);
        if (refusal != null) {
            return refusal;
        }
        clicks.cancelCallToArms();
        settle.run();
        return source.read(() -> callToArms(source) == null ? null
                : "the banner did not go down: it is still rising from the ground, try again in a moment");
    }

    /**
     * Slaps a creature of the keeper, as the hand does: the game's own interact, which applies the slap.
     * The effect (damage, anger) comes with the next ticks
     *
     * @return why it can't be slapped, {@code null} if it was
     */
    public String slap(EntityId creature) {
        String refusal = source.read(() -> {
            EntityData data = source.entityData();
            if (data.getComponent(creature, CreatureComponent.class) == null) {
                return "no such creature";
            }
            if (source.inHand(creature)) {
                return "the creature is in the hand, the hand can't slap it";
            }
            Owner owner = data.getComponent(creature, Owner.class);
            boolean imprisoned = data.getComponent(creature, CreatureImprisoned.class) != null;
            if (owner == null || !SlapRules.canSlapCreature(LevelWorld.KEEPER, owner.ownerId, owner.controlId, imprisoned)) {
                return "only the keeper's own creatures can be slapped, or a prisoner it holds";
            }
            if (!world().canSlapCreature(creature, LevelWorld.KEEPER)) {
                return "the creature can't be slapped now: it is not slappable, unconscious, or still falling after a drop";
            }
            return null;
        });
        if (refusal != null) {
            return refusal;
        }
        clicks.slap(creature);
        settle.run();
        return null;
    }

    // ---------------------------------------------------------------- doors, traps, selling
    /**
     * What a sale did
     *
     * @param refusal why nothing is sold, {@code null} if the sale went through
     * @param kind {@code "trap"}, {@code "door"} or {@code "room"}
     * @param tiles the tiles that are sold (the room tiles that are to be sold: the imps sell them when time runs)
     */
    public record Sale(String refusal, String kind, int tiles) {
    }

    /** The entity of the keeper's door or trap on a tile, {@code null} if none stands there. Read inside {@link WorldSource#read} */
    private EntityId placedAt(Class<? extends com.simsilica.es.EntityComponent> component, Point tile, boolean ownOnly) {
        EntityData data = source.entityData();
        for (EntityId id : data.findEntities(null, component, Position.class)) {
            Position position = data.getComponent(id, Position.class);
            Owner owner = data.getComponent(id, Owner.class);
            if (WorldUtils.vectorToPoint(position.position).equals(tile) && (!ownOnly || owner != null && owner.ownerId == LevelWorld.KEEPER)) {
                return id;
            }
        }
        return null;
    }

    /**
     * Places a door blueprint of the keeper on a tile, as the keeper does with the door in the hand: the keeper must have
     * researched the door, and the placement rules of the game and the gold must allow it. The workshop makes the door
     *
     * @return why it can't be placed, {@code null} if it was
     */
    public String placeDoor(short doorId, int x, int y) {
        Point tile = new Point(x, y);
        String refusal = source.read(() -> {
            Door door = source.level().getDoorById(doorId);
            if (door == null) {
                return "no such door";
            }
            ResearchableEntity entity = source.game().getPlayerController(LevelWorld.KEEPER).getDoorControl().getTypes().get(door);
            if (entity == null || !entity.isDiscovered()) {
                return door.getName() + " is not available to the keeper yet (it is not researched)";
            }
            return Rejections.doorPlacement(world().doorPlacementFailure(door, tile, LevelWorld.KEEPER), door,
                    source.gold(LevelWorld.KEEPER));
        });
        if (refusal != null) {
            return refusal;
        }
        clicks.placeDoor(doorId, tile);
        settle.run();
        return source.read(() -> placedAt(DoorComponent.class, tile, true) != null ? null : "the game did not take the door");
    }

    /**
     * What a click on a door did
     *
     * @param refusal why the door can't be locked or unlocked, {@code null} if it is as wanted now
     * @param door the name of the door
     * @param changed false if the door was as wanted before, then nothing was clicked
     */
    public record Lock(String refusal, String door, boolean changed) {
    }

    /**
     * Locks or unlocks a door of the keeper with the game's own click on it. The click toggles, so the state is read
     * first and the door is only clicked if it differs from the wanted one
     *
     * @return what happened, with the reason if the door can't be locked or unlocked
     */
    public Lock lockDoor(int x, int y, boolean locked) {
        Point tile = new Point(x, y);
        EntityId[] door = new EntityId[1];
        Lock check = source.read(() -> {
            EntityData data = source.entityData();
            EntityId id = placedAt(DoorComponent.class, tile, false);
            if (id == null) {
                return new Lock("there is no door on this tile", null, false);
            }
            Owner owner = data.getComponent(id, Owner.class);
            if (owner == null || owner.ownerId != LevelWorld.KEEPER) {
                return new Lock("the door on this tile is not the keeper's", null, false);
            }
            DoorComponent component = data.getComponent(id, DoorComponent.class);
            Door type = source.level().getDoorById(component.doorId);
            if (component.blueprint) {
                return new Lock("the " + type.getName() + " is only a blueprint, it is not built yet", null, false);
            }
            if (component.locked == locked) {
                return new Lock(null, type.getName(), false);
            }
            // A barricade has no lock
            if (type.getFlags().contains(Door.DoorFlag.IS_BARRICADE)) {
                return new Lock("a " + type.getName() + " has no lock", null, false);
            }
            door[0] = id;
            return new Lock(null, type.getName(), true);
        });
        if (check.refusal() != null || !check.changed()) {
            return check;
        }
        clicks.interact(door[0]);
        settle.run();
        boolean done = source.read(() -> {
            DoorComponent component = source.entityData().getComponent(door[0], DoorComponent.class);
            return component != null && component.locked == locked;
        });
        return done ? check : new Lock("the game did not " + (locked ? "lock" : "unlock") + " the door", null, false);
    }

    /**
     * Places a trap blueprint of the keeper on a tile: researched, a Workshop of the keeper, the placement rules and the
     * gold
     *
     * @return why it can't be placed, {@code null} if it was
     */
    public String placeTrap(short trapId, int x, int y) {
        Point tile = new Point(x, y);
        String refusal = source.read(() -> {
            Trap trap = source.level().getTrapById(trapId);
            if (trap == null) {
                return "no such trap";
            }
            ResearchableEntity entity = source.game().getPlayerController(LevelWorld.KEEPER).getTrapControl().getTypes().get(trap);
            if (entity == null || !entity.isDiscovered()) {
                return trap.getName() + " is not available to the keeper yet (it is not researched)";
            }
            return Rejections.trapPlacement(world().trapPlacementFailure(trap, tile, LevelWorld.KEEPER), trap,
                    source.gold(LevelWorld.KEEPER));
        });
        if (refusal != null) {
            return refusal;
        }
        clicks.placeTrap(trapId, tile);
        settle.run();
        return source.read(() -> placedAt(TrapComponent.class, tile, true) != null ? null : "the game did not take the trap");
    }

    /**
     * Sells what the keeper has on a rectangle, as the sell tool does: on one tile a trap, else a door, else the room
     * tile (the game sells a trap or a door only on its own, never with rooms); on a larger rectangle the room tiles
     * that can be sold
     *
     * @return the sale, with the reason if nothing can be sold
     */
    public Sale sell(int x1, int y1, int x2, int y2) {
        int minX = Math.min(x1, x2);
        int maxX = Math.max(x1, x2);
        int minY = Math.min(y1, y2);
        int maxY = Math.max(y1, y2);
        boolean single = minX == maxX && minY == maxY;
        Point first = new Point(minX, minY);
        String[] kind = new String[1];
        int[] tiles = new int[1];
        String refusal = source.read(() -> {
            if (single) {
                EntityData data = source.entityData();
                EntityId trap = placedAt(TrapComponent.class, first, true);
                if (trap != null && TrapSellRules.isSellable(data.getComponent(trap, Owner.class).ownerId, LevelWorld.KEEPER)) {
                    kind[0] = "trap";
                    tiles[0] = 1;
                    return null;
                }
                if (placedAt(DoorComponent.class, first, true) != null) {
                    kind[0] = "door";
                    tiles[0] = 1;
                    return null;
                }
            }
            for (int y = minY; y <= maxY; y++) {
                for (int x = minX; x <= maxX; x++) {
                    if (source.map().isSellable(new Point(x, y), LevelWorld.KEEPER)) {
                        tiles[0]++;
                    }
                }
            }
            kind[0] = "room";
            if (tiles[0] > 0) {
                return null;
            }
            return single
                    ? "nothing to sell on this tile: no trap or door of the keeper stands on it, and it is no room tile of the keeper that can be sold (the Dungeon Heart and the Portal can't)"
                    : "no room tile of the keeper that can be sold in the rectangle (a trap or a door is sold on its own, with a rectangle of one tile)";
        });
        if (refusal != null) {
            return new Sale(refusal, null, 0);
        }
        clicks.sell(new Vector2f(minX, minY), new Vector2f(maxX, maxY));
        settle.run();
        if (!"room".equals(kind[0])) {
            Class<? extends com.simsilica.es.EntityComponent> component = "trap".equals(kind[0]) ? TrapComponent.class : DoorComponent.class;
            if (source.read(() -> placedAt(component, first, true) != null)) {
                return new Sale("the game did not sell the " + kind[0], null, 0);
            }
        }
        return new Sale(null, kind[0], tiles[0]);
    }

}
