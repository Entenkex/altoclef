package adris.altoclef.tasksystem.selection;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Score of a candidate (strategy, later scheduler source), docs/task-architecture.md 2.1 / decision 6:
 * {@code value = weight × need × proximity × penalty}. need, proximity and penalty are 0..1 (clamped), weight ≥ 0.
 * Scores are only compared inside one set (the strategies of one task), so there is no global scale.
 * "Not applicable" is an empty Optional at the caller, never a score of 0 or -inf.
 */
public record Score(double weight, double need, double proximity, double penalty) {

    public Score {
        weight = Math.max(0, weight);
        need = clamp(need);
        proximity = clamp(proximity);
        penalty = clamp(penalty);
    }

    public static Score of(double weight, double need, double proximity) {
        return new Score(weight, need, proximity, 1);
    }

    /** Proximity from a distance: 1 when close, 0.5 at {@code halfDistance}, never 0 (today's 1/d explodes near 0). */
    public static double proximity(double distance, double halfDistance) {
        if (distance <= 0) return 1;
        return 1 / (1 + distance / halfDistance);
    }

    public double value() {
        return weight * need * proximity * penalty;
    }

    public Score withPenalty(double newPenalty) {
        return new Score(weight, need, proximity, newPenalty);
    }

    /** The four factors and the product, rounded, for the decision log (2.6: factors are logged separately). */
    public Map<String, Object> toLog() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("value", round(value()));
        m.put("weight", round(weight));
        m.put("need", round(need));
        m.put("proximity", round(proximity));
        m.put("penalty", round(penalty));
        return m;
    }

    @Override
    public String toString() {
        return String.format(Locale.US, "%.3f (w %.2f × need %.2f × prox %.2f × pen %.2f)", value(), weight, need, proximity, penalty);
    }

    private static double clamp(double v) {
        if (Double.isNaN(v)) return 0;
        return Math.max(0, Math.min(1, v));
    }

    private static double round(double v) {
        return Math.round(v * 1000) / 1000.0;
    }
}
