package adris.altoclef.tasksystem.strategy;

import adris.altoclef.AltoClef;
import adris.altoclef.tasksystem.Task;
import adris.altoclef.tasksystem.selection.Score;

import java.util.Optional;

/**
 * One way to reach a task's goal (docs/task-architecture.md 2.4), e.g. "mine existing obsidian", "trade with
 * piglins", "cast with lava + water".
 */
public interface Strategy {

    /** Stable id, used for penalties, ties (list order) and the log. */
    String id();

    /**
     * Empty = not applicable here and now (excluded, not just bad). Called every few ticks for all strategies and
     * every tick for the active one, so keep it cheap.
     */
    Optional<Score> evaluate(AltoClef mod);

    /**
     * The task for the current situation, called every tick while this strategy is active (like {@code onTick}).
     * Returning an equal task keeps the running child; a different one replaces it.
     */
    Task task(AltoClef mod);
}
