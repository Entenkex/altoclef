package adris.altoclef.tasksystem;

import adris.altoclef.Debug;

import java.util.function.Predicate;

public abstract class Task {

    private String oldDebugState = "";
    private String debugState = "";

    private Task sub = null;

    private boolean first = true;

    private boolean stopped = false;

    private boolean active = false;

    /** Set by {@link #fail}; cleared when the task starts again. */
    private Failure failure = null;

    /** Why the last {@code onStop} ran; read it inside {@code onStop} via {@link #stopReason()}. */
    private StopReason stopReason = null;

    /** Debug mode: rethrow exceptions from {@code onTick} instead of turning them into {@code fail(ERROR)}. */
    private static volatile boolean rethrowExceptions = false;

    public static void setRethrowExceptions(boolean rethrow) {
        rethrowExceptions = rethrow;
    }

    public void tick(TaskChain parentChain) {
        parentChain.addTaskToChain(this);
        if (first) {
            Debug.logInternal("Task START: " + this);
            failure = null;
            TaskSystemListener.get().taskStarted(this, parentChain);
            active = true;
            onStart();
            first = false;
            stopped = false;
        }
        if (stopped || failure != null) return;

        Task newSub;
        try {
            newSub = onTick();
        } catch (RuntimeException e) {
            if (rethrowExceptions) throw e;
            // One broken task should not end the run: report it, its parent decides (docs/task-architecture.md 2.4a).
            Debug.logWarning("Exception in task " + this + ": " + e);
            e.printStackTrace();
            fail(FailReason.ERROR, e.toString());
            return;
        }
        // Debug state print
        if (!oldDebugState.equals(debugState)) {
            Debug.logInternal(toString());
            oldDebugState = debugState;
        }
        // We have a sub task
        if (newSub != null) {
            if (!newSub.isEqual(sub)) {
                if (canBeInterrupted(sub, newSub)) {
                    // Our sub task is new
                    if (sub != null) {
                        // Our previous sub must be interrupted.
                        sub.stop(newSub);
                    }

                    sub = newSub;
                }
            }

            // Run our child
            sub.tick(parentChain);
            if (sub != null && sub.isFailed()) {
                Task failedSub = sub;
                sub = null;
                failedSub.stop();
                onChildFailed(failedSub, failedSub.failure());
            }
        } else {
            // We are null
            if (sub != null && canBeInterrupted(sub, null)) {
                // Our previous sub must be interrupted.
                sub.stop();
                sub = null;
            }
        }
    }

    public void reset() {
        first = true;
        active = false;
        stopped = false;
    }

    public void stop() {
        stop(null);
    }

    /**
     * Stops the task. Next time it's run it will run `onStart`
     */
    public void stop(Task interruptTask) {
        if (!active) return;
        Debug.logInternal("Task STOP: " + this + ", interrupted by " + interruptTask);
        stopReason = computeStopReason(interruptTask);
        TaskSystemListener.get().taskStopped(this, interruptTask);
        if (!first) {
            onStop(interruptTask);
        }

        if (sub != null && !sub.stopped()) {
            sub.stop(interruptTask);
        }

        first = true;
        active = false;
        stopped = true;
    }

    /**
     * Lets the task know it's execution has been "suspended"
     * <p>
     * STILL RUNS `onStop`
     * <p>
     * Doesn't stop it all-together (meaning `isActive` still returns true)
     */
    public void interrupt(Task interruptTask) {
        if (!active) return;
        stopReason = StopReason.INTERRUPTED;
        TaskSystemListener.get().taskInterrupted(this, interruptTask);
        if (!first) {
            onStop(interruptTask);
        }

        if (sub != null && !sub.stopped()) {
            sub.interrupt(interruptTask);
        }

        first = true;
    }

    private StopReason computeStopReason(Task interruptTask) {
        if (failure != null) return StopReason.FAILED;
        try {
            if (isFinished()) return StopReason.FINISHED;
        } catch (RuntimeException ignored) {
            // isFinished of a task that is half torn down; the other reasons still apply
        }
        return interruptTask != null ? StopReason.REPLACED : StopReason.CANCELLED;
    }

    /**
     * Report that this task cannot go on (docs/task-architecture.md 2.4a). It stops ticking; the parent is told via
     * {@link #onChildFailed} (by default it fails too), the top-level chain ends a failed user task.
     * Separate from {@link #isFinished()}. Cleared when the task starts again.
     */
    protected final void fail(FailReason reason, String detail) {
        if (failure != null) return;
        failure = new Failure(reason, detail, String.valueOf(this));
        Debug.logInternal("Task FAILED: " + failure);
        TaskSystemListener.get().taskFailed(this, failure);
    }

    /**
     * A child reported failure (it is already stopped). Default: fail too, keeping the original reason and origin.
     * Override to retry or switch to something else (strategies: penalty + switch).
     */
    protected void onChildFailed(Task child, Failure childFailure) {
        if (failure != null) return;
        failure = new Failure(childFailure.reason(), "child failed: " + childFailure.detail(), childFailure.origin());
        TaskSystemListener.get().taskFailed(this, failure);
    }

    public boolean isFailed() {
        return failure != null;
    }

    public Failure failure() {
        return failure;
    }

    /**
     * Why the current / last {@code onStop} runs; {@code null} before the first stop.
     */
    public StopReason stopReason() {
        return stopReason;
    }

    protected void setDebugState(String state) {
        if (state == null) {
            state = "";
        }
        debugState = state;
    }

    // Virtual
    public boolean isFinished() {
        return false;
    }

    public boolean isActive() {
        return active;
    }

    public boolean stopped() {
        return stopped;
    }

    protected abstract void onStart();

    protected abstract Task onTick();

    // interruptTask = null if the task stopped without a replacement; stopReason() says why
    protected abstract void onStop(Task interruptTask);

    protected abstract boolean isEqual(Task other);

    protected abstract String toDebugString();

    @Override
    public String toString() {
        return "<" + toDebugString() + "> " + debugState;
    }

    @Override
    public boolean equals(Object obj) {
        if (obj instanceof Task task) {
            return isEqual(task);
        }
        return false;
    }

    public boolean thisOrChildSatisfies(Predicate<Task> pred) {
        Task t = this;
        while (t != null) {
            if (pred.test(t)) return true;
            t = t.sub;
        }
        return false;
    }

    public boolean thisOrChildAreTimedOut() {
        return thisOrChildSatisfies(task -> task instanceof ITaskWanders);
    }

    /**
     * Sometimes a task just can NOT be bothered to be interrupted right now.
     * For instance, if we're in mid air and MUST complete the parkour movement.
     */
    private boolean canBeInterrupted(Task subTask, Task toInterruptWith) {
        if (subTask == null) return true;
        // Our task can declare that is FORCES itself to be active NOW.
        return (subTask.thisOrChildSatisfies(task -> {
            if (task instanceof ITaskCanForce canForce) {
                return !canForce.shouldForce(toInterruptWith);
            }
            return true;
        }));
    }
}
