package adris.altoclef.tasks.L0_Primitives;

import adris.altoclef.AltoClef;
import adris.altoclef.exploration.HeadingChooser;
import adris.altoclef.exploration.TerrainSampler;
import adris.altoclef.tasksystem.ITaskRequiresGrounded;
import adris.altoclef.tasksystem.ITaskWanders;
import adris.altoclef.tasksystem.Task;
import adris.altoclef.util.Dimension;
import adris.altoclef.util.helpers.WorldHelper;
import adris.altoclef.util.progresscheck.MovementProgressChecker;
import adris.altoclef.tasksystem.layers.Layer;
import adris.altoclef.tasksystem.layers.TaskLayer;
import baritone.api.pathing.goals.Goal;
import baritone.api.pathing.goals.GoalRunAway;
import baritone.api.pathing.goals.GoalXZ;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

/**
 * Get away from a bad spot (replaces the finite {@code TimeoutWanderTask(radius)}).
 * <p>
 * Picks a loaded, dry land position about 1.5 × radius away (the best of 16 directions by the same terrain score as
 * exploring) and walks there; without one it runs away from the start position. Finished once the bot stands at least
 * {@code radius} blocks from where it started, or after 10 failed attempts (no progress / getting stuck), so the
 * parent tries again. With {@code increaseRange} every finished run adds {@code radius} to the next one until
 * {@link #resetWander()}.
 */
@TaskLayer(Layer.L0)
public class MoveAwayTask extends Task implements ITaskRequiresGrounded, ITaskWanders {

    private static final int MAX_FAILS = 10;

    private final double radius;
    private final boolean increaseRange;
    private final WanderUnstuck unstuck = new WanderUnstuck();
    private final MovementProgressChecker progress = new MovementProgressChecker();
    private double extension;
    private Vec3d origin;
    private Goal goal;
    private int fails;

    public MoveAwayTask(double radius, boolean increaseRange) {
        this.radius = radius;
        this.increaseRange = increaseRange;
    }

    public MoveAwayTask(double radius) {
        this(radius, false);
    }

    public void resetWander() {
        extension = 0;
    }

    private double distance() {
        return radius + extension;
    }

    @Override
    protected void onStart() {
        AltoClef mod = AltoClef.getInstance();
        WanderUnstuck.clearCursor(mod);
        mod.getClientBaritone().getPathingBehavior().forceCancel();
        origin = mod.getPlayer().getPos();
        unstuck.reset();
        progress.reset();
        fails = 0;
        goal = pickGoal(mod);
    }

    private Goal pickGoal(AltoClef mod) {
        Dimension dimension = WorldHelper.getCurrentDimension();
        Vec3d pos = mod.getPlayer().getPos();
        double reach = Math.max(4, distance() * 1.5);
        int bestX = 0, bestZ = 0;
        double bestScore = 0;
        for (int h = 0; h < HeadingChooser.DIRECTIONS; h++) {
            double angle = HeadingChooser.angle(h);
            int x = (int) Math.floor(origin.x + Math.cos(angle) * reach);
            int z = (int) Math.floor(origin.z + Math.sin(angle) * reach);
            if (TerrainSampler.standY(mod, dimension, x, z, (int) Math.floor(pos.y)) == Integer.MIN_VALUE) continue;
            double score = HeadingChooser.score(TerrainSampler.sample(mod, dimension, origin, angle, reach, 0, 0));
            // A little randomness, so a retry after a failure tries another direction.
            score *= 0.8 + 0.2 * Math.random();
            if (score > bestScore) {
                bestScore = score;
                bestX = x;
                bestZ = z;
            }
        }
        if (bestScore > 0) return new GoalXZ(bestX, bestZ);
        return new GoalRunAway(distance() + 1, new BlockPos((int) Math.floor(origin.x), (int) Math.floor(origin.y), (int) Math.floor(origin.z)));
    }

    @Override
    protected Task onTick() {
        AltoClef mod = AltoClef.getInstance();
        if (unstuck.handleNetherPortal(mod)) {
            setDebugState("Getting out of the nether portal");
            return null;
        }
        int shimmiesBefore = unstuck.shimmyCount();
        Task unstuckTask = unstuck.tick(mod);
        if (unstuckTask != null) {
            if (unstuck.shimmyCount() > shimmiesBefore) fails++;
            setDebugState("Getting unstuck");
            return unstuckTask;
        }
        if (mod.getClientBaritone().getPathingBehavior().isPathing()) {
            progress.reset();
        }
        if (!progress.check(mod)) {
            progress.reset();
            fails++;
            goal = pickGoal(mod);
            mod.getClientBaritone().getCustomGoalProcess().setGoalAndPath(goal);
        } else if (!mod.getClientBaritone().getCustomGoalProcess().isActive()) {
            mod.getClientBaritone().getCustomGoalProcess().setGoalAndPath(goal);
        }
        setDebugState("Moving away " + Math.round(distance()) + " blocks");
        return null;
    }

    @Override
    protected void onStop(Task interruptTask) {
        AltoClef.getInstance().getClientBaritone().getPathingBehavior().forceCancel();
        if (isFinished() && increaseRange) {
            extension += radius;
        }
    }

    @Override
    public boolean isFinished() {
        if (fails > MAX_FAILS) return true;
        ClientPlayerEntity player = AltoClef.getInstance().getPlayer();
        if (player == null || origin == null || !(player.isOnGround() || player.isTouchingWater())) return false;
        double dx = player.getX() - origin.x, dz = player.getZ() - origin.z;
        return dx * dx + dz * dz > distance() * distance();
    }

    @Override
    protected boolean isEqual(Task other) {
        return other instanceof MoveAwayTask task && Math.abs(task.radius - radius) < 0.5;
    }

    @Override
    protected String toDebugString() {
        return "Move away " + Math.round(distance()) + " blocks";
    }
}
