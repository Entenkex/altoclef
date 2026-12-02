package adris.altoclef.planning;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ToolNeedTest {

    @Test
    void wornIsWorthMoreTheCloserToBreaking() {
        assertEquals(0, ToolNeed.worth(20, 20, 250));
        assertEquals(2 * ToolNeed.WORTH, ToolNeed.worth(15, 20, 250), 0.001);
        assertEquals(16 * ToolNeed.WORTH, ToolNeed.worth(0, 20, 250), 0.001);
        assertTrue(ToolNeed.worth(1, 20, 250) > ToolNeed.worth(2, 20, 250));
    }

    @Test
    void aNewOneIsNeverWorn() {
        assertEquals(0, ToolNeed.worth(59, 1000, 59));
        assertEquals(0, ToolNeed.worth(15, 1000, 59));
        assertTrue(ToolNeed.worth(14, 1000, 59) > 0);
    }

    @Test
    void canBeSwitchedOff() {
        assertEquals(0, ToolNeed.worth(0, 0, 250));
    }
}
