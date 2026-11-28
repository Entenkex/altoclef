package adris.altoclef.tasksystem;

/**
 * Marks tasks that only move around because the parent did not know what else to do (explore, move away from a bad
 * spot). Parents use {@link Task#thisOrChildAreTimedOut()} to re-check their options instead of waiting for them.
 */
public interface ITaskWanders {
}
