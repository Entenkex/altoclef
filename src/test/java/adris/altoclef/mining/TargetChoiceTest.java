package adris.altoclef.mining;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.OptionalDouble;

import static org.junit.jupiter.api.Assertions.*;

class TargetChoiceTest {

    private static OptionalDouble ticks(double value) {
        return OptionalDouble.of(value);
    }

    @Test
    void caveInsteadOfTwentyBlocksOfStone() {
        assertTrue(TargetChoice.shouldSwitch(ticks(130), ticks(500)));
    }

    @Test
    void slightlyBetterIsNoReasonToTurnAround() {
        assertFalse(TargetChoice.shouldSwitch(ticks(90), ticks(100)), "ratio");
        assertFalse(TargetChoice.shouldSwitch(ticks(10), ticks(45)), "only 35 ticks");
        assertTrue(TargetChoice.shouldSwitch(ticks(60), ticks(100)));
    }

    @Test
    void doesNotGoBackAndForth() {
        for (double a = 10; a < 1000; a += 37) {
            for (double b = 10; b < 1000; b += 41) {
                assertFalse(TargetChoice.shouldSwitch(ticks(a), ticks(b)) && TargetChoice.shouldSwitch(ticks(b), ticks(a)));
            }
        }
    }

    @Test
    void unreachedBlocks() {
        assertFalse(TargetChoice.shouldSwitch(OptionalDouble.empty(), ticks(50)));
        assertTrue(TargetChoice.shouldSwitch(ticks(500), OptionalDouble.empty()));
        assertFalse(TargetChoice.shouldSwitch(OptionalDouble.empty(), OptionalDouble.empty()));
    }

    @Test
    void fewBlocksPerVein() {
        List<int[]> sorted = new ArrayList<>();
        for (int i = 0; i < 8; i++) sorted.add(new int[]{i % 2, 0, i / 2});
        sorted.add(new int[]{30, 0, 0});
        sorted.add(new int[]{31, 1, 0});
        sorted.add(new int[]{0, 20, 0});
        List<int[]> result = TargetChoice.somePerVein(sorted, 12, 4, 1);
        assertEquals(3, result.size());
        assertArrayEquals(new int[]{30, 0, 0}, result.get(1));
        assertEquals(1, TargetChoice.somePerVein(sorted, 1, 4, 1).size());
        // 3 + 2 + 1
        assertEquals(6, TargetChoice.somePerVein(sorted, 12, 4, 3).size());
    }
}
