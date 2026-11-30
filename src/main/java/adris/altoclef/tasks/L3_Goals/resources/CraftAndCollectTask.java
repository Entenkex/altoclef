package adris.altoclef.tasks.L3_Goals.resources;

import adris.altoclef.AltoClef;
import adris.altoclef.tasks.L2_Processes.crafting.CraftProcess;
import adris.altoclef.tasks.L3_Goals.ResourceTask;
import adris.altoclef.tasksystem.Task;
import adris.altoclef.tasksystem.layers.Layer;
import adris.altoclef.tasksystem.layers.TaskLayer;
import adris.altoclef.util.CraftTarget;
import adris.altoclef.util.ItemTarget;
import adris.altoclef.util.helpers.StorageHelper;

import java.util.Arrays;
import java.util.List;

/** {@link CraftProcess} as a goal: collects the ingredients with the catalogue first. */
@TaskLayer(Layer.L3)
public abstract class CraftAndCollectTask extends ResourceTask {

    private final CraftTarget[] targets;
    private final boolean collect;
    private final CollectRecipeCataloguedResourcesTask collectTask;
    private final CraftProcess process;

    protected CraftAndCollectTask(CraftTarget[] targets, boolean collect, boolean ignoreUncataloguedSlots) {
        super(Arrays.stream(targets).map(target -> new ItemTarget(target.getOutputItem(), target.getTargetCount())).toArray(ItemTarget[]::new));
        this.targets = targets.clone();
        this.collect = collect;
        collectTask = new CollectRecipeCataloguedResourcesTask(ignoreUncataloguedSlots, targets);
        process = new CraftProcess(List.of(targets), collect);
    }

    @Override
    protected boolean shouldAvoidPickingUp(AltoClef mod) {
        return false;
    }

    @Override
    protected void onResourceStart(AltoClef mod) {
        collectTask.reset();
    }

    @Override
    protected Task onResourceTick(AltoClef mod) {
        // While it crafts the process knows best what is missing, items are on the move then.
        if (collect && !process.isActive() && !StorageHelper.hasRecipeMaterialsOrTarget(mod, targets)) {
            setDebugState("Collecting materials");
            return collectTask;
        }
        setDebugState("Crafting");
        return process;
    }

    @Override
    protected void onResourceStop(AltoClef mod, Task interruptTask) {
    }

    @Override
    protected double getPickupRange(AltoClef mod) {
        return targets[0].isBig() ? super.getPickupRange(mod) : 0;
    }

    @Override
    protected boolean isEqualResource(ResourceTask other) {
        return other instanceof CraftAndCollectTask task && task.getClass() == getClass() && Arrays.equals(task.targets, targets)
                && task.collect == collect;
    }

    @Override
    protected String toDebugStringName() {
        return "Craft " + Arrays.toString(targets);
    }

    public CraftTarget[] getCraftTargets() {
        return targets.clone();
    }
}
