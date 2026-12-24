/*
 * Copyright (C) 2014-2016 OpenKeeper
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

import com.jme3.util.SafeArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import toniarts.openkeeper.game.data.Keeper;
import toniarts.openkeeper.game.listener.PlayerStatsListener;
import toniarts.openkeeper.tools.convert.map.Creature;

/**
 * A class to hold player's miscellaneous statistics. The counts are kept by
 * creature ID, so that they can be saved with the game.
 *
 * @author Toni Helenius <helenius.toni@gmail.com>
 */
public final class PlayerStatsControl {

    private static final int NO_SLAPS_LIMIT = 0;

    private int payDays;
    private int slapsLimit = NO_SLAPS_LIMIT;
    private int slapsSinceLimit;
    private final AtomicInteger slapCount = new AtomicInteger();
    private final Map<Short, Integer> slapsMap = new HashMap<>();
    private final Map<Short, Integer> pickUpsMap = new HashMap<>();
    private final Map<Short, Integer> dropsMap = new HashMap<>();
    private final Map<Short, Integer> creaturesKilledByOwner = new HashMap<>();
    private final transient Keeper keeper;
    private final transient SafeArrayList<PlayerStatsListener> listeners = new SafeArrayList<>(PlayerStatsListener.class);

    public PlayerStatsControl(Keeper keeper) {
        this.keeper = keeper;
    }

    /**
     * One of the player's own creatures has died (DKII.EXE 0x487C70, CPlayer
     * +0x173)
     */
    public void ownCreatureKilled() {
        keeper.setOwnCreaturesKilled(keeper.getOwnCreaturesKilled() + 1);
        updateListeners();
    }

    /**
     * The player has finished a research item, its book has found room in a
     * Library (DKII.EXE 0x4C2DC0, CPlayer +0x17B)
     */
    public void researchCompleted() {
        keeper.setResearchCompleted(keeper.getResearchCompleted() + 1);
        updateListeners();
    }

    /**
     * The player has paid for building a room tile, a door or a trap, DK II
     * adds it up for the Dungeon Value (CPlayer +0x177; 0x4C5C30, 0x4C33B0,
     * 0x4C3860)
     *
     * @param cost the gold paid
     */
    public void paidForBuilding(int cost) {
        keeper.addGoldSpentOnBuilding(cost);
        updateListeners();
    }

    public void addListener(PlayerStatsListener listener) {
        listeners.add(listener);
    }

    public void removeListener(PlayerStatsListener listener) {
        listeners.remove(listener);
    }

    private void updateListeners() {
        for (PlayerStatsListener listener : listeners.getArray()) {
            listener.onStatsChange(keeper.getId(), keeper.getEnemyCreaturesKilled(), keeper.getHeroesDestroyed(),
                    keeper.getOwnCreaturesKilled(), keeper.getResearchCompleted(), keeper.getGoldSpentOnBuilding());
        }
    }

    /** All accepted hand slaps credited to this player, independent of effect refreshes. */
    public int getSlapCount() {
        return slapCount.get();
    }

    public void entitySlapped() {
        slapCount.incrementAndGet();
    }

    /**
     * The player has killed a creature. DK II counts the heroes apart from the
     * other creatures, and every kill once more by the creature's owner, his
     * own creatures too (DKII.EXE 0x487C70, CPlayer +0x14A, +0x146 and +0x19E)
     *
     * @param killerId the player
     * @param victimOwnerId the owner of the creature that was killed
     * @param hero whether the creature is a hero
     */
    public void creatureKilled(short killerId, short victimOwnerId, boolean hero) {
        creaturesKilledByOwner.merge(victimOwnerId, 1, Integer::sum);
        if (hero) {
            keeper.setHeroesDestroyed(keeper.getHeroesDestroyed() + 1);
        } else if (killerId != victimOwnerId) {
            keeper.setEnemyCreaturesKilled(keeper.getEnemyCreaturesKilled() + 1);
        }
        updateListeners();
    }

    /** Victim player 0 selects the total, which has no heroes in it, otherwise the selected owner's deaths. */
    public int getCreaturesKilled(short victimOwnerId) {
        return victimOwnerId == 0 ? keeper.getEnemyCreaturesKilled()
                : creaturesKilledByOwner.getOrDefault(victimOwnerId, 0);
    }

