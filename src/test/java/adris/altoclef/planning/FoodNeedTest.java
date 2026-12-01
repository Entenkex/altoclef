package adris.altoclef.planning;

import adris.altoclef.planning.FoodNeed.Kind;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class FoodNeedTest {

    private static final FoodNeed.Rules RULES = new FoodNeed.Rules(10, 30, 10, 2400);

    private static FoodNeed need(int hunger, int ready, int edible) {
        return FoodNeed.of(hunger, ready, edible, edible > ready, RULES);
    }

    @Test
    void enoughFoodIsNotWanted() {
        assertEquals(new FoodNeed(Kind.NONE, 20, 0, false, 0), need(20, 10, 10));
        assertEquals(0, need(20, 40, 40).missing());
    }

    @Test
    void refilledWhenItHasNearlyRunOut() {
        assertEquals(new FoodNeed(Kind.REFILL, 21, 1, false, 2400), need(20, 9, 9));
        assertEquals(new FoodNeed(Kind.REFILL, 30, 10, false, 2400), need(20, 0, 0));
    }

    @Test
    void hungerOnlyCountsWithNothingToEat() {
        assertEquals(need(20, 10, 10), need(2, 10, 10));
        assertEquals(need(20, 3, 3), need(2, 3, 3));
        assertEquals(need(20, 0, 3), need(2, 0, 3), "raw food can be eaten too");
    }

    @Test
    void cannotWaitHungryAndWithNothingToEat() {
        assertTrue(need(10, 0, 0).isUrgent());
        assertTrue(Double.isInfinite(need(10, 0, 0).worth()));
        assertEquals(10, need(10, 0, 0).least());
        assertFalse(need(11, 0, 0).isUrgent());
        assertFalse(need(0, 0, 9).relieved());
        assertTrue(need(0, 0, 10).relieved());
    }

    @Test
    void onlyRawIsCooked() {
        assertEquals(new FoodNeed(Kind.COOK, 15, 0, true, 2400), need(20, 0, 15));
        assertEquals(Kind.NONE, need(20, 5, 15).kind(), "something is ready");
        FoodNeed both = need(20, 0, 6);
        assertEquals(Kind.REFILL, both.kind());
        assertTrue(both.cook(), "if no more can be had");
    }

    @Test
    void canBeSwitchedOff() {
        assertEquals(new FoodNeed(Kind.NONE, 0, 0, false, 0), FoodNeed.of(0, 0, 0, true, new FoodNeed.Rules(0, 30, 10, 2400)));
        FoodNeed.Rules onlyUrgent = new FoodNeed.Rules(10, 30, 10, 0);
        assertEquals(0, FoodNeed.of(20, 0, 0, false, onlyUrgent).worth());
        assertTrue(FoodNeed.of(10, 0, 0, false, onlyUrgent).isUrgent());
        // wanted less than the minimum
        assertEquals(10, FoodNeed.of(20, 0, 0, false, new FoodNeed.Rules(10, 0, 10, 2400)).missing());
    }
}
