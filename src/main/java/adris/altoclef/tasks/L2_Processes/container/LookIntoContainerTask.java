package adris.altoclef.tasks.L2_Processes.container;

import adris.altoclef.AltoClef;
import adris.altoclef.tasksystem.Task;
import adris.altoclef.tasksystem.layers.Layer;
import adris.altoclef.tasksystem.layers.TaskLayer;
import net.minecraft.util.math.BlockPos;

/** Opens a chest so that its content is known. */
@TaskLayer(Layer.L2)
public class LookIntoContainerTask extends OpenContainerTask {

    public LookIntoContainerTask(BlockPos pos) {
        super(pos);
    }

    @Override
    protected boolean inside(AltoClef mod) {
        return true;
    }

    @Override
    protected boolean isEqual(Task other) {
        return other instanceof LookIntoContainerTask task && task.pos.equals(pos);
    }

    @Override
    protected String toDebugString() {
        return "Look into " + pos.toShortString();
    }
}
