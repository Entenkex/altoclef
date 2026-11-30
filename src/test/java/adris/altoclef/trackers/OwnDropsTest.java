package adris.altoclef.trackers;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class OwnDropsTest {

    private final OwnDrops<String> drops = new OwnDrops<>();

    @Test
    void isLeftLyingForAWhile() {
        drops.add("dirt", 0, 64, 0, 100);
        assertTrue(drops.contains("dirt", 3, 60, 2, 200));
        assertFalse(drops.contains("log", 3, 64, 2, 200));
        assertFalse(drops.contains("dirt", 20, 64, 0, 200));
        assertFalse(drops.contains("dirt", 0, 64, 0, 100 + OwnDrops.TICKS + 1));
    }

    @Test
    void anotherWorldStartsAnew() {
        drops.add("dirt", 0, 64, 0, 5000);
        assertFalse(drops.contains("dirt", 0, 64, 0, 10));
    }
}
