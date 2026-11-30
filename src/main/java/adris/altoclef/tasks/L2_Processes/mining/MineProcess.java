package adris.altoclef.tasks.L2_Processes.mining;

import adris.altoclef.AltoClef;
import adris.altoclef.BotBehaviour;
import adris.altoclef.Debug;
import adris.altoclef.mining.MineTargets;
import adris.altoclef.multiversion.ToolMaterialVer;
import adris.altoclef.multiversion.blockpos.BlockPosVer;
import adris.altoclef.multiversion.versionedfields.Blocks;
import adris.altoclef.tasks.L1_Actions.AbstractDoToClosestObjectTask;
import adris.altoclef.tasks.L1_Actions.construction.DestroyBlockTask;
import adris.altoclef.tasks.L1_Actions.movement.PickupDroppedItemTask;
import adris.altoclef.tasks.L1_Actions.slot.EnsureFreeCursorSlotTask;
import adris.altoclef.tasksystem.Task;
import adris.altoclef.tasksystem.layers.Layer;
import adris.altoclef.tasksystem.layers.TaskLayer;
import adris.altoclef.tasksystem.requirements.Requirements;
import adris.altoclef.util.Dimension;
import adris.altoclef.util.DropOrMine;
import adris.altoclef.util.ItemTarget;
import adris.altoclef.util.MiningRequirement;
import adris.altoclef.util.helpers.StorageHelper;
import adris.altoclef.util.helpers.WorldHelper;
import adris.altoclef.util.progresscheck.MovementProgressChecker;
import adris.altoclef.util.slots.CursorSlot;
import adris.altoclef.util.slots.PlayerSlot;
import adris.altoclef.util.time.TimerGame;
import net.minecraft.block.Block;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.ItemEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.item.MiningToolItem;
import net.minecraft.util.Pair;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Optional;
import java.util.Set;

/**
 * Gets an exact amount of something from blocks: which block, the whole vein, picking up (docs/procurement.md). The pickaxe and the
 * dimension are required, it gets nothing itself.
 */
@TaskLayer(Layer.L2)
public class MineProcess extends AbstractDoToClosestObjectTask<Object> {

    private final Block[] _blocks;
    private final ItemTarget[] _targets;
    private final Set<BlockPos> blacklist = new HashSet<>();
    private final MovementProgressChecker progressChecker = new MovementProgressChecker();
    private final Task _pickupTask;
    private final MineTargets mineTargets;
    private final MiningRequirement requirement;
    /** Null if it may be anywhere. */
    private final Dimension dimension;
    private final TimerGame cursorStackTimer = new TimerGame(3);
    private BlockPos miningPos;

    /**
     * @param targets     how many there should be in the inventory
     * @param dimension   where to look if no such block is known here, null: where the bot is
     */
    public MineProcess(Block[] blocks, ItemTarget[] targets, MiningRequirement requirement, Dimension dimension) {
        _blocks = blocks;
        mineTargets = new MineTargets(blocks);
        _targets = targets;
        this.requirement = requirement;
        this.dimension = dimension;
        _pickupTask = new PickupDroppedItemTask(_targets, true);
    }

    @Override
    protected void requirements(Requirements requirements) {
        requirements.tool(requirement);
        if (dimension != null && !AltoClef.getInstance().getBlockScanner().anyFound(_blocks)) requirements.dimension(dimension);
    }

    @Override
    public boolean isFinished() {
        return StorageHelper.itemTargetsMetInventoryNoCursor(_targets);
    }

    @Override
    protected Vec3d getPos(AltoClef mod, Object obj) {
        if (obj instanceof BlockPos b) {
            return WorldHelper.toVec3d(b);
        }
        if (obj instanceof ItemEntity item) {
            return item.getPos();
        }
        throw new UnsupportedOperationException("Shouldn't try to get the position of object " + obj + " of type " + (obj != null ? obj.getClass().toString() : "(null object)"));
    }

