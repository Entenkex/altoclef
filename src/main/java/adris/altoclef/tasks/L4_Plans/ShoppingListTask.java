package adris.altoclef.tasks.L4_Plans;

import adris.altoclef.tasks.L3_Goals.ResourceTask;
import adris.altoclef.AltoClef;
import adris.altoclef.Debug;
import adris.altoclef.TaskCatalogue;
import adris.altoclef.diagnostics.Diagnostics;
import adris.altoclef.mining.PathEstimate;
import adris.altoclef.multiversion.item.ItemVer;
import adris.altoclef.planning.CollectOrder;
import adris.altoclef.planning.FinderCache;
import adris.altoclef.planning.FoodNeed;
import adris.altoclef.planning.Offer;
import adris.altoclef.planning.PlanProgress;
import adris.altoclef.planning.ResourceInfo;
import adris.altoclef.planning.ShoppingPlan;
import adris.altoclef.planning.ShoppingPlanner;
import adris.altoclef.planning.ToolWear;
import adris.altoclef.planning.WayChoices;
import adris.altoclef.tasks.L2_Processes.container.DoStuffInContainerTask;
import adris.altoclef.tasks.L2_Processes.container.LookIntoContainerTask;
import adris.altoclef.tasks.L2_Processes.construction.TakeBlockAlongTask;
import adris.altoclef.tasksystem.Failure;
import adris.altoclef.tasksystem.FailReason;
import adris.altoclef.tasksystem.IGetsFood;
import adris.altoclef.tasksystem.requirements.ItemRequirement;
import adris.altoclef.tasksystem.requirements.Requirement;
import adris.altoclef.tasksystem.requirements.RequirementCollector;
import adris.altoclef.tasksystem.requirements.ToolRequirement;
import adris.altoclef.tasksystem.Task;
import adris.altoclef.util.ItemTarget;
import adris.altoclef.util.CatalogueRequirements;
import adris.altoclef.util.Containers;
import adris.altoclef.util.InventoryManager;
import adris.altoclef.util.PlanSteps;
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
import net.minecraft.item.Items;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

import java.util.HashMap;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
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
public class ShoppingListTask extends ResourceTask implements RequirementCollector, IGetsFood {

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
    /** What tasks below require and the plan didn't know of, got before everything else. */
    private final Map<Requirement, ItemTarget> wishes = new LinkedHashMap<>();
    /** Ticks between two looks at the food: between steps, while one runs. */
    private static final int FOOD_BETWEEN = 20, FOOD_RUNNING = 40;
    /** After food couldn't be had. */
    private static final int FOOD_PAUSE = 2400;
    /** Weighs food too. Not for what a task requires, there somebody else does. */
    private final boolean withFood;
    /** One of the wishes: food, got by the way or before everything else. */
    private ItemRequirement food;
    private boolean foodUrgent, foodCooks;
    private long nextFood;
    /** One of the wishes: instead of a tool that is nearly broken, or a spare one. Planned alone. */
    private ItemRequirement tool;
    /** Null: a spare one. */
    private Item wornTool;
    private long nextTool;
    /** One of the wishes: building blocks, by the way. */
    private ItemRequirement blocks;
    private long nextBlocks;
    /** The planner can't get these. */
    private final Set<Requirement> refused = new HashSet<>();
    /** How often the same thing was missing since a step got finished. */
    private final Map<Requirement, Integer> asked = new HashMap<>();
    private static final int MAX_ASKED = 3;
    /** The running step waits for it. */
    private Requirement missing;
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
    private static final int MAX_LOOK_TICKS = 300;
    private final Set<BlockPos> lookedInto = new HashSet<>();
    private Task look;
    private long lookUntil;
    private CompletableFuture<PathEstimate.Result> detourSearch;
    private BlockPos detourPos;
    private String detourName;
    private ResourceInfo.Kind detourKind;
    private ShoppingPlan.Step interrupted;
    private long nextDetour;
    private long stepStarted;
    private long ticks;
    private long nextPlan;
    private long emptySince = -1;
    /** Was on a trip: tables come along only if the wood is there. */
    private boolean tripDone;

