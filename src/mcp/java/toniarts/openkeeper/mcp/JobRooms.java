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
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import toniarts.openkeeper.common.RoomInstance;
import toniarts.openkeeper.game.component.CreatureAi;
import toniarts.openkeeper.game.component.CreatureComponent;
import toniarts.openkeeper.game.component.Death;
import toniarts.openkeeper.game.component.TaskComponent;
import toniarts.openkeeper.game.controller.LevelWorld;
import toniarts.openkeeper.game.controller.creature.CreatureState;
import toniarts.openkeeper.game.controller.room.AbstractRoomController.ObjectType;
import toniarts.openkeeper.game.controller.room.IRoomController;
import toniarts.openkeeper.game.map.WallSection;
import toniarts.openkeeper.game.task.TaskType;
import toniarts.openkeeper.tools.convert.map.Creature;
import toniarts.openkeeper.tools.convert.map.GameObject;
import toniarts.openkeeper.tools.convert.map.Room;
import toniarts.openkeeper.utils.Point;

/**
 * Why nobody works in a room of the keeper: the Library, the Training Room and the Workshop take as many creatures as they
 * have furniture, and one more, and none without. Furniture stands on the floor only on a tile that has the same room on
 * all eight sides, so the smallest room with any there is a block of 3 x 3 (DKII.EXE 0x4E3ED0, 0x4E1AC0). It also stands
 * against a straight wall along three tiles (0x4EDFC0), but the books of a Library only go on the floor's. To be read inside
 * {@link WorldSource#read}.
 */
final class JobRooms {

    private static final short LIBRARY = 6;
    /** The rooms where creatures work at furniture, by what the game calls the one who works there */
    private static final Map<Short, ObjectType> WORK = Map.of(LIBRARY, ObjectType.RESEARCHER, (short) 7, ObjectType.TRAINEE,
            (short) 10, ObjectType.MANUFACTURER);

    /** So many creatures are named that could work and don't */
    private static final int MOST_NAMED = 3;

    private JobRooms() {
    }

    /** What stands in the room for the work, by the name of the level's data, such as Book Case */
    private static String furniture(WorldSource w, Room room) {
        GameObject object = w.level().getObject(room.getObjects().get(0));
        return object == null ? "furniture" : object.getName();
    }

    /** Whether some tile of these has all its eight neighbours among them */
    private static boolean hasInside(Collection<Point> tiles) {
        Set<Point> all = new HashSet<>(tiles);
        return all.stream().anyMatch(p -> {
            for (int x = p.x - 1; x <= p.x + 1; x++) {
                for (int y = p.y - 1; y <= p.y + 1; y++) {
                    if (!all.contains(new Point(x, y))) {
                        return false;
                    }
                }
            }
            return true;
        });
    }

    private static List<IRoomController> own(WorldSource w, ObjectType type) {
        List<IRoomController> result = new ArrayList<>();
        for (IRoomController room : w.map().getRoomControllers()) {
            if (room.getRoomInstance().getOwnerId() == LevelWorld.KEEPER && !room.getRoomInstance().isDestroyed() && room.hasObjectControl(type)) {
                result.add(room);
            }
        }
        return result;
    }

    /** The tiles that make one room with the ordered ones, for {@code near} are the tiles of the keeper's other rooms of the type */
    private static Set<Point> together(Collection<Point> ordered, Set<Point> near) {
        Set<Point> all = new HashSet<>(ordered);
        Deque<Point> open = new ArrayDeque<>(ordered);
        while (!open.isEmpty()) {
            Point p = open.poll();
            for (Point q : List.of(new Point(p.x + 1, p.y), new Point(p.x - 1, p.y), new Point(p.x, p.y + 1), new Point(p.x, p.y - 1))) {
                if (near.contains(q) && all.add(q)) {
                    open.add(q);
                }
            }
        }
        return all;
    }

    /** Whether the game puts furniture against a wall of a room of these tiles */
    private static boolean hasWallFurniture(WorldSource w, Room room, Collection<Point> tiles) {
        RoomInstance instance = new RoomInstance(room);
        instance.addCoordinates(tiles);
        instance.setWallSections(WallSection.findWallSections(instance, w.map().getMapData(), w.level()));
        return !WallSection.findWallFurnitureTiles(instance).isEmpty();
    }

    private static String needs(WorldSource w, Room room) {
        return "one stands only on a tile with " + room.getName() + " on all 8 sides, so it needs a block of at least 3 x 3 " + room.getName() + " tiles"
                + (room.getRoomId() == LIBRARY ? "" : ", or a straight reinforced wall along 3 of them");
    }

    /** Whether nobody can work in the room. Spell books only go on the Book Cases on the floor, without one the first result has no place */
    private static boolean useless(IRoomController room, ObjectType type) {
        return room.getObjectControl(type).getMaxCapacity() == 0 || type == ObjectType.RESEARCHER && room.getFloorFurnitureCount() == 0;
    }

