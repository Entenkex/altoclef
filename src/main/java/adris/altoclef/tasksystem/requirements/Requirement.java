package adris.altoclef.tasksystem.requirements;

/**
 * Something a task needs before it can start (docs/material-ownership.md): what, never how to get it.
 * <p>
 * Equal requirements ask for the same thing, however much of it: the one that is being fetched is recognised by that.
 */
public interface Requirement {

    /** Asked every tick; what is on the cursor or in an open grid counts as there. */
    boolean isMet();

    /** For the log and the debug state. */
    String describe();
}
