package adris.altoclef.tasksystem;

/**
 * Why a task's {@code onStop} runs (docs/task-architecture.md 2.2): available as {@link Task#stopReason()} inside
 * {@code onStop}, so old tasks keep their {@code onStop(Task interruptTask)} signature.
 */
public enum StopReason {
    /** {@code isFinished()} was true */
    FINISHED,
    /** the task (or a child it did not handle) called {@code fail} */
    FAILED,
    /** another task took its place (the parent returned a different sub task) */
    REPLACED,
    /** stopped without a replacement (parent returned null, {@code @stop}, source stopped) */
    CANCELLED,
    /** suspended: its source was interrupted, it resumes with {@code onStart} and keeps its fields */
    INTERRUPTED
}
