package adris.altoclef.tasksystem;

import adris.altoclef.tasksystem.scheduler.Scheduler;

/**
 * Hook for observing the task system without coupling it to the observer (used by the decision log,
 * {@code adris.altoclef.diagnostics}). All methods run on the client thread and must not throw or change tasks.
 * <p>
 * Set with {@link #set(TaskSystemListener)}; without a listener nothing is called (unit tests).
 */
public interface TaskSystemListener {

    /**
     * After the runner picked and ticked a source.
     *
     * @param decision all proposals in registration order, the choice and why
     * @param previous the source that ran last tick (may be null)
     * @param chosen   the source that ran this tick (may be null)
     */
    default void runnerTicked(Scheduler.Decision<TaskSource> decision, TaskSource previous, TaskSource chosen) {
    }

    /**
     * A source kept control without running a task and was muted (net for hanging sources).
     */
    default void sourceIdle(TaskSource source, String reason) {
    }

    default void taskStarted(Task task, TaskSource source) {
    }

    /**
     * @param interruptedBy the task that replaced it, null if stopped without a replacement;
     *                      {@code task.stopReason()} is already set
     */
    default void taskStopped(Task task, Task interruptedBy) {
    }

    /**
     * The task reported failure (also called for each parent the failure bubbles up to).
     */
    default void taskFailed(Task task, Failure failure) {
    }

    /**
     * The task has to wait until this is there, it is fetched now.
     */
    default void requirementMissing(Task task, adris.altoclef.tasksystem.requirements.Requirement requirement) {
    }

    /**
     * A strategy selection changed something (switch, pending, none applicable), see {@code StrategyRunner}.
     */
    default void strategySelected(Task owner, adris.altoclef.tasksystem.selection.Selector.Selection<String> selection) {
    }

    /**
     * A strategy made no progress for {@code ticks} and was penalised.
     */
    default void strategyStalled(Task owner, String strategy, long ticks) {
    }

    /**
     * The task was suspended (source interrupted), it keeps its state and restarts when its source runs again.
     */
    default void taskInterrupted(Task task, Task interruptedBy) {
    }

    TaskSystemListener NONE = new TaskSystemListener() {
    };

    static void set(TaskSystemListener listener) {
        Holder.listener = listener == null ? NONE : listener;
    }

    static TaskSystemListener get() {
        return Holder.listener;
    }

    final class Holder {
        private static volatile TaskSystemListener listener = NONE;

        private Holder() {
        }
    }
}
