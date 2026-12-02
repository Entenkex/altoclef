package adris.altoclef.tasks.L2_Processes.mining;

import adris.altoclef.AltoClef;
import adris.altoclef.multiversion.blockpos.BlockPosVer;
import adris.altoclef.tasks.L0_Primitives.InteractWithBlockTask;
import adris.altoclef.tasks.L1_Actions.DoToClosestBlockTask;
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
import adris.altoclef.util.WantedDrops;
import adris.altoclef.util.helpers.StlHelper;
import adris.altoclef.util.helpers.StorageHelper;
import adris.altoclef.util.helpers.WorldHelper;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.CropBlock;
import net.minecraft.entity.ItemEntity;
import net.minecraft.item.Item;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Optional;
import java.util.Set;

/**
 * Gets an exact amount of a crop from fields, picks it up and plants it again (docs/procurement.md). The dimension is required, it gets
 * nothing itself.
 */
@TaskLayer(Layer.L2)
public class HarvestProcess extends Task {

    private final ItemTarget target;
    private final Block[] crops;
    private final Item[] seeds;
    /** Null if it may be anywhere. */
    private final Dimension dimension;
    private final WantedDrops drops;
    private final Task pickup;
    private final Task pickupSeed;
    /** What was harvested and may have to be planted again. */
    private final Set<BlockPos> emptyCropland = new HashSet<>();
    // To prevent infinite chunk-unload-reload loop bug
    private final Set<BlockPos> _wasFullyGrown = new HashSet<>();

    /**
     * @param target    how many there should be in the inventory
     * @param dimension where to look if no such crop is known here, null: where the bot is
     */
    public HarvestProcess(ItemTarget target, Block[] crops, Item[] seeds, Dimension dimension) {
        this.target = target;
        this.crops = crops;
        this.seeds = seeds;
        this.dimension = dimension;
        drops = new WantedDrops(target);
        pickup = new PickupDroppedItemTask(target, true);
        pickupSeed = new PickupDroppedItemTask(new ItemTarget(seeds, 1), true);
    }

    /** A crop to harvest. */
    public boolean isAnyKnown() {
        return AltoClef.getInstance().getBlockScanner().anyFound(this::isToHarvest, crops);
    }

    @Override
    protected void requirements(Requirements requirements) {
        if (dimension != null && WorldHelper.getCurrentDimension() != dimension && !isAnyKnown()) requirements.dimension(dimension);
    }

    @Override
    protected void onStart() {
        AltoClef.getInstance().getBehaviour().push();
        AltoClef.getInstance().getBehaviour().addProtectedItems(target.getMatches());
    }

    @Override
    protected Task onTick() {
        AltoClef mod = AltoClef.getInstance();
        if (StorageHelper.itemTargetsMetInventory(target) && !StorageHelper.itemTargetsMetInventoryNoCursor(target)) {
            setDebugState("Moving from cursor");
            return new EnsureFreeCursorSlotTask();
        }

        // Collect seeds if we need to.
        if (mod.getModSettings().shouldReplantCrops() && hasEmptyCrops() && !mod.getItemStorage().hasItem(seeds)) {
            if (pickupSeed.isActive() && !pickupSeed.isFinished()) {
                setDebugState("Picking up dropped seeds");
                return pickupSeed;
            }
            if (mod.getEntityTracker().itemDropped(seeds)) {
                Optional<ItemEntity> closest = mod.getEntityTracker().getClosestItemDrop(mod.getPlayer().getPos(), seeds);
                if (closest.isPresent() && closest.get().isInRange(mod.getPlayer(), 7)) {
                    // Trigger the collection of seeds.
                    return pickupSeed;
                }
            }
        }

        if (shouldReplantNow()) {
            setDebugState("Replanting...");
            emptyCropland.removeIf(pos -> !WorldHelper.isAir(pos));
            return new DoToClosestBlockTask(
                    pos -> new InteractWithBlockTask(new ItemTarget(seeds, 1), Direction.UP, pos.down(), true),
                    from -> emptyCropland.stream().min(StlHelper.compareValues(pos -> BlockPosVer.getSquaredDistance(pos, from))),
                    emptyCropland::contains,
                    Blocks.FARMLAND); // Blocks.FARMLAND is useless to be put here
        }

        Vec3d pos = mod.getPlayer().getPos();
        double crop = mod.getBlockScanner().getNearestBlock(pos, this::isToHarvest, crops)
                .map(nearest -> Math.sqrt(BlockPosVer.getSquaredDistance(nearest, pos))).orElse(Double.POSITIVE_INFINITY);
        if (DropOrMine.preferDrop(drops.distance(mod, pos), crop, drops.nearby(mod, pos), drops.stillNeeded(mod))) {
            setDebugState("Picking up");
            return pickup;
        }

        setDebugState("Breaking crops.");
        return new DoToClosestBlockTask(
                harvested -> {
                    emptyCropland.add(harvested);
                    return new DestroyBlockTask(harvested);
                },
                this::isToHarvest,
                crops
        );
    }

    @Override
    protected void onStop(Task interruptTask) {
        AltoClef.getInstance().getBehaviour().pop();
    }

    @Override
    public boolean isFinished() {
        // Don't stop while we're replanting crops.
        return !shouldReplantNow() && StorageHelper.itemTargetsMetInventoryNoCursor(target);
    }

    private boolean shouldReplantNow() {
        AltoClef mod = AltoClef.getInstance();
        return mod.getModSettings().shouldReplantCrops() && hasEmptyCrops() && mod.getItemStorage().hasItem(seeds);
    }

    private boolean hasEmptyCrops() {
        return emptyCropland.stream().anyMatch(WorldHelper::isAir);
    }

    private boolean isToHarvest(BlockPos pos) {
        AltoClef mod = AltoClef.getInstance();
        // Breaking immature crops will only yield one output! This is a bad move. Wheat must be mature always.
        return !mod.getModSettings().shouldReplantCrops() && mod.getWorld().getBlockState(pos).getBlock() != Blocks.WHEAT || isMature(mod, pos);
    }

    private boolean isMature(AltoClef mod, BlockPos blockPos) {
        // Chunk needs to be loaded for wheat maturity to be checked.
        if (!mod.getChunkTracker().isChunkLoaded(blockPos) || !WorldHelper.canReach(blockPos)) {
            return _wasFullyGrown.contains(blockPos);
        }
        // Prune if we're not mature/fully grown wheat.
        BlockState s = mod.getWorld().getBlockState(blockPos);
        if (s.getBlock() instanceof CropBlock crop) {
            boolean mature = crop.isMature(s);
            if (_wasFullyGrown.contains(blockPos)) {
                if (!mature) _wasFullyGrown.remove(blockPos);
            } else {
                if (mature) _wasFullyGrown.add(blockPos);
            }
            return mature;
        }
        // Not a crop block.
        return false;
    }

    @Override
    protected boolean isEqual(Task other) {
        return other instanceof HarvestProcess process && process.target.equals(target) && process.dimension == dimension
                && Arrays.equals(process.crops, crops) && Arrays.equals(process.seeds, seeds);
    }

    @Override
    protected String toDebugString() {
        return "Harvest " + target;
    }
}
