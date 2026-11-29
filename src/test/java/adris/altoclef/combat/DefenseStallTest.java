package adris.altoclef.combat;

import adris.altoclef.combat.DefenseStall.State;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class DefenseStallTest {

    private final DefenseStall stall = new DefenseStall(() -> 1200, 24, 600, 400, 2400);

    private State run(long from, long to, double x, boolean inControl) {
        State state = State.NORMAL;
        for (long t = from; t < to; t++) state = stall.update(x, 0, inControl, t);
        return state;
    }

    @Test
    void aLongFightInOnePlaceIsLeft() {
        assertEquals(State.NORMAL, run(0, 1199, 0, true));
        assertEquals(State.LEAVE, stall.update(0, 0, true, 1199));
    }

    @Test
    void shortBreaksDoNotHideIt() {
        // 100 ticks fighting, 100 ticks the user task, again and again.
        State state = State.NORMAL;
        long t = 0;
        while (state == State.NORMAL && t < 10_000) {
            state = stall.update(0, 0, t / 100 % 2 == 0, t);
            t++;
        }
        assertEquals(State.LEAVE, state);
        assertTrue(t < 2500, "after " + t);
    }

    @Test
    void separateFightsDoNotAddUp() {
        long t = 0;
        for (int i = 0; i < 10; i++) {
            assertEquals(State.NORMAL, run(t, t + 400, 0, true));
            t += 400;
            assertEquals(State.NORMAL, run(t, t + 700, 0, false)); // quiet
            t += 700;
        }
    }

    @Test
    void fightingOnTheWayIsNoStall() {
        for (long t = 0; t < 5000; t++) assertEquals(State.NORMAL, stall.update(t * 0.1, 0, true, t));
    }

    @Test
    void leavesThenAvoidsThenForgets() {
        run(0, 1200, 0, true);
        assertEquals(State.LEAVE, stall.update(30, 0, true, 1200));
        assertEquals(State.NORMAL, stall.update(40, 0, true, 1201)); // away
        assertEquals(State.AVOID, stall.update(10, 0, false, 1300)); // came back for its job
        assertEquals(State.NORMAL, stall.update(10, 0, false, 1201 + 2400));
    }

    @Test
    void doesNotLeaveForever() {
        run(0, 1200, 0, true);
        assertEquals(State.LEAVE, run(1200, 1590, 0, true));
        assertEquals(State.AVOID, run(1590, 1610, 0, true));
    }

    @Test
    void offAndReset() {
        DefenseStall off = new DefenseStall(() -> 0, 24, 600, 400, 2400);
        for (long t = 0; t < 5000; t++) assertEquals(State.NORMAL, off.update(0, 0, true, t));
        run(0, 1200, 0, true);
        stall.reset();
        assertEquals(State.NORMAL, stall.update(0, 0, true, 1200));
    }
}
