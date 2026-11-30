package adris.altoclef.tasks.L4_Plans;

import adris.altoclef.tasks.L3_Goals.ResourceTask;
import adris.altoclef.AltoClef;
import adris.altoclef.Debug;
import adris.altoclef.TaskCatalogue;
import adris.altoclef.diagnostics.Diagnostics;
import adris.altoclef.mining.PathEstimate;
import adris.altoclef.planning.CollectOrder;
import adris.altoclef.planning.FinderCache;
import adris.altoclef.planning.Offer;
import adris.altoclef.planning.PlanProgress;
import adris.altoclef.planning.ResourceInfo;
import adris.altoclef.planning.ShoppingPlan;
import adris.altoclef.planning.ShoppingPlanner;
import adris.altoclef.planning.WayChoices;
import adris.altoclef.tasks.L2_Processes.crafting.CraftProcess;
import adris.altoclef.tasks.L2_Processes.mining.MineProcess;
import adris.altoclef.tasks.L2_Processes.container.DoStuffInContainerTask;
import adris.altoclef.tasks.L2_Processes.construction.TakeBlockAlongTask;
import adris.altoclef.tasksystem.Failure;
import adris.altoclef.tasksystem.Task;
import adris.altoclef.util.ItemTarget;
import adris.altoclef.util.CraftTarget;
import adris.altoclef.util.Dimension;
import adris.altoclef.util.RegistryCrafting;
import adris.altoclef.util.MiningRequirement;
import adris.altoclef.util.MinecraftItemIds;
import adris.altoclef.util.ShoppingPlans;
import adris.altoclef.util.helpers.StorageHelper;
import adris.altoclef.util.helpers.WorldHelper;
import adris.altoclef.tasksystem.layers.Layer;
import adris.altoclef.tasksystem.layers.TaskLayer;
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
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.Set;

/**
 * Gets items by working through a shopping list (docs/shopping-list.md): one step after the other, mining and crafting with their
 * process for the way that was chosen, the rest with the catalogue task (docs/procurement.md). The plan is made anew all the time, {@link PlanProgress} decides what to do
 * with it. Anything that doesn't work out falls back to the plain catalogue task, which finds its own way.
 */
@TaskLayer(Layer.L4)
public class ShoppingListTask extends ResourceTask {

    /** Ticks between two plans while a step is running. */
    private static final int REPLAN_TICKS = 5;
    /** Nothing left to do, but the goal is not reached either: give up the plan. */
    private static final int EMPTY_PLAN_TICKS = 100;

    private static final int DETOUR_TICKS = 20;
    /** A detour that takes longer is given up. */
    private static final int MAX_DETOUR_TICKS = 400;
    private static final double DETOUR_VEIN = 4;
    /** A trip this far (StationCosts) leads away: about 25 blocks, less up or down. */
    private static final double FAR = 100;
    /** Going back for a station costs at most this (StationCosts). */
    private static final double TAKE_ALONG_COST = 90;

    private final List<ItemTarget> goals;
    private final PlanProgress progress = new PlanProgress();
    /** Stations used so far → where the bot stood; the block scanner may not know a block just placed. */
    private final Map<String, Vec3d> usedStations = new HashMap<>();
    /** Counted as available as long as the step runs, else walking away from the table would change the plan. */
    private Set<String> stations = Set.of();
    private ShoppingPlan plan;
    private Task stepTask;
    private final WayChoices choices = new WayChoices();
    private FinderCache finder;
    /** What can be got in more than one way. */
    private Set<String> severalWays = Set.of();
    /** Renewed old answers of the finder per plan: while a step runs, when it ends. */
    private static final int RENEWALS = 2, RENEWALS_BETWEEN = 8;
    /** Failed steps, after that the plan is given up. */
    private static final int MAX_FAILED = 3;
    private int failedSteps;
    private static final int MEASURE_TICKS = 1200;
    private long nextMeasure = MEASURE_TICKS;
    private int plansMade;
    private long planNanos, slowestPlan;
    private Task fallback;
    /** Close by and may be taken along → where. */
    private final Map<String, BlockPos> stationsHere = new HashMap<>();
    private int stationItemsBefore;
    private Task takeAlong;
    /** Blocks a detour was made for, each one once. */
    private final Set<BlockPos> detours = new HashSet<>();
    private boolean onDetour;
    private CompletableFuture<PathEstimate.Result> detourSearch;
    private BlockPos detourPos;
    private String detourName;
    private ShoppingPlan.Step interrupted;
    private long nextDetour;
    private long stepStarted;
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
        if (mod.getModSettings().shouldUseShoppingList() && ShoppingPlans.planWithOffers(mod, goals).plan().isComplete()) {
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
        if (plan == null) plan = makePlan(mod, ShoppingPlans.stations(mod, usedStations), Set.of(), false, true);
        protectPlannedItems(mod);
        nextPlan = 0;
    }

