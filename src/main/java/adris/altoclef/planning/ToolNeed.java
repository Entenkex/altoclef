package adris.altoclef.planning;

/**
 * What a new tool may cost before the old one breaks (docs/procurement.md 2.5). Does not depend on Minecraft.
 */
public final class ToolNeed {

    /** When it is just below the minimum; twice as much for every quarter of the minimum less. */
    static final double WORTH = 300;

    private ToolNeed() {
    }

    /**
     * @param uses    left, of all tools of this kind together
     * @param minimum with less it is worn, 0: never
     * @param full    uses of a new one; what doesn't last long isn't worn right away
     * @return ticks it may cost, 0: not wanted
     */
    public static double worth(int uses, int minimum, int full) {
        double worn = Math.min(minimum, full / 4.0);
        return uses >= worn ? 0 : WORTH * Math.pow(2, 4 * (worn - uses) / worn);
    }
}
