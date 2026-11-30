package adris.altoclef.sources;

import adris.altoclef.AltoClef;
import adris.altoclef.Settings;
import adris.altoclef.botstate.BotState;
import adris.altoclef.tasks.L3_Goals.resources.CollectFoodTask;
import adris.altoclef.services.EatingService;
import adris.altoclef.tasksystem.TaskRunner;
import adris.altoclef.tasksystem.scheduler.Proposal;
import adris.altoclef.util.helpers.*;

@SuppressWarnings("OptionalUsedAsFieldOrParameterType")
public class FoodSource extends SingleTaskSource {
    private final EatingService eating = new EatingService();
    private boolean needsFood = false;

    public FoodSource(TaskRunner runner) {
        super(runner);
        runner.addService(eating);
        BotState state = runner.getMod().getBotState();
        state.provide(BotState.Flag.NEEDS_TO_EAT, eating::needsToEat);
        state.provide(BotState.Flag.EATING, eating::isTryingToEat);
    }

    @Override
    protected void onTaskFinish(AltoClef mod) {
        // Nothing.
    }

    @Override
    public Proposal propose() {
        // Not while something speaks against eating (shielding, falling, lava, ...): then don't hunt for food either.
        if (eating.isBlocked()) return Proposal.NONE;

        Settings settings = AltoClef.getInstance().getModSettings();
        int foodScore = eating.foodScore();
        if (needsFood || foodScore < settings.getMinimumFoodAllowed()) {
            needsFood = foodScore < settings.getFoodUnitsToCollect();

            // Only collect if we don't have enough food.
            // If the user inputs invalid settings, the bot would get stuck here.
            if (foodScore < settings.getFoodUnitsToCollect()) {
                setTask(new CollectFoodTask(settings.getFoodUnitsToCollect()));
                return Proposal.survival(0.55, "collect_food");
            }
        }
        return Proposal.NONE;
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
