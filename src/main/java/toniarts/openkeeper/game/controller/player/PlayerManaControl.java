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
package toniarts.openkeeper.game.controller.player;

import com.simsilica.es.EntityData;
import com.simsilica.es.EntityId;
import com.simsilica.es.filter.FieldFilter;
import java.util.Map;
import toniarts.openkeeper.game.component.KeeperComponent;
import toniarts.openkeeper.game.component.PlayerMana;
import toniarts.openkeeper.game.data.Keeper;
import toniarts.openkeeper.tools.convert.map.Variable;
import toniarts.openkeeper.tools.convert.map.Variable.MiscVariable.MiscType;

/**
 * The player's mana, kept in the {@link PlayerMana} component on the player's
 * entity
 *
 * @author ArchDemon
 */
public final class PlayerManaControl {

    private final Keeper keeper;
    private final EntityData entityData;
    private final int maxManaGain;

    public PlayerManaControl(Keeper keeper, EntityData entityData,
            Map<Variable.MiscVariable.MiscType, Variable.MiscVariable> gameSettings) {
        this.keeper = keeper;
        this.entityData = entityData;

        maxManaGain = (int) gameSettings.get(MiscType.MAXIMUM_MANA_GAIN_PER_SECOND).getValue();
        if (getPlayerMana() == null) {

            // A loaded game has the mana already
            setMana(new PlayerMana(0, (int) gameSettings.get(MiscType.MAXIMUM_MANA_THRESHOLD).getValue(), 0, 0, 0));
        }
    }

    /**
     * Updates gain and loose and adds/removes mana accordingly to the player.
     * The gain is limited to the maximum mana gain per second, raised by the
     * owned tiles (mana vaults), and the loose is paid after the limit
     * (DKII.EXE 0x4C10E0; a tile changing owner moves its raise in 0x4559D0).<br>
     * The possession, Call to Arms and Horned Reaper upkeep is in the loose,
     * but DKII.EXE also adds it to the gain before the limit (0x4C10E0, the
     * loss from 0x4C17A0). So it only costs the part of it that pushes the
     * gain over the limit. The imp and trap upkeep is paid in full after the
     * limit.<br>
     * The mana spent at once since the last update leaves the loose here, like
     * DKII.EXE clears it before the update (0x4C10E0)
     *
     * @param gain mana gain
     * @param loose mana loose, with the possession, Call to Arms and Horned Reaper
     * upkeep
     * @param maxGainIncrease how much the owned mana sources raise the gain
     * limit
     * @param spellUpkeep the possession, Call to Arms and Horned Reaper upkeep
     * per second
     * @param manaRegeneration the mana regeneration option of the game: 0 is
     * low, 1 normal and 2 high
     */
    public void updateMana(int gain, int loose, int maxGainIncrease, int spellUpkeep, int manaRegeneration) {
        PlayerMana mana = getPlayerMana();
        int cappedGain = Math.min(gain + spellUpkeep, maxManaGain + maxGainIncrease);

        // Like DK II (0x4C10E0), low halves the change of the second, rounding towards zero, and high doubles it. That
        // goes for a loss too
        int change = cappedGain - loose;
        change = switch (manaRegeneration) {
            case 0 -> change / 2;
            case 2 -> change * 2;
            default -> change;
        };
        setMana(new PlayerMana(limit(mana.mana + change, mana.maxMana), mana.maxMana, cappedGain, loose, loose - spellUpkeep));
    }

    /**
     * Spends mana at once, like a spell that is cast or a trap that fires.
     * DKII.EXE adds it to the keeper's loss of the second it is spent in
     * (0x4C17A0), so it shows with the other losses until the next update
     *
     * @param amount the mana spent
     */
    public void spendMana(int amount) {
        PlayerMana mana = getPlayerMana();
        setMana(new PlayerMana(limit(mana.mana - amount, mana.maxMana), mana.maxMana, mana.manaGain, mana.manaLoose + amount, mana.manaUpkeep));
    }

    public void addMana(int value) {
        PlayerMana mana = getPlayerMana();
        setMana(new PlayerMana(limit(mana.mana + value, mana.maxMana), mana.maxMana, mana.manaGain, mana.manaLoose, mana.manaUpkeep));
    }

    /**
     * Get the player's mana
     *
     * @return the mana, its maximum, gain, loose and upkeep
     */
    public PlayerMana getPlayerMana() {
        return entityData.getComponent(getEntityId(), PlayerMana.class);
    }

    public int getMana() {
        return getPlayerMana().mana;
    }

    /**
     * Whether the keeper has the mana to go on possessing. DKII.EXE ends the
     * possession once the mana less the imp and trap upkeep per second is
     * below the possession cost per second (0x4C10E0). The mana just spent
     * is already gone from the mana, it doesn't count again.
     *
     * @param manaDrain the possession cost per second
     * @return true if the possession can go on
     */
    public boolean hasEnoughMana(int manaDrain) {
        PlayerMana mana = getPlayerMana();
        return mana.mana - mana.manaUpkeep >= manaDrain;
    }

    private static int limit(int value, int maxMana) {
        return Math.min(Math.max(0, value), maxMana);
    }

    private void setMana(PlayerMana mana) {
        entityData.setComponent(getEntityId(), mana);
    }

    private EntityId getEntityId() {
        return entityData.findEntity(new FieldFilter(KeeperComponent.class, "playerId", keeper.getId()), KeeperComponent.class);
    }
}
