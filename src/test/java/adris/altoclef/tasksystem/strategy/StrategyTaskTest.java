package adris.altoclef.tasksystem.strategy;

import adris.altoclef.AltoClef;
import adris.altoclef.tasksystem.FailReason;
import adris.altoclef.tasksystem.Task;
import adris.altoclef.tasksystem.TaskSource;
import adris.altoclef.tasksystem.TaskRunner;
import adris.altoclef.tasksystem.selection.Score;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

/**
 * {@link StrategyTask} / {@link StrategyRunner} with fake strategies (pilot behaviour of docs/task-architecture.md 2.4).
 */
class StrategyTaskTest {

    private TestSource chain;
    private List<String> started;

    @BeforeEach
    void setUp() {
        chain = new TestSource(new TaskRunner(null));
        started = new ArrayList<>();
    }

    @Test
    void picksTheBestApplicableStrategyAndKeepsItsChild() {
        FakeStrategy mine = new FakeStrategy("mine", 0.8);
        FakeStrategy cast = new FakeStrategy("cast", 0.2);
        Owner owner = new Owner(List.of(mine, cast));

        for (int i = 0; i < 5; i++) chain.tick(owner);

        assertEquals("mine", owner.runner().activeId());
        assertEquals(List.of("mine"), started, "the equal child is kept, not restarted every tick");
    }

    @Test
    void notApplicableSwitchesImmediately() {
        FakeStrategy mine = new FakeStrategy("mine", 0.8);
        FakeStrategy cast = new FakeStrategy("cast", 0.2);
        Owner owner = new Owner(List.of(mine, cast));
        chain.tick(owner);

        mine.score = null; // pool gone / blacklisted
        chain.tick(owner);

        assertEquals("cast", owner.runner().activeId());
        assertEquals(List.of("mine", "cast"), started);
    }

    @Test
    void failingStrategyIsPenalisedAndTheOtherTakesOver() {
        FakeStrategy mine = new FakeStrategy("mine", 0.8);
        FakeStrategy cast = new FakeStrategy("cast", 0.5);
        Owner owner = new Owner(List.of(mine, cast));
        for (int i = 0; i < 50; i++) chain.tick(owner); // past minDwell

        mine.failNext = true;
        chain.tick(owner); // child fails → penalty 0.3 → mine 0.24 vs cast 0.5
        chain.tick(owner);

        assertFalse(owner.isFailed(), "a strategy failure does not fail the owner");
        assertEquals("cast", owner.runner().activeId());
    }

    @Test
    void stalledStrategyIsPenalisedEvenAcrossRestarts() {
        // The 2026-11-28 food loop: hunt never fails, the owner is interrupted again and again, nothing is gained.
        FakeStrategy hunt = new FakeStrategy("hunt", 0.6);
        FakeStrategy explore = new FakeStrategy("explore", 0.05);
        double[] food = {10};
        Owner owner = new Owner(List.of(hunt, explore)) {
            @Override
            protected StrategyRunner createRunner() {
                return new StrategyRunner(this, strategies()).watchProgress(() -> food[0], 100);
            }
        };
        for (int round = 0; round < 6; round++) {
            for (int i = 0; i < 60; i++) chain.tick(owner);
            owner.interrupt(null); // MLG / mob defense take over, the owner restarts afterwards
        }
        assertEquals("explore", owner.runner().activeId(), "two stalls: 0.6 × 0.3 × 0.3 < 0.05");

        // Progress resets the watchdog.
        Owner fresh = new Owner(List.of(new FakeStrategy("a", 1.0))) {
            @Override
            protected StrategyRunner createRunner() {
                return new StrategyRunner(this, strategies()).watchProgress(() -> food[0], 100);
            }
        };
        for (int i = 0; i < 300; i++) {
            if (i % 50 == 0) food[0]++;
            chain.tick(fresh);
        }
        assertEquals("a", fresh.runner().activeId());
    }

    @Test
    void noStrategyApplicableFailsTheOwner() {
        FakeStrategy mine = new FakeStrategy("mine", null);
        Owner owner = new Owner(List.of(mine));

        chain.tick(owner);

        assertTrue(owner.isFailed());
        assertEquals(FailReason.NOT_POSSIBLE, owner.failure().reason());
    }

    @Test
    void slightlyBetterStrategyDoesNotCauseFlipping() {
        FakeStrategy a = new FakeStrategy("a", 1.0);
        FakeStrategy b = new FakeStrategy("b", 0.9);
        Owner owner = new Owner(List.of(a, b));
        for (int i = 0; i < 200; i++) {
            // Scores wobble by ±10 % every tick: within the 20 % margin.
            a.score = (i % 2 == 0) ? 1.0 : 0.95;
            b.score = (i % 2 == 0) ? 0.95 : 1.05;
            chain.tick(owner);
        }
        assertEquals(List.of("a"), started);
    }

    // ------------------------------------------------------------------ fakes

    private class FakeStrategy implements Strategy {
        final String id;
        Double score;
        boolean failNext;

        FakeStrategy(String id, Double score) {
            this.id = id;
            this.score = score;
        }

        @Override
        public String id() {
            return id;
        }

        @Override
        public Optional<Score> evaluate(AltoClef mod) {
            return score == null ? Optional.empty() : Optional.of(Score.of(score, 1, 1));
        }

        @Override
        public Task task(AltoClef mod) {
            return new Child(this);
        }
    }

    private class Child extends Task {
        final FakeStrategy strategy;

        Child(FakeStrategy strategy) {
            this.strategy = strategy;
        }

        @Override
        protected void onStart() {
            started.add(strategy.id);
        }

        @Override
        protected Task onTick() {
            if (strategy.failNext) {
                strategy.failNext = false;
                fail(FailReason.NO_PROGRESS, "pool unreachable");
            }
            return null;
        }

        @Override
        protected void onStop(Task interruptTask) {
        }

        @Override
        protected boolean isEqual(Task other) {
            return other instanceof Child c && c.strategy == strategy;
        }

        @Override
        protected String toDebugString() {
            return "child " + strategy.id;
        }
    }

    private static class Owner extends StrategyTask {
        private final List<Strategy> list;

        Owner(List<Strategy> list) {
            this.list = list;
        }

        @Override
        protected List<Strategy> strategies() {
            return list;
        }

        @Override
        protected void onStop(Task interruptTask) {
        }

        @Override
        protected boolean isEqual(Task other) {
            return other == this;
        }

        @Override
        protected String toDebugString() {
            return "owner";
        }
    }

    private static class TestSource extends TaskSource {
        TestSource(TaskRunner runner) {
            super(runner);
        }

        void tick(Task root) {
            getTasks().clear();
            root.tick(this);
        }

        @Override
        protected void onStop() {
        }

        @Override
        public void onInterrupt(TaskSource other) {
        }

        @Override
        protected void onTick() {
        }

        @Override
        public adris.altoclef.tasksystem.scheduler.Proposal propose() {
            return adris.altoclef.tasksystem.scheduler.Proposal.NONE;
        }

        @Override
        public boolean isActive() {
            return true;
        }

        @Override
        public String getName() {
            return "test";
        }
    }
}
