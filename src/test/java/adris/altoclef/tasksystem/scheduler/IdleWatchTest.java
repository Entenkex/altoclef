package adris.altoclef.tasksystem.scheduler;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class IdleWatchTest {

    private final IdleWatch<String> watch = new IdleWatch<>(100, 200);

    @Test
    void mutesASourceThatRunsNothing() {
        for (int t = 0; t < 100; t++) assertFalse(watch.ran("world", Tier.SURVIVAL, false, t));
        assertTrue(watch.ran("world", Tier.SURVIVAL, false, 100));
        assertTrue(watch.isMuted("world", 101));
        assertFalse(watch.isMuted("mobs", 101));
        assertTrue(watch.isMuted("world", 299));
        assertFalse(watch.isMuted("world", 300));
    }

    @Test
    void aTaskOrAnotherSourceRestartsTheClock() {
        for (int t = 0; t < 1000; t++) assertFalse(watch.ran("world", Tier.SURVIVAL, t % 99 == 0, t));
        for (int t = 1000; t < 2000; t++) assertFalse(watch.ran(t % 2 == 0 ? "world" : "mobs", Tier.SURVIVAL, false, t));
    }

    @Test
    void emergenciesAndUserTasksAreNeverMuted() {
        for (int t = 0; t < 500; t++) {
            assertFalse(watch.ran("mlg", Tier.EMERGENCY, false, t));
        }
        for (int t = 500; t < 1000; t++) {
            assertFalse(watch.ran("user", Tier.NORMAL, false, t));
        }
    }

    @Test
    void reset() {
        for (int t = 0; t <= 100; t++) watch.ran("world", Tier.SURVIVAL, false, t);
        watch.reset();
        assertFalse(watch.isMuted("world", 101));
    }
}
