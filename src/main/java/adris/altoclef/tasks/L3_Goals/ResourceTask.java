package adris.altoclef.tasks.L3_Goals;

import adris.altoclef.AltoClef;
import adris.altoclef.BotBehaviour;
import adris.altoclef.multiversion.blockpos.BlockPosVer;
import adris.altoclef.tasks.L2_Processes.container.PickupFromContainerTask;
import adris.altoclef.tasks.L3_Goals.dimension.DefaultGoToDimensionTask;
import adris.altoclef.tasks.L1_Actions.movement.PickupDroppedItemTask;
import adris.altoclef.tasks.L3_Goals.resources.MineAndCollectTask;
import adris.altoclef.tasks.L1_Actions.slot.EnsureFreePlayerCraftingGridTask;
import adris.altoclef.tasks.L1_Actions.slot.MoveInaccessibleItemToInventoryTask;
import adris.altoclef.tasksystem.ITaskCanForce;
import adris.altoclef.tasksystem.ITaskUsesCraftingGrid;
import adris.altoclef.tasksystem.Task;
import adris.altoclef.trackers.storage.ContainerCache;
import adris.altoclef.util.Dimension;
import adris.altoclef.util.ItemTarget;
import adris.altoclef.util.MiningRequirement;
import adris.altoclef.util.helpers.ItemHelper;
import adris.altoclef.util.helpers.StlHelper;
import adris.altoclef.util.helpers.StorageHelper;
import adris.altoclef.util.helpers.WorldHelper;
import adris.altoclef.util.slots.PlayerSlot;
import adris.altoclef.util.slots.Slot;
import adris.altoclef.tasksystem.layers.Layer;
import adris.altoclef.tasksystem.layers.TaskLayer;
import net.minecraft.block.Block;
import net.minecraft.entity.ItemEntity;
import net.minecraft.item.Item;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.util.math.BlockPos;
import org.apache.commons.lang3.ArrayUtils;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

/**
 * The parent for all "collect an item" tasks.
 * <p>
 * If the target item is on the ground or in a chest, will grab from those sources first.
 */
@TaskLayer(Layer.L3)
public abstract class ResourceTask extends Task implements ITaskCanForce {

    protected final ItemTarget[] itemTargets;

    private final PickupDroppedItemTask pickupTask;
    private final EnsureFreePlayerCraftingGridTask ensureFreeCraftingGridTask = new EnsureFreePlayerCraftingGridTask();
    private ContainerCache currentContainer;
    // Extra resource parameters
    private Block[] mineIfPresent = null;
    private boolean forceDimension = false;
    private boolean allowContainers = false;
    private Dimension targetDimension;
    private BlockPos mineLastClosest = null;

    public ResourceTask(ItemTarget[] itemTargets) {
        this.itemTargets = itemTargets;
        pickupTask = new PickupDroppedItemTask(this.itemTargets, true);
    }

    public ResourceTask(ItemTarget target) {
        this(new ItemTarget[]{target});
    }

    public ResourceTask(Item item, int targetCount) {
        this(new ItemTarget(item, targetCount));
    }

    @Override
    public boolean isFinished() {
        return StorageHelper.itemTargetsMetInventoryNoCursor(itemTargets);
    }

    @Override
    public boolean shouldForce(Task interruptingCandidate) {
        // We have an important item target in our cursor.
        return StorageHelper.itemTargetsMetInventory(itemTargets) && !isFinished()
                // This _should_ be redundant, but it'll be a guard just to make 100% sure.
                && Arrays.stream(itemTargets).anyMatch(target -> target.matches(StorageHelper.getItemStackInCursorSlot().getItem()));
    }

    @Override
    protected void onStart() {
        BotBehaviour botBehaviour = AltoClef.getInstance().getBehaviour();

        botBehaviour.push();
        //removeThrowawayItems(_itemTargets);
        botBehaviour.addProtectedItems(ItemTarget.getMatches(itemTargets));

        strategies().start();
        lastStrategyTask = null;
        onResourceStart(AltoClef.getInstance());
    }

