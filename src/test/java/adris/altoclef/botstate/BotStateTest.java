package adris.altoclef.botstate;

import adris.altoclef.botstate.BotState.Flag;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class BotStateTest {

    private final BotState state = new BotState(p -> {
    });

    @Test
    void flagsAreLiveAndHaveOneOwner() {
        boolean[] falling = {false};
        assertFalse(state.is(Flag.FALLING)); // nobody provides it yet
        state.provide(Flag.FALLING, () -> falling[0]);
        assertFalse(state.isLanding());
        falling[0] = true;
        assertTrue(state.isLanding());
        assertThrows(IllegalStateException.class, () -> state.provide(Flag.FALLING, () -> false));
    }

    @Test
    void hintsDisappearWithTheTask() {
        ProvidesHints bedCycle = TaskHints::suppressEating;
        state.collectHints(List.of("other task", bedCycle));
        assertTrue(state.isEatingSuppressed());
        state.collectHints(List.of("other task"));
        assertFalse(state.isEatingSuppressed());
    }

    @Test
    void deepestHintWins() {
        ProvidesHints parent = h -> h.forceFieldRange(5);
        ProvidesHints child = h -> h.forceFieldRange(2);
        state.collectHints(List.of(parent, child));
        assertEquals(2, state.hints().getForceFieldRange());
        state.collectHints(List.of());
        assertEquals(Double.POSITIVE_INFINITY, state.hints().getForceFieldRange());
    }

    @Test
    void hintsAreLoggedWithTheirTask() {
        state.collectHints(List.of(new Cycle()));
        assertEquals("Cycle", state.hints().toLog().get("suppressEating"));
    }

    @Test
    void interruptedEatingResumes() {
        state.nextTick();
        state.interruptEating();
        assertTrue(state.isEatingSuppressed());
        state.nextTick();
        assertTrue(state.isEatingSuppressed()); // the eating service sees it once
        state.nextTick();
        assertFalse(state.isEatingSuppressed());
    }

    @Test
    void resetDropsHints() {
        state.collectHints(List.of(new Cycle()));
        state.interruptEating();
        state.reset();
        assertFalse(state.isEatingSuppressed());
    }

    private static class Cycle implements ProvidesHints {
        @Override
        public void hints(TaskHints hints) {
            hints.suppressEating();
        }
    }
}
