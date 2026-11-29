package adris.altoclef.mining;

import adris.altoclef.AltoClef;
import adris.altoclef.Debug;
import baritone.api.pathing.calc.IPath;
import baritone.api.pathing.goals.Goal;
import baritone.api.pathing.goals.GoalComposite;
import baritone.api.pathing.goals.GoalNear;
import baritone.api.utils.BetterBlockPos;
import baritone.api.utils.PathCalculationResult;
import baritone.pathing.calc.AStarPathFinder;
import baritone.pathing.movement.CalculationContext;
import baritone.utils.pathing.Favoring;
import net.minecraft.util.math.BlockPos;

import java.util.List;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Asks Baritone's path finder how long the way to some blocks takes, without walking there: tools, placing, lava, falls,
 * all with the costs it would walk with. Runs on a thread of its own.
 */
public final class PathEstimate {

    /** Time for one path in ms: at most this, if one was found already / if not. */
    private static final long PRIMARY_TIMEOUT = 400;
    private static final long FAILURE_TIMEOUT = 1200;

    private static final ExecutorService THREAD = Executors.newSingleThreadExecutor(r -> {
        Thread thread = new Thread(r, "altoclef path estimate");
        thread.setDaemon(true);
        thread.setPriority(Thread.MIN_PRIORITY);
        return thread;
    });

    /**
     * @param best         the block reached soonest, null if none was reached in time
     * @param bestTicks    ticks to it
     * @param currentTicks ticks to the current block (empty: not reached in time)
     */
    public record Result(BlockPos best, OptionalDouble bestTicks, OptionalDouble currentTicks, long ms) {
    }

    private PathEstimate() {
    }

    /**
     * Must be called on the client thread (takes a snapshot of the world).
     *
     * @param current one of the candidates
     */
    public static CompletableFuture<Result> find(AltoClef mod, List<BlockPos> candidates, BlockPos current) {
        CalculationContext context = new CalculationContext(mod.getClientBaritone(), true);
        Favoring favoring = new Favoring(mod.getClientBaritone().getPlayerContext(), null, context);
        BetterBlockPos start = mod.getClientBaritone().getPlayerContext().playerFeet();
        return CompletableFuture.supplyAsync(() -> {
            long begin = System.nanoTime();
            try {
                Optional<IPath> path = path(start, new GoalComposite(candidates.stream().map(PathEstimate::goal).toArray(Goal[]::new)),
                        favoring, context);
                BlockPos best = path.map(IPath::getDest)
                        .flatMap(dest -> candidates.stream().filter(pos -> goal(pos).isInGoal(dest.x, dest.y, dest.z)).findFirst())
                        .orElse(null);
                OptionalDouble bestTicks = best == null ? OptionalDouble.empty() : ticks(path);
                OptionalDouble currentTicks = best == null ? OptionalDouble.empty() : best.equals(current) ? bestTicks
                        : ticks(path(start, goal(current), favoring, context));
                return new Result(best, bestTicks, currentTicks, (System.nanoTime() - begin) / 1_000_000);
            } catch (RuntimeException e) {
                Debug.logInternal("Path estimate failed: " + e);
                return new Result(null, OptionalDouble.empty(), OptionalDouble.empty(), (System.nanoTime() - begin) / 1_000_000);
            }
        }, THREAD);
    }

    /** As in DestroyBlockTask. */
    private static Goal goal(BlockPos pos) {
        return new GoalNear(pos, 1);
    }

    private static Optional<IPath> path(BetterBlockPos start, Goal goal, Favoring favoring, CalculationContext context) {
        // The Baritone build for 1.21 is older than the one for 1.20.x.
        //#if MC >= 11904 && MC != 12100
        AStarPathFinder finder = new AStarPathFinder(start, start.x, start.y, start.z, goal, favoring, context);
        //#else
        //$$ AStarPathFinder finder = new AStarPathFinder(start.x, start.y, start.z, goal, favoring, context);
        //#endif
        PathCalculationResult result = finder.calculate(PRIMARY_TIMEOUT, FAILURE_TIMEOUT);
        // A way that only gets closer says nothing about the time.
        return result.getType() == PathCalculationResult.Type.SUCCESS_TO_GOAL ? result.getPath() : Optional.empty();
    }

    private static OptionalDouble ticks(Optional<IPath> path) {
        return path.map(p -> OptionalDouble.of(p.ticksRemainingFrom(0))).orElse(OptionalDouble.empty());
    }
}
