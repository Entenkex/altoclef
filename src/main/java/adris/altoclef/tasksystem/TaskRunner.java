package adris.altoclef.tasksystem;

import adris.altoclef.AltoClef;
import adris.altoclef.Debug;
import adris.altoclef.tasksystem.scheduler.Emergency;
import adris.altoclef.tasksystem.scheduler.Scheduler;
import adris.altoclef.tasksystem.scheduler.SchedulerConfig;
import adris.altoclef.tasksystem.scheduler.Proposal;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Runs the background services, asks every task chain for its {@link Proposal} and ticks the one the
 * {@link Scheduler} picks.
 */
public class TaskRunner {

    private final ArrayList<TaskChain> chains = new ArrayList<>();
    private final ArrayList<BackgroundService> services = new ArrayList<>();
    private final Scheduler<TaskChain> scheduler = new Scheduler<>(0, 0, 0);
    private final AltoClef mod;
    private boolean active;
    private long ticks;

    private TaskChain cachedCurrentTaskChain = null;
    private Scheduler.Decision<TaskChain> lastDecision = null;

    public String statusReport = " (no chain running) ";

    public TaskRunner(AltoClef mod) {
        this.mod = mod;
        active = false;
    }

    public void tick() {
        if (!active || !AltoClef.inGame()) {
            statusReport = " (no chain running) ";
            return;
        }
        ticks++;
        mod.getBotState().nextTick();
        SchedulerConfig config = SchedulerConfig.get();
        scheduler.configure(config.switchMargin.get(), config.lingerTicks.get(), config.maxCommitTicks.get());

        for (BackgroundService service : services) {
            service.tick();
        }
        // A service can stop the bot (death menu) or leave the world.
        if (!active || !AltoClef.inGame()) return;

        runChains();
    }

    /** One scheduler step: propose, decide, interrupt the old chain, tick the chosen one. */
    void runChains() {
        List<Scheduler.Candidate<TaskChain>> candidates = new ArrayList<>(chains.size());
        for (TaskChain chain : chains) {
            Proposal proposal = chain.isActive() ? chain.propose() : Proposal.NONE;
            candidates.add(new Scheduler.Candidate<>(chain, proposal, chain.canBeHeld()));
        }
        Scheduler.Decision<TaskChain> decision = scheduler.decide(candidates, ticks,
                (running, best) -> running.isCommittedAgainst(best));
        lastDecision = decision;

        TaskChain previous = cachedCurrentTaskChain;
        TaskChain chosen = decision.chosen();
        if (previous != null && chosen != previous) {
            previous.onInterrupt(chosen);
        }
        cachedCurrentTaskChain = chosen;
        if (chosen != null) {
            statusReport = "Chain: " + chosen.getName() + ", priority: " + decision.priority()
                    + (decision.reason() == Scheduler.Reason.LINGERING ? " (lingering)" : "");
            chosen.tick();
        } else {
            statusReport = " (no chain running) ";
        }
        if (mod != null) mod.getBotState().collectHints(chosen == null ? List.of() : chosen.getTasks());
        TaskSystemListener.get().runnerTicked(decision, previous, chosen);
    }

    public void addTaskChain(TaskChain chain) {
        chains.add(chain);
    }

    public void addService(BackgroundService service) {
        services.add(service);
    }

    public void enable() {
        if (!active) {
            mod.getBehaviour().push();
            mod.getBehaviour().setPauseOnLostFocus(false);
        }
        active = true;
    }

    public void disable() {
        if (active) {
            mod.getBehaviour().pop();
            Debug.logMessage("Stopped");
        }
        for (TaskChain chain : chains) {
            chain.stop();
        }
        mod.getBotState().reset();
        scheduler.reset();
        lastDecision = null;
        active = false;
    }

    public boolean isActive() {
        return active;
    }

    public TaskChain getCurrentTaskChain() {
        return cachedCurrentTaskChain;
    }

    /** The decision of the last tick with all candidates ({@code @tasks}). */
    public Optional<Scheduler.Decision<TaskChain>> getLastDecision() {
        return Optional.ofNullable(lastDecision);
    }

    /** The emergency that controls the player as of the last tick. */
    public Optional<Emergency> runningEmergency() {
        if (!active || lastDecision == null || lastDecision.priority() == null) return Optional.empty();
        return lastDecision.priority().emergency();
    }

    public List<BackgroundService> getServices() {
        return List.copyOf(services);
    }

    // Kinda jank ngl
    public AltoClef getMod() {
        return mod;
    }
}
