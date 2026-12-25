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
package toniarts.openkeeper.game.controller.player;

import com.simsilica.es.EntityData;
import com.simsilica.es.EntityId;
import com.simsilica.es.EntitySet;
import com.simsilica.es.base.DefaultEntityData;
import com.simsilica.es.filter.FieldFilter;
import java.util.Map;
import org.junit.jupiter.api.Test;
import toniarts.openkeeper.game.component.KeeperComponent;
import toniarts.openkeeper.game.component.PlayerMana;
import toniarts.openkeeper.game.data.Keeper;
import toniarts.openkeeper.tools.convert.map.TrapFiringFixtures;
import toniarts.openkeeper.tools.convert.map.Variable.MiscVariable.MiscType;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The mana is on the player's entity. What a keeper spends at once shows with
 * the loss of that second, and the gain is limited
 */
class PlayerManaControlTest {

    private static final short PLAYER_ID = 3;
    private static final short OTHER_PLAYER_ID = 4;
    private static final int MAXIMUM_MANA = 200000;

    private final EntityData entityData = new DefaultEntityData();
    private final EntityId playerEntity = createKeeperEntity(PLAYER_ID);
    private final EntityId otherPlayerEntity = createKeeperEntity(OTHER_PLAYER_ID);
    private final PlayerManaControl manaControl = createManaControl();

    @Test
    void theMaximumComesFromTheLevelSettings() {
        PlayerMana mana = entityData.getComponent(playerEntity, PlayerMana.class);

        assertEquals(0, mana.mana);
        assertEquals(MAXIMUM_MANA, mana.maxMana);
    }

    @Test
    void addedManaIsCappedByTheMaximum() {
        manaControl.addMana(200001);

        assertEquals(MAXIMUM_MANA, entityData.getComponent(playerEntity, PlayerMana.class).mana);
        assertEquals(MAXIMUM_MANA, manaControl.getMana());
    }

    @Test
    void manaDoesNotGoBelowZero() {
        manaControl.addMana(300);
        manaControl.addMana(-500);

        assertEquals(0, manaControl.getMana());
    }

    @Test
    void onlyThePlayersOwnEntityChanges() {
        manaControl.addMana(500);

        PlayerMana otherMana = entityData.getComponent(otherPlayerEntity, PlayerMana.class);
        assertNull(otherMana);
        assertEquals(500, entityData.getComponent(playerEntity, PlayerMana.class).mana);
    }

    @Test
    void clientWatchingThePlayerEntitySeesTheMana() {
        EntitySet keeperEntity = entityData.getEntities(new FieldFilter(KeeperComponent.class, "playerId", PLAYER_ID), KeeperComponent.class, PlayerMana.class);
        manaControl.updateMana(50, 20, 0, 0, 1);

        assertTrue(keeperEntity.applyChanges());
        assertEquals(1, keeperEntity.size());
        PlayerMana mana = keeperEntity.iterator().next().get(PlayerMana.class);
        assertEquals(30, mana.mana);
        assertEquals(50, mana.manaGain);
        assertEquals(20, mana.manaLoose);
        keeperEntity.release();
    }

    @Test
    void theManaOfALoadedGameStays() {
        manaControl.addMana(500);
        manaControl.updateMana(50, 20, 0, 0, 1);

        assertEquals(530, createManaControl().getMana());
    }

    @Test
    void gainUnderTheLimitIsKept() {
        manaControl.updateMana(130, 7, 0, 0, 1);

        assertEquals(130, manaControl.getPlayerMana().manaGain);
        assertEquals(7, manaControl.getPlayerMana().manaLoose);
        assertEquals(123, manaControl.getMana());
    }

    @Test
    void gainIsCappedAtTheMaximumManaGain() {
        manaControl.updateMana(800, 0, 0, 0, 1);

        assertEquals(500, manaControl.getPlayerMana().manaGain);
        assertEquals(500, manaControl.getMana());
    }

    @Test
    void upkeepIsPaidAfterTheCap() {
        manaControl.updateMana(800, 70, 0, 0, 1);

        assertEquals(500, manaControl.getPlayerMana().manaGain);
        assertEquals(430, manaControl.getMana());
    }

    @Test
    void ownedTilesRaiseTheCap() {
        manaControl.updateMana(800, 0, 200, 0, 1);

        assertEquals(700, manaControl.getPlayerMana().manaGain);
        assertEquals(700, manaControl.getMana());
    }

    @Test
    void spentManaIsTakenAtOnceAndShowsWithTheLoss() {
        setMana(1000);
        manaControl.updateMana(20, 5, 0, 0, 1);

        manaControl.spendMana(250);

        assertEquals(765, manaControl.getMana());
        assertEquals(255, manaControl.getPlayerMana().manaLoose);
        assertEquals(20, manaControl.getPlayerMana().manaGain);
    }

    @Test
    void spentManaLeavesTheLossAtTheNextUpdate() {
        setMana(1000);
        manaControl.spendMana(250);

        manaControl.updateMana(20, 5, 0, 0, 1);

        assertEquals(5, manaControl.getPlayerMana().manaLoose);

        // The spent mana isn't taken a second time
        assertEquals(765, manaControl.getMana());
    }

    @Test
    void possessionUnderTheGainLimitCostsNothing() {
        setMana(1000);

        // A Bile Demon costs 300 a second, it is in the loss too
        manaControl.updateMana(130, 300, 0, 300, 1);

        assertEquals(430, manaControl.getPlayerMana().manaGain);
        assertEquals(300, manaControl.getPlayerMana().manaLoose);
        assertEquals(1130, manaControl.getMana());
    }

    @Test
    void possessionCostsWhatGoesOverTheGainLimit() {
        setMana(1000);

        // A Vampire costs 600 a second, plus an imp's 7
        manaControl.updateMana(230, 607, 0, 600, 1);

        assertEquals(500, manaControl.getPlayerMana().manaGain);
        assertEquals(607, manaControl.getPlayerMana().manaLoose);
        assertEquals(893, manaControl.getMana());
    }

    @Test
    void possessionEndsWhenTheManaLessTheImpUpkeepIsBelowTheCost() {

        // A Vampire costs 600 a second, plus an imp's 7
        manaControl.updateMana(230, 607, 0, 600, 1);

        setMana(607);
        assertTrue(manaControl.hasEnoughMana(600));

        setMana(606);
        assertFalse(manaControl.hasEnoughMana(600));
    }

    @Test
    void manaJustSpentDoesNotEndThePossession() {
        setMana(2000);
        manaControl.updateMana(0, 607, 0, 600, 1);

        // The mana just spent shows in the loss until the next update, but it is gone from the mana already
        manaControl.spendMana(1286);

        assertEquals(607, manaControl.getMana());
        assertTrue(manaControl.hasEnoughMana(600));
    }

    private void setMana(int mana) {
        manaControl.addMana(mana - manaControl.getMana());
    }

    private PlayerManaControl createManaControl() {
        return new PlayerManaControl(new Keeper(false, PLAYER_ID), entityData, Map.of(
                MiscType.MAXIMUM_MANA_THRESHOLD, TrapFiringFixtures.miscVariable(MiscType.MAXIMUM_MANA_THRESHOLD, MAXIMUM_MANA),
                MiscType.MAXIMUM_MANA_GAIN_PER_SECOND, TrapFiringFixtures.miscVariable(MiscType.MAXIMUM_MANA_GAIN_PER_SECOND, 500)));
    }

    private EntityId createKeeperEntity(short playerId) {
        EntityId entityId = entityData.createEntity();
        entityData.setComponent(entityId, new KeeperComponent(playerId));
        return entityId;
    }

}
