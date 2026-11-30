package adris.altoclef.util;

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

    private static Task get(ItemTarget target) {
        if (target.isCatalogueItem() || target.getMatches().length == 1) return TaskCatalogue.getItemTask(target);
        // Any of several, the catalogue has to know them under one name.
        Set<String> items = new HashSet<>();
        for (Item item : target.getMatches()) items.add(MinecraftItemIds.id(item));
        return RegistryCrafting.anyOf(items, target.getTargetCount()).map(any -> (Task) TaskCatalogue.getItemTask(any)).orElse(null);
    }
}
