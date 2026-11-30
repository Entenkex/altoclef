package adris.altoclef.mining;

import java.util.ArrayList;
import java.util.List;
import java.util.OptionalDouble;

/**
 * The decisions about which block to mine that don't need the game (unit tested).
 */
public final class TargetChoice {

    /** Another block has to be this much better, in ticks. */
    public static final double MIN_GAIN = 40;
    /** ... and this much in relation. */
    public static final double MIN_RATIO = 0.75;

    private TargetChoice() {
    }

    /**
     * @param best    ticks to the best block, empty if none was reached
     * @param current ticks to the block that is being gone for, empty if no way was found
     */
    public static boolean shouldSwitch(OptionalDouble best, OptionalDouble current) {
        if (best.isEmpty()) return false;
        if (current.isEmpty()) return true;
        return best.getAsDouble() <= current.getAsDouble() * MIN_RATIO && best.getAsDouble() <= current.getAsDouble() - MIN_GAIN;
    }

    /**
     * Blocks to compare: the nearest ones, but only a few per vein, else the nearest vein would be all of them. More than one
     * because a single one may be out of reach (the top of a tree).
     *
     * @param sorted positions {x, y, z}, nearest first
     */
    public static List<int[]> somePerVein(List<int[]> sorted, int max, int veinSize, int perVein) {
        List<int[]> result = new ArrayList<>();
        for (int[] pos : sorted) {
            if (result.size() >= max) break;
            long sameVein = result.stream().filter(other -> Math.abs(other[0] - pos[0]) <= veinSize
                    && Math.abs(other[1] - pos[1]) <= veinSize && Math.abs(other[2] - pos[2]) <= veinSize).count();
            if (sameVein < perVein) result.add(pos);
        }
        return result;
    }
}
