package adris.altoclef.tasks;

import adris.altoclef.AltoClef;
import adris.altoclef.Debug;
import adris.altoclef.TaskCatalogue;
import adris.altoclef.diagnostics.Diagnostics;
import adris.altoclef.planning.PlanProgress;
import adris.altoclef.planning.ShoppingPlan;
import adris.altoclef.tasks.container.DoStuffInContainerTask;
import adris.altoclef.tasks.misc.TakeBlockAlongTask;
import adris.altoclef.tasksystem.Failure;
import adris.altoclef.tasksystem.Task;
import adris.altoclef.util.ItemTarget;
import adris.altoclef.util.MiningRequirement;
import adris.altoclef.util.MinecraftItemIds;
import adris.altoclef.util.ShoppingPlans;
import adris.altoclef.util.helpers.StorageHelper;
import adris.altoclef.util.helpers.WorldHelper;
import net.minecraft.block.Block;
import net.minecraft.block.Blocks;
import net.minecraft.item.Item;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Gets items by working through a shopping list (docs/shopping-list.md): one step after the other, each with the
 * catalogue task that could do it anyway. The plan is made anew all the time, {@link PlanProgress} decides what to do
 * with it. Anything that doesn't work out falls back to the plain catalogue task, which finds its own way.
 */
public class ShoppingListTask extends ResourceTask {

    /** Ticks between two plans while a step is running. */
    private static final int REPLAN_TICKS = 5;
    /** Nothing left to do, but the goal is not reached either: give up the plan. */
    private static final int EMPTY_PLAN_TICKS = 100;

    private static final double OWN_STATION_RANGE = 8;
    /** Going back for a station costs at most this (StationCosts). */
    private static final double TAKE_ALONG_COST = 100;

    private final List<ItemTarget> goals;
    private final PlanProgress progress = new PlanProgress();
    /** Stations used so far → where the bot stood; the block scanner may not know a block just placed. */
    private final Map<String, Vec3d> usedStations = new HashMap<>();
    /** Counted as available as long as the step runs, else walking away from the table would change the plan. */
    private Set<String> stations = Set.of();
    private ShoppingPlan plan;
    private ResourceTask stepTask;
    private Task fallback;
    /** Placed for this list → where. */
    private final Map<String, BlockPos> ownStations = new HashMap<>();
    private int stationItemsBefore;
    private Task takeAlong;
    private long ticks;
    private long nextPlan;
    private long emptySince = -1;
    /** Was on a trip: tables come along only if the wood is there. */
    private boolean tripDone;

    public ShoppingListTask(List<ItemTarget> goals) {
        super(goals.toArray(new ItemTarget[0]));
        this.goals = List.copyOf(goals);
    }

    /**
     * The shopping list if the planner can work everything out (and is enabled), otherwise the plain catalogue task.
     */
    public static Task getItems(AltoClef mod, List<ItemTarget> goals) {
        if (mod.getModSettings().shouldUseShoppingList() && ShoppingPlans.plan(mod, goals).isComplete()) {
            return new ShoppingListTask(goals);
        }
        return plain(goals);
    }

    private static Task plain(List<ItemTarget> goals) {
        return goals.size() == 1 ? TaskCatalogue.getItemTask(goals.get(0))
                : TaskCatalogue.getSquashedItemTask(goals.toArray(new ItemTarget[0]));
    }

    @Override
    protected void onResourceStart(AltoClef mod) {
        // Also after an interruption: the step goes on, its target is the total in the inventory.
        if (plan == null) plan = ShoppingPlans.plan(mod, goals);
        protectPlannedItems(mod);
        nextPlan = 0;
    }

    /**
     * Don't throw away what a later step needs. Building blocks stay usable, else the bot couldn't bridge with the
     * cobblestone it collected (it collects what is missing again).
     */
    private void protectPlannedItems(AltoClef mod) {
        Set<String> keys = new HashSet<>();
        for (ShoppingPlan.Step step : plan.steps()) {
            keys.add(step.key());
            keys.addAll(step.uses().keySet());
        }
        for (String key : keys) {
            for (Item item : itemsOf(key)) {
                if (!mod.getModSettings().isThrowaway(item)) mod.getBehaviour().addProtectedItems(item);
            }
        }
    }

    private static Item[] itemsOf(String key) {
        if (key.startsWith("@")) return TaskCatalogue.getItemMatches(key.substring(1));
        return MinecraftItemIds.item(key).map(item -> new Item[]{item}).orElse(new Item[0]);
    }

    @Override
    protected Task onResourceTick(AltoClef mod) {
        ticks++;
        if (fallback != null) {
            setDebugState("Without a plan");
            return fallback;
        }
        if (takeAlong != null) {
            if (!takeAlong.isFinished()) {
                setDebugState("Taking the station along");
                return takeAlong;
            }
            takeAlong = null;
            // The furnace too.
            takeStationAlong(mod);
            if (takeAlong != null) return takeAlong;
            nextPlan = 0;
        }
        boolean finished = stepTask != null && stepTask.isFinished();
        if (stepTask == null || finished || (ticks >= nextPlan && inventorySettled())) {
            nextPlan = ticks + REPLAN_TICKS;
            if (finished) {
                progress.active().map(ShoppingPlan.Step::station).ifPresent(station -> stationUsed(mod, station));
            }
            if (stepTask == null || finished) stations = ShoppingPlans.stations(mod, usedStations);
            // On a trip it is too late to get wood for a table to take along.
            boolean onTrip = !finished && progress.active().map(ShoppingPlan.Step::isTrip).orElse(false);
            plan = ShoppingPlans.plan(mod, goals, stations, ownStations.keySet(), plan != null && plan.tables() > 0 && !onTrip && !tripDone);
            tripDone |= onTrip;
            if (!plan.isComplete()) return giveUp("plan incomplete: " + String.join("; ", plan.problems()));
            PlanProgress.Change change = progress.update(plan, finished,
                    !finished && progress.active().isPresent() && ShoppingPlans.canStartWith(mod, plan, progress.active().get(), stations), ticks);
            if (change == PlanProgress.Change.STARTED) {
                startStep(mod);
                if (stepTask != null) takeStationAlong(mod);
                if (takeAlong != null) return takeAlong;
            } else if (change == PlanProgress.Change.WAIT) {
                setDebugState("Checking the plan");
                if (!plan.steps().isEmpty()) emptySince = -1;
                else if (emptySince < 0) emptySince = ticks;
                else if (ticks - emptySince > EMPTY_PLAN_TICKS) return giveUp("nothing left to do, but not everything is there");
                return null;
            }
        }
        emptySince = -1;
        return stepTask;
    }

