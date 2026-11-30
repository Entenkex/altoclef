package adris.altoclef.tasksystem.requirements;

import adris.altoclef.tasksystem.Task;

/**
 * Knows how to get what a task requires, so that the task needn't know a task of a higher layer. Set on start, see {@link #set}.
 */
public interface RequirementProvider {

    /**
     * Asked every tick while it is missing; an equal task goes on.
     *
     * @return null if it can't be got
     */
    Task get(Requirement requirement);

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