    /** The rooms of the keeper that take nobody because no furniture fits in, one line each. None of a type of which another one works */
    static List<String> empty(WorldSource w) {
        List<String> result = new ArrayList<>();
        for (ObjectType type : List.of(ObjectType.RESEARCHER, ObjectType.TRAINEE, ObjectType.MANUFACTURER)) {
            List<IRoomController> rooms = own(w, type);
            if (rooms.stream().allMatch(room -> useless(room, type))) {
                for (IRoomController room : rooms) {
                    Point at = room.getRoomInstance().getCoordinates().get(0);
                    result.add("Your " + room.getRoom().getName() + " at [" + at.x + ", " + at.y + "] (" + room.getRoomInstance().getCoordinates().size()
                            + " tiles) has no " + furniture(w, room.getRoom()) + ", so nothing gets done in it: " + needs(w, room.getRoom()) + ". Build tiles on to it.");
                }
            }
        }
        return result;
    }

    /**
     * What is wrong with a room that was ordered
     *
     * @param room the type
     * @param ordered the tiles of the order
     * @return that no furniture fits in it with what it grows together with, {@code null} if some does or it needs none
     */
    static String warning(WorldSource w, Room room, Collection<Point> ordered) {
        if (!WORK.containsKey(room.getRoomId())) {
            return null;
        }
        Set<Point> near = new HashSet<>();
        own(w, WORK.get(room.getRoomId())).forEach(other -> near.addAll(other.getRoomInstance().getCoordinates()));
        Set<Point> tiles = together(ordered, near);
        return hasInside(tiles) || room.getRoomId() != LIBRARY && hasWallFurniture(w, room, tiles) ? null
                : "no " + furniture(w, room) + " fits in, so nothing gets done in this room: " + needs(w, room);
    }

    /**
     * Why the Workshop stands still while an ordered door or trap waits for it, {@code null} when nothing waits, somebody
     * is at the bench, or no furniture fits in ({@link #empty} tells that)
     */
    static String workshopBlocked(WorldSource w) {
        List<IRoomController> workshops = own(w, ObjectType.MANUFACTURER);
        if (w.game().getPlayerController(LevelWorld.KEEPER).getManufactureControl().getOrder() == null
                || !workshops.isEmpty() && workshops.stream().allMatch(room -> useless(room, ObjectType.MANUFACTURER))) {
            return null;
        }
        String waits = "an ordered door or trap waits and nobody makes it: ";
        if (workshops.isEmpty()) {
            return waits + "you have no Workshop";
        }
        if (workshops.stream().allMatch(room -> room.getObjectControl(ObjectType.CRATE).isFullCapacity())) {
            return waits + "the Workshop is full of crates, imps carry them to where they were ordered";
        }
        List<EntityId> able = w.creatures().stream().filter(id -> w.ownerOf(id) == LevelWorld.KEEPER && w.entityData().getComponent(id, Death.class) == null
                && likes(w, id, Creature.JobType.MANUFACTURE)).toList();
        if (able.isEmpty()) {
            return waits + "you have no creature that likes to work there ("
                    + String.join(", ", w.level().getCreatureList().stream().filter(type -> likes(type, Creature.JobType.MANUFACTURE)
                            && type.getFlags().contains(Creature.CreatureFlag.AVAILABLE_VIA_PORTAL) && !type.getFlags().contains(Creature.CreatureFlag.IS_UNIQUE)).map(Creature::getName).toList())
                    + "). Another one that you drop on it works for a while";
        }
        List<String> busy = new ArrayList<>();
        for (EntityId id : able) {
            TaskComponent task = w.entityData().getComponent(id, TaskComponent.class);
            if (task != null && task.taskType == TaskType.MANUFACTURE) {
                return null;
            }
            busy.add(w.level().getCreature(w.entityData().getComponent(id, CreatureComponent.class).creatureId).getName() + " " + id.getId() + " " + occupation(w, id, task));
        }
        return waits + busy.stream().limit(MOST_NAMED).collect(Collectors.joining(", ")) + (busy.size() > MOST_NAMED ? " and " + (busy.size() - MOST_NAMED) + " more" : "");
    }

    /** What keeps a creature from its work, in a few words */
    private static String occupation(WorldSource w, EntityId id, TaskComponent task) {
        String doing = LevelSummary.doing(w, id);
        if (!doing.equals("working") && !doing.equals("idle")) {
            return switch (doing) {
                case "hand" -> "is in your hand";
                case "captive" -> "is captive";
                case "unconscious" -> "lies knocked out";
                case "fleeing" -> "flees";
                case "possessed" -> "is possessed";
                default -> "fights";
            };
        }
        CreatureAi ai = w.entityData().getComponent(id, CreatureAi.class);
        CreatureState state = ai == null ? null : ai.getCreatureState();
        TaskType type = task == null ? null : task.taskType;
        if (state == CreatureState.CALL_TO_ARMS) {
            return "is under Call to Arms";
        }
        if (type == TaskType.GO_TO_EAT || state == CreatureState.EATING) {
            return "is hungry and goes to eat";
        }
        if (type == TaskType.GO_TO_SLEEP || state == CreatureState.SLEEPING || state == CreatureState.RECUPERATING) {
            return "sleeps";
        }
        if (type == TaskType.CLAIM_LAIR) {
            return "has no lair yet and makes one: leave it alone until it has";
        }
        return type == null ? "is idle: drop it on the Workshop" : "is at something else (" + type.name().toLowerCase(Locale.ROOT).replace('_', ' ') + "): drop it on the Workshop";
    }

