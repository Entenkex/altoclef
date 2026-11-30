package adris.altoclef.tasks.L3_Goals.resources;

import adris.altoclef.AltoClef;
import adris.altoclef.Debug;
import adris.altoclef.tasks.L3_Goals.ResourceTask;
import adris.altoclef.tasks.L2_Processes.construction.PlaceObsidianBucketTask;
import adris.altoclef.tasks.L1_Actions.movement.TravelExploreTask;
import adris.altoclef.tasksystem.Failure;
import adris.altoclef.tasksystem.Task;
import adris.altoclef.tasksystem.selection.Score;
import adris.altoclef.tasksystem.strategy.Strategy;
import adris.altoclef.tasksystem.strategy.StrategyRunner;
import adris.altoclef.util.Dimension;
import adris.altoclef.util.ItemTarget;
import adris.altoclef.util.MiningRequirement;
import adris.altoclef.util.helpers.StorageHelper;
import adris.altoclef.util.helpers.WorldHelper;
import adris.altoclef.util.progresscheck.MovementProgressChecker;
import adris.altoclef.util.time.TimerGame;
import adris.altoclef.tasksystem.layers.Layer;
import adris.altoclef.tasksystem.layers.TaskLayer;
import net.minecraft.block.Block;
import net.minecraft.block.Blocks;
import net.minecraft.item.Items;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.RaycastContext;

import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;

@TaskLayer(Layer.L3)
public class CollectObsidianTask extends ResourceTask {

    private final TimerGame _placeWaterTimeout = new TimerGame(6);
    private final MovementProgressChecker _lavaTimeout = new MovementProgressChecker();
    private final Set<BlockPos> _lavaBlacklist = new HashSet<>();
    private final int _count;
    private Task _forceCompleteTask = null;
    private BlockPos _lavaWaitCurrentPos;

    private PlaceObsidianBucketTask _placeObsidianTask;

    public CollectObsidianTask(int count) {
        super(Items.OBSIDIAN, count);
        _count = count;
    }

    private static BlockPos getLavaStructurePos(BlockPos lavaPos) {
        return lavaPos.add(1,1,0);
    }

    private static BlockPos getLavaWaterPos(BlockPos lavaPos) {
        return lavaPos.up();
    }

    private static BlockPos getGoodObsidianPosition(AltoClef mod) {
        BlockPos start = mod.getPlayer().getBlockPos().add(-3,-3,-3);
        BlockPos end = mod.getPlayer().getBlockPos().add(3,3,3);
        for (BlockPos pos : WorldHelper.scanRegion(start, end)) {
            if (!WorldHelper.canBreak(pos) || !WorldHelper.canPlace(pos)) {
                return null;
            }
        }
        return mod.getPlayer().getBlockPos();
    }

    @Override
    protected boolean shouldAvoidPickingUp(AltoClef mod) {
        return false;
    }

    @Override
    protected void onResourceStart(AltoClef mod) {
        mod.getBehaviour().push();
        strategies.start();

        mod.getBehaviour().setRayTracingFluidHandling(RaycastContext.FluidHandling.SOURCE_ONLY);

        // Avoid placing on the lava block we're trying to mine.
        mod.getBehaviour().avoidBlockPlacing(pos -> {
            if (_lavaWaitCurrentPos != null) {
                return pos.equals(_lavaWaitCurrentPos) || pos.equals(getLavaWaterPos(_lavaWaitCurrentPos));
            }
            return false;
        });
        mod.getBehaviour().avoidBlockBreaking(pos -> {
            if (_lavaWaitCurrentPos != null) {
                return pos.equals(getLavaStructurePos(_lavaWaitCurrentPos));
            }
            return false;
        });
    }

    @Override
    protected adris.altoclef.tasksystem.Task onResourceTick(AltoClef mod) {

        // Clear the current waiting lava pos if it's no longer lava.
        if (_lavaWaitCurrentPos != null && mod.getChunkTracker().isChunkLoaded(_lavaWaitCurrentPos) && mod.getWorld().getBlockState(_lavaWaitCurrentPos).getBlock() != Blocks.LAVA) {
            _lavaWaitCurrentPos = null;
        }

        // Get a diamond pickaxe FIRST
        if (!StorageHelper.miningRequirementMet(MiningRequirement.DIAMOND)) {
            setDebugState("Getting diamond pickaxe first");
            return new SatisfyMiningRequirementTask(MiningRequirement.DIAMOND);
        }

        if (_forceCompleteTask != null && _forceCompleteTask.isActive() && !_forceCompleteTask.isFinished()) {
            return _forceCompleteTask;
        }

        Task child = strategies.tick(mod, lastStrategyTask);
        lastStrategyTask = child;
        if (child == null) {
            // Not reachable today (cast is applicable outside the nether, trade inside); kept for safety.
            setDebugState("No way to get obsidian here");
            return new TravelExploreTask("obsidian");
        }
        return child;
    }

    // ------------------------------------------------------------------ strategies (pilot, docs/task-architecture.md 2.4)
    //
    // Before: a fixed cascade "mine if any obsidian is known (up to 800 blocks away) → trade in the nether → cast".
    // Now each way is scored; weights keep the old order for the usual cases (known obsidian within a few hundred
    // blocks beats casting), but an unreachable pool that keeps failing gets a penalty and casting takes over.

