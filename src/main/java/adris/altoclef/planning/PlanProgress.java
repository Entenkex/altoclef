package adris.altoclef.planning;

import adris.altoclef.planning.ResourceInfo.Kind;
import adris.altoclef.planning.ShoppingPlan.Step;

import java.util.List;
import java.util.Optional;

/**
 * Decides which step of a shopping list is worked on while the plan is made anew again and again: keep going, go on to
 * the next one, or switch because something got lost. Does not depend on Minecraft.
 * <p>
 * Steps are only switched without being finished if the new plan says so for {@link #CONFIRM_TICKS}: items disappear
 * from the inventory for a moment while they are moved around (a pickaxe "lost" for two ticks).
 */
public final class PlanProgress {

    public static final int CONFIRM_TICKS = 20;

    public enum Change {
        /** Work on the same step. */
        KEEP,
        /** {@link #active} is a new step. */
        STARTED,
        /** The new plan is not trusted yet; if the step is finished there is nothing to do right now. */
        WAIT
    }

    private Step active;
    private List<Step> following = List.of();
    private Step candidate;
    private long candidateSince;

    public Optional<Step> active() {
        return Optional.ofNullable(active);
    }

    /**
     * @param fresh    the plan for the inventory right now
     * @param finished the active step has brought what it should
     * @param possible the plan also works out if the active step is finished first
     * @param now      ticks
     */
    public Change update(ShoppingPlan fresh, boolean finished, boolean possible, long now) {
        Step first = fresh.steps().isEmpty() ? null : fresh.steps().get(0);
        if (active == null) {
            return first == null ? Change.WAIT : start(fresh);
        }
        if (!finished) {
            // What is in the furnace is not in the inventory: the plan would collect it again.
            if (active.kind() == Kind.SMELT || active.kind() == Kind.SMITH || first == null || first.sameWork(active)
                    // 3 of 8 iron are enough for the first thing: get the other 5 now, not in a second trip.
                    || possible) {
                candidate = null;
                return Change.KEEP;
            }
            return confirmed(first, now) ? start(fresh) : Change.KEEP;
        }
        if (first == null) {
            candidate = null;
            return Change.WAIT;
        }
        // Going on as planned needs no confirmation.
        if (following.stream().anyMatch(first::sameWork) || confirmed(first, now)) return start(fresh);
        return Change.WAIT;
    }

    /** Work on the first step of this plan now, e.g. something close by. The running step comes again afterwards. */
    public void interruptFor(ShoppingPlan plan) {
        start(plan);
    }

    /** The running step can't be done. */
    public void abandon() {
        active = null;
        following = List.of();
        candidate = null;
    }

    private Change start(ShoppingPlan plan) {
        active = plan.steps().get(0);
        following = plan.steps().subList(1, plan.steps().size());
        candidate = null;
        return Change.STARTED;
    }

    private boolean confirmed(Step first, long now) {
        if (candidate == null || !candidate.sameWork(first)) {
            candidate = first;
            candidateSince = now;
        }
        return now - candidateSince >= CONFIRM_TICKS;
    }
}