    /** While something is open or on the cursor, items are on the move. */
    private static boolean inventorySettled() {
        return StorageHelper.isPlayerInventoryOpen() && StorageHelper.getItemStackInCursorSlot().isEmpty();
    }

    /** The step used it just now, so there is one here. If one is missing in the inventory, the bot has placed it. */
    private void stationUsed(AltoClef mod, String station) {
        usedStations.put(station, mod.getPlayer().getPos());
        int count = MinecraftItemIds.item(station).map(item -> mod.getItemStorage().getItemCountInventoryOnly(item)).orElse(0);
        if (count >= stationItemsBefore) return;
        MinecraftItemIds.item(station).map(Block::getBlockFromItem)
                .flatMap(block -> mod.getBlockScanner().getNearestBlock(mod.getPlayer().getPos(), block))
                .filter(pos -> pos.isWithinDistance(mod.getPlayer().getPos(), OWN_STATION_RANGE))
                .ifPresent(pos -> ownStations.put(station, pos.toImmutable()));
    }

    /**
     * Like the portable crafting table of the speedrun: before a trip, take along what is needed again afterwards. Only
     * what was placed for this list, not somebody else's table.
     */
    private void takeStationAlong(AltoClef mod) {
        if (!mod.getModSettings().shouldTakeStationsAlong()) return;
        for (Map.Entry<String, BlockPos> own : ownStations.entrySet()) {
            String station = own.getKey();
            BlockPos pos = own.getValue();
            Block block = MinecraftItemIds.item(station).map(Block::getBlockFromItem).orElse(Blocks.AIR);
            if (!plan.neededAfterFirst(station) || !mod.getWorld().getBlockState(pos).isOf(block)) continue;
            // Without a pickaxe a furnace drops nothing.
            if (!StorageHelper.miningRequirementMetInventory(MiningRequirement.getMinimumRequirementForBlock(block))) continue;
            if (DoStuffInContainerTask.walkCost(mod.getPlayer().getPos(), WorldHelper.toVec3d(pos)) > TAKE_ALONG_COST) continue;
            takeAlong = new TakeBlockAlongTask(mod, block, pos);
            Set<String> left = new HashSet<>(stations);
            left.remove(station);
            stations = left;
            ownStations.remove(station);
            usedStations.remove(station);
            Diagnostics.note("take_along", "Taking along " + station, Map.of("station", station));
            return;
        }
    }

    private void startStep(AltoClef mod) {
        ShoppingPlan.Step step = progress.active().orElseThrow();
        int have = mod.getItemStorage().getItemCountInventoryOnly(itemsOf(step.key()));
        stepTask = TaskCatalogue.getItemTask(step.name(), have + step.count());
        if (stepTask == null) {
            giveUp("no task for " + step.name());
            return;
        }
        stationItemsBefore = step.station() == null ? 0 : MinecraftItemIds.item(step.station())
                .map(item -> mod.getItemStorage().getItemCountInventoryOnly(item)).orElse(0);
        protectPlannedItems(mod);
        String text = step.kind().name().toLowerCase(java.util.Locale.ROOT) + " " + step.count() + " " + step.name();
        setDebugState("Plan: " + text + ", " + (plan.steps().size() - 1) + " more steps");
        Debug.logInternal("Shopping list: " + text);
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("step", text);
        fields.put("target", have + step.count());
        fields.put("uses", step.uses());
        fields.put("remaining", plan.steps().size() - 1);
        fields.put("toCollect", plan.raw());
        Diagnostics.note("plan_step", "Plan: " + text, fields);
    }

    private Task giveUp(String why) {
        Debug.logWarning("Shopping list given up, " + why);
        Diagnostics.note("plan_fallback", "Plan given up: " + why, Map.of("why", why));
        stepTask = null;
        fallback = plain(goals);
        return fallback;
    }

    @Override
    protected void onChildFailed(Task child, Failure childFailure) {
        // A step that can't be done: the plain task may know another way. If that fails too, so do we.
        if (child == takeAlong) takeAlong = null;
        else if (fallback == null && child == stepTask) giveUp("step failed: " + childFailure.detail());
        else super.onChildFailed(child, childFailure);
    }

    @Override
    protected void onResourceStop(AltoClef mod, Task interruptTask) {
    }

    @Override
    protected boolean shouldAvoidPickingUp(AltoClef mod) {
        return false;
    }

    @Override
    protected boolean isEqualResource(ResourceTask other) {
        return other instanceof ShoppingListTask task && task.goals.equals(goals);
    }

    @Override
    protected String toDebugStringName() {
        return "Shopping list";
    }
}
