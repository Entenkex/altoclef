package adris.altoclef.combat;

import adris.altoclef.settings.Setting;
import adris.altoclef.settings.SettingsManager;
import adris.altoclef.settings.SettingsService;

/**
 * Settings of mob defense near spawners and in endless fights (key prefix {@code defense.}).
 */
public final class DefenseConfig {

    private static final String P = "defense.";
    private static DefenseConfig instance;

    public final Setting<Boolean> onlyDefendNearSpawners;
    public final Setting<Integer> spawnerRange;
    public final Setting<Integer> stallSeconds;
    public final Setting<Integer> loneFightHealth;

    private DefenseConfig(SettingsManager m) {
        onlyDefendNearSpawners = Setting.bool(P + "onlyDefendNearSpawners", true)
                .description("""
                        Near (trial) spawners only defend (hit what is close, shield, flee at low health) instead of chasing
                        mobs, and smelt somewhere else. Not while the task is to farm mobs.""").register(m);
        spawnerRange = Setting.integer(P + "spawnerRange", 16).range(1, 64)
                .description("How close a spawner must be for onlyDefendNearSpawners.").register(m);
        stallSeconds = Setting.integer(P + "stallSeconds", 60).range(0, 3600)
                .description("Leave a place where mob defense was in control for this long. 0 = off.").register(m);
        loneFightHealth = Setting.integer(P + "loneFightHealth", 12).range(0, 21)
                .description("""
                        Fight a single zombie (not a baby) from this health (half hearts) on, also without sword and armor, instead
                        of running away. 21 = never.""").register(m);
    }

    public static synchronized DefenseConfig get() {
        if (instance == null) instance = new DefenseConfig(SettingsService.manager());
        return instance;
    }
}
