package adris.altoclef.tasks.L1_Actions.slot;

import adris.altoclef.tasksystem.Task;
import adris.altoclef.util.helpers.StorageHelper;
import adris.altoclef.tasksystem.layers.Layer;
import adris.altoclef.tasksystem.layers.TaskLayer;

@TaskLayer(Layer.L1)
public class EnsureFreePlayerCraftingGridTask extends Task {
    @Override
    protected void onStart() {

    }

    @Override
    protected Task onTick() {
        setDebugState("Clearing the 2x2 crafting grid");
        if (!StorageHelper.isPlayerCraftingGridEmpty() && !StorageHelper.getItemStackInCursorSlot().isEmpty()) {
            return new EnsureFreeCursorSlotTask();
        }
        StorageHelper.emptyPlayerCraftingGrid();
        return null;
    }

    @Override
    protected void onStop(Task interruptTask) {

    }

    @Override
    protected boolean isEqual(Task other) {
        return other instanceof EnsureFreePlayerCraftingGridTask;
    }

    @Override
    protected String toDebugString() {
        return "Breaking the crafting grid";
    }
}
