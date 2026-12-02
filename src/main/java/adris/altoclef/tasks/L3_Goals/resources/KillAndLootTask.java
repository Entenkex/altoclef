package adris.altoclef.tasks.L3_Goals.resources;

import adris.altoclef.AltoClef;
import adris.altoclef.tasks.L2_Processes.entity.HuntProcess;
import adris.altoclef.tasks.L3_Goals.ResourceTask;
import adris.altoclef.tasksystem.Task;
import adris.altoclef.tasksystem.layers.Layer;
import adris.altoclef.tasksystem.layers.TaskLayer;
import adris.altoclef.util.ItemTarget;
import net.minecraft.entity.Entity;

import java.util.function.Predicate;

/** {@link HuntProcess} as a goal: also goes to the right dimension. */
@TaskLayer(Layer.L3)
public class KillAndLootTask extends ResourceTask {

    private final Class<?> _toKill;

    private final HuntProcess process;

    public KillAndLootTask(Class<?> toKill, Predicate<Entity> shouldKill, ItemTarget... itemTargets) {
        super(itemTargets.clone());
        _toKill = toKill;
        process = new HuntProcess(toKill, shouldKill, null, this.itemTargets);
    }

    public KillAndLootTask(Class<?> toKill, ItemTarget... itemTargets) {
        this(toKill, HuntProcess::hasDrops, itemTargets);
    }

    @Override
    protected boolean shouldAvoidPickingUp(AltoClef mod) {
        // The process picks up.
        return true;
    }

    @Override
    protected void onResourceStart(AltoClef mod) {

    }

    @Override
    protected Task onResourceTick(AltoClef mod) {
        if (isInWrongDimension(mod) && !process.isAnyKnown()) {
            setDebugState("Going to correct dimension.");
            return getToCorrectDimensionTask(mod);
        }
        return process;
    }

    @Override
    protected void onResourceStop(AltoClef mod, Task interruptTask) {

    }

    @Override
    protected boolean isEqualResource(ResourceTask other) {
        if (other instanceof KillAndLootTask task) {
            return task._toKill.equals(_toKill);
        }
        return false;
    }

    @Override
    protected String toDebugStringName() {
        return "Collect items from " + _toKill.toGenericString();
    }
}
