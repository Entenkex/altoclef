package adris.altoclef.chains;

import adris.altoclef.AltoClef;
import adris.altoclef.Settings;
import adris.altoclef.tasks.resources.CollectFoodTask;
import adris.altoclef.services.EatingService;
import adris.altoclef.tasksystem.TaskRunner;
import adris.altoclef.tasksystem.scheduler.Proposal;
import adris.altoclef.util.helpers.*;

@SuppressWarnings("OptionalUsedAsFieldOrParameterType")
public class FoodChain extends SingleTaskChain {
    private final EatingService eating = new EatingService();
    private boolean needsFood = false;

    public FoodChain(TaskRunner runner) {
        super(runner);
        runner.addService(eating);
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

    public boolean isTryingToEat() {
        return eating.isTryingToEat();
    }

    public boolean needsToEat() {
        return eating.needsToEat();
    }

    public boolean hasFood() {
        return eating.hasFood();
    }

    public void shouldStop(boolean shouldStopInput) {
        eating.shouldStop(shouldStopInput);
    }

    public boolean isShouldStop() {
        return eating.isShouldStop();
    }
}
