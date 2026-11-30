package adris.altoclef.util;

import adris.altoclef.TaskCatalogue;
import adris.altoclef.tasksystem.Task;
import adris.altoclef.tasksystem.requirements.ItemRequirement;
import adris.altoclef.tasksystem.requirements.Requirement;
import adris.altoclef.tasksystem.requirements.RequirementProvider;

/** Gets what tasks require with the catalogue. */
public final class CatalogueRequirements implements RequirementProvider {

    @Override
    public Task get(Requirement requirement) {
        if (requirement instanceof ItemRequirement item) return TaskCatalogue.getItemTask(item.target());
        return null;
    }
}
