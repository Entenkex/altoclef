package adris.altoclef.planning;

/**
 * How many building blocks to get (docs/procurement.md 4.13). Does not depend on Minecraft.
 */
public final class BlockNeed {

    private BlockNeed() {
    }

    /**
     * @param there   throwaway blocks in the inventory
     * @param minimum with fewer more are got, 0: never
     * @param kept    how many are kept when throwing away: up to there
     * @return how many more, 0: none
     */
    public static int missing(int there, int minimum, int kept) {
        return minimum <= 0 || there >= minimum ? 0 : Math.max(minimum, kept) - there;
    }
}
