package adris.altoclef.trackers;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.LongPredicate;
import java.util.function.LongToDoubleFunction;
import java.util.function.Predicate;

/**
 * Where which blocks are, chunk by chunk: a chunk is scanned once and kept until it changes or is unloaded. Does not depend
 * on Minecraft (positions are packed). Not thread safe, belongs to the scan thread.
 *
 * @param <C> chunk
 * @param <B> block
 */
final class BlockIndex<C, B> {

    /** A block that has this many candidates is only looked for a little further, the rest can't be nearer. */
    private static final int ENOUGH = 10;
    private static final int RINGS_BEHIND = 2;

    /** @param rings distance to the player in chunks */
    record Near<C>(C chunk, int rings) {
    }

    private final Map<C, Map<B, long[]>> chunks = new HashMap<>();

    void put(C chunk, Map<B, long[]> blocks) {
        chunks.put(chunk, blocks);
    }

    boolean contains(C chunk) {
        return chunks.containsKey(chunk);
    }

    void keepOnly(Predicate<C> keep) {
        chunks.keySet().removeIf(keep.negate());
    }

    void clear() {
        chunks.clear();
    }

    int size() {
        return chunks.size();
    }

    long positions() {
        long result = 0;
        for (Map<B, long[]> chunk : chunks.values()) {
            for (long[] positions : chunk.values()) result += positions.length;
        }
        return result;
    }

    /**
     * The {@code count} nearest positions of each block.
     *
     * @param order  from near to far, chunks that aren't known are skipped
     * @param usable only asked for what is among the candidates
     */
    Map<B, List<Long>> nearest(List<Near<C>> order, int count, LongToDoubleFunction distance, LongPredicate usable) {
        Map<B, List<Long>> candidates = new HashMap<>();
        Map<B, Integer> enoughAt = new HashMap<>();
        for (Near<C> near : order) {
            Map<B, long[]> chunk = chunks.get(near.chunk());
            if (chunk == null) continue;
            for (Map.Entry<B, long[]> entry : chunk.entrySet()) {
                Integer enough = enoughAt.get(entry.getKey());
                if (enough != null && near.rings() > enough + RINGS_BEHIND) continue;
                List<Long> list = candidates.computeIfAbsent(entry.getKey(), b -> new ArrayList<>());
                for (long position : entry.getValue()) {
                    if (usable.test(position)) list.add(position);
                }
                if (enough == null && list.size() >= count * ENOUGH) enoughAt.put(entry.getKey(), near.rings());
            }
        }
        for (Map.Entry<B, List<Long>> entry : candidates.entrySet()) {
            List<Long> list = entry.getValue();
            if (list.size() <= count) continue;
            double[][] byDistance = new double[list.size()][];
            for (int i = 0; i < byDistance.length; i++) byDistance[i] = new double[]{distance.applyAsDouble(list.get(i)), i};
            java.util.Arrays.sort(byDistance, Comparator.comparingDouble(d -> d[0]));
            List<Long> best = new ArrayList<>(count);
            for (int i = 0; i < count; i++) best.add(list.get((int) byDistance[i][1]));
            entry.setValue(best);
        }
        candidates.values().removeIf(List::isEmpty);
        return candidates;
    }
}
