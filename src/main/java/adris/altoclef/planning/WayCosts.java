package adris.altoclef.planning;

/**
 * Guesses in ticks, to be compared with the real times in the decision log. Does not depend on Minecraft.
 */
final class WayCosts {

    static final double PLACE_STATION = 100;
    /** The way there and back, with a portal. */
    static final double OTHER_DIMENSION = 6000;

    /**
     * Blocks that just may stand around somewhere (hay in a village). Nobody looks for a placed anvil: only worth it if one is known, or
     * if there is no other way. With 4000 it was "cheaper" than the iron for it (2026-11-30 22:28, 139 of 667 entries changed).
     */
    static final double SEARCH_PLACED = 100_000;

    private WayCosts() {
    }

    /** Doing it, once there. */
    static double work(ResourceInfo way, int count, int crafts) {
        return switch (way.kind()) {
            case CRAFT -> 20 + 5.0 * crafts;
            case SMELT -> 200.0 * crafts + 60;
            case SMITH -> 60.0 * count;
            case MINE, CROP -> 25.0 * count;
            case SHEAR -> 40.0 * count;
            case DROP -> 10 + 2.0 * count;
            case CONTAINER -> 60 + 0.5 * count;
            case MOB -> 120.0 * Math.ceil(count / way.perKill());
            case OTHER -> 200.0 * count;
            case UNKNOWN -> Double.POSITIVE_INFINITY;
        };
    }

    /** Finding the first one if nothing is known. */
    static double search(ResourceInfo way) {
        if (way.search() > 0) return way.search();
        return switch (way.kind()) {
            case MINE -> switch (way.tier()) {
                case 0 -> 600;
                case 1 -> 300;
                case 2 -> 1200;
                case 3 -> 2400;
                default -> 4000;
            };
            case CROP -> 4000;
            case MOB -> 1800;
            case SHEAR -> 1200;
            case OTHER -> 2400;
            default -> 0;
        };
    }
}
