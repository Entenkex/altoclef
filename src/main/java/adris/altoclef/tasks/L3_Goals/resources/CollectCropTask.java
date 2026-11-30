package adris.altoclef.tasks.L3_Goals.resources;

import adris.altoclef.AltoClef;
import adris.altoclef.tasks.L2_Processes.mining.HarvestProcess;
import adris.altoclef.tasks.L3_Goals.ResourceTask;
import adris.altoclef.tasksystem.Task;
import adris.altoclef.tasksystem.layers.Layer;
import adris.altoclef.tasksystem.layers.TaskLayer;
import adris.altoclef.util.ItemTarget;
import net.minecraft.block.Block;
import net.minecraft.item.Item;

import java.util.Arrays;

/** {@link HarvestProcess} as a goal: also goes to the right dimension. */
@TaskLayer(Layer.L3)
public class CollectCropTask extends ResourceTask {

    private final ItemTarget _cropToCollect;
    private final Item[] _cropSeed;
    private final Block[] _cropBlock;
    private final HarvestProcess process;

    public CollectCropTask(ItemTarget cropToCollect, Block[] cropBlock, Item... cropSeed) {
        super(cropToCollect);
        _cropToCollect = cropToCollect;
        _cropSeed = cropSeed;
        _cropBlock = cropBlock;
        process = new HarvestProcess(cropToCollect, cropBlock, cropSeed, null);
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
            return getToCorrectDimensionTask(mod);
        }
        return process;
    }

    @Override
    protected void onResourceStop(AltoClef mod, Task interruptTask) {

    }

    @Override
    public boolean isFinished() {
        return process.isFinished();
    }

    @Override
    protected boolean isEqualResource(ResourceTask other) {
        if (other instanceof CollectCropTask task) {
            return Arrays.equals(task._cropSeed, _cropSeed) && Arrays.equals(task._cropBlock, _cropBlock) && task._cropToCollect.equals(_cropToCollect);
        }
        return false;
    }

    @Override
    protected String toDebugStringName() {
        return "Collecting crops: " + _cropToCollect;
    }
}
