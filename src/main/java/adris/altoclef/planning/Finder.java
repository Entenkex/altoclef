package adris.altoclef.planning;

import java.util.Optional;

/**
 * What the trackers know of the world, asked by the planner (docs/procurement.md). Does not depend on Minecraft.
 */
public interface Finder {

    /**
     * @param cost   ticks to get to the nearest one
     * @param amount how many items are there as far as known, at least 1
     */
    record Found(double cost, int amount) {
    }

    /** Where a way of getting something is possible; empty if nothing of it is known. */
    Optional<Found> find(ResourceInfo way);
}
