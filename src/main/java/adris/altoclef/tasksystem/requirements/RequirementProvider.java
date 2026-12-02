package adris.altoclef.tasksystem.requirements;

import adris.altoclef.tasksystem.Task;

/**
 * Knows how to get what a task requires, so that the task needn't know a task of a higher layer. Set on start, see {@link #set}.
 */
public interface RequirementProvider {

    /**
     * Asked once, again if the task is finished and it is still missing.
     *
     * @return null if it can't be got
     */
    Task get(Requirement requirement);

    /** The same below a {@link RequirementCollector} that didn't want it. */
    default Task getBelow(Requirement requirement) {
        return get(requirement);
    }

    RequirementProvider NONE = requirement -> null;

    static void set(RequirementProvider provider) {
        Holder.provider = provider == null ? NONE : provider;
    }

    static RequirementProvider get() {
        return Holder.provider;
    }

    final class Holder {
        private static volatile RequirementProvider provider = NONE;

        private Holder() {
        }
    }
}
