package adris.altoclef.sources;

import adris.altoclef.AltoClef;
import adris.altoclef.Debug;
import adris.altoclef.tasksystem.ITaskCanForce;
import adris.altoclef.tasksystem.Task;
import adris.altoclef.tasksystem.TaskSource;
import adris.altoclef.tasksystem.TaskRunner;

public abstract class SingleTaskSource extends TaskSource {

    protected Task mainTask = null;
    private boolean interrupted = false;

    private final AltoClef mod;

    public SingleTaskSource(TaskRunner runner) {
        super(runner);
        mod = runner.getMod();
    }

    @Override
    protected void onTick() {
        if (!isActive()) return;

        if (interrupted) {
            interrupted = false;
            if (mainTask != null) {
                mainTask.reset();
            }
        }

        if (mainTask != null) {
            if (mainTask.isFinished() || mainTask.stopped() || mainTask.isFailed()) {
                onTaskFinish(mod);
            } else {
                mainTask.tick(this);
            }
        }
    }

    protected void onStop() {
        if (isActive() && mainTask != null) {
            mainTask.stop();
            mainTask = null;
        }
    }

    public void setTask(Task task) {
        if (mainTask == null || !mainTask.equals(task)) {
            if (mainTask != null) {
                mainTask.stop(task);
            }
            mainTask = task;
            if (task != null) task.reset();
        }
    }


    @Override
    public boolean isActive() {
        return mainTask != null;
    }

    protected abstract void onTaskFinish(AltoClef mod);

    @Override
    public void onInterrupt(TaskSource other) {
        if (other != null) {
            Debug.logInternal("Chain Interrupted: " + this + " by " + other);
        }
        // Stop our task. When we're started up again, let our task know we need to run.
        interrupted = true;
        if (mainTask != null && mainTask.isActive()) {
            mainTask.interrupt(null);
        }
    }

    @Override
    public boolean canBeHeld() {
        return isActive() && mainTask != null && mainTask.isActive() && !mainTask.stopped() && !mainTask.isFailed()
                && !mainTask.isFinished();
    }

    @Override
    public boolean isCommittedAgainst(TaskSource other) {
        Task replacement = other instanceof SingleTaskSource single ? single.getCurrentTask() : null;
        return mainTask != null && mainTask.thisOrChildSatisfies(
                task -> task instanceof ITaskCanForce force && force.shouldForce(replacement));
    }

    protected boolean isCurrentlyRunning(AltoClef mod) {
        return !interrupted && mainTask.isActive() && !mainTask.isFinished();
    }

    public Task getCurrentTask() {
        return mainTask;
    }
}