    @Override
    protected Task onTick() {
        AltoClef mod = AltoClef.getInstance();

        // If we have an item in an INACCESSIBLE inventory slot
        if (!(thisOrChildSatisfies(task -> task instanceof ITaskUsesCraftingGrid)) || ensureFreeCraftingGridTask.isActive()) {
            for (ItemTarget target : itemTargets) {
                if (StorageHelper.isItemInaccessibleToContainer(mod, target)) {
                    setDebugState("Moving from SPECIAL inventory slot");
                    return new MoveInaccessibleItemToInventoryTask(target);
                }
            }
        }
        // We have enough items COUNTING the cursor slot, we just need to move an item from our cursor.
        if (StorageHelper.itemTargetsMetInventory(itemTargets) && Arrays.stream(itemTargets).anyMatch(target -> target.matches(StorageHelper.getItemStackInCursorSlot().getItem()))) {
            setDebugState("Moving from cursor");
            Optional<Slot> moveTo = mod.getItemStorage().getSlotThatCanFitInPlayerInventory(StorageHelper.getItemStackInCursorSlot(), false);
            if (moveTo.isPresent()) {
                mod.getSlotHandler().clickSlot(moveTo.get(), 0, SlotActionType.PICKUP);
                return null;
            }
            if (ItemHelper.canThrowAwayStack(mod, StorageHelper.getItemStackInCursorSlot())) {
                mod.getSlotHandler().clickSlot(Slot.UNDEFINED, 0, SlotActionType.PICKUP);
                return null;
            }
            Optional<Slot> garbage = StorageHelper.getGarbageSlot(mod);
            // Try throwing away cursor slot if it's garbage
            if (garbage.isPresent()) {
                mod.getSlotHandler().clickSlot(garbage.get(), 0, SlotActionType.PICKUP);
                return null;
            }
            // No room and nothing to throw out: keep the item we just collected in the cursor
            // (before, the target itself was thrown away here).
            return null;
        }

        // Picking up the pickaxe we need first: keep that pickup running (housekeeping, not a strategy choice).
        if (!shouldAvoidPickingUp(mod) && mod.getEntityTracker().itemDropped(itemTargets)
                && PickupDroppedItemTask.isIsGettingPickaxeFirst(mod) && pickupTask.isCollectingPickaxeForThis()) {
            setDebugState("Picking up (pickaxe first!)");
            return pickupTask;
        }

        Task child = strategies().tick(mod, lastStrategyTask);
        lastStrategyTask = child;
        return child;
    }

    // ------------------------------------------------------------------ default strategies (docs/task-architecture.md 2.4)
    //
    // Before: a fixed cascade "pick up (in range) → container (in range) → mine if present → onResourceTick". Now the
    // first three are scored by distance against the subclass's own way ("own" = onResourceTick), with the runner's
    // hysteresis instead of "keep the pickup task while it runs".

    private static final double PICKUP_WEIGHT = 1.0, PICKUP_HALF = 48;
    private static final double CONTAINER_WEIGHT = 0.8, CONTAINER_HALF = 32;
    private static final double MINE_WEIGHT = 0.6, MINE_HALF = 32;
    private static final double OWN_WEIGHT = 0.35;

    private adris.altoclef.tasksystem.strategy.StrategyRunner strategyRunner;
    private Task lastStrategyTask;

    private adris.altoclef.tasksystem.strategy.StrategyRunner strategies() {
        if (strategyRunner == null) {
            strategyRunner = new adris.altoclef.tasksystem.strategy.StrategyRunner(this, List.of(
                    new ResourceStrategy("pickup", this::evaluatePickup, m -> {
                        setDebugState("Picking up");
                        return pickupTask;
                    }),
                    new ResourceStrategy("container", this::evaluateContainer, m -> {
                        setDebugState("Picking up from container");
                        return new PickupFromContainerTask(currentContainer.getBlockPos(), itemTargets);
                    }),
                    new ResourceStrategy("mine", this::evaluateMine,
                            m -> new MineAndCollectTask(itemTargets, mineIfPresent, MiningRequirement.HAND)),
                    new ResourceStrategy("own", m -> Optional.of(adris.altoclef.tasksystem.selection.Score.of(OWN_WEIGHT, 1, 1)),
                            this::ownTask)));
        }
        return strategyRunner;
    }

