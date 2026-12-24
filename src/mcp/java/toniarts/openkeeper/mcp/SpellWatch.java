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
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import toniarts.openkeeper.game.component.KeeperSpellCast;
import toniarts.openkeeper.game.controller.IPlayerController;
import toniarts.openkeeper.game.controller.KeeperActions;
import toniarts.openkeeper.game.controller.KeeperSpellCastValidator;
import toniarts.openkeeper.game.controller.LevelWorld;
import toniarts.openkeeper.tools.convert.map.KeeperSpell;

/**
 * Tells when the keeper can cast a spell again: the log gets one {@code spell_ready} event when a spell that was cast
 * could not be cast for a while, for its recharge time or for want of mana, and now can. The same event tells a spell
 * that is new to the keeper. To be read inside {@link WorldSource#read}.
 */
final class SpellWatch {

    private final WorldSource w;
    /** The spells the keeper had at the last look, {@code null} before the first */
    private Set<Short> known;
    /** When each spell was cast that could not be cast again since */
    private final Map<Short, Double> waiting = new HashMap<>();
    /** The casts that were told as ready again, or were there before the watch began */
    private final Map<Short, Double> done = new HashMap<>();

    SpellWatch(WorldSource w) {
        this.w = w;
    }

    /** The game seconds until the keeper can cast the spell again, 0 when it has recharged or was never cast */
    static double rechargeLeft(WorldSource w, KeeperSpell spell) {
        EntityId last = spell.getRechargeTime() <= 0 ? null
                : KeeperSpellCastValidator.findLastCast(w.entityData(), LevelWorld.KEEPER, spell.getKeeperSpellId());
        return last == null ? 0
                : Math.max(0, spell.getRechargeTime() - (w.time() - w.entityData().getComponent(last, KeeperSpellCast.class).castTime));
    }

    /** The spells of the keeper */
    static List<KeeperSpell> own(WorldSource w) {
        IPlayerController player = w.game().getPlayerController(LevelWorld.KEEPER);
        List<KeeperSpell> result = new ArrayList<>();
        for (KeeperSpell spell : player.getSpellControl().getTypesAvailable()) {
            if (player.getSpellControl().isAvailable(spell) && spell.getKeeperSpellId() != LevelAvailable.ONE_SHOT_REAPER_SPELL_ID) {
                result.add(spell);
            }
        }
        return result;
    }

    /** Looks whether a spell got ready since the last look, and logs it */
    void look() {
        if (w.game().getPlayerController(LevelWorld.KEEPER) == null) {
            return;
        }
        int mana = w.game().getLevelInfo().getPlayer(LevelWorld.KEEPER).getMana();
        List<KeeperSpell> own = own(w);
        List<KeeperSpell> fresh = known == null ? List.of() : own.stream().filter(s -> !known.contains(s.getKeeperSpellId())).toList();
        for (KeeperSpell spell : own) {
            short id = spell.getKeeperSpellId();
            EntityId last = KeeperSpellCastValidator.findLastCast(w.entityData(), LevelWorld.KEEPER, id);
            if (last == null) {
                continue;
            }
            double cast = w.entityData().getComponent(last, KeeperSpellCast.class).castTime;
            if (known == null) {
                done.put(id, cast);
            }
            if (Double.valueOf(cast).equals(done.get(id))) {
                continue;
            }
            int cost = KeeperActions.castCost(w, id);
            if (rechargeLeft(w, spell) > 0 || mana < cost) {
                waiting.put(id, cast);
            } else {
                done.put(id, cast);
                if (waiting.remove(id) != null) {
                    log(List.of(spell), false, spell.getName() + " can be cast again: it costs " + cost + " mana, you have " + mana);
                }
            }
        }
        if (!fresh.isEmpty()) {
            log(fresh, true, "you can cast " + String.join(", ", fresh.stream().map(s -> s.getName() + " (" + KeeperActions.castCost(w, s.getKeeperSpellId())
                    + " mana)").toList()) + " now, new to you");
        }
        known = new HashSet<>(own.stream().map(KeeperSpell::getKeeperSpellId).toList());
    }

    private void log(List<KeeperSpell> spells, boolean fresh, String text) {
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("tick", w.ticks());
        fields.put("spells", spells.stream().map(KeeperSpell::getName).toList());
        fields.put("new", fresh);
        w.logEvent("spell_ready", text, fields);
    }
}
