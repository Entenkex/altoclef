package adris.altoclef.tasksystem.selection;

import adris.altoclef.tasksystem.selection.Selector.Candidate;
import adris.altoclef.tasksystem.selection.Selector.Reason;
import adris.altoclef.tasksystem.selection.Selector.Selection;
import adris.altoclef.tasksystem.selection.Selector.Step;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class SelectionTest {

    private static Candidate<String> c(String key, double value) {
        return Candidate.of(key, Score.of(value, 1, 1));
    }

    private static Candidate<String> na(String key) {
        return Candidate.notApplicable(key);
    }

    // ---------------------------------------------------------------- Score

    @Test
    void scoreIsTheProductOfClampedFactors() {
        Score s = new Score(2, 0.5, 0.5, 1);
        assertEquals(0.5, s.value(), 1e-9);
        assertEquals(1, new Score(1, 7, 1, 1).need(), "need is clamped to 1");
        assertEquals(0, new Score(-3, 1, 1, 1).weight(), "weight is never negative");
        assertEquals(0, new Score(1, Double.NaN, 1, 1).value());
        assertEquals(0.5, s.toLog().get("value"));
    }

    @Test
    void proximityIsOneNearbyAndNeverZero() {
        assertEquals(1, Score.proximity(0, 20));
        assertEquals(0.5, Score.proximity(20, 20), 1e-9);
        assertTrue(Score.proximity(10_000, 20) > 0);
    }

    // ---------------------------------------------------------------- PenaltyBook

    @Test
    void penaltyRecoversWithHalfLifeAndStacks() {
        PenaltyBook<String> book = new PenaltyBook<>(100);
        assertEquals(1, book.multiplier("a", 0));
        book.apply("a", 0.2, 0);
        assertEquals(0.2, book.multiplier("a", 0), 1e-9);
        assertEquals(0.6, book.multiplier("a", 100), 1e-9, "missing 0.8 halves to 0.4");
        book.apply("a", 0.5, 100);
        assertEquals(0.3, book.multiplier("a", 100), 1e-9, "stacks on the current value");
        assertEquals(1, book.multiplier("a", 10_000), 1e-3);
        assertEquals(1, book.multiplier("b", 50));
    }

    // ---------------------------------------------------------------- Selector

    @Test
    void firstSelectionPicksTheBest() {
        Selector<String> sel = new Selector<>(0.2, 40);
        Selection<String> s = sel.select(List.of(c("mine", 0.5), c("trade", 0.8), na("cast")), 0, false);
        assertEquals("trade", s.chosen());
        assertEquals(Reason.INITIAL, s.reason());
        assertTrue(s.switched());
    }

    @Test
    void smallerImprovementsDoNotSwitch() {
        Selector<String> sel = new Selector<>(0.2, 0);
        sel.select(List.of(c("a", 1.0), c("b", 0.5)), 0, false);
        Selection<String> s = sel.select(List.of(c("a", 1.0), c("b", 1.15)), 100, false);
        assertEquals("a", s.chosen());
        assertEquals(Reason.KEPT, s.reason());
        assertEquals("b", s.best());

        s = sel.select(List.of(c("a", 1.0), c("b", 1.25)), 200, false);
        assertEquals("b", s.chosen());
        assertEquals(Reason.SWITCH_BETTER, s.reason());
    }

    @Test
    void minDwellDelaysASwitchButNotTheNotApplicableCase() {
        Selector<String> sel = new Selector<>(0.2, 40);
        sel.select(List.of(c("a", 1.0), c("b", 0.1)), 0, false);
        Selection<String> s = sel.select(List.of(c("a", 1.0), c("b", 5)), 10, false);
        assertEquals(Reason.KEPT_DWELL, s.reason());
        assertEquals("a", s.chosen());

        s = sel.select(List.of(na("a"), c("b", 0.1)), 11, false);
        assertEquals(Reason.SWITCH_NOT_APPLICABLE, s.reason());
        assertEquals("b", s.chosen());
    }

    @Test
    void commitmentMakesTheSwitchPending() {
        Selector<String> sel = new Selector<>(0.2, 0);
        sel.select(List.of(c("a", 1.0), c("b", 0.1)), 0, false);
        Selection<String> s = sel.select(List.of(c("a", 1.0), c("b", 3)), 5, true);
        assertEquals(Reason.PENDING_COMMITMENT, s.reason());
        assertEquals("a", s.chosen());
        assertEquals("b", s.best());
        s = sel.select(List.of(na("a"), c("b", 3)), 6, true);
        assertEquals(Reason.PENDING_COMMITMENT, s.reason(), "committed and not applicable: still pending");
        s = sel.select(List.of(c("a", 1.0), c("b", 3)), 7, false);
        assertEquals("b", s.chosen());
    }

    @Test
    void tiesKeepTheActiveOneThenTheListOrder() {
        Selector<String> sel = new Selector<>(0, 0);
        assertEquals("a", sel.select(List.of(c("a", 1), c("b", 1)), 0, false).chosen(), "list order");
        Selector<String> sel2 = new Selector<>(0, 0);
        sel2.select(List.of(c("a", 0.5), c("b", 1)), 0, false);
        assertEquals("b", sel2.select(List.of(c("a", 1), c("b", 1)), 10, false).chosen(), "active wins a tie");
    }

    @Test
    void noneApplicableIsReported() {
        Selector<String> sel = new Selector<>(0.2, 0);
        assertEquals(Reason.NONE_APPLICABLE, sel.select(List.of(na("a")), 0, false).reason());
        sel.select(List.of(c("a", 1)), 1, false);
        Selection<String> s = sel.select(List.of(na("a"), na("b")), 2, false);
        assertEquals(Reason.NONE_APPLICABLE, s.reason());
        assertNull(s.chosen());
        assertNull(sel.active());
    }

    @Test
    void penaltySwitchesAwayFromAFailingStrategy() {
        // The pilot case (2.4): "mine existing obsidian" fails (pool unreachable) → penalty → "cast" wins.
        PenaltyBook<String> penalties = new PenaltyBook<>(1200);
        Selector<String> sel = new Selector<>(0.2, 40);
        Score mine = Score.of(1, 1, 0.8);
        Score cast = Score.of(1, 1, 0.5);
        assertEquals("mine", sel.select(List.of(Candidate.of("mine", mine), Candidate.of("cast", cast)), 0, false).chosen());
        penalties.apply("mine", 0.3, 100);
        Selection<String> s = sel.select(List.of(
                Candidate.of("mine", mine.withPenalty(penalties.multiplier("mine", 100))),
                Candidate.of("cast", cast.withPenalty(penalties.multiplier("cast", 100)))), 100, false);
        assertEquals("cast", s.chosen());
        assertEquals(Reason.SWITCH_BETTER, s.reason());
    }

    @Test
    void replayReproducesFlipping() {
        // Margin 0 and no dwell: two alternating leaders flip every step. The default margin keeps the first one.
        List<Step<String>> steps = List.of(
                new Step<>(0, List.of(c("a", 1.0), c("b", 0.9)), false),
                new Step<>(10, List.of(c("a", 0.9), c("b", 1.0)), false),
                new Step<>(20, List.of(c("a", 1.0), c("b", 0.9)), false),
                new Step<>(30, List.of(c("a", 0.9), c("b", 1.0)), false));
        assertEquals(List.of("a", "b", "a", "b"), Selector.replay(0, 0, steps).stream().map(Selection::chosen).toList());
        assertEquals(List.of("a", "a", "a", "a"), Selector.replay(0.2, 40, steps).stream().map(Selection::chosen).toList());
    }
}