    private ShoppingPlan makePlan(AltoClef mod, Set<String> stations, Set<String> ownStations, boolean keepTables, boolean between) {
        if (finder == null) finder = new FinderCache(ShoppingPlans.finder(mod));
        long start = System.nanoTime();
        Vec3d pos = mod.getPlayer().getPos();
        finder.update(ticks, pos.x, pos.y, pos.z, between ? RENEWALS_BETWEEN : RENEWALS);
        choices.update(ticks, between);
        ShoppingPlanner.Priced priced = ShoppingPlans.planWithOffers(mod, goals, stations, ownStations, keepTables, finder, choices);
        severalWays = priced.offers().keySet();
        measure(System.nanoTime() - start);
        for (WayChoices.Change change : choices.changes()) {
            Map<String, Object> fields = new LinkedHashMap<>();
            fields.put("item", change.name());
            fields.put("from", change.from() == null ? null : change.from().name());
            fields.put("to", change.to().describe());
            fields.put("offers", change.offers().stream().map(Offer::describe).toList());
            Diagnostics.note("way_choice", "Get " + change.name() + ": " + change.to().describe(), fields);
        }
        return priced.plan();
    }

    private void measure(long nanos) {
        plansMade++;
        planNanos += nanos;
        slowestPlan = Math.max(slowestPlan, nanos);
        if (ticks < nextMeasure) return;
        nextMeasure = ticks + MEASURE_TICKS;
        Diagnostics.note("plan_time", plansMade + " plans", Map.of("plans", plansMade, "averageMs", Math.round(planNanos / 1e4 / plansMade) / 100.0,
                "slowestMs", Math.round(slowestPlan / 1e4) / 100.0));
        plansMade = 0;
        planNanos = 0;
        slowestPlan = 0;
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
        boolean detourTooLong = onDetour && ticks - stepStarted > MAX_DETOUR_TICKS;
        boolean finished = stepTask != null && (stepTask.isFinished() || detourTooLong);
        if (stepTask == null || finished || (ticks >= nextPlan && inventorySettled())) {
            nextPlan = ticks + REPLAN_TICKS;
            boolean wasDetour = finished && onDetour;
            if (finished) onDetour = false;
            updateStationsHere(mod);
            if (finished) {
                progress.active().map(ShoppingPlan.Step::station).ifPresent(station -> usedStations.put(station, mod.getPlayer().getPos()));
            }
            if (stepTask == null || finished) stations = ShoppingPlans.stations(mod, usedStations);
            else countPlacedStation(mod);
            // On a trip it is too late to get wood for a table to take along.
            boolean onTrip = !finished && progress.active().map(ShoppingPlan.Step::isTrip).orElse(false);
            plan = makePlan(mod, stations, stationsHere.keySet(), plan != null && plan.tables() > 0 && !onTrip && !tripDone, stepTask == null || finished);
            tripDone |= onTrip;
            if (!plan.isComplete()) return giveUp("plan incomplete: " + String.join("; ", plan.problems()));
            // Of what can be collected now, the closest first. Not while a step runs, that would turn it around.
            Optional<ShoppingPlan.Step> goOn = wasDetour && interrupted != null && ShoppingPlans.canStartWith(mod, plan, interrupted, stations)
                    ? plan.steps().stream().filter(interrupted::sameWork).findFirst() : Optional.empty();
            if (goOn.isPresent()) {
                // Back to the iron, also if 3 of 8 are enough for the next thing.
                plan = plan.startingWith(goOn.get(), goOn.get().count());
            } else if (finished || stepTask == null) {
                plan = CollectOrder.closest(ShoppingPlans.readyToCollect(mod, plan, stations), step -> distance(mod, step))
                        .map(step -> plan.startingWith(step, step.count())).orElse(plan);
            }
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
            } else if (ticks >= nextDetour) {
                nextDetour = ticks + DETOUR_TICKS;
                detour(mod);
            }
        }
        emptySince = -1;
        return stepTask;
    }

    private static double distance(AltoClef mod, ShoppingPlan.Step step) {
        return ShoppingPlans.nearest(mod, step)
                .map(pos -> DoStuffInContainerTask.walkCost(mod.getPlayer().getPos(), WorldHelper.toVec3d(pos)))
                .orElse(Double.POSITIVE_INFINITY);
    }

    /** Coal beside the iron: take it now, as much as is there, then go on with the iron. */
    private void detour(AltoClef mod) {
        ShoppingPlan.Step running = progress.active().orElse(null);
        // Not away from the middle of a detour, and not while something else than collecting is going on.
        if (running == null || onDetour || running.kind() != ResourceInfo.Kind.MINE) return;
        if (detourSearch != null) {
            if (!detourSearch.isDone()) return;
            PathEstimate.Result way = detourSearch.join();
            detourSearch = null;
            // By distance it was close, that says little in a cave: 6 blocks took 286 ticks (2026-11-29 16:14).
            if (way.bestTicks().isPresent() && way.bestTicks().getAsDouble() <= CollectOrder.MAX_DETOUR) startDetour(mod, running);
            return;
        }
        List<ShoppingPlan.Step> ready = ShoppingPlans.readyToCollect(mod, plan, stations).stream()
                .filter(step -> ShoppingPlans.nearest(mod, step).map(pos -> !detours.contains(pos)).orElse(false)).toList();
        Optional<ShoppingPlan.Step> detour = CollectOrder.detour(ready, running, step -> distance(mod, step));
        if (detour.isEmpty()) return;
        detourPos = ShoppingPlans.nearest(mod, detour.get()).orElseThrow().toImmutable();
        detourName = detour.get().name();
        detours.add(detourPos);
        detourSearch = PathEstimate.find(mod, List.of(detourPos), detourPos);
    }

    private void startDetour(AltoClef mod, ShoppingPlan.Step running) {
        Optional<ShoppingPlan.Step> step = plan.steps().stream().filter(s -> s.name().equals(detourName)).findFirst();
        if (step.isEmpty()) return;
        // Only what is right there, not the whole amount from somewhere else.
        long there = mod.getBlockScanner().getKnownLocations(TaskCatalogue.minedBlocks(detourName)).stream()
                .filter(other -> other.isWithinDistance(detourPos, DETOUR_VEIN)).count();
        if (there == 0) return;
        interrupted = running;
        plan = plan.startingWith(step.get(), (int) Math.min(there, step.get().count()));
        progress.interruptFor(plan);
        onDetour = true;
        startStep(mod);
    }

    /**
     * The running step has just placed its station: gone from the inventory and not in the stations yet. Without this the plan
     * wanted wood for a new table while the bot was opening the one it had placed (2026-11-29 16:34).
     */
    private void countPlacedStation(AltoClef mod) {
        ShoppingPlan.Step step = progress.active().orElse(null);
        if (step == null || step.station() == null || stations.contains(step.station())) return;
        int count = MinecraftItemIds.item(step.station()).map(item -> mod.getItemStorage().getItemCountInventoryOnly(item)).orElse(0);
        if (count >= stationItemsBefore) return;
        Set<String> more = new HashSet<>(stations);
        more.add(step.station());
        stations = more;
    }

    /** The stations close enough to be taken along. One the plan counted on that is gone doesn't count any more. */
    private void updateStationsHere(AltoClef mod) {
        for (Map.Entry<String, BlockPos> here : Map.copyOf(stationsHere).entrySet()) {
            if (!mod.getChunkTracker().isChunkLoaded(here.getValue())) continue;
            if (!mod.getWorld().getBlockState(here.getValue()).isOf(blockOf(here.getKey()))) forgetStation(here.getKey());
        }
        stationsHere.clear();
        if (!mod.getModSettings().shouldTakeStationsAlong()) return;
        for (Block block : List.of(Blocks.CRAFTING_TABLE, Blocks.FURNACE, Blocks.SMITHING_TABLE)) {
            mod.getBlockScanner().getNearestBlock(mod.getPlayer().getPos(), block)
                    .filter(pos -> DoStuffInContainerTask.walkCost(mod.getPlayer().getPos(), WorldHelper.toVec3d(pos)) <= TAKE_ALONG_COST)
                    .filter(WorldHelper::canBreak)
                    .ifPresent(pos -> stationsHere.put(MinecraftItemIds.id(block.asItem()), pos.toImmutable()));
        }
    }

    private static Block blockOf(String station) {
        return MinecraftItemIds.item(station).map(Block::getBlockFromItem).orElse(Blocks.AIR);
    }

    private void forgetStation(String station) {
        Set<String> left = new HashSet<>(stations);
        left.remove(station);
        stations = left;
        stationsHere.remove(station);
        usedStations.remove(station);
    }

    /** While something is open or on the cursor, items are on the move. */
    private static boolean inventorySettled() {
        return StorageHelper.isPlayerInventoryOpen() && StorageHelper.getItemStackInCursorSlot().isEmpty();
    }

    /**
     * Like the portable crafting table of the speedrun: when a trip starts, take along what is needed again afterwards. Only if
     * the trip leads away, breaking and placing costs about as much as walking back 25 blocks.
     */
    private void takeStationAlong(AltoClef mod) {
        if (plan.steps().isEmpty() || stationsHere.isEmpty() || plan.steps().get(0).station() != null) return;
        if (tripDistance(mod) <= FAR) return;
        for (Map.Entry<String, BlockPos> here : stationsHere.entrySet()) {
            String station = here.getKey();
            BlockPos pos = here.getValue();
            Block block = blockOf(station);
            if (!plan.takeAlong(station) || !mod.getWorld().getBlockState(pos).isOf(block)) continue;
            // One is enough.
            if (mod.getItemStorage().hasItem(block.asItem())) continue;
            // Without a pickaxe a furnace drops nothing.
            if (!StorageHelper.miningRequirementMetInventory(MiningRequirement.getMinimumRequirementForBlock(block))) continue;
            takeAlong = new TakeBlockAlongTask(mod, block, pos);
            forgetStation(station);
            Diagnostics.note("take_along", "Taking along " + station, Map.of("station", station));
            return;
        }
    }

    /** How far away the things are that come before the next station is needed; unknown ones are far. */
    private double tripDistance(AltoClef mod) {
        double distance = 0;
        for (ShoppingPlan.Step step : plan.steps()) {
            if (step.station() != null) break;
            if (step.kind() == ResourceInfo.Kind.CRAFT) continue;
            distance = Math.max(distance, distance(mod, step));
        }
        return distance;
    }

    private void startStep(AltoClef mod) {
        stepStarted = ticks;
        ShoppingPlan.Step step = progress.active().orElseThrow();
        int have = mod.getItemStorage().getItemCountInventoryOnly(itemsOf(step.key()));
        stepTask = taskFor(mod, step, have + step.count());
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

    /** Mining and crafting by their process, all other ways by the catalogue task. */
    private static Task taskFor(AltoClef mod, ShoppingPlan.Step step, int total) {
        Item[] items = itemsOf(step.key());
        if (step.kind() == ResourceInfo.Kind.MINE && step.uses().isEmpty() && step.tools().isEmpty()) {
            Block[] blocks = TaskCatalogue.minedBlocks(step.name());
            // Without any its own task knows how (obsidian).
            if (blocks.length > 0 && items.length > 0) {
                return new MineProcess(blocks, new ItemTarget[]{new ItemTarget(items, total)}, MiningRequirement.values()[step.tier()],
                        step.dimension() == null ? null : Dimension.valueOf(step.dimension()));
            }
        }
        if (step.kind() == ResourceInfo.Kind.CRAFT && step.recipe() != null) {
            List<CraftTarget> crafts = RegistryCrafting.craftTargets(mod, items, step.recipe(), step.count());
            if (!crafts.isEmpty()) return new CraftProcess(crafts);
        }
        return TaskCatalogue.getItemTask(step.name(), total);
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
        if (child == takeAlong) takeAlong = null;
        else if (fallback == null && child == stepTask) stepFailed(childFailure);
        else super.onChildFailed(child, childFailure);
    }

    /** Another way, as long as there is one. If nothing helps, the plain task may know one, and if that fails too, so do we. */
    private void stepFailed(Failure why) {
        ShoppingPlan.Step step = progress.active().orElse(null);
        if (step == null || ++failedSteps >= MAX_FAILED) {
            giveUp("step failed: " + why.detail());
            return;
        }
        Diagnostics.note("plan_step_failed", step.name() + " failed: " + why.detail(), Map.of("step", step.name(), "kind", step.kind().name(), "why", why.detail()));
        if (severalWays.contains(step.name())) choices.block(step.name(), step.kind());
        progress.abandon();
        stepTask = null;
        onDetour = false;
        nextPlan = 0;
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
