package adris.altoclef.tasksystem.requirements;

import adris.altoclef.util.MiningRequirement;
import adris.altoclef.util.helpers.StorageHelper;

/** A pickaxe at least this good. */
public record ToolRequirement(MiningRequirement level) implements Requirement {

    @Override
    public boolean isMet() {
        return StorageHelper.miningRequirementMet(level);
    }

    @Override
    public String describe() {
        return "pickaxe: " + level;
    }
}
