package adris.altoclef.tasksystem.selection;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Picks the active candidate with hysteresis (docs/task-architecture.md 2.4, one implementation for strategies and
 * later the scheduler). Pure: candidates, time and commitment are passed in, the result says what happened and why,
 * so decisions can be logged and replayed in tests.
 * <ul>
 *   <li>Active one not applicable any more → switch at once to the best applicable one.</li>
 *   <li>Another scores more than active × (1 + switchMargin) → switch, but only after {@code minDwellTicks} on the
 *   active one.</li>
 *   <li>Active one committed (e.g. {@code ITaskCanForce}) → the switch is pending, done once it releases.</li>
 *   <li>Ties: the active one wins, then the earlier candidate in the list (stable order, no accident).</li>
 * </ul>
 */
public class Selector<K> {

    public record Candidate<K>(K key, Optional<Score> score) {
        public static <K> Candidate<K> of(K key, Score score) {
            return new Candidate<>(key, Optional.of(score));
        }

        public static <K> Candidate<K> notApplicable(K key) {
            return new Candidate<>(key, Optional.empty());
        }
    }

    public enum Reason {
        /** nothing was active */
        INITIAL,
        /** active one still the best or not better by the margin */
        KEPT,
        /** another is better by the margin, but the active one ran less than minDwell */
        KEPT_DWELL,
        /** a switch is due, but the active one is committed */
        PENDING_COMMITMENT,
        /** another is better by the margin */
        SWITCH_BETTER,
        /** the active one is not applicable any more */
        SWITCH_NOT_APPLICABLE,
        /** no candidate applicable: the caller fails (2.4a) */
        NONE_APPLICABLE
    }

    public record Selection<K>(K chosen, Reason reason, K best, List<Candidate<K>> candidates) {
        public boolean switched() {
            return reason == Reason.INITIAL || reason == Reason.SWITCH_BETTER || reason == Reason.SWITCH_NOT_APPLICABLE;
        }
    }

    private final double switchMargin;
    private final long minDwellTicks;
    private K active;
    private long activeSince;

    public Selector(double switchMargin, long minDwellTicks) {
        this.switchMargin = switchMargin;
        this.minDwellTicks = minDwellTicks;
    }

    public K active() {
        return active;
    }

    public void reset() {
        active = null;
    }

    public Selection<K> select(List<Candidate<K>> candidates, long now, boolean activeCommitted) {
        List<Candidate<K>> list = Collections.unmodifiableList(new ArrayList<>(candidates));
        Candidate<K> best = null;
        Candidate<K> current = null;
        for (Candidate<K> c : list) {
            if (Objects.equals(c.key(), active)) current = c;
            if (c.score().isEmpty()) continue;
            if (best == null || c.score().get().value() > best.score().get().value()) best = c;
        }
        // Ties: the active one wins.
        if (best != null && current != null && current.score().isPresent()
                && current.score().get().value() >= best.score().get().value()) {
            best = current;
        }
        K bestKey = best == null ? null : best.key();

        boolean activeApplicable = current != null && current.score().isPresent();
        if (active == null) {
            if (best == null) return new Selection<>(null, Reason.NONE_APPLICABLE, null, list);
            return switchTo(bestKey, Reason.INITIAL, now, list);
        }
        if (!activeApplicable) {
            if (activeCommitted) return new Selection<>(active, Reason.PENDING_COMMITMENT, bestKey, list);
            if (best == null) {
                active = null;
                return new Selection<>(null, Reason.NONE_APPLICABLE, null, list);
            }
            return switchTo(bestKey, Reason.SWITCH_NOT_APPLICABLE, now, list);
        }
        if (bestKey != null && !bestKey.equals(active)
                && best.score().get().value() > current.score().get().value() * (1 + switchMargin)) {
            if (now - activeSince < minDwellTicks) return new Selection<>(active, Reason.KEPT_DWELL, bestKey, list);
            if (activeCommitted) return new Selection<>(active, Reason.PENDING_COMMITMENT, bestKey, list);
            return switchTo(bestKey, Reason.SWITCH_BETTER, now, list);
        }
        return new Selection<>(active, Reason.KEPT, bestKey, list);
    }

    /** One logged decision input, for {@link #replay}. */
    public record Step<K>(long tick, List<Candidate<K>> candidates, boolean activeCommitted) {
    }

    /**
     * Replays logged decision inputs on a fresh selector (decision log 2.6: inputs are logged so a bad decision can be
     * reproduced in a unit test and the fix checked against it).
     */
    public static <K> List<Selection<K>> replay(double switchMargin, long minDwellTicks, List<Step<K>> steps) {
        Selector<K> selector = new Selector<>(switchMargin, minDwellTicks);
        List<Selection<K>> result = new ArrayList<>();
        for (Step<K> step : steps) result.add(selector.select(step.candidates(), step.tick(), step.activeCommitted()));
        return result;
    }

    private Selection<K> switchTo(K key, Reason reason, long now, List<Candidate<K>> list) {
        active = key;
        activeSince = now;
        return new Selection<>(key, reason, key, list);
    }
}
