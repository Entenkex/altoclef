package adris.altoclef.tasksystem.scheduler;

import adris.altoclef.settings.Setting;
import adris.altoclef.settings.SettingsManager;
import adris.altoclef.settings.SettingsService;

/**
 * Settings of the scheduler (key prefix {@code scheduler.}), see docs/task-architecture.md 2.2.
 */
public final class SchedulerConfig {

    private static final String P = "scheduler.";
    private static SchedulerConfig instance;

    public final Setting<Float> switchMargin;
    public final Setting<Integer> lingerTicks;
    public final Setting<Integer> maxCommitTicks;

    private SchedulerConfig(SettingsManager m) {
        switchMargin = Setting.floating(P + "switchMargin", 0f).range(0f, 10f)
                .description("""
                        How much better (relative, 0.2 = 20 %) another source of the same tier must be before it takes
                        over. Emergencies and higher tiers ignore this.""").register(m);
        lingerTicks = Setting.integer(P + "lingerTicks", 40).range(0, 1200)
                .description("""
                        How long mob defense keeps control after it last saw a reason to fight or flee, so it does not
                        flip back and forth with the user task at a mob's detection edge. 0 = off.""").register(m);
        maxCommitTicks = Setting.integer(P + "maxCommitTicks", 20).range(0, 1200)
                .description("""
                        How long a task that can't be interrupted right now (e.g. mid-jump) may delay a switch to
                        another source. Emergencies are never delayed. 0 = off.""").register(m);
    }

    public static synchronized SchedulerConfig get() {
        if (instance == null) instance = new SchedulerConfig(SettingsService.manager());
        return instance;
    }
}
