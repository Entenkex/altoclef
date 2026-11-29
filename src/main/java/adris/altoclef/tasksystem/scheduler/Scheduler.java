package adris.altoclef.tasksystem.scheduler;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.function.BiPredicate;

/**
 * Decides which source controls the player (docs/task-architecture.md 2.2). Pure: proposals, time and commitment are
 * passed in and the decision contains all inputs, so it can be logged and replayed in tests.
 * <ul>
 *   <li>EMERGENCY preempts at once, whatever runs; inside the tier the fixed rank decides.</li>
 *   <li>Higher tier, or same tier and better by {@code switchMargin} (relative) → switch, unless the running task is
 *   committed. Commitment delays a switch for at most {@code maxCommitTicks}, and never an emergency or the end of
 *   one.</li>
 *   <li>A source that released after a lingering proposal keeps that proposal for {@code lingerTicks}.</li>
 *   <li>Ties: the running source wins, then the earlier one in the list.</li>
 * </ul>
 */
public class Scheduler<K> {

    /**
     * @param holdable the source has a started, unfinished task, i.e. there is something to linger / be committed to
     */
    public record Candidate<K>(K key, Proposal proposal, boolean holdable) {
    }

    public enum Reason {
        INITIAL,
        KEPT,
        /** another one is better, but not by the margin */
        KEPT_MARGIN,
        /** the running source released, its last lingering proposal still counts */
        LINGERING,
        /** a switch is due, but the running task is committed */
        PENDING_COMMITMENT,
        PREEMPT_EMERGENCY,
        HIGHER_TIER,
        SWITCH_BETTER,
        /** the running source has nothing to do any more */
        SWITCH_WITHDRAWN,
        /** no source wants to run */
        NONE
    }

    /**
     * @param best      the best candidate by priority (differs from {@code chosen} if the switch was held back)
     * @param committed whether the running task's commitment was asked and said "not now"
     */
    public record Decision<K>(K chosen, Priority priority, Reason reason, K previous, K best, boolean committed,
                              List<Candidate<K>> candidates) {
        public boolean switched() {
            return !Objects.equals(chosen, previous);
        }

        public Proposal proposalOf(K key) {
            for (Candidate<K> c : candidates) if (Objects.equals(c.key(), key)) return c.proposal();
            return Proposal.NONE;
        }
    }

    private double switchMargin;
    private long lingerTicks;
    private long maxCommitTicks;

    private K running;
    private Proposal lastWanted;
    private Proposal lastLinger;
    private long lastLingerTick;
    private long pendingSince = -1;

    public Scheduler(double switchMargin, long lingerTicks, long maxCommitTicks) {
        configure(switchMargin, lingerTicks, maxCommitTicks);
    }

    public void configure(double switchMargin, long lingerTicks, long maxCommitTicks) {
        this.switchMargin = switchMargin;
        this.lingerTicks = lingerTicks;
        this.maxCommitTicks = maxCommitTicks;
    }

    public K running() {
        return running;
    }

    public void reset() {
        running = null;
        lastWanted = null;
        lastLinger = null;
        pendingSince = -1;
    }

    /**
     * @param committed (running, best) → the running task refuses to be replaced right now; only asked if a switch
     *                  that commitment can delay is due
     */
    public Decision<K> decide(List<Candidate<K>> candidates, long now, BiPredicate<K, K> committed) {
        List<Candidate<K>> list = Collections.unmodifiableList(new ArrayList<>(candidates));
        Candidate<K> current = null;
        for (Candidate<K> c : list) {
            if (running != null && running.equals(c.key())) current = c;
        }

        Priority currentPriority = null;
        boolean lingering = false;
        if (current != null) {
            if (current.proposal().wants()) {
                remember(current.proposal(), now);
                currentPriority = current.proposal().priority();
            } else if (current.proposal().kind() == Proposal.Kind.RELEASED && current.holdable()
                    && lastLinger != null && now - lastLingerTick <= lingerTicks) {
                currentPriority = lastLinger.priority();
                lingering = true;
            }
        }

        // Strict comparison with the running one as the start value: it wins ties, then the list order decides.
        K best = currentPriority == null ? null : running;
        Priority bestPriority = currentPriority;
        Proposal bestProposal = null;
        for (Candidate<K> c : list) {
            if (c == current || !c.proposal().wants()) continue;
            if (bestPriority == null || c.proposal().priority().compareTo(bestPriority) > 0) {
                best = c.key();
                bestPriority = c.proposal().priority();
                bestProposal = c.proposal();
            }
        }

        if (best == null) {
            K previous = running;
            reset();
            return new Decision<>(null, null, Reason.NONE, previous, null, false, list);
        }
        if (best.equals(running)) {
            return keep(currentPriority, lingering ? Reason.LINGERING : Reason.KEPT, best, list);
        }
        if (current == null) {
            return switchTo(best, bestProposal, Reason.INITIAL, now, list);
        }
        if (bestPriority.tier() == Tier.EMERGENCY) {
            return switchTo(best, bestProposal, Reason.PREEMPT_EMERGENCY, now, list);
        }
        Reason reason;
        if (currentPriority == null) {
            reason = Reason.SWITCH_WITHDRAWN;
        } else if (bestPriority.tier() != currentPriority.tier()) {
            reason = Reason.HIGHER_TIER;
        } else if (bestPriority.score() > currentPriority.score() * (1 + switchMargin)) {
            reason = Reason.SWITCH_BETTER;
        } else {
            return keep(currentPriority, lingering ? Reason.LINGERING : Reason.KEPT_MARGIN, best, list);
        }
        boolean afterEmergency = lastWanted != null && lastWanted.priority().tier() == Tier.EMERGENCY;
        if (!afterEmergency && current.holdable() && committed.test(running, best)) {
            if (pendingSince < 0) pendingSince = now;
            if (now - pendingSince < maxCommitTicks) {
                Priority shown = currentPriority != null ? currentPriority : lastWanted == null ? null : lastWanted.priority();
                return new Decision<>(running, shown, Reason.PENDING_COMMITMENT, running, best, true, list);
            }
        }
        return switchTo(best, bestProposal, reason, now, list);
    }

    private Decision<K> keep(Priority priority, Reason reason, K best, List<Candidate<K>> list) {
        pendingSince = -1;
        return new Decision<>(running, priority, reason, running, best, false, list);
    }

    private Decision<K> switchTo(K key, Proposal proposal, Reason reason, long now, List<Candidate<K>> list) {
        K previous = running;
        running = key;
        pendingSince = -1;
        lastLinger = null;
        remember(proposal, now);
        return new Decision<>(key, proposal.priority(), reason, previous, key, false, list);
    }

    private void remember(Proposal proposal, long now) {
        lastWanted = proposal;
        if (proposal.linger()) {
            lastLinger = proposal;
            lastLingerTick = now;
        }
    }

    /** One logged decision input, for {@link #replay}. */
    public record Step<K>(long tick, List<Candidate<K>> candidates, boolean committed) {
    }

    /** Replays logged decision inputs on a fresh scheduler, see {@code Selector.replay}. */
    public static <K> List<Decision<K>> replay(double switchMargin, long lingerTicks, long maxCommitTicks, List<Step<K>> steps) {
        Scheduler<K> scheduler = new Scheduler<>(switchMargin, lingerTicks, maxCommitTicks);
        List<Decision<K>> result = new ArrayList<>();
        for (Step<K> step : steps) {
            result.add(scheduler.decide(step.candidates(), step.tick(), (running, best) -> step.committed()));
        }
        return result;
    }
}
