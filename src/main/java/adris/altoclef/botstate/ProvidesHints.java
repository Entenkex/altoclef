package adris.altoclef.botstate;

/**
 * A task that influences other sources / services while it is on the active path, see {@link TaskHints}.
 * Must not have side effects.
 */
public interface ProvidesHints {
    void hints(TaskHints hints);
}
