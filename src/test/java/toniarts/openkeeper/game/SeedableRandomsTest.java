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
package toniarts.openkeeper.game;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import static org.junit.jupiter.api.Assertions.assertEquals;
import org.junit.jupiter.api.Test;
import toniarts.openkeeper.utils.Utils;

/**
 * A game can only be repeated when all its chance comes from random generators that can be given a seed: the
 * game's own ({@link Utils#getRandom()}) and jME's {@code FastMath.rand}. A generator that a system makes for
 * itself, or the one of the thread, can't be reached.
 */
public class SeedableRandomsTest {

    private static final Pattern OWN_RANDOM = Pattern.compile("new Random\\(\\)|ThreadLocalRandom\\.current\\(\\)|RandomGenerator\\.getDefault\\(\\)|Math\\.random\\(\\)");
    /** The game logic. Sound and what is drawn have their own chance, which changes nothing in the game */
    private static final List<String> GAME_LOGIC = List.of("component", "control", "controller", "data", "logic", "map", "navigation", "task", "trigger");

    @Test
    public void theGameLogicMakesNoRandomGeneratorsOfItsOwn() throws IOException {
        List<String> found = new ArrayList<>();
        for (String folder : GAME_LOGIC) {
            try (Stream<Path> files = Files.walk(Path.of("src", "main", "java", "toniarts", "openkeeper", "game", folder))) {
                for (Path file : files.filter(f -> f.toString().endsWith(".java")).toList()) {
                    List<String> lines = Files.readAllLines(file);
                    for (int i = 0; i < lines.size(); i++) {
                        if (OWN_RANDOM.matcher(lines.get(i)).find()) {
                            found.add(file.getFileName() + ":" + (i + 1));
                        }
                    }
                }
            }
        }
        assertEquals(List.of(), found, "use Utils.getRandom() instead");
    }

    @Test
    public void theSameSeedGivesTheSameNumbers() {
        Utils.getRandom().setSeed(7);
        int[] first = Utils.getRandom().ints(5).toArray();
        String name = Utils.generateCreatureName(List.of());
        Utils.getRandom().setSeed(7);
        assertEquals(List.of(first[0], first[1], first[2], first[3], first[4]), Utils.getRandom().ints(5).boxed().toList());
        assertEquals(name, Utils.generateCreatureName(List.of()));
    }
}