    private record ResourceStrategy(String id,
                                    java.util.function.Function<AltoClef, Optional<adris.altoclef.tasksystem.selection.Score>> eval,
                                    java.util.function.Function<AltoClef, Task> make)
            implements adris.altoclef.tasksystem.strategy.Strategy {
        @Override
        public Optional<adris.altoclef.tasksystem.selection.Score> evaluate(AltoClef mod) {
            return eval.apply(mod);
        }

        @Override
        public Task task(AltoClef mod) {
            return make.apply(mod);
        }
    }

    private Optional<adris.altoclef.tasksystem.selection.Score> evaluatePickup(AltoClef mod) {
        if (shouldAvoidPickingUp(mod) || !mod.getEntityTracker().itemDropped(itemTargets)) return Optional.empty();
        Optional<ItemEntity> closest = mod.getEntityTracker().getClosestItemDrop(mod.getPlayer().getPos(), itemTargets);
        if (closest.isEmpty()) return Optional.empty();
        double distance = closest.get().distanceTo(mod.getPlayer());
        // Getting a pickaxe first (can't go far underground): only items close by.
        if (PickupDroppedItemTask.isIsGettingPickaxeFirst(mod) && distance > 10) return Optional.empty();
        double range = getPickupRange(mod);
        boolean running = pickupTask.isActive() && !pickupTask.isFinished();
        if (range >= 0 && distance > range && !running) return Optional.empty();
        return Optional.of(adris.altoclef.tasksystem.selection.Score.of(PICKUP_WEIGHT, 1,
                adris.altoclef.tasksystem.selection.Score.proximity(distance, PICKUP_HALF)));
    }

    private Optional<adris.altoclef.tasksystem.selection.Score> evaluateContainer(AltoClef mod) {
        if (!allowContainers) return Optional.empty();
        if (currentContainer == null) {
            List<ContainerCache> containersWithItem = mod.getItemStorage().getContainersWithItem(Arrays.stream(itemTargets).reduce(new Item[0], (items, target) -> ArrayUtils.addAll(items, target.getMatches()), ArrayUtils::addAll));
            if (!containersWithItem.isEmpty()) {
                ContainerCache closest = containersWithItem.stream().min(StlHelper.compareValues(container -> BlockPosVer.getSquaredDistance(container.getBlockPos(), mod.getPlayer().getPos()))).get();
                if (closest.getBlockPos().isWithinDistance(mod.getPlayer().getPos(), mod.getModSettings().getResourceChestLocateRange())) {
                    currentContainer = closest;
                }
            }
        }
        if (currentContainer == null) return Optional.empty();
        Optional<ContainerCache> container = mod.getItemStorage().getContainerAtPosition(currentContainer.getBlockPos());
        if (container.isEmpty() || Arrays.stream(itemTargets).noneMatch(target -> container.get().hasItem(target.getMatches()))) {
            currentContainer = null;
            return Optional.empty();
        }
        double distance = Math.sqrt(BlockPosVer.getSquaredDistance(currentContainer.getBlockPos(), mod.getPlayer().getPos()));
        return Optional.of(adris.altoclef.tasksystem.selection.Score.of(CONTAINER_WEIGHT, 1,
                adris.altoclef.tasksystem.selection.Score.proximity(distance, CONTAINER_HALF)));
    }

