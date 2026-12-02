package adris.altoclef.tasksystem;

import adris.altoclef.Debug;
import adris.altoclef.tasksystem.requirements.Requirement;
import adris.altoclef.tasksystem.requirements.RequirementCollector;
import adris.altoclef.tasksystem.requirements.RequirementProvider;
import adris.altoclef.tasksystem.requirements.Requirements;

import java.util.List;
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

    /** Requirements are missing: started for its parent, but {@code onStart} has to wait. */
    private boolean waiting = false;

    /** What is being fetched while waiting. */
    private Requirement fetching = null;

    /** Debug mode: rethrow exceptions from {@code onTick} instead of turning them into {@code fail(ERROR)}. */
    private static volatile boolean rethrowExceptions = false;

    public static void setRethrowExceptions(boolean rethrow) {
        rethrowExceptions = rethrow;
    }

    public void tick(TaskSource source) {
        source.addTaskToPath(this);
        if ((waiting || !first) && (stopped || failure != null)) return;
        List<Requirement> missing;
        try {
            missing = missingRequirements();
        } catch (RuntimeException e) {
            if (rethrowExceptions) throw e;
            Debug.logWarning("Exception in the requirements of task " + this + ": " + e);
            e.printStackTrace();
            begin(source);
            fail(FailReason.ERROR, e.toString());
            return;
        }
        if (!missing.isEmpty()) {
            fetch(missing.get(0), source);
            return;
        }
        if (first) {
            if (waiting) {
                // Got it. What fetched it may have to bring something to an end (an item on the cursor).
                if (!canBeInterrupted(sub, null)) {
                    runSub(source);
                    return;
                }
                stopSub();
            } else {
                begin(source);
            }
            waiting = false;
            fetching = null;
            onStart();
            first = false;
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
            runSub(source);
        } else {
            // We are null
            if (sub != null && canBeInterrupted(sub, null)) {
                // Our previous sub must be interrupted.
                sub.stop();
                sub = null;
            }
        }
    }

    private void runSub(TaskSource source) {
        sub.tick(source);
        if (sub != null && sub.isFailed()) {
            Task failedSub = sub;
            sub = null;
            failedSub.stop();
            onChildFailed(failedSub, failedSub.failure());
        }
    }

    private void stopSub() {
        if (sub != null && !sub.stopped()) sub.stop();
        sub = null;
    }

    private void begin(TaskSource source) {
        Debug.logInternal("Task START: " + this);
        failure = null;
        stopped = false;
        TaskSystemListener.get().taskStarted(this, source);
        active = true;
    }

    /** A requirement is missing: don't start, or stop what was started, and get it. */
    private void fetch(Requirement requirement, TaskSource source) {
        if (!first) {
            stopReason = StopReason.INTERRUPTED;
            TaskSystemListener.get().taskInterrupted(this, null);
            onStop(null);
            stopSub();
            first = true;
        }
        if (!waiting) {
            begin(source);
            waiting = true;
        }
        boolean sameAgain = requirement.equals(fetching);
        if (!sameAgain) TaskSystemListener.get().requirementMissing(this, requirement);
        RequirementCollector collector = collectorAbove(source);
        if (collector != null && collector.collect(this, requirement)) {
            fetching = requirement;
            stopSub();
            setDebugState("Waiting for " + requirement.describe());
            onRequirementMissing(requirement);
            return;
        }
        if (!sameAgain) {
            for (Task above : source.getTasks()) {
                if (above == this) break;
                if (requirement.equals(above.fetching)) {
                    fail(FailReason.NOT_POSSIBLE, requirement.describe() + " is needed to get it");
                    return;
                }
            }
            fetching = requirement;
        }
        Task get = sub;
        if (!sameAgain || sub == null || sub.stopped() || sub.isFinished()) {
            get = collector == null ? RequirementProvider.get().get(requirement) : RequirementProvider.get().getBelow(requirement);
        }
        if (get == null) {
            fail(FailReason.NOT_POSSIBLE, "can't get " + requirement.describe());
            return;
        }
        setDebugState("Getting " + requirement.describe());
        onRequirementMissing(requirement);
        if (!get.isEqual(sub) && canBeInterrupted(sub, get)) {
            if (sub != null) sub.stop(get);
            sub = get;
        }
        runSub(source);
    }

    private RequirementCollector collectorAbove(TaskSource source) {
        RequirementCollector nearest = null;
        for (Task above : source.getTasks()) {
            if (above == this) break;
            if (above instanceof RequirementCollector collector) nearest = collector;
        }
        return nearest;
    }

    /**
     * Register what has to be there before this task can start, also checked while it runs (docs/material-ownership.md). If
     * something is missing, the task is stopped and started again once it is there; {@code onStart} and {@code onTick} can rely on it.
     */
    protected void requirements(Requirements requirements) {
    }

    /** Everything that is missing right now; the task needn't run for that. */
    public final List<Requirement> missingRequirements() {
        Requirements requirements = new Requirements();
        requirements(requirements);
        return requirements.missing();
    }

    /** Instead of {@link #onTick} while it is fetched. */
    protected void onRequirementMissing(Requirement requirement) {
    }

    public void reset() {
        waiting = false;
        fetching = null;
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
        waiting = false;
        fetching = null;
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
        waiting = false;
        fetching = null;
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
     * {@link #onChildFailed} (by default it fails too), the top-level source ends a failed user task.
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