    public boolean hasSlapped() {
        return !slapsMap.isEmpty();
    }

    public boolean hasSlapped(Creature creature) {
        return slapsMap.containsKey(creature.getCreatureId());
    }

    /**
     * Counts a pay day of the player
     */
    public void payDay() {
        payDays++;
    }

    /**
     * Get how many pay days the player has had
     *
     * @return the pay days
     */
    public int getPayDays() {
        return payDays;
    }

    public void creatureSlapped(Creature creature) {
        increaseMapCount(creature, slapsMap);
    }

    /**
     * Sets how many times the player may slap from now on
     *
     * @param limit the number of slaps, 0 for no limit
     */
    public void setSlapsLimit(int limit) {

        // An unsigned limit too big for an int comes in negative, take it as no limit
        slapsLimit = Math.max(NO_SLAPS_LIMIT, limit);
        slapsSinceLimit = 0;
    }

    /**
     * Uses one slap of the player, if the limit allows it
     *
     * @return whether the player may slap
     */
    public boolean tryUseSlap() {
        if (slapsLimit == NO_SLAPS_LIMIT) {
            return true;
        }
        if (slapsSinceLimit >= slapsLimit) {
            return false;
        }
        slapsSinceLimit++;
        return true;
    }

    private void increaseMapCount(Creature creature, Map<Short, Integer> map) {
        map.merge(creature.getCreatureId(), 1, Integer::sum);
    }

    public boolean hasPickedUp() {
        return !pickUpsMap.isEmpty();
    }

    public boolean hasPickedUp(Creature creature) {
        return pickUpsMap.containsKey(creature.getCreatureId());
    }

    public void creaturePickedUp(Creature creature) {
        increaseMapCount(creature, pickUpsMap);
    }

    public boolean hasDropped() {
        return !dropsMap.isEmpty();
    }

    public boolean hasDropped(Creature creature) {
        return dropsMap.containsKey(creature.getCreatureId());
    }

    public void creatureDropped(Creature creature) {
        increaseMapCount(creature, dropsMap);
    }

    /**
     * Get how many times each creature type has been slapped
     *
     * @return read only view
     */
    public Map<Short, Integer> getSlaps() {
        return Collections.unmodifiableMap(slapsMap);
    }

    /**
     * Get how many times each creature type has been picked up
     *
     * @return read only view
     */
    public Map<Short, Integer> getPickUps() {
        return Collections.unmodifiableMap(pickUpsMap);
    }

    /**
     * Get how many times each creature type has been dropped
     *
     * @return read only view
     */
    public Map<Short, Integer> getDrops() {
        return Collections.unmodifiableMap(dropsMap);
    }

    /**
     * Get the number of the player's own creatures that have died
     *
     * @return own creatures killed
     */
    public int getOwnCreaturesKilled() {
        return keeper.getOwnCreaturesKilled();
    }

    /**
     * Get the number of enemy creatures, not heroes, killed
     *
     * @return enemy creatures killed
     */
    public int getEnemyCreaturesKilled() {
        return keeper.getEnemyCreaturesKilled();
    }

    /**
     * Get the number of heroes killed
     *
     * @return heroes destroyed
     */
    public int getHeroesDestroyed() {
        return keeper.getHeroesDestroyed();
    }

    /**
     * The player has activated a special
     */
    public void specialFound() {
        keeper.setSpecialsFound(keeper.getSpecialsFound() + 1);
    }

    /**
     * Get the number of specials the player has activated
     *
     * @return specials found
     */
    public int getSpecialsFound() {
        return keeper.getSpecialsFound();
    }

    /**
     * A workshop has finished a trap or a door for the player
     */
    public void itemManufactured() {
        keeper.setItemsManufactured(keeper.getItemsManufactured() + 1);
    }

    /**
     * Get the number of traps and doors the player's workshops have finished
     *
     * @return items manufactured
     */
    public int getItemsManufactured() {
        return keeper.getItemsManufactured();
    }

    /**
     * A creature has been converted to the player's side in the torture chamber
     */
    public void creatureConverted() {
        keeper.setCreaturesConverted(keeper.getCreaturesConverted() + 1);
    }

    /**
     * Get the number of creatures the player has converted by torturing
     *
     * @return creatures converted
     */
    public int getCreaturesConverted() {
        return keeper.getCreaturesConverted();
    }

}
