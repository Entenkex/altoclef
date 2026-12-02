package adris.altoclef.trackers;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class ChunkSweepTest {

    private static List<String> sweep(int x, int z, int radius, ChunkSweep.Chunks chunks) {
        List<String> result = new ArrayList<>();
        ChunkSweep.sweep(x, z, radius, chunks, (cx, cz) -> result.add(cx + "," + cz));
        return result;
    }

    @Test
    void reachesEveryChunkInTheRadius() {
        List<String> visited = sweep(5, -3, 4, (x, z) -> true);
        Set<String> expected = new HashSet<>();
        for (int x = -4; x <= 4; x++) {
            for (int z = -4; z <= 4; z++) {
                if (x * x + z * z <= 16) expected.add((5 + x) + "," + (-3 + z));
            }
        }
        assertEquals(expected, new HashSet<>(visited));
        assertEquals(visited.size(), new HashSet<>(visited).size(), "none twice");
        assertTrue(visited.contains("6,-3"), "a direct neighbour, was left out before");
    }

    @Test
    void fromNearToFar() {
        List<String> visited = sweep(0, 0, 6, (x, z) -> true);
        assertEquals("0,0", visited.get(0));
        int last = 0;
        for (String chunk : visited) {
            String[] parts = chunk.split(",");
            int steps = Math.abs(Integer.parseInt(parts[0])) + Math.abs(Integer.parseInt(parts[1]));
            assertTrue(steps >= last);
            last = steps;
        }
    }

    @Test
    void stopsAtChunksThatAreNotLoaded() {
        // a wall at x = 2
        List<String> visited = sweep(0, 0, 10, (x, z) -> x < 2);
        assertFalse(visited.contains("2,0"));
        assertFalse(visited.contains("3,0"));
        assertTrue(visited.contains("-10,0"));
    }

    @Test
    void goesAroundAHole() {
        List<String> visited = sweep(0, 0, 10, (x, z) -> !(x == 1 && z == 0));
        assertFalse(visited.contains("1,0"));
        assertTrue(visited.contains("2,0"));
    }

    @Test
    void nothingIfTheStartIsNotLoaded() {
        assertEquals(List.of(), sweep(0, 0, 10, (x, z) -> false));
    }

    @Test
    void theVisitorCanStop() {
        int[] count = {0};
        ChunkSweep.sweep(0, 0, 20, (x, z) -> true, (x, z) -> ++count[0] < 5);
        assertEquals(5, count[0]);
    }

    @Test
    void scannedAgainOnlyIfItChanged() {
        assertTrue(ChunkSweep.isDue(30, -1, false), "never scanned");
        assertFalse(ChunkSweep.isDue(2, 199, false));
        assertTrue(ChunkSweep.isDue(2, 200, false), "close: a closer net");
        assertFalse(ChunkSweep.isDue(3, 1000, false));
        assertTrue(ChunkSweep.isDue(3, 1, true));
        assertTrue(ChunkSweep.isDue(30, ChunkSweep.REFRESH_TICKS, false));
    }
}
