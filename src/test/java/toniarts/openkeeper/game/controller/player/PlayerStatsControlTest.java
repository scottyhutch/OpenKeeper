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

import java.util.EnumSet;
import java.util.Map;
import org.junit.jupiter.api.Test;
import toniarts.openkeeper.game.data.Keeper;
import toniarts.openkeeper.tools.convert.map.Creature;
import toniarts.openkeeper.tools.convert.map.ShotFixtures;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PlayerStatsControlTest {

    private final Keeper keeper = new Keeper(false, (short) 3);
    private final PlayerStatsControl stats = new PlayerStatsControl(keeper);

    @Test
    void countsHeroesSeparatelyFromOtherEnemies() {
        Creature knight = ShotFixtures.creature((short) 1, EnumSet.of(Creature.CreatureFlag.IS_GOOD), EnumSet.noneOf(Creature.CreatureFlag3.class));
        Creature troll = ShotFixtures.creature((short) 2, EnumSet.of(Creature.CreatureFlag.IS_EVIL), EnumSet.noneOf(Creature.CreatureFlag3.class));

        stats.creatureKilled(knight);
        stats.creatureKilled(troll);
        stats.creatureKilled(troll);

        assertEquals(1, stats.getHeroesDestroyed());
        assertEquals(2, stats.getEnemyCreaturesKilled());
        assertEquals(1, keeper.getHeroesDestroyed());
        assertEquals(2, keeper.getEnemyCreaturesKilled());
    }

    @Test
    void countsItemsManufacturedAndCreaturesConverted() {
        stats.itemManufactured();
        stats.itemManufactured();
        stats.creatureConverted();

        assertEquals(2, stats.getItemsManufactured());
        assertEquals(1, stats.getCreaturesConverted());
    }

    @Test
    void countsOwnCreaturesKilled() {
        stats.ownCreatureKilled();
        stats.ownCreatureKilled();

        assertEquals(2, stats.getOwnCreaturesKilled());
        assertEquals(0, stats.getEnemyCreaturesKilled());
    }

    @Test
    void countsSpecialsFound() {
        stats.specialFound();
        stats.specialFound();

        assertEquals(2, stats.getSpecialsFound());
    }

    @Test
    void countsByCreatureId() {
        Creature imp = creature((short) 1);
        Creature sameImpFromAnotherLoad = creature((short) 1);
        Creature goblin = creature((short) 4);

        stats.creatureSlapped(imp);
        stats.creatureSlapped(sameImpFromAnotherLoad);
        stats.creaturePickedUp(goblin);
        stats.creatureDropped(goblin);
        stats.creatureDropped(goblin);

        assertTrue(stats.hasSlapped(sameImpFromAnotherLoad));
        assertFalse(stats.hasSlapped(goblin));
        assertEquals(Map.of((short) 1, 2), stats.getSlaps());
        assertTrue(stats.hasPickedUp(goblin));
        assertFalse(stats.hasPickedUp(imp));
        assertEquals(Map.of((short) 4, 1), stats.getPickUps());
        assertTrue(stats.hasDropped());
        assertTrue(stats.hasDropped(goblin));
        assertFalse(stats.hasDropped(imp));
        assertEquals(Map.of((short) 4, 2), stats.getDrops());
    }

    private static Creature creature(short id) {
        return ShotFixtures.creature(id, EnumSet.noneOf(Creature.CreatureFlag.class), EnumSet.noneOf(Creature.CreatureFlag3.class));
    }
}
