package adris.altoclef.tasks.L2_Processes.container;

import adris.altoclef.AltoClef;
import adris.altoclef.combat.DefenseConfig;
import adris.altoclef.combat.SpawnerZones;
import adris.altoclef.TaskCatalogue;
import adris.altoclef.planning.StationCosts;
import adris.altoclef.tasks.L1_Actions.DoToClosestBlockTask;
import adris.altoclef.tasks.L0_Primitives.InteractWithBlockTask;
import adris.altoclef.tasks.L1_Actions.construction.PlaceBlockNearbyTask;
import adris.altoclef.tasks.L1_Actions.slot.EnsureFreeInventorySlotTask;
import adris.altoclef.tasks.L1_Actions.movement.RunAwayFromPositionTask;
import adris.altoclef.tasksystem.Task;
import adris.altoclef.util.ItemTarget;
import adris.altoclef.util.helpers.BaritoneHelper;
import adris.altoclef.util.helpers.ItemHelper;
import adris.altoclef.util.helpers.StorageHelper;
import adris.altoclef.util.helpers.WorldHelper;
import adris.altoclef.util.slots.Slot;
import adris.altoclef.util.time.TimerGame;
import adris.altoclef.tasksystem.layers.Layer;
import adris.altoclef.tasksystem.layers.TaskLayer;
import net.minecraft.block.Block;
import net.minecraft.block.Blocks;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

import java.util.Arrays;
import java.util.Optional;


/**
 * Interacts with a container, obtaining and placing one if none were found nearby.
 */
@TaskLayer(Layer.L2)
public abstract class DoStuffInContainerTask extends Task {

    private final ItemTarget containerTarget;
    private final Block[] containerBlocks;

    private final PlaceBlockNearbyTask placeTask;
    // If we decided on placing, force place for at least 1 second
    // (originally 10)
    private final TimerGame placeForceTimer = new TimerGame(1);
    private final TimerGame leaveSpawnerTimer = new TimerGame(30);

    // If we just placed something, stop placing and try going to the nearest container.
    private final TimerGame justPlacedTimer = new TimerGame(3);
    private BlockPos cachedContainerPosition = null;
    /** Decided to walk to a placed one (true) or to make one (false), null: not decided. */
    private Boolean walking;
    private Task openTableTask;

    public DoStuffInContainerTask(Block[] containerBlocks, ItemTarget containerTarget) {
        this.containerBlocks = containerBlocks;
        this.containerTarget = containerTarget;

        placeTask = new PlaceBlockNearbyTask(this.containerBlocks);
    }

    public DoStuffInContainerTask(Block containerBlock, ItemTarget containerTarget) {
        this(new Block[]{containerBlock}, containerTarget);
    }

    @Override
    protected void onStart() {
        AltoClef mod = AltoClef.getInstance();
        mod.getBehaviour().push();
        leaveSpawnerTimer.reset();
        if (openTableTask == null) {
            openTableTask = new DoToClosestBlockTask(InteractWithBlockTask::new, containerBlocks);
        }

        // Protect container since we might place it.
        mod.getBehaviour().addProtectedItems(ItemHelper.blocksToItems(containerBlocks));
    }

