package adris.altoclef.tasks.L3_Goals.resources;

import adris.altoclef.AltoClef;
import adris.altoclef.combat.EndermanHuntConfig;
import adris.altoclef.combat.HuntPolicy;
import adris.altoclef.diagnostics.Diagnostics;
import adris.altoclef.tasks.L3_Goals.ResourceTask;
import adris.altoclef.tasks.L1_Actions.entity.HitEndermanTask;
import adris.altoclef.tasks.L1_Actions.movement.GetWithinRangeOfBlockTask;
import adris.altoclef.tasks.L1_Actions.movement.RunAwayFromHostilesTask;
import adris.altoclef.tasks.L1_Actions.movement.TravelExploreTask;
import adris.altoclef.tasksystem.IFarmsMobs;
import adris.altoclef.tasksystem.Task;
import adris.altoclef.util.Dimension;
import adris.altoclef.util.ItemTarget;
import adris.altoclef.util.helpers.WorldHelper;
import adris.altoclef.tasksystem.layers.Layer;
import adris.altoclef.tasksystem.layers.TaskLayer;
import net.minecraft.block.Blocks;
import net.minecraft.entity.mob.EndermanEntity;
import net.minecraft.item.Items;
import net.minecraft.util.math.BlockPos;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@TaskLayer(Layer.L3)
public class KillEndermanTask extends ResourceTask implements IFarmsMobs {

    private final int _count;

    private final HuntPolicy<EndermanEntity> policy;
    private final Task retreatTask = new RunAwayFromHostilesTask(20, true);
    private HuntPolicy.Decision<EndermanEntity> last = null;
    private int maxAngrySeen = 0;

    public KillEndermanTask(int count) {
        super(new ItemTarget(Items.ENDER_PEARL, count));
        _count = count;
        EndermanHuntConfig config = EndermanHuntConfig.get();
        policy = new HuntPolicy<>(config.maxAngry.get(), config.startHealth.get(), config.retreatHealth.get(),
                config.maxRecoverSeconds.get() * 20L);
        forceDimension(Dimension.NETHER);
    }

    @Override
    protected boolean shouldAvoidPickingUp(AltoClef mod) {
        return false;
    }

    @Override
    protected void onResourceStart(AltoClef mod) {

    }

    @Override
    protected Task onResourceTick(AltoClef mod) {
        // Dimension
        if (!mod.getEntityTracker().entityFound(EndermanEntity.class)) {
            if (WorldHelper.getCurrentDimension() != Dimension.NETHER) {
                return getToCorrectDimensionTask(mod);
            }
            //nearest warped forest related block
            Optional<BlockPos> nearest = mod.getBlockScanner().getNearestBlock(Blocks.TWISTING_VINES, Blocks.TWISTING_VINES_PLANT, Blocks.WARPED_HYPHAE, Blocks.WARPED_NYLIUM);
            if (nearest.isPresent()) {
                if (WorldHelper.inRangeXZ(nearest.get(), mod.getPlayer().getBlockPos(), 40)) {
                    setDebugState("Waiting for endermen to spawn...");
                    return null;
                }

                setDebugState("Getting to warped forest biome");
                return new GetWithinRangeOfBlockTask(nearest.get(), 35);
            }

            setDebugState("Warped forest biome not found");
            return new TravelExploreTask("endermen");
        }


        boolean nether = WorldHelper.getCurrentDimension() == Dimension.NETHER;
        List<HuntPolicy.Target<EndermanEntity>> targets = new ArrayList<>();
        for (EndermanEntity entity : mod.getEntityTracker().getTrackedEntities(EndermanEntity.class)) {
            if (!entity.isAlive() || (nether && entity.getY() >= 125)) continue;
            double distance = entity.distanceTo(mod.getPlayer());
            // They teleport: one that is right here can be hit, even if there was no path to it before.
            boolean reachable = distance < 5 || mod.getEntityTracker().isEntityReachable(entity);
            targets.add(new HuntPolicy.Target<>(entity, distance, entity.isAngry(), reachable));
        }
        HuntPolicy.Decision<EndermanEntity> decision = policy.decide(targets, mod.getPlayer().getHealth(), mod.getBotState().tick());
        logDecision(decision);

        switch (decision.action()) {
            case FIGHT -> {
                return new HitEndermanTask(decision.target());
            }
            case RETREAT -> {
                setDebugState("Too many angry endermen or low health (" + decision.angry() + " angry), retreating");
                return retreatTask;
            }
            case RECOVER -> {
                setDebugState("Recovering before the next enderman");
                return null;
            }
            default -> {
                setDebugState("No enderman to fight");
                return new TravelExploreTask("endermen");
            }
        }
    }

    private void logDecision(HuntPolicy.Decision<EndermanEntity> decision) {
        maxAngrySeen = Math.max(maxAngrySeen, decision.angry());
        if (last != null && last.action() == decision.action() && last.angry() == decision.angry()) return;
        last = decision;
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("action", decision.action().name());
        fields.put("angry", decision.angry());
        fields.put("maxAngrySeen", maxAngrySeen);
        Diagnostics.note("hunt", "Enderman hunt: " + decision.action() + ", " + decision.angry() + " angry", fields);
    }

    @Override
    protected void onResourceStop(AltoClef mod, Task interruptTask) {

    }

    @Override
    protected boolean isEqualResource(ResourceTask other) {
        if (other instanceof KillEndermanTask task) {
            return task._count == _count;
        }
        return false;
    }

    @Override
    protected String toDebugStringName() {
        return "Hunting endermen for pearls - " + AltoClef.getInstance().getItemStorage().getItemCount(Items.ENDER_PEARL) + "/" + _count;
    }
}