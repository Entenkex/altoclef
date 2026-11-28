package adris.altoclef.services;

import adris.altoclef.AltoClef;
import adris.altoclef.tasksystem.BackgroundService;
import adris.altoclef.tasks.movement.EnterNetherPortalTask;
import adris.altoclef.util.helpers.WorldHelper;
import adris.altoclef.util.time.TimerGame;
import baritone.api.utils.input.Input;
import adris.altoclef.tasksystem.Task;

/**
 * Swims up before drowning and stops block interaction while stuck in a nether portal, whoever controls the player.
 */
public class WorldSurvivalService implements BackgroundService {

    private final TimerGame portalStuckTimer = new TimerGame(5);
    private boolean wasAvoidingDrowning;

    @Override
    public String getName() {
        return "World survival reflexes";
    }

    @Override
    public void tick() {
        AltoClef mod = AltoClef.getInstance();
        handleDrowning(mod);

        if (isInNetherPortalByAccident(mod)) {
            // We can't break or place while inside a portal (not really)
            mod.getExtraBaritoneSettings().setInteractionPaused(true);
        } else {
            portalStuckTimer.reset();
            mod.getExtraBaritoneSettings().setInteractionPaused(false);
        }
    }

    /** In a portal for a while without wanting to: get out. */
    public boolean isStuckInPortal() {
        return portalStuckTimer.elapsed();
    }

    private void handleDrowning(AltoClef mod) {
        // Swim
        boolean avoidedDrowning = false;
        if (mod.getModSettings().shouldAvoidDrowning()) {
            if (!mod.getClientBaritone().getPathingBehavior().isPathing()) {
                if (mod.getPlayer().isTouchingWater() && mod.getPlayer().getAir() < mod.getPlayer().getMaxAir()) {
                    // Swim up!
                    mod.getInputControls().hold(Input.JUMP);
                    //mod.getClientBaritone().getInputOverrideHandler().setInputForceState(Input.JUMP, true);
                    avoidedDrowning = true;
                    wasAvoidingDrowning = true;
                }
            }
        }
        // Stop swimming up if we just swam.
        if (wasAvoidingDrowning && !avoidedDrowning) {
            wasAvoidingDrowning = false;
            mod.getInputControls().release(Input.JUMP);
            //mod.getClientBaritone().getInputOverrideHandler().setInputForceState(Input.JUMP, false);
        }
    }

    private static boolean isInNetherPortalByAccident(AltoClef mod) {
        if (!WorldHelper.isInNetherPortal()) return false;
        Task userTask = mod.getUserTaskChain().getCurrentTask();
        return userTask == null || !userTask.thisOrChildSatisfies(task -> task instanceof EnterNetherPortalTask);
    }
}
