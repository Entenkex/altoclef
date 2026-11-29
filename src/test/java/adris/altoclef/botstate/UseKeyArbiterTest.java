package adris.altoclef.botstate;

import adris.altoclef.botstate.UseKeyArbiter.User;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class UseKeyArbiterTest {

    private final UseKeyArbiter key = new UseKeyArbiter();

    private boolean eat(long t) {
        return key.acquire(User.EAT, true, t, 20);
    }

    private boolean shield(long t) {
        return key.acquire(User.SHIELD, false, t, 20);
    }

    @Test
    void aMealIsNotInterruptedByArrows() {
        assertTrue(eat(0));
        for (int t = 1; t < 32; t++) {
            assertFalse(shield(t), "tick " + t);
            assertTrue(eat(t));
        }
        key.mealFinished();
        assertTrue(shield(32));
        assertFalse(eat(32));
    }

    @Test
    void fillingUpGivesWay() {
        assertTrue(key.acquire(User.EAT, false, 0, 20));
        assertTrue(shield(1));
        for (int t = 2; t < 200; t++) {
            assertFalse(key.acquire(User.EAT, false, t, 20));
            assertTrue(shield(t)); // and the shield does not yield to it
        }
    }

    @Test
    void urgentInterruptsAMeal() {
        assertTrue(eat(0));
        assertTrue(key.acquire(User.SHIELD, true, 1, 20));
        assertFalse(eat(1));
    }

    @Test
    void tooMuchDamageEndsAMeal() {
        assertTrue(key.acquire(User.EAT, true, 0, 12));
        assertFalse(key.acquire(User.SHIELD, false, 1, 9));
        assertTrue(key.acquire(User.EAT, true, 1, 9));
        assertTrue(key.acquire(User.SHIELD, false, 2, 7));
    }

    @Test
    void aStuckMealEnds() {
        for (int t = 0; t < UseKeyArbiter.MEAL_MAX_TICKS; t++) assertTrue(eat(t));
        assertTrue(shield(UseKeyArbiter.MEAL_MAX_TICKS));
    }

    @Test
    void theNextMealIsProtectedAgain() {
        eat(0);
        key.mealFinished();
        assertTrue(eat(1));
        assertFalse(shield(2));
    }

    @Test
    void constantFireCannotStarveTheBot() {
        int longest = 0, run = 0;
        for (int t = 0; t < 300; t++) {
            boolean shielding = shield(t);
            boolean eating = eat(t);
            assertFalse(shielding && eating, "tick " + t);
            run = eating ? run + 1 : 0;
            longest = Math.max(longest, run);
            if (run == 32) key.mealFinished();
        }
        assertTrue(longest >= 32, "longest meal " + longest);
    }

    @Test
    void yieldedKeyIsReservedForTheMeal() {
        for (int t = 0; t < UseKeyArbiter.SHIELD_MAX_TICKS; t++) {
            assertTrue(shield(t));
            eat(t);
        }
        long t = UseKeyArbiter.SHIELD_MAX_TICKS;
        assertFalse(shield(t));
        assertFalse(shield(t)); // force field asks again in the same tick
        assertTrue(eat(t));
    }

    @Test
    void aShieldNobodyWaitsForStaysUp() {
        for (int t = 0; t < 200; t++) assertTrue(shield(t));
    }

    @Test
    void urgentShieldDoesNotYield() {
        for (int t = 0; t < 100; t++) {
            assertTrue(key.acquire(User.SHIELD, true, t, 20));
            assertFalse(eat(t));
        }
    }

    @Test
    void releaseAndStaleOwnersFreeTheKey() {
        shield(0);
        key.release(User.EAT);
        assertFalse(eat(1));
        key.release(User.SHIELD);
        assertTrue(eat(2));
        assertTrue(shield(2 + UseKeyArbiter.STALE_TICKS + 1));
    }

    @Test
    void heldTicks() {
        shield(5);
        assertEquals(0, key.heldTicks(User.EAT, 8));
        assertEquals(3, key.heldTicks(User.SHIELD, 8));
    }
}
