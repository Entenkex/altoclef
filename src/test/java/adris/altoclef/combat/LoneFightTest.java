package adris.altoclef.combat;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class LoneFightTest {

    @Test
    void oneZombieIsFought() {
        assertTrue(LoneFight.fight(1, 1, 20, false, 12));
        assertTrue(LoneFight.fight(1, 1, 12, false, 12));
    }

    @Test
    void notTwoAndNotOthers() {
        assertFalse(LoneFight.fight(2, 2, 20, false, 12));
        assertFalse(LoneFight.fight(2, 1, 20, false, 12), "a skeleton with it");
        assertFalse(LoneFight.fight(1, 0, 20, false, 12), "baby zombie");
        assertFalse(LoneFight.fight(0, 0, 20, false, 12));
    }

    @Test
    void goesOnUntilItGetsDangerous() {
        assertFalse(LoneFight.fight(1, 1, 11, false, 12));
        assertTrue(LoneFight.fight(1, 1, 11, true, 12));
        assertFalse(LoneFight.fight(1, 1, 10, true, 12));
    }

    @Test
    void switchedOff() {
        assertFalse(LoneFight.fight(1, 1, 20, false, 21));
        assertFalse(LoneFight.fight(1, 1, 20, true, 21));
    }
}
