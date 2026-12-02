package adris.altoclef.util;

import adris.altoclef.AltoClef;
import adris.altoclef.TaskCatalogue;
import adris.altoclef.planning.ResourceInfo;
import adris.altoclef.planning.ShoppingPlan;
import adris.altoclef.tasks.L2_Processes.container.TakeProcess;
import adris.altoclef.tasks.L2_Processes.crafting.CraftProcess;
import adris.altoclef.tasks.L2_Processes.entity.HuntProcess;
import adris.altoclef.tasks.L2_Processes.mining.HarvestProcess;
import adris.altoclef.tasks.L2_Processes.mining.MineProcess;
import adris.altoclef.tasks.L2_Processes.mining.PickupProcess;
import adris.altoclef.tasksystem.Task;
import net.minecraft.block.Block;
import net.minecraft.item.Item;

import java.util.List;
import java.util.Optional;
import java.util.Set;

/** The task that carries out a step of a plan (docs/procurement.md). */
public final class PlanSteps {

    private PlanSteps() {
    }

    /** Null if it may be anywhere. */
    private static Dimension dimension(ShoppingPlan.Step step) {
        return step.dimension() == null ? null : Dimension.valueOf(step.dimension());
    }

    /** The items a step brings. */
    public static Item[] items(String key) {
        if (key.startsWith("@")) return TaskCatalogue.getItemMatches(key.substring(1));
        return MinecraftItemIds.item(key).map(item -> new Item[]{item}).orElse(new Item[0]);
    }

    /**
     * @param total how many there should be in the inventory afterwards
     * @param kept  item ids it must not use up ({@link ShoppingPlan#keptFrom})
     * @return empty if only its catalogue task knows how (obsidian, wool, blaze rods, ...)
     */
    public static Optional<Task> task(AltoClef mod, ShoppingPlan.Step step, int total, Set<String> kept) {
        Item[] items = items(step.key());
        if (items.length == 0) return Optional.empty();
        if (step.kind() == ResourceInfo.Kind.MINE && step.uses().isEmpty() && step.tools().isEmpty()) {
            Block[] blocks = TaskCatalogue.minedBlocks(step.name());
            if (blocks.length == 0) return Optional.empty();
            return Optional.of(new MineProcess(blocks, new ItemTarget[]{new ItemTarget(items, total)}, MiningRequirement.values()[step.tier()], dimension(step)));
        }
        if (step.kind() == ResourceInfo.Kind.DROP) return Optional.of(new PickupProcess(new ItemTarget(items, total)));
        if (step.kind() == ResourceInfo.Kind.CONTAINER) {
            return Containers.nearestWith(mod, items).map(container -> new TakeProcess(container.getBlockPos(), new ItemTarget(items, total)));
        }
        if (step.kind() == ResourceInfo.Kind.CROP) {
            Block[] crops = TaskCatalogue.cropBlocks(step.name());
            Item[] seeds = TaskCatalogue.cropSeeds(step.name());
            if (crops.length > 0 && seeds.length > 0) return Optional.of(new HarvestProcess(new ItemTarget(items, total), crops, seeds, dimension(step)));
        }
        if (step.kind() == ResourceInfo.Kind.MOB) {
            Class<?> mob = TaskCatalogue.mobClass(step.name());
            if (mob != null) return Optional.of(new HuntProcess(mob, HuntProcess::hasDrops, dimension(step), new ItemTarget(items, total)));
        }
        if (step.kind() == ResourceInfo.Kind.CRAFT && step.recipe() != null) {
            List<CraftTarget> crafts = RegistryCrafting.craftTargets(mod, items, step.recipe(), step.count(), kept);
            if (!crafts.isEmpty()) return Optional.of(new CraftProcess(crafts));
        }
        return Optional.empty();
    }
}
