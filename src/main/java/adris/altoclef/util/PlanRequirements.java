package adris.altoclef.util;

import adris.altoclef.AltoClef;
import adris.altoclef.tasks.L4_Plans.ShoppingListTask;
import adris.altoclef.tasksystem.Task;
import adris.altoclef.tasksystem.requirements.Requirement;
import adris.altoclef.tasksystem.requirements.RequirementProvider;

import java.util.List;

/** Gets what tasks require with a shopping list, as long as that is on and knows how; otherwise with the catalogue. */
public final class PlanRequirements implements RequirementProvider {

    private final CatalogueRequirements catalogue = new CatalogueRequirements();

    @Override
    public Task get(Requirement requirement) {
        return CatalogueRequirements.wanted(requirement)
                .flatMap(wanted -> ShoppingListTask.forWishes(AltoClef.getInstance(), List.of(wanted)))
                .orElseGet(() -> catalogue.get(requirement));
    }

    @Override
    public Task getBelow(Requirement requirement) {
        return catalogue.get(requirement);
    }
}
