package adris.altoclef.botstate;

import java.util.function.Consumer;

/**
 * State shared between task sources, services and tasks (docs/task-architecture.md 2.3).
 */
public class BotState {

    private final UseKeyArbiter useKey = new UseKeyArbiter();
    private final InteractionPause interactionPause;
    private long tick;

    public BotState(Consumer<Boolean> interactionPaused) {
        this.interactionPause = new InteractionPause(interactionPaused);
    }

    /** Start of a runner tick. */
    public void nextTick() {
        tick++;
    }

    public long tick() {
        return tick;
    }

    public UseKeyArbiter useKey() {
        return useKey;
    }

    public InteractionPause interactionPause() {
        return interactionPause;
    }

    /** The runner stopped. */
    public void reset() {
        useKey.reset();
        interactionPause.clear();
    }
}
