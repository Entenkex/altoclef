package adris.altoclef.tasksystem;

import adris.altoclef.tasksystem.scheduler.Proposal;
import adris.altoclef.tasksystem.scheduler.Priority;
import adris.altoclef.tasksystem.scheduler.Tier;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class TaskRunnerTest {

    private final List<String> log = new ArrayList<>();
    private final TaskRunner runner = new TaskRunner(null);
    private final FakeSource user = new FakeSource("user");
    private final FakeSource mobs = new FakeSource("mobs");

    @Test
    void ticksTheChosenChainAndInterruptsTheOldOne() {
        user.proposal = Proposal.of(new Priority(Tier.NORMAL, 1), "user");
        runner.runSources();
        mobs.proposal = Proposal.survival(0.65, "kill");
        runner.runSources();
        mobs.proposal = Proposal.RELEASED;
        runner.runSources();

        assertEquals(List.of("user.tick", "user.interrupt(mobs)", "mobs.tick", "mobs.interrupt(user)", "user.tick"), log);
        assertSame(user, runner.getCurrentTaskSource());
    }

    @Test
    void everyActiveChainIsAskedEvenIfItDoesNotRun() {
        user.proposal = Proposal.of(new Priority(Tier.NORMAL, 1), "user");
        runner.runSources();
        assertEquals(1, mobs.asked);
        mobs.active = false;
        runner.runSources();
        assertEquals(1, mobs.asked);
    }

    @Test
    void nothingRunsWithoutAProposal() {
        runner.runSources();
        assertTrue(log.isEmpty());
        assertNull(runner.getCurrentTaskSource());
    }

    private class FakeSource extends TaskSource {
        private final String name;
        private Proposal proposal = Proposal.NONE;
        private boolean active = true;
        private int asked;

        FakeSource(String name) {
            super(runner);
            this.name = name;
        }

        @Override
        protected void onStop() {
        }

        @Override
        public void onInterrupt(TaskSource other) {
            log.add(name + ".interrupt(" + other + ")");
        }

        @Override
        protected void onTick() {
            log.add(name + ".tick");
        }

        @Override
        public Proposal propose() {
            asked++;
            return proposal;
        }

        @Override
        public boolean isActive() {
            return active;
        }

        @Override
        public String getName() {
            return name;
        }
    }
}
