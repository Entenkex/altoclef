package adris.altoclef.botstate;

import java.util.EnumMap;
import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/**
 * State shared between task sources, services and tasks (docs/task-architecture.md 2.3). Owners
 * {@link #provide} their flags, everyone else only reads them here instead of calling each other.
 */
public class BotState {

    public enum Flag {
        /** The bot should eat now (it may still have to wait for the use key). */
        NEEDS_TO_EAT,
        /** Holding the use key to eat. */
        EATING,
        /** Falling fast enough for a bucket save. */
        FALLING,
        /** A bucket save is going on, including picking the water up again. */
        BUCKET_SAVE,
        /** Eating a chorus fruit to get down safely. */
        CHORUS_FRUIT,
        SHIELDING,
        /** Running from a creeper / building a wall. */
        ACROBATICS,
        PUTTING_OUT_FIRE,
        /** The user task (even interrupted) is here to kill mobs. */
        FARMING_MOBS
    }

    private final Map<Flag, BooleanSupplier> flags = new EnumMap<>(Flag.class);
    private final UseKeyArbiter useKey = new UseKeyArbiter();
    private final InteractionPause interactionPause;
    private TaskHints hints = new TaskHints();
    private long tick;
    private long eatingInterruptedUntil = -1;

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

    // ------------------------------------------------------------------ flags

    /** Called once by the owner of the flag. */
    public void provide(Flag flag, BooleanSupplier value) {
        if (flags.put(flag, value) != null) throw new IllegalStateException(flag + " already has an owner");
    }

    public boolean is(Flag flag) {
        BooleanSupplier value = flags.get(flag);
        return value != null && value.getAsBoolean();
    }

    public boolean needsToEat() {
        return is(Flag.NEEDS_TO_EAT);
    }

    public boolean isEating() {
        return is(Flag.EATING);
    }

    /** Falling or saving a fall: no attacking, no interacting. */
    public boolean isLanding() {
        return is(Flag.FALLING) || is(Flag.BUCKET_SAVE) || is(Flag.CHORUS_FRUIT);
    }

    // ------------------------------------------------------------------ hints

    /** Replaces all hints with those of the tasks that ran this tick (root first). */
    public void collectHints(Iterable<?> activePath) {
        TaskHints collected = new TaskHints();
        for (Object task : activePath) {
            if (task instanceof ProvidesHints provider) {
                collected.collectingFrom(task.getClass().getSimpleName());
                provider.hints(collected);
            }
        }
        hints = collected;
    }

    public TaskHints hints() {
        return hints;
    }

    /** Stop eating for a moment (eating looks stuck); the next tick of the eating service lets go of the key. */
    public void interruptEating() {
        eatingInterruptedUntil = tick + 1;
    }

    public boolean isEatingSuppressed() {
        return hints.isEatingSuppressed() || tick <= eatingInterruptedUntil;
    }

    // ------------------------------------------------------------------ arbiters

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
        hints = new TaskHints();
        eatingInterruptedUntil = -1;
    }
}
