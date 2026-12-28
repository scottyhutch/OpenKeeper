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
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import toniarts.openkeeper.game.component.ObjectComponent;
import toniarts.openkeeper.game.controller.KeeperActions;
import toniarts.openkeeper.game.controller.ObjectsController;
import toniarts.openkeeper.tools.convert.map.GameObject;
import toniarts.openkeeper.utils.Point;

/**
 * The special (mystery) boxes that lie on the map, for level_status, level_summary, level_tile and level_open_box. A
 * player reads what a box does from its tooltip, so the answers tell it too. Read inside {@link WorldSource#read}.
 */
final class SpecialBoxes {

    private SpecialBoxes() {
    }

    /** What is in a box, {@code null} if the thing is none */
    static String name(WorldSource w, EntityId id) {
        GameObject box = KeeperActions.specialBox(w, id);
        return box == null ? null : box.getName().replaceAll("(?i)^Special *\\[ *| *]$", "");
    }

    /** The box on a tile, {@code null} if there is none */
    static EntityId at(WorldSource w, Point tile) {
        return all(w).stream().filter(id -> tile.equals(w.tileOf(id))).findFirst().orElse(null);
    }

    /** The boxes the keeper sees, in few words: {@code Make Safe [31, 96]}, with a word for those that can be opened */
    static List<String> seen(WorldSource w, Vigil vigil) {
        return all(w).stream().filter(id -> vigil.sees(w.tileOf(id)))
                .map(id -> name(w, id) + " [" + w.tileOf(id).x + ", " + w.tileOf(id).y + "]" + (KeeperActions.boxRefusal(w, id) == null ? ", level_open_box opens it" : "")).toList();
    }

    private static List<EntityId> all(WorldSource w) {
        return w.entityData().findEntities(null, ObjectComponent.class).stream()
                .filter(id -> KeeperActions.specialBox(w, id) != null && w.tileOf(id) != null)
                .sorted(Comparator.comparingInt((EntityId id) -> w.tileOf(id).y).thenComparingInt(id -> w.tileOf(id).x).thenComparingLong(EntityId::getId)).toList();
    }

    /** The boxes that may be told, for an answer */
    static List<Object> describe(WorldSource w, Sight sight) {
        List<Object> result = new ArrayList<>();
        for (EntityId id : all(w)) {
            if (sight.tile(w.tileOf(id))) {
                result.add(describe(w, id));
            }
        }
        return result;
    }

    /** One box for an answer: what it is, what it does, where it is and why it can't be opened now */
    static Map<String, Object> describe(WorldSource w, EntityId id) {
        Point tile = w.tileOf(id);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("id", id.getId());
        result.put("special", name(w, id));
        result.put("does", does(w.entityData().getComponent(id, ObjectComponent.class).objectId));
        result.put("tile", List.of(tile.x, tile.y));
        String refusal = KeeperActions.boxRefusal(w, id);
        result.put("canOpen", refusal == null);
        if (refusal != null) {
            result.put("why", refusal);
        }
        return result;
    }

    private static String does(short objectId) {
        return switch (objectId) {
            case ObjectsController.OBJECT_SPECIAL_INCREASE_LEVEL_ID ->
                "all your creatures gain one level";
            case ObjectsController.OBJECT_SPECIAL_REVEAL_MAP_ID ->
                "you see the whole map";
            case ObjectsController.OBJECT_SPECIAL_MAKE_SAFE_ID ->
                "claims the rock walls all around your land and repairs your own";
            case ObjectsController.OBJECT_SPECIAL_DESTROY_WALLS_ID ->
                "the reinforced walls of all other keepers become plain rock";
            case ObjectsController.OBJECT_SPECIAL_INCREASE_GOLD_ID ->
                "gold for your Treasuries, what they can't hold lies where the box was";
            case ObjectsController.OBJECT_SPECIAL_MANA_BOOST_ID ->
                "mana at once";
            case ObjectsController.OBJECT_SPECIAL_STUN_IMPS_ID ->
                "the imps of all other keepers stand still for a while";
            case ObjectsController.OBJECT_SPECIAL_RECEIVE_IMPS_ID ->
                "new imps of level 5";
            case ObjectsController.OBJECT_SPECIAL_MAKE_HAPPY_ID ->
                "all your creatures become content";
            case ObjectsController.OBJECT_SPECIAL_MAKE_UNHAPPY_ID ->
                "the creatures of the other keepers become unhappy";
            case ObjectsController.OBJECT_SPECIAL_KILL_CREATURES_ID ->
                "kills one creature that is not yours, it is dropped on it with the hand";
            case ObjectsController.OBJECT_SPECIAL_HEAL_ALL_ID ->
                "heals all your creatures";
            case ObjectsController.OBJECT_SPECIAL_LOCATE_HIDDEN_LAND_ID ->
                "opens a hidden land of the campaign, nothing in this level";
            case ObjectsController.OBJECT_SPECIAL_TRANSFER_CREATURE_ID ->
                "takes one of your creatures to the next level, it is dropped on it with the hand";
            default ->
                "unknown";
        };
    }
}
