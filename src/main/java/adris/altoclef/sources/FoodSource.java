package adris.altoclef.sources;

import adris.altoclef.AltoClef;
import adris.altoclef.botstate.BotState;
import adris.altoclef.planning.Finder;
import adris.altoclef.planning.FoodNeed;
import adris.altoclef.planning.WayChoices;
import adris.altoclef.tasks.L4_Plans.ShoppingListTask;
import adris.altoclef.tasks.L3_Goals.resources.CollectFoodTask;
import adris.altoclef.services.EatingService;
import adris.altoclef.tasks.L2_Processes.smelting.ExtraSmelting;
import adris.altoclef.tasksystem.IGetsFood;
import adris.altoclef.tasksystem.Task;
import adris.altoclef.tasksystem.TaskRunner;
import adris.altoclef.tasksystem.scheduler.Proposal;
import adris.altoclef.util.InventoryManager;
import adris.altoclef.util.ItemTarget;
import adris.altoclef.util.ShoppingPlans;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/** Food for tasks without a shopping list, if it has nearly run out; the list weighs it itself (docs/procurement.md 2.5). */
public class FoodSource extends SingleTaskSource {
    private final EatingService eating = new EatingService();
    private static final int LOOK_TICKS = 100, LOOK_TICKS_URGENT = 40, LOOK_TICKS_FAILED = 2400;
    private int nextLook;
    private boolean urgent;
    /** What is being got. */
    private ItemTarget wanted;

    public FoodSource(TaskRunner runner) {
        super(runner);
        runner.addService(eating);
        BotState state = runner.getMod().getBotState();
        state.provide(BotState.Flag.NEEDS_TO_EAT, eating::needsToEat);
        state.provide(BotState.Flag.EATING, eating::isTryingToEat);
    }

    @Override
    protected void onTaskFinish(AltoClef mod) {
        if (mainTask.isFailed()) nextLook = LOOK_TICKS_FAILED;
        // Stops it too: else the food stays protected, and protected food isn't eaten.
        setTask(null);
    }

    @Override
    public Proposal propose() {
        // Not while something speaks against eating (shielding, falling, lava, ...): then don't hunt for food either.
        if (eating.isBlocked()) return Proposal.NONE;
        AltoClef mod = AltoClef.getInstance();
        Task user = mod.getUserTaskSource().getCurrentTask();
        boolean othersDo = user != null && user.thisOrChildSatisfies(task -> task instanceof IGetsFood food && food.getsFood());
        if (othersDo) {
            setTask(null);
            return Proposal.NONE;
        }
        if (--nextLook <= 0) {
            FoodNeed need = InventoryManager.foodNeed(mod, List.of());
            nextLook = need.isUrgent() ? LOOK_TICKS_URGENT : LOOK_TICKS;
            if (mainTask != null && urgent && need.relieved()) setTask(null);
            else if (!isSmelting()) look(mod, need);
        }
        return mainTask == null ? Proposal.NONE : Proposal.survival(0.55, "collect_food");
    }

    /** What is in the furnace isn't in the inventory, it would look as if it were missing. */
    private boolean isSmelting() {
        return mainTask != null && mainTask.thisOrChildSatisfies(task -> task instanceof ExtraSmelting.Holder);
    }

    /** The cheapest; another one if something better turns up on the way. */
    private void look(AltoClef mod, FoodNeed need) {
        if (!mod.getModSettings().shouldUseShoppingList()) {
            if (mainTask == null && need.isUrgent()) setTask(new CollectFoodTask(mod.getModSettings().getFoodUnitsToCollect()));
            return;
        }
        Set<String> stations = ShoppingPlans.stations(mod, Map.of());
        Finder finder = ShoppingPlans.finder(mod);
        Optional<InventoryManager.Food> best = InventoryManager.food(mod, need, List.of(), stations, finder, new WayChoices());
        if (best.isEmpty()) return;
        if (mainTask != null && !InventoryManager.isClearlyCheaper(best.get(), ShoppingPlans.price(mod, wanted, stations, finder, new WayChoices(), false))) return;
        ShoppingListTask.forWishes(mod, List.of(best.get().target())).ifPresent(task -> {
            wanted = best.get().target();
            setTask(task);
            urgent = need.isUrgent();
        });
    }

    @Override
    public boolean isActive() {
        // We're always checking for food.
        return true;
    }

    @Override
    public String getName() {
        return "Food";
    }

    @Override
    protected void onStop() {
        super.onStop();
        eating.stopEat();
    }
}
