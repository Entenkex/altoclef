package adris.altoclef.tasks.L2_Processes.mining;

import adris.altoclef.AltoClef;
import adris.altoclef.tasks.L1_Actions.movement.PickupDroppedItemTask;
import adris.altoclef.tasks.L1_Actions.slot.EnsureFreeCursorSlotTask;
import adris.altoclef.tasksystem.Task;
import adris.altoclef.tasksystem.layers.Layer;
import adris.altoclef.tasksystem.layers.TaskLayer;
import adris.altoclef.util.ItemTarget;
import adris.altoclef.util.helpers.StorageHelper;

/** Picks up what lies around, until there is enough or nothing more lies there. */
@TaskLayer(Layer.L2)
public class PickupProcess extends Task {

    private final ItemTarget target;
    private final Task pickup;

    /** @param target how many there should be in the inventory */
    public PickupProcess(ItemTarget target) {
        this.target = target;
        pickup = new PickupDroppedItemTask(target, true);
    }

    @Override
    protected void onStart() {
        AltoClef.getInstance().getBehaviour().push();
        AltoClef.getInstance().getBehaviour().addProtectedItems(target.getMatches());
    }

    @Override
    protected Task onTick() {
        if (StorageHelper.itemTargetsMetInventory(target)) return new EnsureFreeCursorSlotTask();
        return pickup;
    }

    @Override
    protected void onStop(Task interruptTask) {
        AltoClef.getInstance().getBehaviour().pop();
    }

    @Override
    public boolean isFinished() {
        return StorageHelper.itemTargetsMetInventoryNoCursor(target)
                || AltoClef.getInstance().getEntityTracker().getOfferedDrops(target.getMatches()).isEmpty();
    }

    @Override
    protected boolean isEqual(Task other) {
        return other instanceof PickupProcess process && process.target.equals(target);
    }

    @Override
    protected String toDebugString() {
        return "Pick up " + target;
    }
}
