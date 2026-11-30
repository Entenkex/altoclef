package adris.altoclef.trackers;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** Positions are numbers on a line here, the chunk is position / 16, the player stands at 0. */
class BlockIndexTest {

    private final BlockIndex<Integer, String> index = new BlockIndex<>();

    private static List<BlockIndex.Near<Integer>> order(int chunks) {
        List<BlockIndex.Near<Integer>> result = new ArrayList<>();
        for (int i = 0; i < chunks; i++) result.add(new BlockIndex.Near<>(i, i));
        return result;
    }

    private Map<String, List<Long>> nearest(int chunks, int count) {
        return index.nearest(order(chunks), count, p -> p, p -> true);
    }

    @Test
    void takesTheNearest() {
        index.put(0, Map.of("coal", new long[]{9, 3}));
        index.put(2, Map.of("coal", new long[]{40, 33}, "iron", new long[]{35}));
        Map<String, List<Long>> result = nearest(5, 3);
        assertEquals(Set.of(3L, 9L, 33L), new HashSet<>(result.get("coal")));
        assertEquals(List.of(35L), result.get("iron"));
    }

    @Test
    void aChunkIsReplacedAsAWhole() {
        index.put(0, Map.of("coal", new long[]{3, 9}));
        index.put(0, Map.of("coal", new long[]{9}));
        assertEquals(List.of(9L), nearest(1, 10).get("coal"), "mined coal is gone");
        index.put(0, Map.of());
        assertFalse(nearest(1, 10).containsKey("coal"));
    }

    @Test
    void unloadedChunksAreForgotten() {
        index.put(0, Map.of("coal", new long[]{3}));
        index.put(1, Map.of("coal", new long[]{20}));
        index.keepOnly(chunk -> chunk != 0);
        assertEquals(List.of(20L), nearest(2, 10).get("coal"));
        assertFalse(index.contains(0));
        assertEquals(1, index.size());
    }

    @Test
    void whatIsUnusableTakesNoPlace() {
        index.put(0, Map.of("coal", new long[]{1, 2, 3, 4}));
        Map<String, List<Long>> result = index.nearest(order(1), 2, p -> p, p -> p > 2);
        assertEquals(Set.of(3L, 4L), new HashSet<>(result.get("coal")));
    }

    @Test
    void onlyChunksInTheOrderCount() {
        index.put(7, Map.of("coal", new long[]{120}));
        assertTrue(nearest(3, 10).isEmpty());
    }

    @Test
    void stoppingEarlyMissesNothing() {
        Random random = new Random(5);
        Map<String, List<Long>> all = new HashMap<>();
        for (int chunk = 0; chunk < 60; chunk++) {
            Map<String, long[]> blocks = new HashMap<>();
            for (String block : List.of("stone", "coal", "diamond")) {
                int count = block.equals("stone") ? 16 : block.equals("coal") ? random.nextInt(6) : random.nextInt(20) / 19;
                long[] positions = new long[count];
                for (int i = 0; i < count; i++) {
                    positions[i] = chunk * 16L + random.nextInt(16);
                    all.computeIfAbsent(block, b -> new ArrayList<>()).add(positions[i]);
                }
                if (count > 0) blocks.put(block, positions);
            }
            index.put(chunk, blocks);
        }
        Map<String, List<Long>> result = nearest(60, 10);
        all.forEach((block, positions) -> {
            List<Long> expected = positions.stream().sorted().limit(10).toList();
            assertEquals(expected, result.get(block).stream().sorted().toList(), block);
        });
    }
}
