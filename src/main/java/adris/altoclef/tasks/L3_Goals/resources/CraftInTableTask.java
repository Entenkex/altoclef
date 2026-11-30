package adris.altoclef.tasks.L3_Goals.resources;

import adris.altoclef.util.CraftTarget;
import adris.altoclef.tasksystem.layers.Layer;
import adris.altoclef.tasksystem.layers.TaskLayer;

/** Crafts at a table, see {@link CraftAndCollectTask}. */
@TaskLayer(Layer.L3)
public class CraftInTableTask extends CraftAndCollectTask {

    public CraftInTableTask(CraftTarget[] targets) {
        super(targets, true, false);
    }

    public CraftInTableTask(CraftTarget target, boolean collect, boolean ignoreUncataloguedSlots) {
        super(new CraftTarget[]{target}, collect, ignoreUncataloguedSlots);
    }

    public CraftInTableTask(CraftTarget target) {
        this(target, true, true);
    }
}
