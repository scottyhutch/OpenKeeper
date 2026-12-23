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

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Which levels {@link LevelWorld} plays as campaign levels
 */
class LevelWorldTest {

    @ParameterizedTest
    @ValueSource(strings = {"level1", "Level20", "level6a", "Level15b"})
    void theLevelsOfTheCampaignArePlayedAsSuch(String name) {
        assertTrue(LevelWorld.isCampaignLevel(name));
    }

    @ParameterizedTest
    @ValueSource(strings = {"Small", "Bottleneck", "mpd1", "FrontEnd3DLevel"})
    void theOtherMapsAreNot(String name) {
        assertFalse(LevelWorld.isCampaignLevel(name));
    }
}
