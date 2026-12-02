package adris.altoclef.tasksystem.requirements;

import adris.altoclef.tasksystem.Task;

/**
 * A task that gets what the tasks below it require: one plan instead of getting things inside of getting things
 * (docs/procurement.md 2.3). The nearest one above is asked.
 */
public interface RequirementCollector {

    /**
     * Asked every tick while it is missing.
     *
     * @param asking waits meanwhile; it will be stopped and started again
     * @return false: not me, it is fetched below the asking task
     */
    boolean collect(Task asking, Requirement requirement);
}
