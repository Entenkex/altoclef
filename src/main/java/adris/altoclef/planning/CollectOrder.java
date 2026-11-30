package adris.altoclef.planning;

import adris.altoclef.planning.ShoppingPlan.Step;

import java.util.List;
import java.util.Optional;
import java.util.function.ToDoubleFunction;

/**
 * What to collect first, if several things could be collected now. Does not depend on Minecraft.
 */
public final class CollectOrder {

    /** Something else on the list may be worth a detour (about 8 blocks), asked Baritone about the way then. */
    public static final double DETOUR = 30;
    /** The way there by Baritone's estimate, in ticks. */
    public static final double MAX_DETOUR = 60;
    /** The first one of the plan stays first unless another is this much closer. */
    private static final double MARGIN = 20;

    private CollectOrder() {
    }

    /**
     * @param ready    {@link ShoppingPlan#readyToCollect}, the planned one first
     * @param distance walking cost to the nearest known one, infinite if none is known
     */
    public static Optional<Step> closest(List<Step> ready, ToDoubleFunction<Step> distance) {
        if (ready.isEmpty()) return Optional.empty();
        Step best = ready.get(0);
        double bestCost = distance.applyAsDouble(best) - MARGIN;
        for (Step step : ready.subList(1, ready.size())) {
            double cost = distance.applyAsDouble(step);
            if (cost < bestCost) {
                best = step;
                bestCost = cost;
            }
        }
        return Optional.of(best);
    }

    /**
     * Something else from the list right beside the way.
     *
     * @param running the step that is being worked on
     */
    public static Optional<Step> detour(List<Step> ready, Step running, ToDoubleFunction<Step> distance) {
        return ready.stream().filter(step -> !step.sameWork(running))
                .filter(step -> distance.applyAsDouble(step) <= DETOUR)
                .min(java.util.Comparator.comparingDouble(distance));
    }
}
