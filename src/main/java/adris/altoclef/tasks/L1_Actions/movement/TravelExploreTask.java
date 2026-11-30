package adris.altoclef.tasks.L1_Actions.movement;

import adris.altoclef.tasks.L0_Primitives.WanderUnstuck;
import adris.altoclef.AltoClef;
import adris.altoclef.diagnostics.Diagnostics;
import adris.altoclef.exploration.ExplorationMemory;
import adris.altoclef.exploration.HeadingChooser;
import adris.altoclef.tasksystem.ITaskRequiresGrounded;
import adris.altoclef.tasksystem.ITaskWanders;
import adris.altoclef.tasksystem.Task;
import adris.altoclef.util.Dimension;
import adris.altoclef.util.helpers.WorldHelper;
import adris.altoclef.tasksystem.layers.Layer;
import adris.altoclef.tasksystem.layers.TaskLayer;
import baritone.api.pathing.goals.GoalXZ;
import net.minecraft.util.math.Vec3d;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Explore to find something that is not known yet (replaces the infinite {@code TimeoutWanderTask}).
 * <p>
 * Keeps a heading instead of circling around a fixed origin: picks one of 16 directions with {@link HeadingChooser}
 * (avoid water, lava, cliffs and already visited land), sets a goal {@link #TRAVEL_DISTANCE} blocks ahead and moves the
 * goal forward as the bot gets closer. The heading is re-checked every {@link #REEVALUATE_TICKS} ticks and only
 * changed when another one is clearly better, when the bot makes no progress, or when the heading's budget is used up.
 * The heading lives in {@link ExplorationMemory}, so a new instance (after an interruption) goes on in the same
 * direction. Never finishes; parents re-check their options via {@code thisOrChildAreTimedOut()}.
 * <p>
 * Without the failure signal (step 1) an exhausted budget penalises the heading and picks another one instead of
 * failing; it is logged as {@code explore} with reason {@code budget}.
 */
@TaskLayer(Layer.L1)
public class TravelExploreTask extends Task implements ITaskRequiresGrounded, ITaskWanders {

    static final double TRAVEL_DISTANCE = 400;
    /** The goal is moved ahead when the bot is this close to it. */
    static final double RETARGET_DISTANCE = 120;
    static final int REEVALUATE_TICKS = 300;
    static final double HEADING_BUDGET_BLOCKS = 2000;
    /**
     * Progress window: within this many task ticks the bot must get {@link #MIN_PROGRESS_BLOCKS} away from where the
     * window started, otherwise the heading counts as failed. (The movement checker resets while Baritone "is
     * pathing", which in the nether is always the case: the bot circled in a 30 × 22 block area for a minute.)
     */
    static final int PROGRESS_WINDOW_TICKS = 300;
    static final double MIN_PROGRESS_BLOCKS = 12;

    private static final String[] COMPASS = {"E", "ESE", "SE", "SSE", "S", "SSW", "SW", "WSW", "W", "WNW", "NW", "NNW", "N", "NNE", "NE", "ENE"};

    private final String purpose;
    private final WanderUnstuck unstuck = new WanderUnstuck();
    private Vec3d progressStart;
    private int progressStartTick;
    private Dimension dimension;
    private int heading = -1;
    private Vec3d headingStart;
    private GoalXZ goal;
    private int ticks;

    public TravelExploreTask() {
        this("anything");
    }

    /**
     * @param purpose what we look for, only for the log and debug text (later: biome bias, 2.7)
     */
    public TravelExploreTask(String purpose) {
        this.purpose = purpose;
    }

    @Override
    protected void onStart() {
        AltoClef mod = AltoClef.getInstance();
        WanderUnstuck.clearCursor(mod);
        mod.getClientBaritone().getPathingBehavior().forceCancel();
        unstuck.reset();
        progressStart = null;
        dimension = null;
        heading = -1;
        goal = null;
        ticks = 0;
    }

    @Override
    protected Task onTick() {
        AltoClef mod = AltoClef.getInstance();
        if (unstuck.handleNetherPortal(mod)) {
            setDebugState("Getting out of the nether portal");
            return null;
        }
        Task unstuckTask = unstuck.tick(mod);
        if (unstuckTask != null) {
            setDebugState("Getting unstuck");
            return unstuckTask;
        }

        Dimension current = WorldHelper.getCurrentDimension();
        if (current != dimension) {
            dimension = current;
            heading = -1;
        }
        ExplorationMemory memory = mod.getExplorationMemory();
        Vec3d pos = mod.getPlayer().getPos();
        ticks++;
        if (progressStart == null) {
            progressStart = pos;
            progressStartTick = ticks;
        }
        boolean stuck = false;
        if (ticks - progressStartTick >= PROGRESS_WINDOW_TICKS) {
            stuck = horizontalDistance(pos, progressStart) < MIN_PROGRESS_BLOCKS;
            progressStart = pos;
            progressStartTick = ticks;
        }
        if (heading < 0) {
            chooseHeading(mod, "start", memory.heading(dimension));
        } else if (stuck) {
            memory.penalize(dimension, heading, 0.6);
            chooseHeading(mod, "no_progress", heading);
        } else if (headingStart != null && horizontalDistance(pos, headingStart) > HEADING_BUDGET_BLOCKS) {
            memory.penalize(dimension, heading, 0.5);
            chooseHeading(mod, "budget", heading);
        } else if (ticks % REEVALUATE_TICKS == 0) {
            chooseHeading(mod, "reevaluate", heading);
        }

        if (goal == null || Math.hypot(goal.getX() - pos.x, goal.getZ() - pos.z) < RETARGET_DISTANCE) {
            double angle = HeadingChooser.angle(heading);
            goal = new GoalXZ((int) Math.floor(pos.x + Math.cos(angle) * TRAVEL_DISTANCE),
                    (int) Math.floor(pos.z + Math.sin(angle) * TRAVEL_DISTANCE));
            mod.getClientBaritone().getCustomGoalProcess().setGoalAndPath(goal);
        } else if (!mod.getClientBaritone().getCustomGoalProcess().isActive()) {
            mod.getClientBaritone().getCustomGoalProcess().setGoalAndPath(goal);
        }
        setDebugState("Exploring " + COMPASS[heading] + " for " + purpose);
        return null;
    }

    private void chooseHeading(AltoClef mod, String reason, int currentHeading) {
        ExplorationMemory memory = mod.getExplorationMemory();
        Vec3d pos = mod.getPlayer().getPos();
        HeadingChooser.Decision decision = HeadingChooser.choose(memory.sampleHeadings(mod, dimension, pos), currentHeading);
        boolean changed = decision.heading() != heading;
        if (changed) {
            heading = decision.heading();
            headingStart = pos;
            goal = null;
            memory.setHeading(dimension, heading);
        }
        if (changed || !reason.equals("reevaluate")) {
            Map<String, Object> fields = new LinkedHashMap<>();
            fields.put("reason", reason);
            fields.put("decision", decision.reason().name());
            fields.put("heading", COMPASS[decision.heading()]);
            fields.put("score", Math.round(decision.score() * 100) / 100.0);
            fields.put("allBad", decision.allBad());
            fields.put("scores", ExplorationMemory.rounded(decision.scores()));
            fields.put("visitedCells", memory.visitedCount(dimension));
            fields.put("purpose", purpose);
            Diagnostics.exploration("Explore " + COMPASS[decision.heading()] + " (" + reason + ")", fields);
        }
    }

    private static double horizontalDistance(Vec3d a, Vec3d b) {
        return Math.hypot(a.x - b.x, a.z - b.z);
    }

    @Override
    protected void onStop(Task interruptTask) {
        AltoClef.getInstance().getClientBaritone().getPathingBehavior().forceCancel();
    }

    @Override
    public boolean isFinished() {
        return false;
    }

    @Override
    protected boolean isEqual(Task other) {
        // Purpose only labels the log: parents that alternate between call sites must not restart the task.
        return other instanceof TravelExploreTask;
    }

    @Override
    protected String toDebugString() {
        return "Explore for " + purpose;
    }
}
