package adris.altoclef.tasks.L2_Processes.construction;

import adris.altoclef.AltoClef;
import adris.altoclef.tasks.L1_Actions.construction.DestroyBlockTask;
import adris.altoclef.tasks.L1_Actions.movement.PickupDroppedItemTask;
import adris.altoclef.tasksystem.FailReason;
import adris.altoclef.tasksystem.Task;
import adris.altoclef.tasksystem.layers.Layer;
import adris.altoclef.tasksystem.layers.TaskLayer;
import net.minecraft.block.Block;
import net.minecraft.entity.ItemEntity;
import net.minecraft.item.Item;
import net.minecraft.util.math.BlockPos;

import java.util.Optional;

/**
 * Breaks this one block and picks up the item (a crafting table or furnace to use again somewhere else).
 */
@TaskLayer(Layer.L2)
public class TakeBlockAlongTask extends Task {

    private static final int TIMEOUT_TICKS = 400;
    /** The item may take a moment to show up after the block broke. */
    private static final int ITEM_TICKS = 40;
    private static final double ITEM_RANGE = 12;

    private final Block block;
    private final BlockPos pos;
    private final DestroyBlockTask destroy;
    private final int countBefore;
    private int ticks;
    private int ticksWithoutItem;

    public TakeBlockAlongTask(AltoClef mod, Block block, BlockPos pos) {
        this.block = block;
        this.pos = pos;
        destroy = new DestroyBlockTask(pos);
        countBefore = mod.getItemStorage().getItemCountInventoryOnly(block.asItem());
    }

    @Override
    protected void onStart() {
    }

    @Override
    protected Task onTick() {
        AltoClef mod = AltoClef.getInstance();
        if (++ticks > TIMEOUT_TICKS) {
            fail(FailReason.TIMEOUT, "could not take along " + block);
            return null;
        }
        if (standing(mod)) {
            setDebugState("Breaking it");
            return destroy;
        }
        Item item = block.asItem();
        Optional<ItemEntity> drop = mod.getEntityTracker().getClosestItemDrop(mod.getPlayer().getPos(), item);
        if (drop.isPresent() && drop.get().getBlockPos().isWithinDistance(pos, ITEM_RANGE)) {
            ticksWithoutItem = 0;
            setDebugState("Picking it up");
            return new PickupDroppedItemTask(item, countBefore + 1);
        }
        if (++ticksWithoutItem > ITEM_TICKS) fail(FailReason.NOT_POSSIBLE, block + " is gone");
        return null;
    }

    private boolean standing(AltoClef mod) {
        return mod.getWorld().getBlockState(pos).isOf(block);
    }

    @Override
    public boolean isFinished() {
        AltoClef mod = AltoClef.getInstance();
        return !standing(mod) && mod.getItemStorage().getItemCountInventoryOnly(block.asItem()) > countBefore;
    }

    @Override
    protected void onStop(Task interruptTask) {
    }

    @Override
    protected boolean isEqual(Task other) {
        return other instanceof TakeBlockAlongTask task && task.pos.equals(pos) && task.block == block;
    }

    @Override
    protected String toDebugString() {
        return "Taking along " + block + " at " + pos.toShortString();
    }
}
