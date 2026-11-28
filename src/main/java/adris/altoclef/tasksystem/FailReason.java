package adris.altoclef.tasksystem;

/**
 * Kind of failure reported with {@link Task#fail(FailReason, String)} (docs/task-architecture.md 2.4a).
 */
public enum FailReason {
    /** keeps trying without getting anywhere (progress checker, distance window) */
    NO_PROGRESS,
    /** cannot work here: no recipe, no piglins, target unreachable, ... */
    NOT_POSSIBLE,
    /** a time or distance budget is used up */
    TIMEOUT,
    /** exception in the task */
    ERROR
}
