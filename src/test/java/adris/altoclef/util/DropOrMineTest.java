package adris.altoclef.util;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class DropOrMineTest {

    private static final double NONE = Double.POSITIVE_INFINITY;

    @Test
    void enoughOnTheGroundIsPickedUpFirst() {
        // Gravel patch: next gravel 1.5 blocks away, 5 flint lying 12 blocks away, 1 flint needed.
        assertTrue(DropOrMine.preferDrop(12, 1.5, 5, 1));
        // Before the fix: 12² + 10 = 154 > 1.5² → mined the gravel.
    }

    @Test
    void notEnoughOnTheGroundUsesDistanceWithABonus() {
        assertTrue(DropOrMine.preferDrop(5, 2, 1, 3), "drop at most 4 blocks further than the block");
        assertFalse(DropOrMine.preferDrop(10, 2, 1, 3), "far drop that doesn't cover the need: mine");
    }

    @Test
    void enoughButTooFarAway() {
        assertFalse(DropOrMine.preferDrop(40, 2, 10, 1));
    }

    @Test
    void onlyOneOptionLeft() {
        assertTrue(DropOrMine.preferDrop(50, NONE, 1, 5));
        assertFalse(DropOrMine.preferDrop(NONE, 50, 0, 5));
        assertFalse(DropOrMine.preferDrop(NONE, NONE, 0, 5));
    }

    @Test
    void whatCanBeMinedFromHereComesFirst() {
        // 1 of 8 iron lies below, 3 more of the vein are in reach
        assertTrue(DropOrMine.mineFirst(true, 1, 8));
        // All that is needed lies there.
        assertFalse(DropOrMine.mineFirst(true, 8, 8));
        assertFalse(DropOrMine.mineFirst(true, 1, 0));
        assertFalse(DropOrMine.mineFirst(false, 1, 8));
    }

    @Test
    void pickingUpIsNotLeftForAMobThatComesALittleCloser() {
        // cow 3 blocks away, drop 8: the cow first, unless the bot is on its way to the drop
        assertFalse(DropOrMine.dropBeforeMob(false, 8, 3, 1, 3));
        assertTrue(DropOrMine.dropBeforeMob(true, 8, 3, 1, 3));
        assertFalse(DropOrMine.dropBeforeMob(true, 12, 3, 1, 3), "the mob is clearly closer");
        assertTrue(DropOrMine.dropBeforeMob(false, 20, 3, 3, 3), "all that is needed lies there");
        assertTrue(DropOrMine.dropBeforeMob(false, 60, NONE, 1, 3), "no mob known");
        assertFalse(DropOrMine.dropBeforeMob(true, NONE, NONE, 0, 3), "the drop is gone");
    }
}
