package adris.altoclef.tasks.L1_Actions.slot;

import adris.altoclef.util.ItemTarget;
import adris.altoclef.util.slots.Slot;
import adris.altoclef.tasksystem.layers.Layer;
import adris.altoclef.tasksystem.layers.TaskLayer;

@TaskLayer(Layer.L1)
public class MoveItemToSlotFromContainerTask extends MoveItemToSlotTask {
    public MoveItemToSlotFromContainerTask(ItemTarget toMove, Slot destination) {
        super(toMove, destination, mod -> mod.getItemStorage().getSlotsWithItemContainer(toMove.getMatches()));
    }
}
