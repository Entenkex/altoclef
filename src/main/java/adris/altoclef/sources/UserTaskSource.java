package adris.altoclef.sources;

import adris.altoclef.AltoClef;
import adris.altoclef.Debug;
import adris.altoclef.botstate.BotState;
import adris.altoclef.eventbus.EventBus;
import adris.altoclef.eventbus.events.TaskFinishedEvent;
import adris.altoclef.tasksystem.IFarmsMobs;
import adris.altoclef.tasksystem.Task;
import adris.altoclef.tasksystem.TaskRunner;
import adris.altoclef.tasksystem.scheduler.Priority;
import adris.altoclef.tasksystem.scheduler.Proposal;
import adris.altoclef.tasksystem.scheduler.Tier;
import adris.altoclef.util.time.Stopwatch;

// A task source that runs a user defined task at the same priority.
// This basically replaces our old Task Runner.
public class UserTaskSource extends SingleTaskSource {

    private final Stopwatch taskStopwatch = new Stopwatch();
    private Runnable currentOnFinish = null;

    private boolean runningIdleTask;
    private boolean nextTaskIdleFlag;

    public UserTaskSource(TaskRunner runner) {
        super(runner);
        runner.getMod().getBotState().provide(BotState.Flag.FARMING_MOBS,
                () -> mainTask != null && mainTask.thisOrChildSatisfies(task -> task instanceof IFarmsMobs));
    }

    private static String prettyPrintTimeDuration(double seconds) {
        int minutes = (int) (seconds / 60);
        int hours = minutes / 60;
        int days = hours / 24;

        String result = "";
        if (days != 0) {
            result += days + " days ";
        }
        if (hours != 0) {
            result += (hours % 24) + " hours ";
        }
        if (minutes != 0) {
            result += (minutes % 60) + " minutes ";
        }
        if (!result.isEmpty()) {
            result += "and ";
        }
        result += String.format("%.3f", (seconds % 60));
        return result;
    }

    @Override
    protected void onTick() {

        // Pause if we're not loaded into a world.
        if (!AltoClef.inGame()) return;

        super.onTick();
    }

    public void cancel(AltoClef mod) {
        if (mainTask != null && mainTask.isActive()) {
            stop();
            onTaskFinish(mod);
        }
        mod.getTaskRunner().disable();

        // FIXME kinda junk, the whole pausing should probably be moved to this class
        mod.setStoredTask(null);
        mod.setPaused(false);
    }

    @Override
    public Proposal propose() {
        return runningIdleTask ? Proposal.of(new Priority(Tier.IDLE, 1), "idle") : Proposal.of(new Priority(Tier.NORMAL, 1), "user");
    }

    @Override
    public String getName() {
        return "User Tasks";
    }

    public void runTask(AltoClef mod, Task task, Runnable onFinish) {
        runningIdleTask = nextTaskIdleFlag;
        nextTaskIdleFlag = false;

        currentOnFinish = onFinish;

        if (!runningIdleTask) {
            Debug.logMessage("User Task Set: " + task.toString());
        }
        mod.getTaskRunner().enable();
        taskStopwatch.begin();
        adris.altoclef.diagnostics.Diagnostics.userTaskStarted(task, runningIdleTask);
        setTask(task);

        if (mod.getModSettings().failedToLoad()) {
            Debug.logWarning("Settings profile had problems loading (missing or broken file in altoclef/profiles/)." +
                    " Check the logs for details; affected settings use their defaults.");
        }
    }

    @Override
    protected void onTaskFinish(AltoClef mod) {
        // Remember the task before disabling the runner: disable() stops all sources, which clears mainTask.
        Task oldTask = mainTask;
        boolean shouldIdle = mod.getModSettings().shouldRunIdleCommandWhenNotActive();
        if (!shouldIdle) {
            // Stop.
            mod.getTaskRunner().disable();
            // Extra reset. Sometimes baritone is laggy and doesn't properly reset our press
            mod.getClientBaritone().getInputOverrideHandler().clearAllKeys();
        }
        double seconds = taskStopwatch.time();
        mainTask = null;
        if (currentOnFinish != null) {
            currentOnFinish.run();
        }
        // our `onFinish` might have triggered more tasks.
        boolean actuallyDone = mainTask == null;
        if (actuallyDone) {
            if (!runningIdleTask) {
                if (oldTask != null && oldTask.isFailed()) {
                    // A failed root ends like a finished one (no endless loop), but says so (docs/task-architecture.md 2.4a).
                    Debug.logWarning("User task FAILED after " + prettyPrintTimeDuration(seconds) + " seconds: " + oldTask.failure());
                    adris.altoclef.diagnostics.Diagnostics.userTaskFailed(oldTask);
                } else {
                    Debug.logMessage("User task FINISHED. Took %s seconds.", prettyPrintTimeDuration(seconds));
                }
                EventBus.publish(new TaskFinishedEvent(seconds, oldTask));
            }
            if (shouldIdle) {
                AltoClef.getCommandExecutor().executeWithPrefix(mod.getModSettings().getIdleCommand());
                signalNextTaskToBeIdleTask();
                runningIdleTask = true;
            }
        }
    }

    public boolean isRunningIdleTask() {
        return isActive() && runningIdleTask;
    }

    // The next task will be an idle task.
    public void signalNextTaskToBeIdleTask() {
        nextTaskIdleFlag = true;
    }
}
