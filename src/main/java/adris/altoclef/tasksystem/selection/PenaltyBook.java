package adris.altoclef.tasksystem.selection;

import java.util.HashMap;
import java.util.Map;

/**
 * Decaying penalties per candidate (docs/task-architecture.md 2.4): after a failure or no progress the candidate's
 * score is multiplied by a factor below 1, which recovers towards 1 with a half-life, so the selector tries the others
 * instead of retrying forever, but comes back later. Penalties stack. Time is in ticks, passed in (pure, testable).
 */
public class PenaltyBook<K> {

    private record Entry(double multiplier, long tick) {
    }

    private final double halfLifeTicks;
    private final Map<K, Entry> entries = new HashMap<>();

    public PenaltyBook(double halfLifeTicks) {
        this.halfLifeTicks = halfLifeTicks;
    }

    /** Multiplies the current penalty of {@code key} by {@code factor} (0..1). */
    public void apply(K key, double factor, long now) {
        double current = multiplier(key, now);
        entries.put(key, new Entry(current * Math.max(0, Math.min(1, factor)), now));
    }

    /** 1 = no penalty. Recovers: the missing part (1 - m) halves every half-life. */
    public double multiplier(K key, long now) {
        Entry e = entries.get(key);
        if (e == null) return 1;
        double age = Math.max(0, now - e.tick());
        double missing = (1 - e.multiplier()) * Math.pow(0.5, age / halfLifeTicks);
        if (missing < 1e-4) {
            entries.remove(key);
            return 1;
        }
        return 1 - missing;
    }

    public void clear() {
        entries.clear();
    }
}
