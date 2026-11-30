package adris.altoclef.planning;

import adris.altoclef.planning.ResourceInfo.Kind;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

class WayChoicesTest {

    private final WayChoices choices = new WayChoices();

    private static Offer offer(Kind kind, double cost, boolean known) {
        return new Offer(ResourceInfo.of("wheat", kind, "wheat"), null, 1, cost, known);
    }

    private Kind choose(long now, boolean between, Offer... offers) {
        choices.update(now, between);
        List<Offer> sorted = Stream.of(offers).sorted((a, b) -> Double.compare(a.cost(), b.cost())).toList();
        return choices.choose("wheat", sorted).way().kind();
    }

    @Test
    void cheapestFirst() {
        assertEquals(Kind.CROP, choose(0, true, offer(Kind.MINE, 500, true), offer(Kind.CROP, 400, true)));
        assertEquals(1, choices.changes().size());
        assertEquals(0, choices.changes().size());
    }

    @Test
    void aLittleBetterIsNotEnough() {
        choose(0, true, offer(Kind.MINE, 500, true), offer(Kind.CROP, 400, true));
        assertEquals(Kind.CROP, choose(5, true, offer(Kind.MINE, 350, true), offer(Kind.CROP, 400, true)));
        // in relation much, in ticks little
        assertEquals(Kind.CROP, choose(5, true, offer(Kind.MINE, 20, true), offer(Kind.CROP, 100, true)));
        assertEquals(Kind.MINE, choose(5, true, offer(Kind.MINE, 200, true), offer(Kind.CROP, 400, true)));
    }

    @Test
    void walkingBetweenTwoPlacesDoesNotFlip() {
        choose(0, true, offer(Kind.MINE, 600, true), offer(Kind.CROP, 400, true));
        for (int tick = 5; tick < 2000; tick += 5) {
            double shift = 120 * Math.sin(tick / 50.0);
            assertEquals(Kind.CROP, choose(tick, tick % 100 == 0, offer(Kind.MINE, 500 + shift, true), offer(Kind.CROP, 500 - shift / 4, true)));
        }
    }

    @Test
    void notInTheMiddleOfAStepUnlessSearching() {
        choose(0, true, offer(Kind.MINE, 5000, true), offer(Kind.CROP, 4000, true));
        assertEquals(Kind.CROP, choose(500, false, offer(Kind.MINE, 100, true), offer(Kind.CROP, 4000, true)));
        // hay turns up while looking for wheat
        assertEquals(Kind.CROP, choose(100, false, offer(Kind.MINE, 100, true), offer(Kind.CROP, 4000, false)));
        assertEquals(Kind.MINE, choose(500, false, offer(Kind.MINE, 100, true), offer(Kind.CROP, 4000, false)));
    }

    @Test
    void impossibleIsLeftAtOnce() {
        choose(0, true, offer(Kind.MINE, 5000, true), offer(Kind.CROP, 4000, true));
        assertEquals(Kind.MINE, choose(5, false, offer(Kind.MINE, 5000, true), offer(Kind.CROP, Double.POSITIVE_INFINITY, false)));
    }

    @Test
    void whatFailedIsBlockedForAWhile() {
        choices.update(100, true);
        choices.block("wheat", Kind.CROP);
        assertTrue(choices.isBlocked(offer(Kind.CROP, 1, true).way()));
        assertFalse(choices.isBlocked(offer(Kind.MINE, 1, true).way()));
        choices.update(100 + WayChoices.BLOCKED_TICKS, true);
        assertFalse(choices.isBlocked(offer(Kind.CROP, 1, true).way()));
    }
}
