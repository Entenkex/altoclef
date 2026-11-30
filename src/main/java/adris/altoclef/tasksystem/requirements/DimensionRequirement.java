package adris.altoclef.tasksystem.requirements;

import adris.altoclef.util.Dimension;
import adris.altoclef.util.helpers.WorldHelper;

/** Being in a dimension. */
public record DimensionRequirement(Dimension dimension) implements Requirement {

    @Override
    public boolean isMet() {
        return WorldHelper.getCurrentDimension() == dimension;
    }

    @Override
    public String describe() {
        return "dimension: " + dimension;
    }
}
