package adris.altoclef.exploration;

import java.util.EnumMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Coarse memory of where the bot has been, per dimension: a grid of {@link #CELL_SIZE}-block cells.
 * Pure (no Minecraft types) so heading choice can be tested; dimensions are keyed by any enum.
 */
public class VisitedRegions<D extends Enum<D>> {

    public static final int CELL_SIZE = 64;

    private final Map<D, Set<Long>> visited;

    public VisitedRegions(Class<D> dimensionType) {
        visited = new EnumMap<>(dimensionType);
    }

    private static long key(int cellX, int cellZ) {
        return ((long) cellX << 32) | (cellZ & 0xffffffffL);
    }

    static int cell(double coordinate) {
        return (int) Math.floor(coordinate / CELL_SIZE);
    }

    /** @return true if the cell was new */
    public boolean markVisited(D dimension, double x, double z) {
        return visited.computeIfAbsent(dimension, d -> new HashSet<>()).add(key(cell(x), cell(z)));
    }

    public boolean isVisited(D dimension, double x, double z) {
        Set<Long> cells = visited.get(dimension);
        return cells != null && cells.contains(key(cell(x), cell(z)));
    }

    public int visitedCount(D dimension) {
        Set<Long> cells = visited.get(dimension);
        return cells == null ? 0 : cells.size();
    }

    /**
     * Share (0..1) of the cells along a ray that were already visited. The cell the ray starts in is skipped (the bot
     * is always there), so "everything around is new" gives 0.
     */
    public double visitedShareAlong(D dimension, double fromX, double fromZ, double angleRad, double length) {
        Set<Long> cells = visited.get(dimension);
        if (cells == null || cells.isEmpty()) return 0;
        long start = key(cell(fromX), cell(fromZ));
        Set<Long> seen = new HashSet<>();
        int hits = 0;
        double dx = Math.cos(angleRad), dz = Math.sin(angleRad);
        for (double d = CELL_SIZE / 4.0; d <= length; d += CELL_SIZE / 4.0) {
            long k = key(cell(fromX + dx * d), cell(fromZ + dz * d));
            if (k == start || !seen.add(k)) continue;
            if (cells.contains(k)) hits++;
        }
        return seen.isEmpty() ? 0 : (double) hits / seen.size();
    }

    public void clear() {
        visited.clear();
    }
}
