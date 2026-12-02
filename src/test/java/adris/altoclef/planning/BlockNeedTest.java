package adris.altoclef.planning;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class BlockNeedTest {

    @Test
    void upToWhatIsKeptOnceBelowTheMinimum() {
        assertEquals(0, BlockNeed.missing(16, 16, 64));
        assertEquals(49, BlockNeed.missing(15, 16, 64));
        assertEquals(64, BlockNeed.missing(0, 16, 64));
    }

    @Test
    void atLeastTheMinimum() {
        assertEquals(10, BlockNeed.missing(6, 16, 0));
    }

    @Test
    void canBeSwitchedOff() {
        assertEquals(0, BlockNeed.missing(0, 0, 64));
    }
}