    /** What to do for the research when nobody is at it */
    static String researchHint(WorldSource w) {
        List<IRoomController> libraries = own(w, ObjectType.RESEARCHER);
        long able = w.creatures().stream().filter(id -> w.ownerOf(id) == LevelWorld.KEEPER && Vigil.active(w, id) && likesResearch(w, id)).count();
        if (libraries.isEmpty()) {
            return "Build a Library of 4 x 4" + (able == 0 ? ", the Portal then brings Warlocks for it." : " and drop a creature that likes to research on it, you have " + able + ".");
        }
        Point at = libraries.get(0).getRoomInstance().getCoordinates().get(0);
        return able == 0 ? "You have a Library and no creature that likes to research: a larger Library draws Warlocks, and free beds let them in."
                : "Your " + able + " creatures that like to research are elsewhere now (asleep, eating, fighting): drop one that is awake on the Library at [" + at.x + ", " + at.y + "].";
    }

    /** Whether a type of creature likes to research */
    static boolean likesResearch(Creature type) {
        return likes(type, Creature.JobType.RESEARCH);
    }

    static boolean likesResearch(WorldSource w, EntityId id) {
        return likes(w, id, Creature.JobType.RESEARCH);
    }

    private static boolean likes(Creature type, Creature.JobType work) {
        return type.getHappyJobs() != null && Arrays.stream(type.getHappyJobs()).anyMatch(job -> job.getJobType() == work);
    }

    private static boolean likes(WorldSource w, EntityId id, Creature.JobType work) {
        Creature type = w.level().getCreature(w.entityData().getComponent(id, CreatureComponent.class).creatureId);
        return type != null && likes(type, work);
    }

    /** Whether the creature belongs to the keeper's research: it is at it, or likes to and only sleeps, eats or walks now */
    static boolean researcher(WorldSource w, EntityId id) {
        return LevelActionTools.researching(w, id) || likesResearch(w, id) && !own(w, ObjectType.RESEARCHER).isEmpty()
                && w.game().getLevelInfo().getPlayer(LevelWorld.KEEPER).getCurrentResearch() != null;
    }

    /** How many creatures of the keeper are on their way to research or at it */
    static int researchers(WorldSource w) {
        return (int) w.creatures().stream().filter(id -> w.ownerOf(id) == LevelWorld.KEEPER && Vigil.active(w, id))
                .map(id -> w.entityData().getComponent(id, TaskComponent.class))
                .filter(task -> task != null && task.taskType == TaskType.RESEARCH).count();
    }

    /** How many of them have their place in this Library */
    static int researchers(WorldSource w, IRoomController library) {
        return (int) w.creatures().stream().filter(id -> w.ownerOf(id) == LevelWorld.KEEPER && Vigil.active(w, id))
                .map(id -> w.entityData().getComponent(id, TaskComponent.class))
                .filter(task -> task != null && task.taskType == TaskType.RESEARCH && task.targetLocation != null
                && library.getRoomInstance().getCoordinates().contains(task.targetLocation)).count();
    }

    /**
     * Why nothing is researched, {@code null} if somebody is at it
     *
     * @param current whether something is left to research
     * @param books the spell books on the shelves
     * @param shelves the room for them
     */
    static String researchBlocked(WorldSource w, boolean current, int books, int shelves) {
        Room library = w.level().getRoomById(LIBRARY);
        if (!current) {
            return "nothing is left to research";
        }
        if (library == null || own(w, ObjectType.RESEARCHER).isEmpty()) {
            return library == null ? "this level has no Library" : "you have no Library: it needs a " + furniture(w, library) + ", " + needs(w, library);
        }
        if (own(w, ObjectType.RESEARCHER).stream().allMatch(room -> room.getFloorFurnitureCount() == 0)) {
            return "no " + furniture(w, library) + ": " + needs(w, library);
        }
        if (books >= shelves) {
            return "no shelf space: every Library is full of books, nothing more is researched until a Library grows";
        }
        if (researchers(w) > 0) {
            return null;
        }
        List<String> able = w.level().getCreatureList().stream().filter(type -> type.getHappyJobs() != null
                && Arrays.stream(type.getHappyJobs()).anyMatch(job -> job.getJobType() == Creature.JobType.RESEARCH)).map(Creature::getName).toList();
        List<EntityId> have = w.creatures().stream().filter(id -> w.ownerOf(id) == LevelWorld.KEEPER && Vigil.active(w, id)
                && able.contains(w.level().getCreature(w.entityData().getComponent(id, CreatureComponent.class).creatureId)
                        .getName())).toList();
        return "nobody researches now: " + (have.isEmpty() ? "you have no creature that likes to (" + String.join(", ", able) + ")"
                : "you have " + have.size() + " that like to, they come when they do not sleep, eat or fight. Dropping one on the Library sends it to work");
    }
}
