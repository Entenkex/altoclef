package adris.altoclef.tasks.L2_Processes.crafting;

import adris.altoclef.AltoClef;
import adris.altoclef.planning.StationCosts;
import adris.altoclef.tasks.L2_Processes.container.DoStuffInContainerTask;
import adris.altoclef.tasksystem.Failure;
import adris.altoclef.tasksystem.Task;
import adris.altoclef.tasksystem.layers.Layer;
import adris.altoclef.tasksystem.layers.TaskLayer;
import adris.altoclef.util.ItemTarget;
import adris.altoclef.util.helpers.StorageHelper;
import adris.altoclef.util.helpers.WorldHelper;
import adris.altoclef.util.time.TimerGame;
import net.minecraft.block.Blocks;
import net.minecraft.item.Items;
import net.minecraft.util.math.BlockPos;

import java.util.Optional;

/** Opens a crafting table for a {@link CraftProcess}: walks to one or places one. */
@TaskLayer(Layer.L2)
class CraftAtTableTask extends DoStuffInContainerTask {

    /** So long without anything made: close the table, open it again. */
    private static final float STUCK_SECONDS = 12;

    private final CraftProcess process;
    private final TimerGame stuckTimer = new TimerGame(STUCK_SECONDS);
    private int made;

    CraftAtTableTask(CraftProcess process) {
        super(Blocks.CRAFTING_TABLE, new ItemTarget("crafting_table"));
        this.process = process;
    }

    @Override
    protected Task onTick() {
        AltoClef mod = AltoClef.getInstance();
        for (BlockPos table : mod.getBlockScanner().getKnownLocations(Blocks.CRAFTING_TABLE)) mod.getBehaviour().avoidBlockBreaking(table);
        if (!isContainerOpen(mod)) stuckTimer.reset();
        return super.onTick();
    }

    @Override
    protected Task containerSubTask(AltoClef mod) {
        int madeNow = process.targets().stream().mapToInt(target -> mod.getItemStorage().getItemCount(target.getOutputItem())).sum();
        if (madeNow != made) {
            made = madeNow;
            stuckTimer.reset();
        }
        stuckTimer.setInterval(mod.getModSettings().getContainerItemMoveDelay() * 10 + STUCK_SECONDS);
        if (stuckTimer.elapsed() && StorageHelper.getItemStackInCursorSlot().isEmpty()) {
            stuckTimer.reset();
            StorageHelper.closeScreen();
            return null;
        }
        return process.craft(mod, this);
    }

    @Override
    protected boolean isContainerOpen(AltoClef mod) {
        return StorageHelper.isBigCraftingOpen();
    }

    @Override
    protected double getCostToMakeNew(AltoClef mod) {
        // Another one is only placed, never got here: the process requires it.
        return mod.getItemStorage().hasItem(Items.CRAFTING_TABLE) ? StationCosts.newTable(true, true) : Double.POSITIVE_INFINITY;
    }

    @Override
    protected Task getContainerItem() {
        setDebugState("Waiting for the table");
        return null;
    }

    /** Whether one is standing anywhere it can be reached. */
    boolean anyTable(AltoClef mod) {
        return isContainerOpen(mod) || nearestTable(mod).isPresent()
                || getPlaced() != null && mod.getWorld().getBlockState(getPlaced()).isOf(Blocks.CRAFTING_TABLE);
    }

    /** Whether walking to a table is cheaper than making a new one, {@code before}: what was decided last. */
    static boolean worthWalking(AltoClef mod, Boolean before) {
        double walk = nearestTable(mod).map(pos -> walkCost(mod.getPlayer().getPos(), WorldHelper.toVec3d(pos))).orElse(Double.POSITIVE_INFINITY);
        return !Double.isInfinite(walk) && StationCosts.preferWalking(before, walk, StationCosts.newTable(false, hasWoodForTable(mod)));
    }

    private static Optional<BlockPos> nearestTable(AltoClef mod) {
        return mod.getBlockScanner().getNearestBlock(mod.getPlayer().getPos(), pos -> WorldHelper.canReach(pos), Blocks.CRAFTING_TABLE);
    }

    @Override
    protected void onChildFailed(Task child, Failure failure) {
        if (!process.craftFailed(child, failure)) super.onChildFailed(child, failure);
    }

    @Override
    protected boolean isSubTaskEqual(DoStuffInContainerTask other) {
        return other instanceof CraftAtTableTask task && task.process.targets().equals(process.targets());
    }
}
