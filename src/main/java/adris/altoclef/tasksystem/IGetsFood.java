package adris.altoclef.tasksystem;

/** Takes care of food itself, nothing else has to get it meanwhile. */
public interface IGetsFood {
    default boolean getsFood() {
        return true;
    }
}
