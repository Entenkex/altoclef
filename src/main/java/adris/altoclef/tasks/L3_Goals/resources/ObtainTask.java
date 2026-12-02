package adris.altoclef.tasks.L3_Goals.resources;

import adris.altoclef.AltoClef;
import adris.altoclef.TaskCatalogue;
import adris.altoclef.planning.FinderCache;
import adris.altoclef.planning.ShoppingPlan;
import adris.altoclef.planning.WayChoices;
import adris.altoclef.tasks.L2_Processes.crafting.CraftProcess;
import adris.altoclef.tasks.L3_Goals.ResourceTask;
import adris.altoclef.tasksystem.FailReason;
import adris.altoclef.tasksystem.Failure;
import adris.altoclef.tasksystem.Task;
import adris.altoclef.tasksystem.layers.Layer;
import adris.altoclef.tasksystem.layers.TaskLayer;
import adris.altoclef.util.ItemTarget;
import adris.altoclef.util.PlanSteps;
import adris.altoclef.util.RegistryCrafting;
import adris.altoclef.util.ShoppingPlans;
import net.minecraft.item.Item;
import net.minecraft.util.math.Vec3d;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Gets a catalogue entry in the cheapest of its ways (docs/procurement.md): the ways are data, there is no class per item. What the way needs
 * is fetched as a requirement of its process.
 */
@TaskLayer(Layer.L3)
public class ObtainTask extends ResourceTask {

    /** Ticks between two looks for a better way. */
    private static final int CHOOSE_TICKS = 20;
    private static final int RENEWALS = 2;
    private static final int MAX_FAILED = 3;

    private final String name;
    private final ItemTarget target;
    private final WayChoices choices = new WayChoices();
    private FinderCache finder;
    private ShoppingPlan.Step step;
    private Task way;
    private long ticks;
    private long nextChoice;
    private int failed;

    /** @param name catalogue entry */
    public ObtainTask(String name, int count) {
        super(new ItemTarget(name, count));
        this.name = name;
        target = new ItemTarget(name, count);
    }

    @Override
    protected void onResourceStart(AltoClef mod) {
        nextChoice = 0;
    }

    @Override
    protected Task onResourceTick(AltoClef mod) {
        ticks++;
        boolean done = way == null || way.isFinished();
        // Crafting isn't chosen anew in the middle, items are on the move then.
        boolean crafting = way instanceof CraftProcess && way.isActive();
        if (done || !crafting && ticks >= nextChoice) {
            nextChoice = ticks + CHOOSE_TICKS;
            choose(mod, done);
        }
        return way;
    }

    private void choose(AltoClef mod, boolean between) {
        if (finder == null) finder = new FinderCache(ShoppingPlans.finder(mod));
        Vec3d pos = mod.getPlayer().getPos();
        finder.update(ticks, pos.x, pos.y, pos.z, RENEWALS);
        choices.update(ticks, between);
        ShoppingPlan plan = ShoppingPlans.planWithOffers(mod, List.of(target), ShoppingPlans.stations(mod, Map.of()), Set.of(), false, finder, choices).plan();
        // What it needs in turn comes first in the plan, the process requires that itself.
        Optional<ShoppingPlan.Step> last = plan.steps().stream().filter(s -> s.name().equals(name)).reduce((a, b) -> b);
        if (last.isEmpty()) {
            way = null;
            return;
        }
        step = last.get();
        Item[] items = PlanSteps.items(step.key());
        Optional<Task> next = Optional.empty();
        if (step.recipe() != null && step.recipe().startsWith("any:")) {
            // Which one depends on what is found.
            next = RegistryCrafting.missingForAny(mod, items, step.count()).map(material -> (Task) TaskCatalogue.getItemTask(material));
        }
        if (next.isEmpty()) next = PlanSteps.task(mod, step, mod.getItemStorage().getItemCountInventoryOnly(items) + step.count(), Set.of());
        if (next.isEmpty()) {
            fail(FailReason.NOT_POSSIBLE, "no task for " + step.kind() + " " + name);
            return;
        }
        if (way == null || !next.get().equals(way)) way = next.get();
        setDebugState(step.kind() + " " + step.count());
    }

    @Override
    protected void onChildFailed(Task child, Failure failure) {
        if (child != way || ++failed >= MAX_FAILED) {
            super.onChildFailed(child, failure);
            return;
        }
        choices.block(step.name(), step.kind());
        way = null;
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
        return other instanceof ObtainTask task && task.name.equals(name);
    }

    @Override
    protected String toDebugStringName() {
        return "Obtain";
    }
}