    @Override
    protected Task onTick() {
        AltoClef mod = AltoClef.getInstance();
        if (isContainerOpen(mod)) {
            walking = null;
            return containerSubTask(mod);
        }

        // infinity if such a container does not exist.
        double costToWalk = Double.POSITIVE_INFINITY;

        Optional<BlockPos> nearest;

        Vec3d currentPos = mod.getPlayer().getPos();
        BlockPos override = overrideContainerPosition(mod);

        if (override != null && mod.getBlockScanner().isBlockAtPosition(override, containerBlocks)) {
            // We have an override so go there instead.
            nearest = Optional.of(override);
        } else {
            // Track nearest container
            nearest = mod.getBlockScanner().getNearestBlock(currentPos, blockPos -> WorldHelper.canReach(blockPos), containerBlocks);
        }
        if (nearest.isEmpty()) {
            // If all else fails, try using our placed task
            nearest = Optional.ofNullable(placeTask.getPlaced());
            if (nearest.isPresent() && !mod.getBlockScanner().isBlockAtPosition(nearest.get(), containerBlocks)) {
                nearest = Optional.empty();
            }
        }
        if (nearest.isPresent()) {
            costToWalk = walkCost(currentPos, WorldHelper.toVec3d(nearest.get()));
        }

        // If we're placing, keep on placing - unless a reachable container is cheaper to walk to.
        // (Before, this was checked first: once placing had started, an existing container was never considered,
        // e.g. stuck in water trying to place while a crafting table stood on land.)
        walking = StationCosts.preferWalking(walking, costToWalk, getCostToMakeNew(mod));
        boolean existingIsCheaper = nearest.isPresent() && walking;
        if (!existingIsCheaper && mod.getItemStorage().hasItem(ItemHelper.blocksToItems(containerBlocks))
                && placeTask.isActive() && !placeTask.isFinished()) {
            setDebugState("Placing container");
            return placeTask;
        }

        // Make a new container if going to the container is a pretty bad cost.
        // Also keep on making the container if we're stuck in some
        if (!walking) {
            placeForceTimer.reset();
        }
        if (nearest.isEmpty() || (!placeForceTimer.elapsed() && justPlacedTimer.elapsed())) {
            // It's cheaper to make a new one, or our only option.

            // We're no longer going to our previous container.
            cachedContainerPosition = null;

            // Get if we don't have...
            if (!mod.getItemStorage().hasItem(containerTarget)) {
                setDebugState("Getting container item");
                return getContainerItem();
            }

            Optional<BlockPos> spawner = isSmelter() ? SpawnerZones.current(mod) : Optional.empty();
            if (spawner.isEmpty()) {
                leaveSpawnerTimer.reset();
            } else if (!leaveSpawnerTimer.elapsed()) {
                // Smelting takes long, not next to a spawner. After a while place it anyway (can't get out?).
                setDebugState("Leaving the spawner before placing");
                return new RunAwayFromPositionTask(DefenseConfig.get().spawnerRange.get() + 6, spawner.get());
            }

            setDebugState("Placing container...");

            justPlacedTimer.reset();
            // Now place!
            return placeTask;
        }

        // This is insanely cursed.
        // TODO: Finish committing to optionals, this is ugly.
        cachedContainerPosition = nearest.get();

        // Walk to it and open it

        // Wait for food
        if (mod.getBotState().needsToEat()) {
            setDebugState("Waiting for eating...");
            return null;
        }
        setDebugState("Walking to container... " + nearest.get().toShortString());

        if (!StorageHelper.getItemStackInCursorSlot().isEmpty()) {
            Optional<Slot> toMoveTo = mod.getItemStorage().getSlotThatCanFitInPlayerInventory(StorageHelper.getItemStackInCursorSlot(), false);
            if (toMoveTo.isEmpty()) {
                return new EnsureFreeInventorySlotTask();
            }
            if (ItemHelper.canThrowAwayStack(mod, StorageHelper.getItemStackInCursorSlot())) {
                mod.getSlotHandler().clickSlot(Slot.UNDEFINED, 0, SlotActionType.PICKUP);
                return null;
            }
            mod.getSlotHandler().clickSlot(toMoveTo.get(), 0, SlotActionType.PICKUP);
            return null;
        }
        return openTableTask;
        //return new GetToBlockTask(nearest, true);
    }

    private boolean isSmelter() {
        return Arrays.stream(containerBlocks).anyMatch(block -> block == Blocks.FURNACE || block == Blocks.SMOKER || block == Blocks.BLAST_FURNACE);
    }

    public ItemTarget getContainerTarget() {
        return containerTarget;
    }

    /** Null: whoever uses this has seen to it that there is one. */
    protected Task getContainerItem() {
        return TaskCatalogue.getItemTask(containerTarget);
    }

    /** The one placed last, may not be known to the scanner yet. */
    protected BlockPos getPlaced() {
        return placeTask.getPlaced();
    }

    // Virtual
    protected BlockPos overrideContainerPosition(AltoClef mod) {
        return null;
    }

    protected BlockPos getTargetContainerPosition() {
        return cachedContainerPosition;
    }

    @Override
    protected void onStop(Task interruptTask) {
        AltoClef.getInstance().getBehaviour().pop();
    }

    @Override
    public boolean isEqual(Task other) {
        if (other instanceof DoStuffInContainerTask task) {
            if (!Arrays.equals(task.containerBlocks, containerBlocks)) return false;
            if (!task.containerTarget.equals(containerTarget)) return false;
            return isSubTaskEqual(task);
        }
        return false;
    }

    @Override
    public String toDebugString() {
        return "Doing stuff in " + containerTarget + " container";
    }

    protected abstract boolean isSubTaskEqual(DoStuffInContainerTask other);

    protected abstract boolean isContainerOpen(AltoClef mod);

    protected abstract Task containerSubTask(AltoClef mod);

    protected abstract double getCostToMakeNew(AltoClef mod);

    /** See {@link StationCosts}: like Baritone's estimate, but height (caves) costs more. */
    public static double walkCost(Vec3d from, Vec3d to) {
        return StationCosts.walk(BaritoneHelper.calculateGenericHeuristic(from, to), to.y - from.y);
    }

    /** Walking cost to the nearest such block, infinite if none is known. */
    public static double walkCost(AltoClef mod, Block block) {
        Vec3d from = mod.getPlayer().getPos();
        return mod.getBlockScanner().getNearestBlock(from, block)
                .map(pos -> walkCost(from, WorldHelper.toVec3d(pos))).orElse(Double.POSITIVE_INFINITY);
    }

    public static boolean hasWoodForTable(AltoClef mod) {
        return mod.getItemStorage().hasItem(ItemHelper.LOG) || mod.getItemStorage().getItemCount(ItemHelper.PLANKS) >= 4;
    }
}
