package adris.altoclef.tasksystem.scheduler;

import adris.altoclef.tasksystem.scheduler.Scheduler.Candidate;
import adris.altoclef.tasksystem.scheduler.Scheduler.Decision;
import adris.altoclef.tasksystem.scheduler.Scheduler.Reason;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class SchedulerTest {

    private static final Proposal USER = Proposal.of(new Priority(Tier.NORMAL, 1), "user");
    private static final Proposal KILL = Proposal.survival(0.65, "kill").lingering();
    private static final Proposal SHIELD = Proposal.survival(0.60, "shield");

    private final Scheduler<String> scheduler = new Scheduler<>(0, 40, 20);
    private boolean committed = false;

    private Decision<String> decide(long now, Object... keyThenProposal) {
        List<Candidate<String>> list = new ArrayList<>();
        for (int i = 0; i < keyThenProposal.length; i += 2) {
            list.add(new Candidate<>((String) keyThenProposal[i], (Proposal) keyThenProposal[i + 1], true));
        }
        return scheduler.decide(list, now, (running, best) -> committed);
    }

    private static void check(Decision<String> d, String chosen, Reason reason) {
        assertEquals(chosen, d.chosen());
        assertEquals(reason, d.reason());
    }

    @Test
    void higherTierWinsWhateverTheScore() {
        check(decide(0, "user", Proposal.of(new Priority(Tier.NORMAL, 1000), "user"), "food", Proposal.survival(0.01, "food")),
                "food", Reason.INITIAL);
    }

    @Test
    void nothingToDo() {
        check(decide(0, "user", Proposal.NONE, "mobs", Proposal.RELEASED), null, Reason.NONE);
        decide(1, "user", USER);
        check(decide(2, "user", Proposal.NONE), null, Reason.NONE);
    }

    @Test
    void survivalTakesOverAndGivesBack() {
        check(decide(0, "user", USER, "food", Proposal.NONE), "user", Reason.INITIAL);
        check(decide(1, "user", USER, "food", Proposal.survival(0.55, "food")), "food", Reason.HIGHER_TIER);
        check(decide(2, "user", USER, "food", Proposal.NONE), "user", Reason.SWITCH_WITHDRAWN);
    }

    @Test
    void emergencyRankIsFixed() {
        decide(0, "user", USER);
        check(decide(1, "user", USER, "mobs", Proposal.emergency(Emergency.CREEPER)), "mobs", Reason.PREEMPT_EMERGENCY);
        // A full-fuse creeper no longer ties with falling and lava.
        check(decide(2, "mobs", Proposal.emergency(Emergency.CREEPER), "world", Proposal.emergency(Emergency.LAVA)), "world", Reason.PREEMPT_EMERGENCY);
        check(decide(3, "mlg", Proposal.emergency(Emergency.FALL), "world", Proposal.emergency(Emergency.LAVA)), "mlg", Reason.PREEMPT_EMERGENCY);
        check(decide(4, "mlg", Proposal.emergency(Emergency.FALL), "world", Proposal.emergency(Emergency.FIRE)), "mlg", Reason.KEPT);
    }

    @Test
    void emergencyKindCanBeReadBack() {
        for (Emergency e : Emergency.values()) assertEquals(java.util.Optional.of(e), Priority.emergency(e).emergency());
        assertTrue(Priority.survival(4).emergency().isEmpty());
    }

    @Test
    void tiesKeepTheRunningOneThenListOrder() {
        check(decide(0, "a", SHIELD, "b", SHIELD), "a", Reason.INITIAL);
        check(decide(1, "b", SHIELD, "a", SHIELD), "a", Reason.KEPT);
    }

    @Test
    void marginOnlyInsideOneTier() {
        scheduler.configure(0.2, 40, 20);
        decide(0, "food", Proposal.survival(0.55, "food"));
        check(decide(1, "food", Proposal.survival(0.55, "food"), "mobs", KILL), "food", Reason.KEPT_MARGIN);
        check(decide(2, "food", Proposal.survival(0.55, "food"), "mobs", Proposal.survival(0.8, "flee")), "mobs", Reason.SWITCH_BETTER);
    }

    @Test
    void lingersAfterAFightInsteadOfFlipping() {
        int switches = 0;
        decide(0, "user", USER, "mobs", Proposal.RELEASED);
        // A skeleton at the detection edge: seen for 2 ticks, unseen for 15, for 200 ticks.
        for (int t = 1; t < 200; t++) {
            if (decide(t, "user", USER, "mobs", t % 17 < 2 ? KILL : Proposal.RELEASED).switched()) switches++;
        }
        assertEquals(1, switches);
    }

    @Test
    void lingerEnds() {
        decide(0, "user", USER, "mobs", KILL);
        check(decide(40, "user", USER, "mobs", Proposal.RELEASED), "mobs", Reason.LINGERING);
        check(decide(41, "user", USER, "mobs", Proposal.RELEASED), "user", Reason.SWITCH_WITHDRAWN);
        check(decide(42, "user", USER, "mobs", Proposal.RELEASED), "user", Reason.KEPT);
    }

    @Test
    void noLingerWhenTheSourceMustNotRun() {
        decide(0, "user", USER, "mobs", KILL);
        check(decide(1, "user", USER, "mobs", Proposal.NONE), "user", Reason.SWITCH_WITHDRAWN);
    }

    @Test
    void noLingerWithoutALingeringProposalOrTask() {
        decide(0, "user", USER, "mobs", SHIELD);
        check(decide(1, "user", USER, "mobs", Proposal.RELEASED), "user", Reason.SWITCH_WITHDRAWN);

        decide(2, "user", USER, "mobs", KILL);
        Decision<String> d = scheduler.decide(List.of(new Candidate<>("user", USER, true),
                new Candidate<>("mobs", Proposal.RELEASED, false)), 3, (r, b) -> false);
        check(d, "user", Reason.SWITCH_WITHDRAWN);
    }

    @Test
    void shieldingInBetweenDoesNotCancelTheLinger() {
        decide(0, "user", USER, "mobs", KILL);
        decide(1, "user", USER, "mobs", SHIELD);
        check(decide(2, "user", USER, "mobs", Proposal.RELEASED), "mobs", Reason.LINGERING);
    }

    @Test
    void lingeringSourceStillLosesToBetterOnes() {
        decide(0, "user", USER, "mobs", KILL);
        check(decide(1, "mobs", Proposal.RELEASED, "world", Proposal.survival(0.9, "extinguish")), "world", Reason.SWITCH_BETTER);
        decide(2, "user", USER, "mobs", KILL, "world", Proposal.NONE);
        check(decide(3, "mobs", Proposal.RELEASED, "mlg", Proposal.emergency(Emergency.FALL)), "mlg", Reason.PREEMPT_EMERGENCY);
    }

    @Test
    void commitmentDelaysButNotForever() {
        decide(0, "user", USER);
        committed = true;
        check(decide(1, "user", USER, "mobs", KILL), "user", Reason.PENDING_COMMITMENT);
        check(decide(20, "user", USER, "mobs", KILL), "user", Reason.PENDING_COMMITMENT);
        check(decide(21, "user", USER, "mobs", KILL), "mobs", Reason.HIGHER_TIER);
    }

    @Test
    void commitmentReleaseSwitchesAtOnceAndRestartsTheClock() {
        decide(0, "user", USER);
        committed = true;
        decide(1, "user", USER, "mobs", KILL);
        decide(15, "user", USER, "mobs", Proposal.NONE);
        check(decide(30, "user", USER, "mobs", KILL), "user", Reason.PENDING_COMMITMENT);
        committed = false;
        check(decide(31, "user", USER, "mobs", KILL), "mobs", Reason.HIGHER_TIER);
    }

    @Test
    void commitmentNeverDelaysAnEmergencyNorItsEnd() {
        decide(0, "user", USER);
        committed = true;
        check(decide(1, "user", USER, "world", Proposal.emergency(Emergency.LAVA)), "world", Reason.PREEMPT_EMERGENCY);
        check(decide(2, "user", USER, "world", Proposal.NONE), "user", Reason.SWITCH_WITHDRAWN);
    }

    @Test
    void resetForgetsTheRunningSource() {
        decide(0, "user", USER, "mobs", KILL);
        scheduler.reset();
        check(decide(1, "user", USER, "mobs", Proposal.RELEASED), "user", Reason.INITIAL);
    }

    @Test
    void replayReproducesDecisions() {
        List<Scheduler.Step<String>> steps = List.of(
                new Scheduler.Step<>(0, List.of(new Candidate<>("user", USER, true)), false),
                new Scheduler.Step<>(1, List.of(new Candidate<>("user", USER, true), new Candidate<>("mobs", KILL, true)), true),
                new Scheduler.Step<>(2, List.of(new Candidate<>("user", USER, true), new Candidate<>("mobs", KILL, true)), false));
        assertEquals(List.of(Reason.INITIAL, Reason.PENDING_COMMITMENT, Reason.HIGHER_TIER),
                Scheduler.replay(0, 40, 20, steps).stream().map(Decision::reason).toList());
    }
}
