package adris.altoclef.trackers;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Queue;
import java.util.Set;

/**
 * Which chunks the block scanner visits, and how often. Does not depend on Minecraft.
 */
final class ChunkSweep {

    interface Chunks {
        boolean isLoaded(int x, int z);
    }

    interface Visitor {
        /** @return false to stop */
        boolean visit(int x, int z);
    }

    /** Chunks this close (steps in x and z together) are scanned more often. */
    static final int CLOSE = 2;
    /** A net for changes that were missed. */
    static final long CLOSE_REFRESH_TICKS = 10 * 20;
    static final long REFRESH_TICKS = 5 * 60 * 20;

    private ChunkSweep() {
    }

    /**
     * Every loaded chunk within the radius that hangs together with the start, from near to far. Before, only the diagonal
     * neighbours were followed: from one place that is every second chunk, like one colour of a chess board.
     */
    static void sweep(int startX, int startZ, int radius, Chunks chunks, Visitor visitor) {
        Set<Long> seen = new HashSet<>();
        Queue<int[]> queue = new ArrayDeque<>();
        queue.add(new int[]{startX, startZ});
        seen.add(key(startX, startZ));
        while (!queue.isEmpty()) {
            int[] at = queue.poll();
            int x = at[0], z = at[1];
            int dx = x - startX, dz = z - startZ;
            if (dx * dx + dz * dz > radius * radius || !chunks.isLoaded(x, z)) continue;
            if (!visitor.visit(x, z)) return;
            for (int[] next : new int[][]{{x + 1, z}, {x - 1, z}, {x, z + 1}, {x, z - 1}}) {
                if (seen.add(key(next[0], next[1]))) queue.add(next);
            }
        }
    }

    /**
     * @param steps   distance in x and z together
     * @param age     ticks since the last scan, negative if it wasn't scanned yet
     * @param changed a block in it has changed since then
     */
    static boolean isDue(int steps, long age, boolean changed) {
        return age < 0 || changed || age >= (steps <= CLOSE ? CLOSE_REFRESH_TICKS : REFRESH_TICKS);
    }

    private static long key(int x, int z) {
        return ((long) x << 32) ^ (z & 0xffffffffL);
    }
}
