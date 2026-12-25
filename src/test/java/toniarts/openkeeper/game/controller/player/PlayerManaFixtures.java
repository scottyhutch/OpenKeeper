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
import com.simsilica.es.filter.FieldFilter;
import java.util.Map;
import toniarts.openkeeper.game.component.KeeperComponent;
import toniarts.openkeeper.game.component.PlayerMana;
import toniarts.openkeeper.game.data.Keeper;
import toniarts.openkeeper.tools.convert.map.Variable.MiscVariable.MiscType;
import toniarts.openkeeper.tools.convert.map.VariableFixtures;

/**
 * The mana of a test's keeper, on the keeper's entity. The entity is made when
 * the test has none.
 */
public final class PlayerManaFixtures {

    private static final int MAXIMUM_MANA = 200000;

    private PlayerManaFixtures() {
    }

    public static PlayerManaControl manaControl(EntityData entityData, Keeper keeper, int maximumGain) {
        getEntityId(entityData, keeper);
        return new PlayerManaControl(keeper, entityData, Map.of(
                MiscType.MAXIMUM_MANA_THRESHOLD, VariableFixtures.miscVariable(MiscType.MAXIMUM_MANA_THRESHOLD, MAXIMUM_MANA),
                MiscType.MAXIMUM_MANA_GAIN_PER_SECOND, VariableFixtures.miscVariable(MiscType.MAXIMUM_MANA_GAIN_PER_SECOND, maximumGain)));
    }

    public static PlayerMana getMana(EntityData entityData, Keeper keeper) {
        return entityData.getComponent(getEntityId(entityData, keeper), PlayerMana.class);
    }

    public static void setMana(EntityData entityData, Keeper keeper, int mana) {
        setMana(entityData, keeper, mana, 0, 0, 0);
    }

    public static void setMana(EntityData entityData, Keeper keeper, int mana, int gain, int loose, int upkeep) {
        entityData.setComponent(getEntityId(entityData, keeper), new PlayerMana(mana, MAXIMUM_MANA, gain, loose, upkeep));
    }

    private static EntityId getEntityId(EntityData entityData, Keeper keeper) {
        EntityId entityId = entityData.findEntity(new FieldFilter<>(KeeperComponent.class, "playerId", keeper.getId()), KeeperComponent.class);
        if (entityId == null) {
            entityId = entityData.createEntity();
            entityData.setComponent(entityId, new KeeperComponent(keeper.getId()));
        }
        return entityId;
    }
}
