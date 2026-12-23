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

import com.jme3.math.Vector3f;
import com.simsilica.es.EntityId;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import org.junit.jupiter.api.Test;
import toniarts.openkeeper.game.component.Gold;
import toniarts.openkeeper.game.component.Owner;

/**
 * The fingerprint of a game's state: the same state gives the same text and hash, whatever order its sets and
 * maps happen to have. No game is needed.
 */
class StateHashTest {

    private enum Kind {
        FIRST, SECOND
    }

    private static final class Thing {

        private final Vector3f where = new Vector3f(1.5f, 0, -2);
        private final EntityId target = new EntityId(42);
        private final Kind kind = Kind.SECOND;
        private final int[] numbers = {3, 1, 2};
        private final List<String> order = List.of("b", "a");
        private final Object nothing = null;
        private static final int IGNORED = 1;
    }

    @Test
    void aValueIsWrittenWithItsFieldsByName() {
        assertEquals("Thing(kind=SECOND,nothing=null,numbers=[3,1,2],order=[b,a],target=#42,where=Vector3f(x=1.5,y=0.0,z=-2.0))",
                StateHash.text(new Thing()));
        assertEquals(StateHash.text(new Owner((short) 3, (short) 3)), StateHash.text(new Owner((short) 3, (short) 3)));
        assertNotEquals(StateHash.text(new Gold(100, 250)), StateHash.text(new Gold(101, 250)));
    }

    @Test
    void setsAndMapsAreWrittenInOrder() {
        Set<Object> set = new HashSet<>(List.of(new EntityId(7), new EntityId(3), Kind.SECOND, Kind.FIRST));
        assertEquals("[#3,#7,FIRST,SECOND]", StateHash.text(set));
        Map<Object, Object> map = new HashMap<>();
        map.put(Kind.SECOND, 2);
        map.put(Kind.FIRST, List.of(1));
        assertEquals("{FIRST=[1],SECOND=2}", StateHash.text(map));
    }

    @Test
    void theHashOfTheStateChangesWithAnyPart() {
        Map<String, List<String>> state = new LinkedHashMap<>();
        state.put("time", List.of("40"));
        state.put("Gold", List.of("5 Gold(gold=100,maxGold=250)", "9 Gold(gold=0,maxGold=250)"));
        Map<String, String> hashes = StateHash.hashes(state);
        assertEquals(List.of("time", "Gold"), List.copyOf(hashes.keySet()));
        assertEquals(16, hashes.get("Gold").length());
        String total = StateHash.total(hashes);
        assertEquals(total, StateHash.total(StateHash.hashes(new LinkedHashMap<>(state))));

        state.put("Gold", List.of("5 Gold(gold=100,maxGold=250)", "9 Gold(gold=1,maxGold=250)"));
        Map<String, String> changed = StateHash.hashes(state);
        assertEquals(hashes.get("time"), changed.get("time"));
        assertNotEquals(hashes.get("Gold"), changed.get("Gold"));
        assertNotEquals(total, StateHash.total(changed));
    }
}
