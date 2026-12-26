package toniarts.openkeeper.mcp;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import toniarts.openkeeper.utils.Point;

/**
 * The way of level_dig_path over drawn grids: {@code o} our floor, {@code .} floor to claim, {@code #} diggable,
 * {@code X} rock, {@code ~} water, {@code !} lava, {@code D} a door, {@code ?} unexplored
 */
class DigPathPlannerTest {

    private static DigPathPlanner.Ground grid(String... rows) {
        return (x, y) -> switch (rows[y].charAt(x)) {
            case 'o' -> DigPathPlanner.Cell.OWN;
            case '.' -> DigPathPlanner.Cell.CLAIM;
            case '#' -> DigPathPlanner.Cell.DIG;
            case 'X' -> DigPathPlanner.Cell.ROCK;
            case '~' -> DigPathPlanner.Cell.WATER;
            case '!' -> DigPathPlanner.Cell.LAVA;
            case 'D' -> DigPathPlanner.Cell.DOOR;
            default -> DigPathPlanner.Cell.UNSEEN;
        };
    }

    /** The answer of the tool for the way from our floor at 0,0 to x, y */
    private static Map<String, Object> to(int x, int y, String... rows) {
        DigPathPlanner.Ground ground = grid(rows);
        List<Point> way = DigPathPlanner.path(rows[0].length(), rows.length, ground, List.of(new Point(0, 0)), false, new Point(x, y));
        return LevelPathTools.describe(way, ground, new Point(x, y));
    }

    @Test
    void aWayAroundRockIsTakenWithoutDigging() {
        Map<String, Object> answer = to(4, 0,
                "o#X#.",
                "..X..",
                ".....");

        assertEquals(true, answer.get("reachable"), answer::toString);
        assertEquals(0L, answer.get("digTiles"), answer::toString);
        assertEquals(List.of(), answer.get("tag"));
    }

    @Test
    void throughRockTheFewestTilesAreDugAsRectangles() {
        Map<String, Object> answer = to(5, 0,
                "o##..#",
                "XXXXXX");

        assertEquals(true, answer.get("reachable"), answer::toString);
        assertEquals(3L, answer.get("digTiles"));
        assertEquals(2L, answer.get("claimTiles"));
        assertEquals(List.of(List.of(1, 0, 2, 0), List.of(5, 0, 5, 0)), answer.get("tag"));
        assertEquals(List.of(Map.of("dig", List.of(1, 0, 2, 0)), Map.of("claim", List.of(3, 0, 4, 0)),
                Map.of("dig", List.of(5, 0, 5, 0))), answer.get("path"));
    }

    @Test
    void aTurnStartsANewRectangleThatCoversOnlyTilesOfTheWay() {
        Map<String, Object> answer = to(2, 2,
                "o##",
                "XX#",
                "XX#");

        assertEquals(List.of(List.of(1, 0, 2, 0), List.of(2, 1, 2, 2)), answer.get("tag"), answer::toString);
    }

    @Test
    void aLongWalkIsBetterThanDigging() {
        Map<String, Object> answer = to(2, 0,
                "o#.",
                ".X.",
                "...");

        assertEquals(0L, answer.get("digTiles"), answer::toString);
    }

    @Test
    void waterAloneInTheWayIsSaidAndWhere() {
        Map<String, Object> answer = to(3, 0,
                "o~.#",
                "X~XX");

        assertEquals(false, answer.get("reachable"), answer::toString);
        assertEquals(List.of(Map.of("why", "water", "rect", List.of(1, 0, 1, 0))), answer.get("blocked"));
        assertEquals("water or lava alone blocks the way: it needs a bridge, which is not planned here", answer.get("reason"));
        assertEquals(null, answer.get("tag"));
    }

    @Test
    void lavaIsNamedToo() {
        Map<String, Object> answer = to(2, 0, "o!.");

        assertEquals(List.of(Map.of("why", "lava", "rect", List.of(1, 0, 1, 0))), answer.get("blocked"), answer::toString);
    }

    @Test
    void waterIsPreferredOverRockOnlyToSayWhatBlocks() {
        Map<String, Object> answer = to(4, 0,
                "oX...",
                "~~...");

        assertEquals(List.of(Map.of("why", "water", "rect", List.of(0, 1, 1, 1))), answer.get("blocked"), answer::toString);
    }

    @Test
    void noRouteSaysWhatIsInTheWay() {
        Map<String, Object> answer = to(2, 0,
                "oX.",
                "XX.");

        assertEquals(false, answer.get("reachable"), answer::toString);
        assertEquals(List.of(Map.of("why", "rock, gems or a wall that cannot be dug", "rect", List.of(1, 0, 1, 0))), answer.get("blocked"));
    }

    @Test
    void aDoorIsInTheWay() {
        assertEquals("a door that is locked or not ours, or a Barricade", why(to(2, 0, "oD.")));
    }

    @Test
    void aLongWayRoundThroughTheDarkIsTakenBeforeRockAndWater() {
        for (String wall : List.of("X", "~")) {
            Map<String, Object> answer = to(2, 0,
                    "o" + wall + ".",
                    "?" + wall + "?",
                    "???");

            assertEquals("unknown", answer.get("reachable"), answer::toString);
            assertEquals(List.of(List.of(0, 1, 0, 2), List.of(1, 2, 2, 2), List.of(2, 1, 2, 1)), answer.get("tag"), answer::toString);
        }
    }

    @Test
    void aWayThroughUnexploredGroundIsUnknownAndItsBlindStepsAreTagged() {
        Map<String, Object> answer = to(2, 0, "o?.");

        assertEquals("unknown", answer.get("reachable"), answer::toString);
        assertNull(answer.get("blocked"), answer::toString);
        assertTrue(String.valueOf(answer.get("reason")).startsWith("unknown: part of the way is not explored"), answer::toString);
        assertEquals(List.of(Map.of("blind", List.of(1, 0, 1, 0)), Map.of("claim", List.of(2, 0, 2, 0))), answer.get("path"), answer::toString);
        assertEquals(List.of(List.of(1, 0, 1, 0)), answer.get("tag"), answer::toString);
    }

    @Test
    void rockBehindTheDarkStillBlocks() {
        Map<String, Object> answer = to(3, 0, "o?X.");

        assertEquals(false, answer.get("reachable"), answer::toString);
        assertNull(answer.get("tag"), answer::toString);
    }

    @SuppressWarnings("unchecked")
    private static Object why(Map<String, Object> answer) {
        return ((List<Map<String, Object>>) answer.get("blocked")).get(0).get("why");
    }
}
