package adris.altoclef.tasksystem;

/**
 * Runs every tick while the runner is active and never takes control of the player (docs/task-architecture.md 2.2).
 * Services run before the task sources are asked, in registration order.
 */
public interface BackgroundService {

    String getName();

    void tick();
}
