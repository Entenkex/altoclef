package adris.altoclef.tasksystem;

import adris.altoclef.AltoClef;
import adris.altoclef.Debug;
import adris.altoclef.tasksystem.scheduler.Emergency;
import adris.altoclef.tasksystem.scheduler.IdleWatch;
import adris.altoclef.tasksystem.scheduler.Scheduler;
import adris.altoclef.tasksystem.scheduler.SchedulerConfig;
import adris.altoclef.tasksystem.scheduler.Proposal;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Runs the background services, asks every task source for its {@link Proposal} and ticks the one the
 * {@link Scheduler} picks.
 */
public class TaskRunner {

    private final ArrayList<TaskSource> sources = new ArrayList<>();
    private final ArrayList<BackgroundService> services = new ArrayList<>();
    private final Scheduler<TaskSource> scheduler = new Scheduler<>(0, 0, 0);
    private final IdleWatch<TaskSource> idleWatch = new IdleWatch<>(100, 200);
    private final AltoClef mod;
    private boolean active;
    private long ticks;

    private TaskSource currentSource = null;
    private Scheduler.Decision<TaskSource> lastDecision = null;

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

        runSources();
    }

    /** One scheduler step: propose, decide, interrupt the old source, tick the chosen one. */
    void runSources() {
        List<Scheduler.Candidate<TaskSource>> candidates = new ArrayList<>(sources.size());
        for (TaskSource source : sources) {
            Proposal proposal = source.isActive() ? source.propose() : Proposal.NONE;
            if (idleWatch.isMuted(source, ticks) && !proposal.isEmergency()) proposal = Proposal.NONE;
            candidates.add(new Scheduler.Candidate<>(source, proposal, source.canBeHeld()));
        }
        Scheduler.Decision<TaskSource> decision = scheduler.decide(candidates, ticks,
                (running, best) -> running.isCommittedAgainst(best));
        lastDecision = decision;

        TaskSource previous = currentSource;
        TaskSource chosen = decision.chosen();
        if (previous != null && chosen != previous) {
            previous.onInterrupt(chosen);
        }
        currentSource = chosen;
        if (chosen != null) {
            statusReport = "Chain: " + chosen.getName() + ", priority: " + decision.priority()
                    + (decision.reason() == Scheduler.Reason.LINGERING ? " (lingering)" : "");
            chosen.tick();
        } else {
            statusReport = " (no chain running) ";
        }
        if (mod != null) mod.getBotState().collectHints(chosen == null ? List.of() : chosen.getTasks());
        if (chosen != null && decision.priority() != null
                && idleWatch.ran(chosen, decision.priority().tier(), !chosen.getTasks().isEmpty(), ticks)) {
            Debug.logWarning(chosen.getName() + " kept control without running a task, muted for a while.");
            TaskSystemListener.get().sourceIdle(chosen, decision.proposalOf(chosen).reason());
        }
        TaskSystemListener.get().runnerTicked(decision, previous, chosen);
    }

    public void addTaskSource(TaskSource source) {
        sources.add(source);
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
        for (TaskSource source : sources) {
            source.stop();
        }
        mod.getBotState().reset();
        scheduler.reset();
        idleWatch.reset();
        lastDecision = null;
        active = false;
    }

    public boolean isActive() {
        return active;
    }

    public TaskSource getCurrentTaskSource() {
        return currentSource;
    }

    /** The decision of the last tick with all candidates ({@code @tasks}). */
    public Optional<Scheduler.Decision<TaskSource>> getLastDecision() {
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