    @Override
    protected Optional<Object> getClosestTo(AltoClef mod, Vec3d pos) {
        Pair<Double, Optional<BlockPos>> closestBlock = getClosestBlock(mod,pos,  _blocks);
        if (mod.getModSettings().shouldChooseBlockByTime()) {
            Optional<BlockPos> soonest = mineTargets.choose(mod, pos, closestBlock.getRight());
            closestBlock = new Pair<>(soonest.map(p -> BlockPosVer.getSquaredDistance(p, pos)).orElse(Double.POSITIVE_INFINITY), soonest);
        }
        Pair<Double, Optional<ItemEntity>> closestDrop = getClosestItemDrop(mod,pos,  _targets);

        double blockSq = closestBlock.getLeft();
        double dropSq = closestDrop.getLeft();

        // We can't mine right now.
        if (mod.getExtraBaritoneSettings().isInteractionPaused()) {
            return closestDrop.getRight().map(Object.class::cast);
        }

        // dropSq has +10 from getClosestItemDrop (kept for other callers); use real distances here.
        double dropDistance = closestDrop.getRight().map(drop -> Math.sqrt(drop.squaredDistanceTo(pos))).orElse(Double.POSITIVE_INFINITY);
        double blockDistance = Math.sqrt(blockSq);
        int dropsNearby = dropsNearby(mod, pos);
        boolean mineFirst = mod.getModSettings().shouldChooseBlockByTime()
                && DropOrMine.mineFirst(mineTargets.isMineableFromHere(), dropsNearby, stillNeeded(mod));
        if (!mineFirst && DropOrMine.preferDrop(dropDistance, blockDistance, dropsNearby, stillNeeded(mod))) {
            return closestDrop.getRight().map(Object.class::cast);
        } else {
            return closestBlock.getRight().map(Object.class::cast);
        }
    }

    /**
     * Matching, reachable items lying within {@link adris.altoclef.util.DropOrMine#ENOUGH_ON_GROUND_RANGE}.
     */
    private int dropsNearby(AltoClef mod, Vec3d pos) {
        double rangeSq = DropOrMine.ENOUGH_ON_GROUND_RANGE * DropOrMine.ENOUGH_ON_GROUND_RANGE;
        int count = 0;
        for (ItemEntity drop : mod.getEntityTracker().getDroppedItems()) {
            if (!isValid(mod, drop) || !mod.getEntityTracker().isEntityReachable(drop)) continue;
            if (drop.squaredDistanceTo(pos) > rangeSq) continue;
            count += drop.getStack().getCount();
        }
        return count;
    }

    private int stillNeeded(AltoClef mod) {
        int needed = 0;
        if (_targets == null) return 0;
        for (ItemTarget target : _targets) {
            needed += Math.max(0, target.getTargetCount() - mod.getItemStorage().getItemCount(target));
        }
        return needed;
    }

    public static Pair<Double, Optional<ItemEntity>> getClosestItemDrop(AltoClef mod,Vec3d pos, ItemTarget... items) {
        Optional<ItemEntity> closestDrop = Optional.empty();
        if (mod.getEntityTracker().itemDropped(items)) {
            closestDrop = mod.getEntityTracker().getClosestItemDrop(pos, items);
        }

        return new Pair<>(
                // + 5 to make the bot stop mining a bit less
                closestDrop.map(itemEntity -> itemEntity.squaredDistanceTo(pos) + 10).orElse(Double.POSITIVE_INFINITY),
                closestDrop
        );
    }

    public static Pair<Double,Optional<BlockPos> > getClosestBlock(AltoClef mod,Vec3d pos ,Block... blocks) {
        Optional<BlockPos> closestBlock = mod.getBlockScanner().getNearestBlock(pos, check -> {

            if (mod.getBlockScanner().isUnreachable(check)) return false;
            return WorldHelper.canBreak(check);
        }, blocks);

        return new Pair<>(
                closestBlock.map(blockPos -> BlockPosVer.getSquaredDistance(blockPos, pos)).orElse(Double.POSITIVE_INFINITY),
                closestBlock
        );
    }

    @Override
    protected Vec3d getOriginPos(AltoClef mod) {
        return mod.getPlayer().getPos();
    }

    @Override
    protected Task onTick() {
        AltoClef mod = AltoClef.getInstance();

        if (StorageHelper.itemTargetsMetInventory(_targets) && !isFinished()) {
            setDebugState("Moving from cursor");
            return new EnsureFreeCursorSlotTask();
        }
        if (isMining()) makeSureToolIsEquipped(mod);
        if (mod.getClientBaritone().getPathingBehavior().isPathing()) {
            progressChecker.reset();
        }
        if (miningPos != null && !progressChecker.check(mod)) {
            mod.getClientBaritone().getPathingBehavior().forceCancel();
            Debug.logMessage("Failed to mine block. Suggesting it may be unreachable.");
            mod.getBlockScanner().requestBlockUnreachable(miningPos, 2);
            blacklist.add(miningPos);
            blacklistSameStructure(mod, miningPos);
            miningPos = null;
            progressChecker.reset();
        }
        return super.onTick();
    }

