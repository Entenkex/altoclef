package adris.altoclef.planning;

import adris.altoclef.planning.PlanProgress.Change;
import adris.altoclef.planning.ResourceInfo.Kind;
import adris.altoclef.planning.ShoppingPlan.Step;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class PlanProgressTest {

    private static final Step LOG = step(Kind.MINE, "log"), PLANKS = step(Kind.CRAFT, "planks"),
            STICK = step(Kind.CRAFT, "stick"), PICKAXE = step(Kind.CRAFT, "wooden_pickaxe"),
            IRON = step(Kind.MINE, "raw_iron"), INGOT = step(Kind.SMELT, "iron_ingot");

    private final PlanProgress progress = new PlanProgress();

    private static Step step(Kind kind, String name) {
        return new Step(kind, name, null, "minecraft:" + name, 1, Map.of(), 0, Set.of(), null, false, null);
    }

    private static ShoppingPlan plan(Step... steps) {
        return new ShoppingPlan(List.of(steps), Map.of(), List.of());
    }

    private String active() {
        return progress.active().orElseThrow().name();
    }

    @Test
    void goesThroughTheStepsWithoutWaiting() {
        assertEquals(Change.STARTED, progress.update(plan(LOG, PLANKS, STICK), false, false, 0));
        assertEquals(Change.KEEP, progress.update(plan(LOG, PLANKS, STICK), false, false, 5));
        assertEquals(Change.STARTED, progress.update(plan(PLANKS, STICK), true, false, 10));
        assertEquals("planks", active());
        assertEquals(Change.STARTED, progress.update(plan(STICK), true, false, 11));
        assertEquals("stick", active());
    }

    @Test
    void stepsThatAreNoLongerNeededAreSkipped() {
        progress.update(plan(LOG, PLANKS, STICK), false, false, 0);
        assertEquals(Change.STARTED, progress.update(plan(STICK), true, false, 1));
        assertEquals("stick", active());
    }

    @Test
    void toolMissingForAMomentChangesNothing() {
        progress.update(plan(IRON, INGOT), false, false, 0);
        // the two ticks from the run of 2026-11-29
        assertEquals(Change.KEEP, progress.update(plan(LOG, PICKAXE, IRON, INGOT), false, false, 5));
        assertEquals(Change.KEEP, progress.update(plan(IRON, INGOT), false, false, 10));
        // the clock starts anew
        assertEquals(Change.KEEP, progress.update(plan(LOG, PICKAXE, IRON, INGOT), false, false, 15));
        assertEquals(Change.KEEP, progress.update(plan(LOG, PICKAXE, IRON, INGOT), false, false, 34));
        assertEquals("raw_iron", active());
    }

    @Test
    void stepIsFinishedEvenIfPartOfItIsEnoughForNow() {
        progress.update(plan(IRON, INGOT), false, false, 0);
        for (int tick = 5; tick < 100; tick += 5) {
            assertEquals(Change.KEEP, progress.update(plan(INGOT, IRON), false, true, tick));
        }
        assertEquals("raw_iron", active());
    }

    @Test
    void toolReallyLostIsMadeAgain() {
        progress.update(plan(IRON, INGOT), false, false, 0);
        progress.update(plan(LOG, PICKAXE, IRON, INGOT), false, false, 5);
        assertEquals(Change.STARTED, progress.update(plan(LOG, PICKAXE, IRON, INGOT), false, false, 25));
        assertEquals("log", active());
    }

    @Test
    void whatIsInTheFurnaceIsNotCollectedAgain() {
        progress.update(plan(INGOT), false, false, 0);
        for (int tick = 5; tick < 500; tick += 5) {
            assertEquals(Change.KEEP, progress.update(plan(IRON, INGOT), false, false, tick));
        }
        assertEquals("iron_ingot", active());
    }

    @Test
    void unexpectedStepAfterAFinishedOneIsConfirmed() {
        progress.update(plan(PLANKS, STICK), false, false, 0);
        // the planks are still on their way from the grid: looks as if logs were needed
        assertEquals(Change.WAIT, progress.update(plan(LOG, PLANKS, STICK), true, false, 10));
        assertEquals(Change.STARTED, progress.update(plan(STICK), true, false, 11));
        assertEquals("stick", active());
    }

    @Test
    void sameStepAgainIsConfirmedToo() {
        progress.update(plan(LOG, PLANKS), false, false, 0);
        assertEquals(Change.WAIT, progress.update(plan(LOG, PLANKS), true, false, 10));
        assertEquals(Change.STARTED, progress.update(plan(LOG, PLANKS), true, false, 30));
    }

    @Test
    void nothingToDo() {
        assertEquals(Change.WAIT, progress.update(plan(), false, false, 0));
        progress.update(plan(STICK), false, false, 1);
        // the last item is on the cursor: let the step finish
        assertEquals(Change.KEEP, progress.update(plan(), false, false, 2));
        assertEquals(Change.WAIT, progress.update(plan(), true, false, 3));
    }

    @Test
    void afterAFailureTheNewPlanStartsAtOnce() {
        progress.update(plan(IRON, INGOT), false, false, 0);
        progress.abandon();
        assertEquals(Change.STARTED, progress.update(plan(LOG, PICKAXE), false, false, 5));
        assertEquals("log", active());
    }
}
