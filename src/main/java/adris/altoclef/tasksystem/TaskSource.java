package adris.altoclef.tasksystem;

import adris.altoclef.tasksystem.scheduler.Proposal;

import java.util.ArrayList;
import java.util.List;

public abstract class TaskSource {

    private final List<Task> activePath = new ArrayList<>();

    public TaskSource(TaskRunner runner) {
        runner.addTaskSource(this);
    }

    public void tick() {
        activePath.clear();
        onTick();
    }

    public void stop() {
        activePath.clear();
        onStop();
    }

    protected abstract void onStop();

    public abstract void onInterrupt(TaskSource other);

    protected abstract void onTick();

    /**
     * What this source wants right now; only asked while {@link #isActive()}. Some sources still do side work in here
     * (setting their task, scooping up water), which has to run every tick.
     */
    public abstract Proposal propose();

    /** There is a started, unfinished task that may be kept running although the source does not propose any more. */
    public boolean canBeHeld() {
        return false;
    }

    /** The running task refuses to be replaced by {@code other} right now ({@link ITaskCanForce}). */
    public boolean isCommittedAgainst(TaskSource other) {
        return false;
    }

    public abstract boolean isActive();

    public abstract String getName();

    public List<Task> getTasks() {
        return activePath;
    }

    void addTaskToPath(Task task) {
        activePath.add(task);
    }

    public String toString() {
        return getName();
    }

}