    /**
     * The bot could not reach {@code failed}: the same kind of block right above and beside it (the rest of a tree
     * trunk, a pillar) is just as unreachable from here. Before, only the one block was blacklisted and the next
     * one up the same trunk was tried, 12 s each (2026-11-28: 2 minutes standing under one tree, y 72 → 77).
     * These count as unreachable at once; the blacklist resets an entry when the bot later gets closer to it.
     */
    private void blacklistSameStructure(AltoClef mod, BlockPos failed) {
        Block failedBlock = mod.getWorld().getBlockState(failed).getBlock();
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                for (int dy = -2; dy <= 12; dy++) {
                    BlockPos p = failed.add(dx, dy, dz);
                    if (p.equals(failed)) continue;
                    Block b = mod.getWorld().getBlockState(p).getBlock();
                    if (b == failedBlock || java.util.Arrays.asList(_blocks).contains(b)) {
                        mod.getBlockScanner().requestBlockUnreachable(p, 0);
                    }
                }
            }
        }
    }

    @Override
    protected Task getGoalTask(Object obj) {
        if (obj instanceof BlockPos newPos) {
            if (miningPos == null || !miningPos.equals(newPos)) {
                progressChecker.reset();
            }
            miningPos = newPos;
            return new DestroyBlockTask(miningPos);
        }
        if (obj instanceof ItemEntity) {
            miningPos = null;
            return _pickupTask;
        }
        throw new UnsupportedOperationException("Shouldn't try to get the goal from object " + obj + " of type " + (obj != null ? obj.getClass().toString() : "(null object)"));
    }

    @Override
    protected boolean isValid(AltoClef mod, Object obj) {
        if (obj instanceof BlockPos b) {
            return mod.getBlockScanner().isBlockAtPosition(b, _blocks) && WorldHelper.canBreak(b);
        }
        if (obj instanceof ItemEntity drop) {
            Item item = drop.getStack().getItem();
            if (_targets != null) {
                for (ItemTarget target : _targets) {
                    if (target.matches(item)) return true;
                }
            }
            return false;
        }
        return false;
    }

    @Override
    protected void onStart() {
        BotBehaviour behaviour = AltoClef.getInstance().getBehaviour();
        behaviour.push();
        // We're mining, so don't throw away pickaxes.
        behaviour.addProtectedItems(Items.WOODEN_PICKAXE, Items.STONE_PICKAXE, Items.IRON_PICKAXE, Items.DIAMOND_PICKAXE, Items.NETHERITE_PICKAXE);
        behaviour.addProtectedItems(ItemTarget.getMatches(_targets));
        // It is what the clusters grow on.
        if (Arrays.asList(_blocks).contains(Blocks.AMETHYST_CLUSTER)) {
            behaviour.avoidBlockBreaking(pos -> AltoClef.getInstance().getWorld().getBlockState(pos).getBlock() == Blocks.BUDDING_AMETHYST);
        }
        progressChecker.reset();
        resetSearch();
        miningPos = null;
    }

    @Override
    protected void onStop(Task interruptTask) {
        AltoClef.getInstance().getBehaviour().pop();
    }

    @Override
    protected boolean isEqual(Task other) {
        if (other instanceof MineProcess task) {
            return Arrays.equals(task._blocks, _blocks) && Arrays.equals(task._targets, _targets) && task.requirement == requirement && task.dimension == dimension;
        }
        return false;
    }

    @Override
    protected String toDebugString() {
        return "Mine " + Arrays.toString(_targets);
    }

    public boolean isMining() {
        return miningPos != null;
    }

    public BlockPos miningPos() {
        return miningPos;
    }

    private void makeSureToolIsEquipped(AltoClef mod) {
        if (cursorStackTimer.elapsed() && !mod.getBotState().needsToEat()) {
            assert MinecraftClient.getInstance().player != null;
            ItemStack cursorStack = StorageHelper.getItemStackInCursorSlot();
            if (cursorStack != null && !cursorStack.isEmpty()) {
                // We have something in our cursor stack
                Item item = cursorStack.getItem();
                if (item.getDefaultStack().isSuitableFor(mod.getWorld().getBlockState(miningPos))) {
                    // Our cursor stack would help us mine our current block
                    Item currentlyEquipped = StorageHelper.getItemStackInSlot(PlayerSlot.getEquipSlot()).getItem();
                    if (item instanceof MiningToolItem) {
                        if (currentlyEquipped instanceof MiningToolItem currentPick) {
                            MiningToolItem swapPick = (MiningToolItem) item;
                            if (ToolMaterialVer.getMiningLevel(swapPick) > ToolMaterialVer.getMiningLevel(currentPick)) {
                                // We can equip a better pickaxe.
                                mod.getSlotHandler().forceEquipSlot(CursorSlot.SLOT);
                            }
                        } else {
                            // We're not equipped with a pickaxe...
                            mod.getSlotHandler().forceEquipSlot(CursorSlot.SLOT);
                        }
                    }
                }
            }
            cursorStackTimer.reset();
        }
    }
}
