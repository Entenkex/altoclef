package adris.altoclef.tasks.L2_Processes.container;

import adris.altoclef.AltoClef;
import adris.altoclef.tasks.L0_Primitives.InteractWithBlockTask;
import adris.altoclef.tasks.L1_Actions.slot.EnsureFreeCursorSlotTask;
import adris.altoclef.tasksystem.FailReason;
import adris.altoclef.tasksystem.Task;
import adris.altoclef.tasksystem.layers.Layer;
import adris.altoclef.tasksystem.layers.TaskLayer;
import adris.altoclef.trackers.storage.ContainerType;
import adris.altoclef.util.helpers.StorageHelper;
import net.minecraft.util.math.BlockPos;

/** Opens a chest, does something in it and closes it again, with an empty cursor. */
@TaskLayer(Layer.L2)
public abstract class OpenContainerTask extends Task {

    /** Not open after so long: it can't be reached. */
    private static final int OPEN_TICKS = 600;
    /** The content comes a moment after the screen. */
    private static final int CONTENT_TICKS = 5;

    protected final BlockPos pos;
    private final InteractWithBlockTask open;
    private int closedTicks;
    private int openTicks;
    private boolean wasOpen;
    private boolean done;

    protected OpenContainerTask(BlockPos pos) {
        this.pos = pos;
        open = new InteractWithBlockTask(pos);
    }

    @Override
    protected void onStart() {
        closedTicks = 0;
        openTicks = 0;
        wasOpen = false;
        done = false;
    }

    @Override
    protected Task onTick() {
        AltoClef mod = AltoClef.getInstance();
        if (!isOpen()) {
            openTicks = 0;
            if (done) return null;
            // Closed by something else: once more.
            if (++closedTicks > OPEN_TICKS) {
                mod.getBlockScanner().requestBlockUnreachable(pos, 0);
                fail(FailReason.TIMEOUT, "can't open " + pos.toShortString());
                return null;
            }
            setDebugState("Opening");
            return open;
        }
        wasOpen = true;
        if (++openTicks < CONTENT_TICKS) return null;
        if (!done) done = inside(mod);
        if (done) {
            if (!StorageHelper.getItemStackInCursorSlot().isEmpty()) return new EnsureFreeCursorSlotTask();
            StorageHelper.closeScreen();
        }
        return null;
    }

    private boolean isOpen() {
        return ContainerType.screenHandlerMatches(ContainerType.CHEST) || ContainerType.screenHandlerMatches(ContainerType.SHULKER)
                || ContainerType.screenHandlerMatches(ContainerType.MISC);
    }

    /** @return true if there is nothing more to do in it */
    protected abstract boolean inside(AltoClef mod);

    @Override
    public boolean isFinished() {
        return done && wasOpen && !isOpen() && StorageHelper.getItemStackInCursorSlot().isEmpty();
    }

    @Override
    protected void onStop(Task interruptTask) {
        // With something on the cursor the next one puts it away, before 1.17 it would be dropped.
        if (isOpen() && StorageHelper.getItemStackInCursorSlot().isEmpty()) StorageHelper.closeScreen();
    }
}
