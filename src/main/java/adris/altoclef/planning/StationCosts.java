package adris.altoclef.planning;

/**
 * Walk to a crafting table / furnace or make a new one? Used by the container tasks and, with the same numbers, by the
 * planner. In ticks, roughly. Does not depend on Minecraft.
 */
public final class StationCosts {

    /** The block is in the inventory, only has to be placed. */
    public static final double PLACE = 40;
    /** Table: there is wood for it. */
    public static final double CRAFT_TABLE = 100;
    /** Table: wood has to be found first, from a cave that means up as well. */
    public static final double FIND_WOOD = 450;
    /** Furnace: there are 8 stones and a table to use. */
    public static final double CRAFT_FURNACE = 120;
    /** Furnace: stone has to be mined first. */
    public static final double MINE_STONE = 80;
    /** ... and even a pickaxe is missing. */
    public static final double NO_PICKAXE = 200;

    /** Height that is for free (stairs, hills). */
    private static final double FREE_CLIMB = 4;
    /**
     * Baritone's estimate (about 3.5 per block, same for height) is the best case. Out of a cave it is far off:
     * 24 blocks up and 22 to the side were estimated at 170 and took 870 ticks (2026-11-29). Over 12 walks to tables and
     * furnaces from the decision logs: about 5 ticks per block to the side, but 10 to 30 per block up.
     */
    private static final double CLIMB_UP = 15;
    /** Down is quicker, but caves are no straight line either. */
    private static final double CLIMB_DOWN = 6;

    private StationCosts() {
    }

    /**
     * @param estimate Baritone's heuristic
     * @param up       difference in height, negative if it is further down
     */
    public static double walk(double estimate, double up) {
        return estimate + (up > 0 ? CLIMB_UP : CLIMB_DOWN) * Math.max(0, Math.abs(up) - FREE_CLIMB);
    }

    /** A new smithing table (needs a table and iron). */
    public static final double CRAFT_SMITHING_TABLE = 275;

    /**
     * Walk to the placed one? Both costs change while walking; once decided, the other one has to be clearly better. Without
     * this the bot went back and forth between "walk 100 blocks" and "find wood" until it was stopped (2026-11-29 16:13).
     *
     * @param before what was decided before, null if nothing yet
     */
    public static boolean preferWalking(Boolean before, double walk, double makeNew) {
        if (Double.isInfinite(walk)) return false;
        if (before == null) return walk <= makeNew;
        return before ? walk <= makeNew * 1.5 + 60 : walk <= makeNew * 0.6 - 10;
    }

    public static double newTable(boolean hasTable, boolean hasWood) {
        return hasTable ? PLACE : hasWood ? CRAFT_TABLE : FIND_WOOD;
    }

    /**
     * @param toTable walking cost to the nearest table, infinite if there is none
     */
    public static double newFurnace(boolean hasFurnace, boolean hasStone, boolean hasPickaxe, double toTable,
                                    boolean hasTable, boolean hasWood) {
        if (hasFurnace) return PLACE;
        double table = Math.min(toTable, newTable(hasTable, hasWood));
        return CRAFT_FURNACE + table + (hasStone ? 0 : MINE_STONE) + (hasPickaxe ? 0 : NO_PICKAXE);
    }
}
