package adris.altoclef.tasks.L1_Actions.construction;

import adris.altoclef.tasksystem.layers.Layer;
import adris.altoclef.tasksystem.layers.TaskLayer;

import net.minecraft.block.Block;
import net.minecraft.util.math.BlockPos;

/**
 * Place any throwaway block at a position
 */
@TaskLayer(Layer.L1)
public class PlaceStructureBlockTask extends PlaceBlockTask {
    public PlaceStructureBlockTask(BlockPos target) {
        super(target, new Block[]{}, true, true);
    }
}