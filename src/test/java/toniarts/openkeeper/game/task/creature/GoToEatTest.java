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
package toniarts.openkeeper.game.task.creature;

import com.simsilica.es.EntityData;
import com.simsilica.es.EntityId;
import com.simsilica.es.base.DefaultEntityData;
import java.lang.reflect.Proxy;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import org.junit.jupiter.api.Test;
import toniarts.openkeeper.game.component.Food;
import toniarts.openkeeper.game.controller.creature.ICreatureController;
import toniarts.openkeeper.game.logic.IEntityPositionLookup;
import toniarts.openkeeper.game.map.IMapTileInformation;
import toniarts.openkeeper.utils.Point;

/**
 * A creature turns to its chicken before it eats it (DKII.EXE 0x463760,
 * 0x4B2AE0)
 */
public class GoToEatTest {

    private final EntityData entityData = new DefaultEntityData();
    private final EntityId chicken = entityData.createEntity();
    private boolean facing;
    private EntityId turnedTo;
    private int meals;

    @Test
    public void eatsOnlyOnceItFacesTheChicken() {
        entityData.setComponent(chicken, new Food());
        ICreatureController creature = (ICreatureController) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[]{ICreatureController.class}, (proxy, method, args) -> switch (method.getName()) {
                    case "turnToAttackTarget" -> {
                        turnedTo = (EntityId) args[0];
                        yield facing;
                    }
                    case "eat" -> {
                        meals++;
                        yield null;
                    }
                    case "isHungry" -> true;
                    default -> null;
                });
        IMapTileInformation tile = (IMapTileInformation) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[]{IMapTileInformation.class}, (proxy, method, args) -> "getLocation".equals(method.getName()) ? new Point(1, 1) : null);
        IEntityPositionLookup lookup = (IEntityPositionLookup) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[]{IEntityPositionLookup.class}, (proxy, method, args) -> "getEntityLocation".equals(method.getName()) ? tile : null);
        GoToEat task = new GoToEat(null, null, lookup, chicken, entityData, creature);

        task.executeTask(creature, 0.25f);

        assertEquals(chicken, turnedTo);
        assertEquals(0, meals);
        assertTrue(task.isValid(creature));

        facing = true;
        task.executeTask(creature, 0.5f);

        assertEquals(1, meals);
        assertFalse(task.isValid(creature));
    }

}
