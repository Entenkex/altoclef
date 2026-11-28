package adris.altoclef.tasksystem;

import adris.altoclef.tasksystem.scheduler.Proposal;

import java.util.ArrayList;
import java.util.List;

public abstract class TaskChain {

    private final List<Task> cachedTaskChain = new ArrayList<>();

    public TaskChain(TaskRunner runner) {
        runner.addTaskChain(this);
    }

    public void tick() {
        cachedTaskChain.clear();
        onTick();
    }

    public void stop() {
        cachedTaskChain.clear();
        onStop();
    }

    protected abstract void onStop();

    public abstract void onInterrupt(TaskChain other);

    protected abstract void onTick();

    /**
     * What this chain wants right now; only asked while {@link #isActive()}. Many chains still do side work in here
     * (eating, shielding, setting their task), which has to run every tick.
     */
    public abstract Proposal propose();

    /** There is a started, unfinished task that may be kept running although the chain does not propose any more. */
    public boolean canBeHeld() {
        return false;
    }

    /** The running task refuses to be replaced by {@code other} right now ({@link ITaskCanForce}). */
    public boolean isCommittedAgainst(TaskChain other) {
        return false;
    }

    public abstract boolean isActive();

    public abstract String getName();

    public List<Task> getTasks() {
        return cachedTaskChain;
    }

    void addTaskToChain(Task task) {
        cachedTaskChain.add(task);
    }

    public String toString() {
        return getName();
    }

}
