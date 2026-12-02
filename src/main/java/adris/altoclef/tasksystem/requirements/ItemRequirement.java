package adris.altoclef.tasksystem.requirements;

import adris.altoclef.AltoClef;
import adris.altoclef.util.ItemTarget;
import adris.altoclef.util.helpers.StorageHelper;

import java.util.Arrays;

/** Any of some items, so many of them. */
public record ItemRequirement(ItemTarget target) implements Requirement {

    @Override
    public boolean isMet() {
        return StorageHelper.itemTargetsMet(AltoClef.getInstance(), target);
    }

    @Override
    public String describe() {
        return target.toString();
    }

    @Override
    public boolean equals(Object obj) {
        return obj instanceof ItemRequirement other && Arrays.equals(other.target.getMatches(), target.getMatches());
    }

    @Override
    public int hashCode() {
        return Arrays.hashCode(target.getMatches());
    }
}