    private ShoppingListTask(List<ItemTarget> goals, boolean withFood) {
        super(goals.toArray(new ItemTarget[0]));
        this.goals = List.copyOf(goals);
        this.withFood = withFood;
    }

    /**
     * The shopping list if the planner can work everything out (and is enabled), otherwise the plain catalogue task.
     */
    public static Task getItems(AltoClef mod, List<ItemTarget> goals) {
        return list(mod, goals, true).orElseGet(() -> plain(goals));
    }

    /** A list for something a task requires, empty if the planner can't work it out or is off. */
    public static Optional<Task> forWishes(AltoClef mod, List<ItemTarget> goals) {
        return list(mod, goals, false);
    }

    private static Optional<Task> list(AltoClef mod, List<ItemTarget> goals, boolean withFood) {
        return mod.getModSettings().shouldUseShoppingList() && ShoppingPlans.planWithOffers(mod, goals).plan().isComplete()
                ? Optional.of(new ShoppingListTask(goals, withFood)) : Optional.empty();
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

    /**
     * What a task below requires isn't fetched there: the plan is made anew. What the step itself uses is in the plan anyway (it got lost), the
     * rest becomes a wish.
     */
    @Override
    public boolean collect(Task asking, Requirement requirement) {
        if (fallback != null || takeAlong != null || look != null || stepTask == null || refused.contains(requirement)) return false;
        // What is in the furnace isn't in the inventory, such a step can't be left.
        ResourceInfo.Kind kind = progress.active().map(ShoppingPlan.Step::kind).orElse(null);
        if (kind == null || kind == ResourceInfo.Kind.SMELT || kind == ResourceInfo.Kind.SMITH) return false;
        Optional<ItemTarget> wanted = CatalogueRequirements.wanted(requirement);
        if (wanted.isEmpty()) return false;
        if (requirement.equals(missing)) return true;
        missing = requirement;
        boolean inPlan = asking == stepTask && (requirement instanceof ToolRequirement || !isStation(wanted.get()));
        if (!inPlan) wishes.put(requirement, wanted.get());
        Diagnostics.note("plan_requirement", "Needed for the step: " + requirement.describe(), Map.of("requirement", requirement.describe(),
                "step", String.valueOf(stepTask), "wish", !inPlan));
        return true;
    }

    private static boolean isStation(ItemTarget target) {
        return target.matches(Items.CRAFTING_TABLE) || target.matches(Items.FURNACE) || target.matches(Items.SMITHING_TABLE);
    }

    /** The step that ran into it is left, the new plan gets it first. */
    private void handleMissing() {
        Requirement requirement = missing;
        missing = null;
        if (asked.merge(requirement, 1, Integer::sum) > MAX_ASKED) {
            asked.clear();
            wishes.remove(requirement);
            stepFailed(new Failure(FailReason.NOT_POSSIBLE, requirement.describe() + " is missing again and again", toString()));
            return;
        }
        leaveStep();
    }

    @Override
    public boolean getsFood() {
        return withFood && fallback == null;
    }

    /**
     * Food as a wish: taken if it costs no more than it is worth. While a step runs only if it can't wait.
     */
    private void weighFood(AltoClef mod, boolean between) {
        if (!withFood || ticks < nextFood || finder == null) return;
        if (!between) {
            ResourceInfo.Kind kind = progress.active().map(ShoppingPlan.Step::kind).orElse(null);
            // Items are on the move.
            if (onDetour || kind == null || kind.fromRecipe() || kind == ResourceInfo.Kind.SMITH || !inventorySettled()) return;
        }
        nextFood = ticks + (between ? FOOD_BETWEEN : FOOD_RUNNING);
        FoodNeed need = InventoryManager.foodNeed(mod, goals);
        // Being on the way for it, that it is above the minimum again is no reason to stop. What is being cooked isn't in the inventory.
        boolean enough = foodUrgent ? need.relieved() : foodCooks ? between && !need.cook() : need.missing() == 0;
        if (food != null && enough) {
            dropFood("enough");
            if (!between) leaveStep();
            return;
        }
        if (need.worth() == 0 || !between && !need.isUrgent()) return;
        Optional<InventoryManager.Food> found = InventoryManager.food(mod, need, goals, stations, finder, choices);
        if (food != null && (foodUrgent || !need.isUrgent())) {
            double now = price(mod, food.target());
            if (!foodUrgent && now > 2 * need.worth()) {
                dropFood("too expensive now");
            } else if (found.isEmpty() || !InventoryManager.isClearlyCheaper(found.get(), now)) {
                return;
            }
        }
        if (found.isEmpty()) return;
        InventoryManager.Food best = found.get();
        if (food != null) wishes.remove(food);
        food = new ItemRequirement(best.target());
        foodUrgent |= need.isUrgent();
        foodCooks = best.cooks();
        wishes.put(food, best.target());
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("wanted", best.target().toString());
        fields.put("why", best.cooks() ? "cook" : need.kind().name().toLowerCase(Locale.ROOT));
        fields.put("price", Math.round(best.price()));
        fields.put("worth", need.isUrgent() ? "any" : String.valueOf(Math.round(need.worth())));
        fields.put("missing", need.missing());
        Diagnostics.note("food_wish", "Food: " + best.target(), fields);
        if (!between) leaveStep();
    }

    /** Tools that are nearly broken: if a new one costs no more than it is worth. Only between steps, and only with what is known. */
    private void weighTool(AltoClef mod) {
        if (!withFood || ticks < nextTool || finder == null) return;
        nextTool = ticks + FOOD_BETWEEN;
        if (tool != null && wornTool == null) return;
        List<InventoryManager.WornTool> worn = InventoryManager.wornTools(mod, goals);
        if (tool != null) {
            Optional<InventoryManager.WornTool> still = worn.stream().filter(other -> other.item() == wornTool).findFirst();
            if (still.isEmpty()) dropTool("not worn any more");
            else if (toolPrice(mod, tool.target(), false) > 2 * still.get().worth()) dropTool("too expensive now");
            return;
        }
        for (InventoryManager.WornTool next : worn) {
            double price = toolPrice(mod, next.target(), true);
            if (price > next.worth()) continue;
            wishTool(next.target(), next.item(), Map.of("wanted", next.target().toString(), "uses", next.uses(), "price", Math.round(price),
                    "worth", Math.round(next.worth())));
            return;
        }
    }

    /** What is there for the goals has to be collected again if the tool takes it. */
    private double toolPrice(AltoClef mod, ItemTarget target, boolean known) {
        return ShoppingPlans.price(mod, target, goals, stations, finder, choices, known);
    }

    /**
     * The pickaxes don't last for the plan: make spare ones first.
     *
     * @return true if one is wished for now
     */
    private boolean wishSpare(AltoClef mod) {
        if (!withFood || tool != null || foodUrgent || ticks < nextTool - FOOD_BETWEEN || !plan.isComplete()) return false;
        Optional<ToolWear.Spare> spare = ToolWear.spare(plan, InventoryManager.toolUses(mod));
        Optional<Item> item = spare.flatMap(s -> MinecraftItemIds.item(s.item()));
        if (item.isEmpty()) return false;
        ItemTarget target = new ItemTarget(item.get(), mod.getItemStorage().getItemCountInventoryOnly(item.get()) + spare.get().count());
        wishTool(target, null, Map.of("wanted", target.toString(), "why", "spare"));
        return true;
    }

    private void wishTool(ItemTarget target, Item worn, Map<String, Object> fields) {
        tool = new ItemRequirement(target);
        wornTool = worn;
        wishes.put(tool, target);
        Diagnostics.note("tool_wish", "Tool: " + target, fields);
    }

    /** Building blocks if they run out, by the way: with the goals in one plan. */
    private void weighBlocks(AltoClef mod) {
        if (!withFood || ticks < nextBlocks || finder == null) return;
        nextBlocks = ticks + FOOD_BETWEEN;
        if (blocks != null) {
            if (price(mod, blocks.target()) > 2 * mod.getModSettings().getBuildingBlockTicks()) dropBlocks("too expensive now");
            return;
        }
        Optional<InventoryManager.Blocks> found = InventoryManager.buildingBlocks(mod, goals, stations, finder, choices);
        if (found.isEmpty()) return;
        blocks = new ItemRequirement(found.get().target());
        wishes.put(blocks, found.get().target());
        Diagnostics.note("blocks_wish", "Blocks: " + found.get().target(), Map.of("wanted", found.get().target().toString(),
                "price", Math.round(found.get().price()), "worth", mod.getModSettings().getBuildingBlockTicks()));
    }

    private void dropBlocks(String why) {
        Diagnostics.note("blocks_wish_done", "Blocks: " + why, Map.of("wanted", blocks.target().toString(), "why", why));
        wishes.remove(blocks);
        blocks = null;
    }

    private void pauseBlocks(String why) {
        dropBlocks(why);
        nextBlocks = ticks + FOOD_PAUSE;
    }

    private void dropTool(String why) {
        Diagnostics.note("tool_wish_done", "Tool: " + why, Map.of("wanted", tool.target().toString(), "why", why));
        wishes.remove(tool);
        tool = null;
    }

    private void pauseTool(String why) {
        dropTool(why);
        nextTool = ticks + FOOD_PAUSE;
    }

    private double price(AltoClef mod, ItemTarget target) {
        return ShoppingPlans.price(mod, target, stations, finder, choices, false);
    }

    private void dropFood(String why) {
        Diagnostics.note("food_wish_done", "Food: " + why, Map.of("wanted", food.target().toString(), "why", why));
        wishes.remove(food);
        food = null;
        foodUrgent = false;
        foodCooks = false;
    }

    private void pauseFood(String why) {
        dropFood(why);
        nextFood = ticks + FOOD_PAUSE;
    }

    private void leaveStep() {
        progress.abandon();
        stepTask = null;
        onDetour = false;
        nextPlan = 0;
    }

    /** What is wished for, then the goals. */
    private List<ItemTarget> wanted() {
        // Alone, with what its steps turned out to need: what is closer by would be collected before it, and what is collected for the goals would
        // count for them first (cobblestone for a pickaxe).
        ItemRequirement alone = foodUrgent ? food : tool;
        if (alone != null) {
            List<ItemTarget> result = new ArrayList<>();
            wishes.forEach((wish, target) -> {
                if (wish == alone || wish != food && wish != tool && wish != blocks) result.add(target);
            });
            return result;
        }
        List<ItemTarget> result = new ArrayList<>(wishes.values());
        result.addAll(goals);
        return result;
    }

    private ShoppingPlan makePlan(AltoClef mod, Set<String> stations, Set<String> ownStations, boolean keepTables, boolean between) {
        if (finder == null) finder = new FinderCache(ShoppingPlans.finder(mod));
        long start = System.nanoTime();
        Vec3d pos = mod.getPlayer().getPos();
        finder.update(ticks, pos.x, pos.y, pos.z, between ? RENEWALS_BETWEEN : RENEWALS);
        choices.update(ticks, between);
        ShoppingPlanner.Priced priced = ShoppingPlans.planWithOffers(mod, wanted(), stations, ownStations, keepTables, finder, choices);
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
        // Food for the bot and what it is cooked from, as far as that can be eaten: protected it wouldn't be.
        Set<String> eaten = new HashSet<>();
        for (int i = plan.steps().size() - 1; i >= 0; i--) {
            ShoppingPlan.Step step = plan.steps().get(i);
            boolean forFood = food != null && Arrays.stream(PlanSteps.items(step.key())).anyMatch(food.target()::matches) || eaten.contains(step.key());
            if (forFood) eaten.add(step.key());
            else keys.add(step.key());
            for (String used : step.uses().keySet()) {
                if (forFood && Arrays.stream(PlanSteps.items(used)).allMatch(ItemVer::isFood)) eaten.add(used);
                else keys.add(used);
            }
        }
        for (String key : keys) {
            for (Item item : PlanSteps.items(key)) {
                if (!mod.getModSettings().isThrowaway(item)) mod.getBehaviour().addProtectedItems(item);
            }
        }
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
        wishes.keySet().removeIf(Requirement::isMet);
        if (food != null && !wishes.containsKey(food)) dropFood("got it");
        if (tool != null && !wishes.containsKey(tool)) dropTool("got it");
        if (blocks != null && !wishes.containsKey(blocks)) dropBlocks("got it");
        if (stepTask != null && !stepTask.isFinished()) weighFood(mod, false);
        if (missing != null) {
            handleMissing();
            if (fallback != null) return fallback;
        }
        if (look != null) {
            if (!look.isFinished() && ticks < lookUntil) {
                setDebugState("Looking into a chest");
                return look;
            }
            look = null;
            nextPlan = 0;
        }
        boolean detourTooLong = onDetour && ticks - stepStarted > MAX_DETOUR_TICKS;
        boolean finished = stepTask != null && (stepTask.isFinished() || detourTooLong);
        if (stepTask == null || finished || (ticks >= nextPlan && inventorySettled())) {
            nextPlan = ticks + REPLAN_TICKS;
            boolean wasDetour = finished && onDetour;
            if (finished) {
                onDetour = false;
                asked.clear();
            }
            updateStationsHere(mod);
            if (finished) {
                progress.active().map(ShoppingPlan.Step::station).ifPresent(station -> usedStations.put(station, mod.getPlayer().getPos()));
            }
            if (stepTask == null || finished) {
                stations = ShoppingPlans.stations(mod, usedStations);
                weighFood(mod, true);
                weighTool(mod);
                weighBlocks(mod);
            }
            else countPlacedStation(mod);
            // On a trip it is too late to get wood for a table to take along.
            boolean onTrip = !finished && progress.active().map(ShoppingPlan.Step::isTrip).orElse(false);
            plan = makePlan(mod, stations, stationsHere.keySet(), plan != null && plan.tables() > 0 && !onTrip && !tripDone, stepTask == null || finished);
            tripDone |= onTrip;
            if ((stepTask == null || finished) && wishSpare(mod)) plan = makePlan(mod, stations, stationsHere.keySet(), false, true);
            if (!plan.isComplete() && !wishes.isEmpty()) {
                // Not with the planner: it is fetched where it is needed.
                refused.addAll(wishes.keySet());
                refused.remove(food);
                refused.remove(tool);
                refused.remove(blocks);
                wishes.clear();
                if (food != null) pauseFood("can't be planned");
                if (tool != null) pauseTool("can't be planned");
                if (blocks != null) pauseBlocks("can't be planned");
                plan = makePlan(mod, stations, stationsHere.keySet(), false, true);
            }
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
                if (lookIntoChest(mod)) return look;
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

    /** A chest close by nobody has looked into: each one once, while something is collected. */
    private boolean lookIntoChest(AltoClef mod) {
        ResourceInfo.Kind running = progress.active().map(ShoppingPlan.Step::kind).orElse(null);
        if (onDetour || running != ResourceInfo.Kind.MINE && running != ResourceInfo.Kind.DROP) return false;
        Optional<BlockPos> chest = Containers.nearestUnknown(mod, CollectOrder.DETOUR, lookedInto);
        if (chest.isEmpty()) return false;
        BlockPos pos = chest.get().toImmutable();
        lookedInto.add(pos);
        look = new LookIntoContainerTask(pos);
        lookUntil = ticks + MAX_LOOK_TICKS;
        Diagnostics.note("look_into", "Looking into the chest at " + pos.toShortString(), Map.of("pos", pos.toShortString()));
        return true;
    }

    /** Coal beside the iron: take it now, as much as is there, then go on with the iron. */
    private void detour(AltoClef mod) {
        ShoppingPlan.Step running = progress.active().orElse(null);
        // Not away from the middle of a detour, and not while something else than collecting is going on.
        if (running == null || onDetour || running.kind() != ResourceInfo.Kind.MINE && !running.kind().isLimited()) return;
        if (detourSearch != null) {
            if (!detourSearch.isDone()) return;
            PathEstimate.Result way = detourSearch.join();
            detourSearch = null;
            // By distance it was close, that says little in a cave: 6 blocks took 286 ticks (2026-11-29 16:14).
            if (way.bestTicks().isPresent() && way.bestTicks().getAsDouble() <= CollectOrder.MAX_DETOUR) startDetour(mod, running);
            return;
        }
        List<ShoppingPlan.Step> ready = ShoppingPlans.readyToCollect(mod, plan, stations).stream()
                // What drops from the running step is picked up by it.
                .filter(step -> !step.key().equals(running.key()))
                .filter(step -> ShoppingPlans.nearest(mod, step).map(pos -> !detours.contains(pos)).orElse(false)).toList();
        Optional<ShoppingPlan.Step> detour = CollectOrder.detour(ready, running, step -> distance(mod, step));
        if (detour.isEmpty()) return;
        detourPos = ShoppingPlans.nearest(mod, detour.get()).orElseThrow().toImmutable();
        detourName = detour.get().name();
        detourKind = detour.get().kind();
        detours.add(detourPos);
        detourSearch = PathEstimate.find(mod, List.of(detourPos), detourPos);
    }

    private void startDetour(AltoClef mod, ShoppingPlan.Step running) {
        Optional<ShoppingPlan.Step> step = plan.steps().stream().filter(s -> s.name().equals(detourName) && s.kind() == detourKind).findFirst();
        if (step.isEmpty()) return;
        // Only what is right there, not the whole amount from somewhere else.
        long there = step.get().kind().isLimited() ? step.get().count() : mod.getBlockScanner().getKnownLocations(TaskCatalogue.minedBlocks(detourName)).stream()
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
        int have = mod.getItemStorage().getItemCountInventoryOnly(PlanSteps.items(step.key()));
        Set<String> kept = plan.keptFrom(step, RegistryCrafting.inventoryAndGrid(mod));
        stepTask = PlanSteps.task(mod, step, have + step.count(), kept).orElseGet(() -> TaskCatalogue.getItemTask(step.name(), have + step.count()));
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
        fields.put("kept", kept);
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
        if (child == takeAlong) takeAlong = null;
        else if (child == look) look = null;
        else if (fallback == null && child == stepTask) stepFailed(childFailure);
        else super.onChildFailed(child, childFailure);
    }

    /** Another way, as long as there is one. If nothing helps, the plain task may know one, and if that fails too, so do we. */
    private void stepFailed(Failure why) {
        ShoppingPlan.Step step = progress.active().orElse(null);
        if (food != null || tool != null || blocks != null) {
            // Not a reason to give up the goal.
            if (step != null) choices.block(step.name(), step.kind());
            if (food != null) pauseFood("step failed: " + why.detail());
            if (tool != null) pauseTool("step failed: " + why.detail());
            if (blocks != null) pauseBlocks("step failed: " + why.detail());
            leaveStep();
            return;
        }
        if (step == null || ++failedSteps >= MAX_FAILED) {
            giveUp("step failed: " + why.detail());
            return;
        }
        Diagnostics.note("plan_step_failed", step.name() + " failed: " + why.detail(), Map.of("step", step.name(), "kind", step.kind().name(), "why", why.detail()));
        if (severalWays.contains(step.name()) || step.kind().isLimited()) choices.block(step.name(), step.kind());
        leaveStep();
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