    private Optional<adris.altoclef.tasksystem.selection.Score> evaluateMine(AltoClef mod) {
        if (mineIfPresent == null) return Optional.empty();
        ArrayList<Block> satisfiedReqs = new ArrayList<>(Arrays.asList(mineIfPresent));
        satisfiedReqs.removeIf(block -> !StorageHelper.miningRequirementMet(MiningRequirement.getMinimumRequirementForBlock(block)));
        if (satisfiedReqs.isEmpty() || !mod.getBlockScanner().anyFound(satisfiedReqs.toArray(Block[]::new))) return Optional.empty();
        Optional<BlockPos> closest = mod.getBlockScanner().getNearestBlock(mineIfPresent);
        if (closest.isPresent() && closest.get().isWithinDistance(mod.getPlayer().getPos(), mod.getModSettings().getResourceMineRange())) {
            mineLastClosest = closest.get();
        }
        if (mineLastClosest == null || !mineLastClosest.isWithinDistance(mod.getPlayer().getPos(), mod.getModSettings().getResourceMineRange() * 1.5 + 20)) {
            return Optional.empty();
        }
        double distance = Math.sqrt(BlockPosVer.getSquaredDistance(mineLastClosest, mod.getPlayer().getPos()));
        return Optional.of(adris.altoclef.tasksystem.selection.Score.of(MINE_WEIGHT, 1,
                adris.altoclef.tasksystem.selection.Score.proximity(distance, MINE_HALF)));
    }

    private Task ownTask(AltoClef mod) {
        // Make sure that items don't get stuck in the player crafting grid. May be an issue if a future task isn't a resource task.
        if (StorageHelper.isPlayerInventoryOpen()) {
            if (!(thisOrChildSatisfies(task -> task instanceof ITaskUsesCraftingGrid)) || ensureFreeCraftingGridTask.isActive()) {
                for (Slot slot : PlayerSlot.CRAFT_INPUT_SLOTS) {
                    if (!StorageHelper.getItemStackInSlot(slot).isEmpty()) {
                        return ensureFreeCraftingGridTask;
                    }
                }
            }
        }
        return onResourceTick(mod);
    }


    protected double getPickupRange(AltoClef mod) {
        return mod.getModSettings().getResourcePickupRange();
    }

    @Override
    protected void onStop(Task interruptTask) {
        AltoClef.getInstance().getBehaviour().pop();
        onResourceStop(AltoClef.getInstance(), interruptTask);
    }

    @Override
    protected boolean isEqual(Task other) {
        // Same target items
        if (other instanceof ResourceTask t) {
            if (!isEqualResource(t)) return false;
            return Arrays.equals(t.itemTargets, itemTargets);
        }
        return false;
    }

    @Override
    protected String toDebugString() {
        StringBuilder result = new StringBuilder();
        result.append(toDebugStringName()).append(": [");
        int c = 0;
        if (itemTargets != null) {
            for (ItemTarget target : itemTargets) {
                result.append(target != null ? target.toString() : "(null)");
                if (++c != itemTargets.length) {
                    result.append(", ");
                }
            }
        }
        result.append("]");
        return result.toString();
    }

    protected boolean isInWrongDimension(AltoClef mod) {
        if (forceDimension) {
            return WorldHelper.getCurrentDimension() != targetDimension;
        }
        return false;
    }

    protected Task getToCorrectDimensionTask(AltoClef mod) {
        return new DefaultGoToDimensionTask(targetDimension);
    }

    public ResourceTask mineIfPresent(Block[] toMine) {
        mineIfPresent = toMine;
        return this;
    }

    public ResourceTask forceDimension(Dimension dimension) {
        forceDimension = true;
        targetDimension = dimension;
        return this;
    }

    public void setAllowContainers(boolean value) {
        this.allowContainers = value;
    }

    public boolean getAllowContainers() {
        return allowContainers;
    }

    protected abstract boolean shouldAvoidPickingUp(AltoClef mod);

    protected abstract void onResourceStart(AltoClef mod);

    protected abstract Task onResourceTick(AltoClef mod);

    protected abstract void onResourceStop(AltoClef mod, Task interruptTask);

    protected abstract boolean isEqualResource(ResourceTask other);

    protected abstract String toDebugStringName();

    public ItemTarget[] getItemTargets() {
        return itemTargets;
    }
}
