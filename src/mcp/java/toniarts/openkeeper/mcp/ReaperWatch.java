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
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import toniarts.openkeeper.game.component.SummonedReaper;
import toniarts.openkeeper.game.controller.LevelWorld;
import toniarts.openkeeper.game.controller.ReaperSummoner;
import toniarts.openkeeper.game.logic.SummonedReaperSystem;
import toniarts.openkeeper.tools.convert.map.KeeperSpell;
import toniarts.openkeeper.utils.Point;

/**
 * Follows the Horned Reaper that the keeper has summoned and logs one {@code reaper_left} event when he goes: on the
 * screen he stops, stands for some seconds and fades away. Also says how long he stays, which the game does not. To be
 * read inside {@link WorldSource#read}.
 */
final class ReaperWatch {

    private final WorldSource w;
    /** The Reapers that are here, with the tile they were last on */
    private final Map<EntityId, Point> here = new HashMap<>();
    private final Set<EntityId> told = new HashSet<>();

    ReaperWatch(WorldSource w) {
        this.w = w;
    }

    /** Whether the spell brings the Reaper */
    static boolean summons(KeeperSpell spell) {
        return spell.getKeeperSpellId() == ReaperSummoner.SUMMON_REAPER_SPELL_ID || spell.getKeeperSpellId() == ReaperSummoner.ONE_SHOT_REAPER_SPELL_ID;
    }

    /** How long the Reaper of the spell stays with so much mana left after the cast */
    static String stay(KeeperSpell spell, int mana) {
        String soon = " He goes sooner when you slap him, and at once when he can walk to no enemy creature and no enemy Heart: cast him where one is in reach."
                + " A reaper_left event tells when he goes";
        if (spell.getShotData1() > 0) {
            return "he stays " + spell.getShotData1() + " game seconds." + soon;
        }
        int free = (int) SummonedReaperSystem.UPKEEP_DELAY_SECONDS;
        return "the first " + free + " game seconds are free, then he costs " + spell.getManaDrain() + " mana a second and goes when you can't pay: with "
                + mana + " mana left that is about " + (free + mana / Math.max(1, spell.getManaDrain())) + " seconds in all." + soon;
    }

    /** Looks whether he has begun to leave since the last look, or is gone */
    void look() {
        Set<EntityId> now = new HashSet<>();
        for (EntityId id : w.entityData().findEntities(null, SummonedReaper.class)) {
            if (w.ownerOf(id) != LevelWorld.KEEPER) {
                continue;
            }
            now.add(id);
            SummonedReaper reaper = w.entityData().getComponent(id, SummonedReaper.class);
            if (w.tileOf(id) != null) {
                here.put(id, w.tileOf(id));
            }
            if (reaper.leaveTime != SummonedReaper.NOT_YET && told.add(id)) {
                int mana = w.mana(LevelWorld.KEEPER);
                String why = reaper.manaDrain > 0 && mana < reaper.manaDrain ? "you can't pay his " + reaper.manaDrain + " mana a second any more"
                        : reaper.lifetime > 0 && w.time() - reaper.summonTime >= reaper.lifetime ? "his time is up" : "he was slapped or finds nothing more to destroy";
                log(id, "Your Horned Reaper goes back: " + why);
            }
        }
        for (EntityId id : List.copyOf(here.keySet())) {
            if (!now.contains(id)) {
                if (told.add(id)) {
                    log(id, "Your Horned Reaper is gone");
                }
                here.remove(id);
            }
        }
    }

    private void log(EntityId id, String text) {
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("tick", w.ticks());
        fields.put("id", id.getId());
        Point tile = here.get(id);
        fields.put("tile", tile == null ? null : List.of(tile.x, tile.y));
        w.logEvent("reaper_left", text, fields);
    }
}
