package adris.altoclef.tasks.L4_Plans.speedrun.beatgame.prioritytask.tasks;

import adris.altoclef.AltoClef;
import adris.altoclef.Debug;
import adris.altoclef.tasks.L2_Processes.crafting.CraftInInventoryTask;
import adris.altoclef.tasks.L2_Processes.crafting.CraftInTableTask;
import adris.altoclef.tasks.L4_Plans.speedrun.beatgame.BeatMinecraftTask;
import adris.altoclef.tasksystem.Task;
import adris.altoclef.util.CraftTarget;
import adris.altoclef.util.helpers.CraftingHelper;

import java.util.function.Function;

/**
 crafts an item with constant priority...
 */
public class CraftItemPriorityTask extends PriorityTask{

    public final double priority;
    public final CraftTarget recipeTarget;
    private boolean satisfied = false;

    // note: bypassForceCooldown is set to true, because we usually don't want to wait when crafting
    public CraftItemPriorityTask(double priority, CraftTarget toCraft) {
        this(priority, toCraft, mod -> true);
    }

    public CraftItemPriorityTask(double priority, CraftTarget toCraft, Function<AltoClef, Boolean> canCall) {
        this(priority, toCraft, canCall, false, true, true);
    }

    public CraftItemPriorityTask(double priority, CraftTarget toCraft, boolean shouldForce, boolean canCache, boolean bypassForceCooldown) {
        this(priority, toCraft, mod -> true, shouldForce, canCache, bypassForceCooldown);
    }

    public CraftItemPriorityTask(double priority, CraftTarget toCraft, Function<AltoClef, Boolean> canCall, boolean shouldForce, boolean canCache, boolean bypassForceCooldown) {
        super(canCall, shouldForce, canCache, bypassForceCooldown);
        this.priority = priority;
        this.recipeTarget = toCraft;
    }

    @Override
    public Task getTask(AltoClef mod) {
        if (recipeTarget.isBig()) {
            return new CraftInTableTask(recipeTarget);
        }

        return new CraftInInventoryTask(recipeTarget);
    }

    @Override
    public String getDebugString() {
        return "Crafting "+recipeTarget;
    }

    @Override
    protected double getPriority(AltoClef mod) {
        if (BeatMinecraftTask.hasItem(mod, recipeTarget.getOutputItem())) {
            Debug.logInternal("THIS IS SATISFIED "+recipeTarget.getOutputItem());
            satisfied = true;
        }
        Debug.logInternal("NOT SATISFIED");

        if (satisfied) return Double.NEGATIVE_INFINITY;

        return priority;
    }


    @Override
    public boolean needCraftingOnStart(AltoClef mod) {
        return CraftingHelper.canCraftItemNow(mod, recipeTarget.getOutputItem());
    }

    public boolean isSatisfied() {
        return satisfied;
    }
}
