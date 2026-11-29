package adris.altoclef.tasksystem.scheduler;

import java.util.Locale;
import java.util.Optional;

/**
 * Tier first, then score. Scores are only compared inside one tier.
 */
public record Priority(Tier tier, double score) implements Comparable<Priority> {

    public Priority {
        if (Double.isNaN(score) || score < 0) throw new IllegalArgumentException("score must be >= 0, was " + score);
    }

    public static Priority emergency(Emergency kind) {
        return new Priority(Tier.EMERGENCY, Emergency.values().length - kind.ordinal());
    }

    public static Priority survival(double score) {
        return new Priority(Tier.SURVIVAL, score);
    }

    /** Which emergency this is; the inverse of {@link #emergency(Emergency)}. */
    public Optional<Emergency> emergency() {
        if (tier != Tier.EMERGENCY) return Optional.empty();
        int ordinal = Emergency.values().length - (int) score;
        return ordinal >= 0 && ordinal < Emergency.values().length ? Optional.of(Emergency.values()[ordinal]) : Optional.empty();
    }

    @Override
    public int compareTo(Priority other) {
        int byTier = tier.compareTo(other.tier);
        return byTier != 0 ? byTier : Double.compare(score, other.score);
    }

    @Override
    public String toString() {
        return String.format(Locale.US, "%s %.2f", tier, score);
    }
}
