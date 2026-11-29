package adris.altoclef.botstate;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class InteractionPauseTest {

    private boolean paused;
    private final InteractionPause pause = new InteractionPause(p -> paused = p);

    @Test
    void endsWithTheLastOwner() {
        pause.pause("shield");
        pause.pause("eat");
        pause.resume("shield");
        assertTrue(paused);
        pause.resume("eat");
        assertFalse(paused);
    }

    @Test
    void resumingWithoutPausingDoesNotUndoOthers() {
        pause.pause("shield");
        pause.resume("portal");
        assertTrue(paused);
    }

    @Test
    void clear() {
        pause.pause("shield");
        pause.clear();
        assertFalse(paused);
        assertTrue(pause.owners().isEmpty());
    }
}
