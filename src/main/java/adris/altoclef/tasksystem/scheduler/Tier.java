package adris.altoclef.tasksystem.scheduler;

/**
 * Compared before any score: a lower tier never wins against a higher one (docs/task-architecture.md 2.1, decision 1).
 * Lowest first, so {@code compareTo} orders by importance.
 */
public enum Tier {
    /** Idle command. */
    IDLE,
    /** User task, plans. */
    NORMAL,
    /** Mob defense, food, unstuck, clean-up after an emergency. Ordered by score. */
    SURVIVAL,
    /** Reflexes. Preempts at once (no margin, no commitment), ordered by the fixed rank of {@link Emergency}. */
    EMERGENCY
}
