package adris.altoclef.combat;

import adris.altoclef.settings.Setting;
import adris.altoclef.settings.SettingsManager;
import adris.altoclef.settings.SettingsService;

/**
 * Settings of the enderman hunt (key prefix {@code endermanHunt.}). Health is in half hearts.
 */
public final class EndermanHuntConfig {

    private static final String P = "endermanHunt.";
    private static EndermanHuntConfig instance;

    public final Setting<Integer> maxAngry;
    public final Setting<Integer> startHealth;
    public final Setting<Integer> retreatHealth;
    public final Setting<Integer> maxRecoverSeconds;

    private EndermanHuntConfig(SettingsManager m) {
        maxAngry = Setting.integer(P + "maxAngry", 2).range(1, 64)
                .description("Fight at most this many angry endermen at once; with more the bot retreats.").register(m);
        startHealth = Setting.integer(P + "startHealth", 14).range(0, 20)
                .description("Provoke an enderman only with at least this health, and go back to fighting after a retreat.").register(m);
        retreatHealth = Setting.integer(P + "retreatHealth", 8).range(0, 20)
                .description("Retreat from angry endermen at or below this health.").register(m);
        maxRecoverSeconds = Setting.integer(P + "maxRecoverSeconds", 20).range(0, 600)
                .description("How long to wait for startHealth before hunting on (never below retreatHealth).").register(m);
    }

    public static synchronized EndermanHuntConfig get() {
        if (instance == null) instance = new EndermanHuntConfig(SettingsService.manager());
        return instance;
    }
}
