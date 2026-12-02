package adris.altoclef.tasks.L2_Processes.entity;

import adris.altoclef.AltoClef;
import adris.altoclef.tasks.L1_Actions.entity.KillEntitiesTask;
import adris.altoclef.tasks.L1_Actions.movement.PickupDroppedItemTask;
import adris.altoclef.tasks.L1_Actions.movement.TravelExploreTask;
import adris.altoclef.tasks.L1_Actions.slot.EnsureFreeCursorSlotTask;
import adris.altoclef.tasksystem.IFarmsMobs;
import adris.altoclef.tasksystem.Task;
import adris.altoclef.tasksystem.layers.Layer;
import adris.altoclef.tasksystem.layers.TaskLayer;
import adris.altoclef.tasksystem.requirements.Requirements;
import adris.altoclef.util.Dimension;
import adris.altoclef.util.DropOrMine;
import adris.altoclef.util.ItemTarget;
import adris.altoclef.util.WantedDrops;
import adris.altoclef.util.helpers.StorageHelper;
import adris.altoclef.util.helpers.WorldHelper;
import net.minecraft.entity.Entity;
import net.minecraft.entity.passive.PassiveEntity;
import net.minecraft.util.math.Vec3d;

import java.util.Arrays;
import java.util.Optional;
import java.util.function.Predicate;

/**
 * Gets an exact amount of what a kind of mob drops: kills one after the other, picks up, explores if none is known (docs/procurement.md).
 * The dimension is required, it gets nothing itself.
 */
@TaskLayer(Layer.L2)
public class HuntProcess extends Task implements IFarmsMobs {

    private final Class<?> mobClass;
    private final Predicate<Entity> hunted;
    /** Null if it may be anywhere. */
    private final Dimension dimension;
    private final ItemTarget[] targets;
    private final WantedDrops drops;
    private final Task kill;
    private final Task pickup;
    private boolean pickingUp;

    /**
     * @param dimension where to look if none is known here, null: where the bot is
     * @param targets   how many there should be in the inventory
     */
    public HuntProcess(Class<?> mobClass, Predicate<Entity> hunted, Dimension dimension, ItemTarget... targets) {
        this.mobClass = mobClass;
        this.hunted = hunted;
        this.dimension = dimension;
        this.targets = targets;
        drops = new WantedDrops(targets);
        kill = new KillEntitiesTask(hunted, mobClass);
        pickup = new PickupDroppedItemTask(targets, true);
    }

    /** Young animals drop nothing. */
    public static boolean hasDrops(Entity mob) {
        return !(mob instanceof PassiveEntity animal && animal.isBaby());
    }

    /** A mob to kill or something to pick up. */
    public boolean isAnyKnown() {
        AltoClef mod = AltoClef.getInstance();
        return !mod.getEntityTracker().getReachable(mobClass, hunted).isEmpty() || mod.getEntityTracker().itemDropped(targets);
    }

    @Override
    protected void requirements(Requirements requirements) {
        if (dimension != null && WorldHelper.getCurrentDimension() != dimension && !isAnyKnown()) requirements.dimension(dimension);
    }

    @Override
    protected void onStart() {
        AltoClef.getInstance().getBehaviour().push();
        AltoClef.getInstance().getBehaviour().addProtectedItems(ItemTarget.getMatches(targets));
        pickingUp = false;
    }

    @Override
    protected Task onTick() {
        AltoClef mod = AltoClef.getInstance();
        if (StorageHelper.itemTargetsMetInventory(targets) && !isFinished()) {
            setDebugState("Moving from cursor");
            return new EnsureFreeCursorSlotTask();
        }
        Vec3d pos = mod.getPlayer().getPos();
        Optional<Double> mob = mod.getEntityTracker().getReachable(mobClass, hunted).stream().map(entity -> (double) entity.distanceTo(mod.getPlayer())).min(Double::compare);
        pickingUp = DropOrMine.dropBeforeMob(pickingUp, drops.distance(mod, pos), mob.orElse(Double.POSITIVE_INFINITY), drops.nearby(mod, pos), drops.stillNeeded(mod));
        if (pickingUp) {
            setDebugState("Picking up");
            return pickup;
        }
        if (mob.isEmpty()) {
            setDebugState("Searching for mob...");
            return new TravelExploreTask();
        }
        setDebugState("Killing");
        return kill;
    }

    @Override
    protected void onStop(Task interruptTask) {
        AltoClef.getInstance().getBehaviour().pop();
    }

    @Override
    public boolean isFinished() {
        return StorageHelper.itemTargetsMetInventoryNoCursor(targets);
    }

    @Override
    protected boolean isEqual(Task other) {
        return other instanceof HuntProcess process && process.mobClass.equals(mobClass) && process.dimension == dimension && Arrays.equals(process.targets, targets);
    }

    @Override
    protected String toDebugString() {
        return "Hunt " + mobClass.getSimpleName() + " for " + Arrays.toString(targets);
    }
}
