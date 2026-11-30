package adris.altoclef.tasks.L0_Primitives;

import adris.altoclef.AltoClef;
import adris.altoclef.tasks.L1_Actions.entity.KillEntitiesTask;
import adris.altoclef.tasksystem.Task;
import adris.altoclef.util.helpers.WorldHelper;
import adris.altoclef.util.progresscheck.MovementProgressChecker;
import baritone.api.utils.input.Input;
import net.minecraft.block.Block;
import adris.altoclef.multiversion.versionedfields.Blocks;
import net.minecraft.block.DoorBlock;
import net.minecraft.block.FenceBlock;
import net.minecraft.block.FenceGateBlock;
import net.minecraft.block.FlowerBlock;
import net.minecraft.entity.Entity;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.util.math.BlockPos;

/**
 * The "get unstuck" part of the old {@code TimeoutWanderTask}, shared by {@link TravelExploreTask} and
 * {@link MoveAwayTask}: leave a nether portal, shimmy out of vines / fences / doors, kill a mob that blocks the way.
 * One instance per task (it keeps the running shimmy task).
 */
public class WanderUnstuck {

    private static final Block[] ANNOYING_BLOCKS = new Block[]{
            Blocks.VINE,
            Blocks.NETHER_SPROUTS,
            Blocks.CAVE_VINES,
            Blocks.CAVE_VINES_PLANT,
            Blocks.TWISTING_VINES,
            Blocks.TWISTING_VINES_PLANT,
            Blocks.WEEPING_VINES_PLANT,
            Blocks.LADDER,
            Blocks.BIG_DRIPLEAF,
            Blocks.BIG_DRIPLEAF_STEM,
            Blocks.SMALL_DRIPLEAF,
            Blocks.TALL_GRASS,
            Blocks.SHORT_GRASS,
            Blocks.SWEET_BERRY_BUSH
    };

    private final MovementProgressChecker stuckCheck = new MovementProgressChecker();
    private Task shimmyTask;
    /** Times the bot had to shimmy out of a block; callers may give up after a while. */
    private int shimmyCount;

    /**
     * On start: put a cursor item back (or swap it with garbage and throw that), otherwise close the open screen.
     */
    public static void clearCursor(AltoClef mod) {
        net.minecraft.item.ItemStack cursorStack = adris.altoclef.util.helpers.StorageHelper.getItemStackInCursorSlot();
        if (cursorStack.isEmpty()) {
            adris.altoclef.util.helpers.StorageHelper.closeScreen();
            return;
        }
        java.util.Optional<adris.altoclef.util.slots.Slot> moveTo = mod.getItemStorage().getSlotThatCanFitInPlayerInventory(cursorStack, false);
        if (moveTo.isPresent()) {
            mod.getSlotHandler().clickSlot(moveTo.get(), 0, net.minecraft.screen.slot.SlotActionType.PICKUP);
            return;
        }
        if (adris.altoclef.util.helpers.ItemHelper.canThrowAwayStack(mod, cursorStack)) {
            mod.getSlotHandler().clickSlot(adris.altoclef.util.slots.Slot.UNDEFINED, 0, net.minecraft.screen.slot.SlotActionType.PICKUP);
            return;
        }
        // Swap the cursor stack with a garbage slot, then throw the garbage.
        java.util.Optional<adris.altoclef.util.slots.Slot> garbage = adris.altoclef.util.helpers.StorageHelper.getGarbageSlot(mod);
        if (garbage.isPresent()) {
            mod.getSlotHandler().clickSlot(garbage.get(), 0, net.minecraft.screen.slot.SlotActionType.PICKUP);
            mod.getSlotHandler().clickSlot(adris.altoclef.util.slots.Slot.UNDEFINED, 0, net.minecraft.screen.slot.SlotActionType.PICKUP);
        }
    }

    public void reset() {
        stuckCheck.reset();
        shimmyTask = null;
        shimmyCount = 0;
    }

    public int shimmyCount() {
        return shimmyCount;
    }

    /**
     * @return {@code true} if this tick was used to get out of a nether portal (caller returns {@code null})
     */
    public boolean handleNetherPortal(AltoClef mod) {
        boolean pathing = mod.getClientBaritone().getPathingBehavior().isPathing();
        if (WorldHelper.isInNetherPortal() && !pathing) {
            mod.getInputControls().hold(Input.SNEAK);
            mod.getInputControls().hold(Input.MOVE_FORWARD);
            return true;
        }
        if (pathing) {
            mod.getInputControls().release(Input.SNEAK);
            mod.getInputControls().release(Input.MOVE_BACK);
            mod.getInputControls().release(Input.MOVE_FORWARD);
        }
        return false;
    }

    /**
     * @return a task that gets the bot unstuck, or {@code null} if it is not stuck
     */
    public Task tick(AltoClef mod) {
        if (mod.getClientBaritone().getPathingBehavior().isPathing()) {
            stuckCheck.reset();
        }
        if (shimmyTask != null && shimmyTask.isActive() && !shimmyTask.isFinished() && stuckInBlock(mod) != null) {
            stuckCheck.reset();
            mod.getClientBaritone().getCustomGoalProcess().onLostControl();
            mod.getClientBaritone().getExploreProcess().onLostControl();
            return shimmyTask;
        }
        if (!stuckCheck.check(mod)) {
            for (Entity entity : mod.getEntityTracker().getCloseEntities()) {
                if (entity instanceof MobEntity && entity.getPos().isInRange(mod.getPlayer().getPos(), 1)) {
                    return new KillEntitiesTask(entity.getClass());
                }
            }
            if (stuckInBlock(mod) != null) {
                shimmyCount++;
                shimmyTask = new SafeRandomShimmyTask();
                return shimmyTask;
            }
            stuckCheck.reset();
        }
        return null;
    }

    private static boolean isAnnoying(AltoClef mod, BlockPos pos) {
        Block block = mod.getWorld().getBlockState(pos).getBlock();
        for (Block annoying : ANNOYING_BLOCKS) {
            if (block == annoying) return true;
        }
        // Before: these checks sat inside the loop and returned after the first block (only vines were tested).
        return block instanceof DoorBlock || block instanceof FenceBlock || block instanceof FenceGateBlock
                || block instanceof FlowerBlock;
    }

    // This happens all the time in mineshafts and swamps/jungles
    private static BlockPos stuckInBlock(AltoClef mod) {
        BlockPos p = mod.getPlayer().getBlockPos();
        if (isAnnoying(mod, p)) return p;
        if (isAnnoying(mod, p.up())) return p.up();
        for (BlockPos check : sides(p)) {
            if (isAnnoying(mod, check)) return check;
        }
        for (BlockPos check : sides(p.up())) {
            if (isAnnoying(mod, check)) return check;
        }
        return null;
    }

    private static BlockPos[] sides(BlockPos pos) {
        return new BlockPos[]{
                pos.add(1, 0, 0), pos.add(-1, 0, 0), pos.add(0, 0, 1), pos.add(0, 0, -1),
                pos.add(1, 0, -1), pos.add(1, 0, 1), pos.add(-1, 0, -1), pos.add(-1, 0, 1)
        };
    }
}
