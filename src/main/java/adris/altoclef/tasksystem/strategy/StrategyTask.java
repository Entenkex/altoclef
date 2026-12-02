package adris.altoclef.tasksystem.strategy;

import adris.altoclef.AltoClef;
import adris.altoclef.tasksystem.FailReason;
import adris.altoclef.tasksystem.Failure;
import adris.altoclef.tasksystem.Task;
import adris.altoclef.tasksystem.layers.Layer;
import adris.altoclef.tasksystem.layers.TaskLayer;

import java.util.List;

/**
 * A task that reaches its goal through one of several {@link Strategy strategies} (docs/task-architecture.md 2.4).
 * Subclasses list the strategies and implement {@code isFinished}; selection, penalties and logging are done here.
 * No strategy applicable → the task fails with {@link FailReason#NOT_POSSIBLE} and its parent decides.
 */
@TaskLayer(Layer.L3)
public abstract class StrategyTask extends Task {

    private StrategyRunner runner;
    private Task lastChild;

    protected abstract List<Strategy> strategies();

    /** Override to tune margin, dwell, intervals. */
    protected StrategyRunner createRunner() {
        return new StrategyRunner(this, strategies());
    }

    protected final StrategyRunner runner() {
        if (runner == null) runner = createRunner();
        return runner;
    }

    @Override
    protected void onStart() {
        runner().start();
        lastChild = null;
    }

    @Override
    protected Task onTick() {
        Task child = runner().tick(AltoClef.getInstance(), lastChild);
        if (child == null && runner().noneApplicable()) {
            fail(FailReason.NOT_POSSIBLE, "no strategy applicable");
            return null;
        }
        setDebugState("Strategy: " + runner().activeId());
        lastChild = child;
        return child;
    }

    @Override
    protected void onChildFailed(Task child, Failure failure) {
        runner().onChildFailed(failure);
    }
}