    private static final double MINE_WEIGHT = 1.0;
    private static final double MINE_HALF_DISTANCE = 256;
    private static final double TRADE_WEIGHT = 0.5;
    private static final double CAST_WEIGHT = 0.2;

    private final StrategyRunner strategies = new StrategyRunner(this, List.of(
            new MineExisting(), new TradeWithPiglins(), new CastWithBuckets()))
            // Casting one block takes ~30 s; no new obsidian for 90 s of own ticks → penalty.
            .watchProgress(() -> AltoClef.getInstance().getItemStorage().getItemCount(Items.OBSIDIAN), 1800);
    private Task lastStrategyTask;

    private Predicate<BlockPos> goodObsidian(AltoClef mod) {
        return blockPos -> blockPos.isWithinDistance(mod.getPlayer().getPos(), 800) && WorldHelper.canBreak(blockPos);
    }

    @Override
    protected void onChildFailed(Task child, Failure failure) {
        // Pilot: a failing strategy gets a penalty instead of failing the whole resource task.
        strategies.onChildFailed(failure);
    }

    private class MineExisting implements Strategy {
        @Override
        public String id() {
            return "mine";
        }

        @Override
        public Optional<Score> evaluate(AltoClef mod) {
            if (mod.getEntityTracker().itemDropped(Items.OBSIDIAN)) return Optional.of(Score.of(MINE_WEIGHT, 1, 1));
            Optional<BlockPos> nearest = mod.getBlockScanner().getNearestBlock(goodObsidian(mod), Blocks.OBSIDIAN);
            return nearest.map(pos -> Score.of(MINE_WEIGHT, 1,
                    Score.proximity(Math.sqrt(pos.getSquaredDistance(mod.getPlayer().getBlockPos())), MINE_HALF_DISTANCE)));
        }

        @Override
        public Task task(AltoClef mod) {
            setDebugState("Mining/Collecting obsidian");
            _placeObsidianTask = null;
            return new MineAndCollectTask(new ItemTarget(Items.OBSIDIAN, _count), new Block[]{Blocks.OBSIDIAN}, MiningRequirement.DIAMOND);
        }
    }

    private class TradeWithPiglins implements Strategy {
        @Override
        public String id() {
            return "trade";
        }

        @Override
        public Optional<Score> evaluate(AltoClef mod) {
            if (WorldHelper.getCurrentDimension() != Dimension.NETHER) return Optional.empty();
            return Optional.of(Score.of(TRADE_WEIGHT, 1, 1));
        }

        @Override
        public Task task(AltoClef mod) {
            final double AVERAGE_GOLD_PER_OBSIDIAN = 11.475;
            int goldBuffer = (int) (AVERAGE_GOLD_PER_OBSIDIAN * _count);
            setDebugState("We can't place water, so we're trading for obsidian");
            return new TradeWithPiglinsTask(goldBuffer, Items.OBSIDIAN, _count);
        }
    }

    private class CastWithBuckets implements Strategy {
        @Override
        public String id() {
            return "cast";
        }

        @Override
        public Optional<Score> evaluate(AltoClef mod) {
            // Water evaporates in the nether.
            if (WorldHelper.getCurrentDimension() == Dimension.NETHER) return Optional.empty();
            return Optional.of(Score.of(CAST_WEIGHT, 1, 1));
        }

        @Override
        public Task task(AltoClef mod) {
            if (_placeObsidianTask == null) {
                BlockPos goodPos = getGoodObsidianPosition(mod);
                if (goodPos != null) {
                    _placeObsidianTask = new PlaceObsidianBucketTask(goodPos);
                } else {
                    setDebugState("Walking until we find a spot to place obsidian");
                    return new TravelExploreTask("obsidian");
                }
            }
            // Try to see if we can nudge the obsidian placer closer to lava.
            // We've moved sort of far away from our post, and this will STOP running when we grab our lava
            // (which is exactly when we want it to run and no more!)
            if (!mod.getItemStorage().hasItem(Items.LAVA_BUCKET)
                    && !_placeObsidianTask.getPos().isWithinDistance(mod.getPlayer().getPos(), 4)) {
                BlockPos goodPos = getGoodObsidianPosition(mod);
                if (goodPos != null) {
                    Debug.logMessage("(nudged obsidian target closer)");
                    _placeObsidianTask = new PlaceObsidianBucketTask(goodPos);
                }
            }
            setDebugState("Placing Obsidian");
            return _placeObsidianTask;
        }
    }

    @Override
    protected void onResourceStop(AltoClef mod, adris.altoclef.tasksystem.Task interruptTask) {
        mod.getBehaviour().pop();
    }

    @Override
    protected boolean isEqualResource(ResourceTask other) {
        if (other instanceof CollectObsidianTask task) {
            return task._count == _count;
        }
        return false;
    }

    @Override
    protected String toDebugStringName() {
        return "Collect " + _count + " blocks of obsidian";
    }
}
