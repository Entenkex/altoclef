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
    private final FakeChain user = new FakeChain("user");
    private final FakeChain mobs = new FakeChain("mobs");

    @Test
    void ticksTheChosenChainAndInterruptsTheOldOne() {
        user.proposal = Proposal.of(new Priority(Tier.NORMAL, 1), "user");
        runner.runChains();
        mobs.proposal = Proposal.survival(0.65, "kill");
        runner.runChains();
        mobs.proposal = Proposal.RELEASED;
        runner.runChains();

        assertEquals(List.of("user.tick", "user.interrupt(mobs)", "mobs.tick", "mobs.interrupt(user)", "user.tick"), log);
        assertSame(user, runner.getCurrentTaskChain());
    }

    @Test
    void everyActiveChainIsAskedEvenIfItDoesNotRun() {
        user.proposal = Proposal.of(new Priority(Tier.NORMAL, 1), "user");
        runner.runChains();
        assertEquals(1, mobs.asked);
        mobs.active = false;
        runner.runChains();
        assertEquals(1, mobs.asked);
    }

    @Test
    void nothingRunsWithoutAProposal() {
        runner.runChains();
        assertTrue(log.isEmpty());
        assertNull(runner.getCurrentTaskChain());
    }

    private class FakeChain extends TaskChain {
        private final String name;
        private Proposal proposal = Proposal.NONE;
        private boolean active = true;
        private int asked;

        FakeChain(String name) {
            super(runner);
            this.name = name;
        }

        @Override
        protected void onStop() {
        }

        @Override
        public void onInterrupt(TaskChain other) {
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
