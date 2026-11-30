package adris.altoclef.tasksystem.requirements;

import adris.altoclef.util.Dimension;
import adris.altoclef.util.ItemTarget;
import adris.altoclef.util.MiningRequirement;

import java.util.ArrayList;
import java.util.List;

/** What a task registers in {@code Task.requirements}. Fetched in this order. */
public final class Requirements {

    private final List<Requirement> all = new ArrayList<>();

    public Requirements add(Requirement requirement) {
        all.add(requirement);
        return this;
    }

    /** Nothing if the target is null or empty. */
    public Requirements items(ItemTarget target) {
        return ItemTarget.nullOrEmpty(target) ? this : add(new ItemRequirement(target));
    }

    /** A pickaxe; nothing for HAND. */
    public Requirements tool(MiningRequirement level) {
        return level == MiningRequirement.HAND ? this : add(new ToolRequirement(level));
    }

    public Requirements dimension(Dimension dimension) {
        return add(new DimensionRequirement(dimension));
    }

    public List<Requirement> missing() {
        return all.stream().filter(requirement -> !requirement.isMet()).toList();
    }
}
