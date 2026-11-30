package adris.altoclef.tasks.L2_Processes.container;

import adris.altoclef.AltoClef;
import adris.altoclef.tasksystem.FailReason;
import adris.altoclef.tasksystem.Task;
import adris.altoclef.tasksystem.layers.Layer;
import adris.altoclef.tasksystem.layers.TaskLayer;
import adris.altoclef.util.ItemTarget;
import adris.altoclef.util.helpers.StorageHelper;
import adris.altoclef.util.slots.Slot;
import net.minecraft.item.ItemStack;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.util.math.BlockPos;

import java.util.List;
import java.util.Optional;

/** Takes an exact amount out of a chest, or what is left of it. */
@TaskLayer(Layer.L2)
public class TakeProcess extends OpenContainerTask {

    private final ItemTarget target;
    /** Where the part of a stack goes that is taken one by one. */
    private Slot partTo;

    /** @param target how many there should be in the inventory */
    public TakeProcess(BlockPos pos, ItemTarget target) {
        super(pos);
        this.target = target;
    }

    @Override
    protected void onStart() {
        super.onStart();
        partTo = null;
        AltoClef.getInstance().getBehaviour().push();
        AltoClef.getInstance().getBehaviour().addProtectedItems(target.getMatches());
    }

    @Override
    protected boolean inside(AltoClef mod) {
        if (!mod.getSlotHandler().canDoSlotAction()) return false;
        ItemStack cursor = StorageHelper.getItemStackInCursorSlot();
        int there = mod.getItemStorage().getItemCountInventoryOnly(target.getMatches()) - (target.matches(cursor.getItem()) ? cursor.getCount() : 0);
        int missing = target.getTargetCount() - there;
        List<Slot> slots = mod.getItemStorage().getSlotsWithItemContainer(target.getMatches());
        if (!cursor.isEmpty()) {
            if (missing > 0 && partTo != null && target.matches(cursor.getItem())) {
                mod.getSlotHandler().clickSlot(partTo, 1, SlotActionType.PICKUP);
                return false;
            }
            // The rest goes back: to its kind, to an empty place.
            Optional<Slot> back = slots.stream().filter(slot -> StorageHelper.getItemStackInSlot(slot).getItem() == cursor.getItem()
                    && StorageHelper.getItemStackInSlot(slot).getCount() + cursor.getCount() <= cursor.getMaxCount()).findFirst().or(() -> emptySlot(mod, false));
            // Otherwise the end puts it into the inventory.
            if (back.isEmpty()) return true;
            mod.getSlotHandler().clickSlot(back.get(), 0, SlotActionType.PICKUP);
            return false;
        }
        if (missing <= 0 || slots.isEmpty()) return true;
        Slot slot = slots.get(0);
        ItemStack stack = StorageHelper.getItemStackInSlot(slot);
        Optional<Slot> empty = emptySlot(mod, true);
        if (stack.getCount() > missing && empty.isPresent()) {
            partTo = empty.get();
            mod.getSlotHandler().clickSlot(slot, 0, SlotActionType.PICKUP);
            return false;
        }
        if (mod.getItemStorage().getSlotThatCanFitInPlayerInventory(stack, true).isEmpty()) {
            fail(FailReason.NOT_POSSIBLE, "no room in the inventory");
            return true;
        }
        mod.getSlotHandler().clickSlot(slot, 0, SlotActionType.QUICK_MOVE);
        return false;
    }

    private static Optional<Slot> emptySlot(AltoClef mod, boolean inventory) {
        for (Slot slot : Slot.getCurrentScreenSlots()) {
            if (slot.isSlotInPlayerInventory() == inventory && !Slot.isCursor(slot) && StorageHelper.getItemStackInSlot(slot).isEmpty()) return Optional.of(slot);
        }
        return Optional.empty();
    }

    @Override
    protected void onStop(Task interruptTask) {
        super.onStop(interruptTask);
        AltoClef.getInstance().getBehaviour().pop();
    }

    @Override
    protected boolean isEqual(Task other) {
        return other instanceof TakeProcess process && process.pos.equals(pos) && process.target.equals(target);
    }

    @Override
    protected String toDebugString() {
        return "Take " + target + " from " + pos.toShortString();
    }
}
