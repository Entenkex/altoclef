package adris.altoclef.tasksystem.strategy;

import adris.altoclef.AltoClef;
import adris.altoclef.tasksystem.Failure;
import adris.altoclef.tasksystem.ITaskCanForce;
import adris.altoclef.tasksystem.Task;
import adris.altoclef.tasksystem.TaskSystemListener;
import adris.altoclef.tasksystem.selection.PenaltyBook;
import adris.altoclef.tasksystem.selection.Score;
import adris.altoclef.tasksystem.selection.Selector;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Runs the strategies of one task (docs/task-architecture.md 2.4). Used by {@link StrategyTask} and, by composition,
 * by tasks that already have a base class (e.g. a {@code ResourceTask} calls it from {@code onResourceTick}).
 * <p>
 * Every tick: the active strategy is checked for applicability, all strategies are scored every
 * {@link #evalIntervalTicks}; {@link Selector} decides (margin, minDwell, commitment); penalties from failures decay.
 * The returned task is the active strategy's {@code task(mod)}. Selections that change something are reported to
 * {@link TaskSystemListener#strategySelected} (decision log).
 */
public class StrategyRunner {

    public static final double DEFAULT_SWITCH_MARGIN = 0.2;
    public static final long DEFAULT_MIN_DWELL_TICKS = 40;
    public static final long DEFAULT_EVAL_INTERVAL_TICKS = 10;
    public static final double DEFAULT_PENALTY_HALF_LIFE_TICKS = 1200;
    /** Score factor for a strategy whose task failed. */
    public static final double FAILURE_PENALTY = 0.3;

    private final Task owner;
    private final List<Strategy> strategies;
    private final Selector<String> selector;
    private final PenaltyBook<String> penalties;
    private final long evalIntervalTicks;
    private final Map<String, Optional<Score>> lastScores = new HashMap<>();
    private long ticks;
    private long lastFullEval = Long.MIN_VALUE;
    private Selector.Selection<String> last;

    public StrategyRunner(Task owner, List<Strategy> strategies) {
        this(owner, strategies, DEFAULT_SWITCH_MARGIN, DEFAULT_MIN_DWELL_TICKS, DEFAULT_EVAL_INTERVAL_TICKS,
                DEFAULT_PENALTY_HALF_LIFE_TICKS);
    }

    public StrategyRunner(Task owner, List<Strategy> strategies, double switchMargin, long minDwellTicks,
                          long evalIntervalTicks, double penaltyHalfLifeTicks) {
        this.owner = owner;
        this.strategies = List.copyOf(strategies);
        this.selector = new Selector<>(switchMargin, minDwellTicks);
        this.penalties = new PenaltyBook<>(penaltyHalfLifeTicks);
        this.evalIntervalTicks = evalIntervalTicks;
    }

    /** Call from the owner's {@code onStart}: forget the active strategy (penalties are kept, they decay). */
    public void start() {
        selector.reset();
        lastFullEval = Long.MIN_VALUE;
        last = null;
    }

    /**
     * @param currentChild the owner's running child (for commitment), may be null
     * @return the task of the active strategy, or {@code null} if none is applicable ({@link #noneApplicable()})
     */
    public Task tick(AltoClef mod, Task currentChild) {
        ticks++;
        String active = selector.active();
        boolean fullEval = active == null || ticks - lastFullEval >= evalIntervalTicks;
        List<Selector.Candidate<String>> candidates = new ArrayList<>(strategies.size());
        for (Strategy strategy : strategies) {
            Optional<Score> score;
            if (fullEval || strategy.id().equals(active)) {
                score = strategy.evaluate(mod).map(s -> s.withPenalty(s.penalty() * penalties.multiplier(strategy.id(), ticks)));
                lastScores.put(strategy.id(), score);
            } else {
                score = lastScores.getOrDefault(strategy.id(), Optional.empty());
            }
            candidates.add(new Selector.Candidate<>(strategy.id(), score));
        }
        if (fullEval) lastFullEval = ticks;

        boolean committed = currentChild != null && currentChild.thisOrChildSatisfies(
                t -> t instanceof ITaskCanForce force && force.shouldForce(null));
        Selector.Selection<String> selection = selector.select(candidates, ticks, committed);
        // Log switches, and the first tick of a blocked / impossible state; not the KEPT that follows every switch.
        boolean blocked = selection.reason() == Selector.Reason.PENDING_COMMITMENT || selection.reason() == Selector.Reason.NONE_APPLICABLE;
        if (selection.switched() || (blocked && (last == null || last.reason() != selection.reason()))) {
            TaskSystemListener.get().strategySelected(owner, selection);
        }
        last = selection;
        if (selection.chosen() == null) return null;
        return byId(selection.chosen()).task(mod);
    }

    /** The active strategy's task failed: penalise it and re-evaluate everything next tick. */
    public void onChildFailed(Failure failure) {
        String active = selector.active();
        if (active != null) penalties.apply(active, FAILURE_PENALTY, ticks);
        lastFullEval = Long.MIN_VALUE;
    }

    public boolean noneApplicable() {
        return last != null && last.reason() == Selector.Reason.NONE_APPLICABLE;
    }

    public String activeId() {
        return selector.active();
    }

    public Selector.Selection<String> lastSelection() {
        return last;
    }

    private Strategy byId(String id) {
        for (Strategy s : strategies) if (s.id().equals(id)) return s;
        throw new IllegalStateException("unknown strategy " + id);
    }
}
