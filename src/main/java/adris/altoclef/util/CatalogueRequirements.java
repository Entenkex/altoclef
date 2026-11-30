package adris.altoclef.util;

import adris.altoclef.AltoClef;
import adris.altoclef.TaskCatalogue;
import adris.altoclef.tasks.L3_Goals.dimension.DefaultGoToDimensionTask;
import adris.altoclef.tasks.L3_Goals.resources.SatisfyMiningRequirementTask;
import adris.altoclef.tasksystem.Task;
import adris.altoclef.tasksystem.requirements.DimensionRequirement;
import adris.altoclef.tasksystem.requirements.ItemRequirement;
import adris.altoclef.tasksystem.requirements.Requirement;
import adris.altoclef.tasksystem.requirements.RequirementProvider;
import adris.altoclef.tasksystem.requirements.ToolRequirement;
import net.minecraft.item.Item;

import java.util.HashSet;
import java.util.Optional;
import java.util.Set;

/** Gets what tasks require, with the catalogue. */
public final class CatalogueRequirements implements RequirementProvider {

    @Override
    public Task get(Requirement requirement) {
        if (requirement instanceof ItemRequirement item) return get(item.target());
        if (requirement instanceof ToolRequirement tool) return new SatisfyMiningRequirementTask(tool.level());
        if (requirement instanceof DimensionRequirement place) return new DefaultGoToDimensionTask(place.dimension());
        return null;
    }

    /** What has to be in the inventory for it, empty if it isn't about items. */
    public static Optional<ItemTarget> wanted(Requirement requirement) {
        if (requirement instanceof ToolRequirement tool) return Optional.of(new ItemTarget(tool.level().getMinimumPickaxe(), 1));
        if (!(requirement instanceof ItemRequirement item)) return Optional.empty();
        ItemTarget target = item.target();
        if (target.isCatalogueItem() || target.getMatches().length == 1) return Optional.of(target);
        Set<String> items = new HashSet<>();
        for (Item any : target.getMatches()) items.add(MinecraftItemIds.id(any));
        int there = AltoClef.getInstance().getItemStorage().getItemCount(target.getMatches());
        // One kind of it: so many more than there are of that.
        return RegistryCrafting.oneOf(items, target.getTargetCount()).map(one -> one.isCatalogueItem() ? one
                : new ItemTarget(one, target.getTargetCount() - there + AltoClef.getInstance().getItemStorage().getItemCount(one.getMatches())));
    }

    private static Task get(ItemTarget target) {
        if (target.isCatalogueItem() || target.getMatches().length == 1) return TaskCatalogue.getItemTask(target);
        // Any of several: as the recipes do.
        Set<String> items = new HashSet<>();
        for (Item item : target.getMatches()) items.add(MinecraftItemIds.id(item));
        return RegistryCrafting.oneOf(items, target.getTargetCount()).map(any -> (Task) TaskCatalogue.getItemTask(any)).orElse(null);
    }
}
