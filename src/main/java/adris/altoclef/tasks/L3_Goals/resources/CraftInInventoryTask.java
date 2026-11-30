package adris.altoclef.tasks.L3_Goals.resources;

import adris.altoclef.util.CraftTarget;
import adris.altoclef.tasksystem.layers.Layer;
import adris.altoclef.tasksystem.layers.TaskLayer;

/** Crafts in the 2x2 grid, see {@link CraftAndCollectTask}. */
@TaskLayer(Layer.L3)
public class CraftInInventoryTask extends CraftAndCollectTask {

    public CraftInInventoryTask(CraftTarget target, boolean collect, boolean ignoreUncataloguedSlots) {
        super(new CraftTarget[]{target}, collect, ignoreUncataloguedSlots);
    }

    public CraftInInventoryTask(CraftTarget target) {
        this(target, true, false);
    }

    public CraftTarget getCraftTarget() {
        return getCraftTargets()[0];
    }
}
