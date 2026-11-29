package adris.altoclef.planning;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class StationCostsTest {

    private static final double NONE = Double.POSITIVE_INFINITY;

    @Test
    void noClimbOutOfTheCaveForATable() {
        // The run of 2026-11-29 13:37, estimated at 170, 24 blocks up.
        double walk = StationCosts.walk(170, 24);
        assertTrue(walk > StationCosts.newTable(true, false), "table in the inventory");
        assertTrue(walk > StationCosts.newTable(false, true), "planks in the inventory");
    }

    @Test
    void tableNearbyIsUsed() {
        // 10 blocks, flat
        assertTrue(StationCosts.walk(36, 1) < StationCosts.newTable(true, true));
    }

    @Test
    void furnaceNeedsATable() {
        double near = StationCosts.newFurnace(false, true, true, 20, false, false);
        double farAway = StationCosts.newFurnace(false, true, true, 250, false, false);
        assertTrue(farAway > near);
        // The furnace next to the table that is far away is better than a new one crafted there.
        assertTrue(StationCosts.walk(170, 24) < StationCosts.newFurnace(false, true, true, 470, false, false));
        // A table in the inventory makes a new one cheaper.
        assertTrue(StationCosts.walk(170, 24) > StationCosts.newFurnace(false, true, true, 470, true, false));
    }

    @Test
    void heightCountsMoreThanLength() {
        // 20 blocks up and 10 along against 10 up and 20 along (estimate about 3.5 per block).
        assertTrue(StationCosts.walk(105, 20) > 1.3 * StationCosts.walk(105, 10));
        assertTrue(StationCosts.walk(70, 20) > StationCosts.walk(70 + 20 * 5, 0));
        assertTrue(StationCosts.walk(105, 20) > StationCosts.walk(105, -20));
        // A hill is nothing special.
        assertEquals(50, StationCosts.walk(50, 3));
    }

    @Test
    void staysWithWhatWasDecided() {
        // Walking away from the table and back, at the border (2026-11-29 16:13): decided once, no flapping.
        for (Boolean first : new Boolean[]{true, false}) {
            Boolean walking = first;
            for (double walk = 400; walk < 500; walk += 7) {
                walking = StationCosts.preferWalking(walking, walk, 450);
                assertEquals(first, walking);
            }
        }
        assertTrue(StationCosts.preferWalking(null, 440, 450));
        assertFalse(StationCosts.preferWalking(null, 460, 450));
        assertFalse(StationCosts.preferWalking(true, 900, 450), "clearly too far by now");
        assertTrue(StationCosts.preferWalking(false, 40, 450), "just found one");
        assertFalse(StationCosts.preferWalking(true, Double.POSITIVE_INFINITY, 450), "gone");
    }

    @Test
    void tableThatWasJustPlacedIsUsed() {
        // in the inventory: make (place) it; then it stands there, nothing left in the inventory
        assertFalse(StationCosts.preferWalking(null, 60, StationCosts.newTable(true, false)));
        assertTrue(StationCosts.preferWalking(false, 4, StationCosts.newTable(false, true)));
        assertTrue(StationCosts.preferWalking(false, 4, StationCosts.newTable(false, false)));
    }

    @Test
    void missingThingsCostMore() {
        double all = StationCosts.newFurnace(false, true, true, NONE, true, false);
        assertTrue(all < StationCosts.newFurnace(false, false, true, NONE, true, false));
        assertTrue(all < StationCosts.newFurnace(false, true, false, NONE, true, false));
        assertTrue(StationCosts.newFurnace(true, false, false, NONE, false, false) < all);
        assertTrue(Double.isFinite(StationCosts.newFurnace(false, false, false, NONE, false, false)));
    }
}
