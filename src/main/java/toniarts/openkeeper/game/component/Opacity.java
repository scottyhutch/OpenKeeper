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
package toniarts.openkeeper.game.component;

import com.simsilica.es.EntityComponent;

/**
 * How much of a creature shows while it fades in or out. A creature without
 * this is all there.
 */
public final class Opacity implements EntityComponent {

    /**
     * The opacity of a creature that is all there, DK II's scale
     */
    public static final int OPAQUE = 255;

    /**
     * From 0, not seen at all, to {@link #OPAQUE}
     */
    public int opacity;

    public Opacity() {
        // For serialization
    }

    public Opacity(int opacity) {
        this.opacity = opacity;
    }

}
