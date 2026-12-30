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
import com.simsilica.es.base.DefaultEntityData;
import java.lang.reflect.Proxy;
import org.junit.jupiter.api.Test;
import toniarts.openkeeper.game.component.CreatureAi;
import toniarts.openkeeper.game.component.GuardCall;
import toniarts.openkeeper.game.controller.creature.CreatureState;
import toniarts.openkeeper.utils.Point;
import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * A scout that runs to a Guard Room with word of an enemy is on the run, as it is for the game, the guard that goes to
 * the enemy after that is not
 */
class GuardCallDoingTest {

    private final DefaultEntityData data = new DefaultEntityData();

    private String doing(EntityId room) {
        EntityId id = data.createEntity();
        data.setComponents(id, new CreatureAi(0, CreatureState.GUARD_CALL, (short) 1), new GuardCall((short) 3, new Point(5, 5), room, 10));
        WorldSource world = (WorldSource) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[]{WorldSource.class},
                (proxy, method, args) -> method.getName().equals("entityData") ? data : method.getName().equals("inHand") ? false : null);
        return LevelSummary.doing(world, id);
    }

    @Test
    void aScoutThatReportsFlees() {
        assertEquals("fleeing", doing(data.createEntity()));
    }

    @Test
    void aGuardThatAnswersDoesNot() {
        assertEquals("working", doing(null));
    }
}
