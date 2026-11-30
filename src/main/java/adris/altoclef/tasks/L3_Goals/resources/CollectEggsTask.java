package adris.altoclef.tasks.L3_Goals.resources;

import adris.altoclef.AltoClef;
import adris.altoclef.tasks.L3_Goals.ResourceTask;
import adris.altoclef.tasks.L1_Actions.entity.DoToClosestEntityTask;
import adris.altoclef.tasks.L3_Goals.dimension.DefaultGoToDimensionTask;
import adris.altoclef.tasks.L1_Actions.movement.GetToEntityTask;
import adris.altoclef.tasksystem.Task;
import adris.altoclef.util.Dimension;
import adris.altoclef.util.helpers.WorldHelper;
import adris.altoclef.tasksystem.layers.Layer;
import adris.altoclef.tasksystem.layers.TaskLayer;
import net.minecraft.entity.passive.ChickenEntity;
import net.minecraft.item.Items;

@TaskLayer(Layer.L3)
public class CollectEggsTask extends ResourceTask {

    private final int _count;

    private final DoToClosestEntityTask _waitNearChickens;

    private AltoClef _mod;

    public CollectEggsTask(int targetCount) {
        super(Items.EGG, targetCount);
        _count = targetCount;
        _waitNearChickens = new DoToClosestEntityTask(chicken -> new GetToEntityTask(chicken, 5), ChickenEntity.class);
    }

    @Override
    protected boolean shouldAvoidPickingUp(AltoClef mod) {
        return false;
    }

    @Override
    protected void onResourceStart(AltoClef mod) {
        _mod = mod;
    }

    @Override
    protected Task onResourceTick(AltoClef mod) {
        // Wrong dimension check.
        if (_waitNearChickens.wasWandering() && WorldHelper.getCurrentDimension() != Dimension.OVERWORLD) {
            setDebugState("Going to right dimension.");
            return new DefaultGoToDimensionTask(Dimension.OVERWORLD);
        }
        // Just wait around chickens.
        setDebugState("Waiting around chickens. Yes.");
        return _waitNearChickens;
    }

    @Override
    protected void onResourceStop(AltoClef mod, Task interruptTask) {

    }

    @Override
    protected boolean isEqualResource(ResourceTask other) {
        return other instanceof CollectEggsTask;
    }

    @Override
    protected String toDebugStringName() {
        return "Collecting " + _count + " eggs.";
    }
}
