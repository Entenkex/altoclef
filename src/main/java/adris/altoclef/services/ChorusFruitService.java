package adris.altoclef.services;

import adris.altoclef.AltoClef;
import adris.altoclef.tasksystem.BackgroundService;
import baritone.api.utils.input.Input;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.item.Items;

/**
 * Eats a chorus fruit when levitation is about to end and there is no water bucket to land with.
 */
public class ChorusFruitService implements BackgroundService {

    private boolean doingChorusFruit = false;

    @Override
    public String getName() {
        return "Chorus fruit";
    }

    public boolean isActive() {
        return doingChorusFruit;
    }

    @Override
    public void tick() {
        AltoClef mod = AltoClef.getInstance();
        if (mod.getMLGBucketChain().isFalling(mod)) return;
        if (mod.getPlayer().hasStatusEffect(StatusEffects.LEVITATION) &&
                !mod.getPlayer().getItemCooldownManager().isCoolingDown(Items.CHORUS_FRUIT) &&
                mod.getPlayer().getActiveStatusEffects().get(StatusEffects.LEVITATION).getDuration() <= 70 &&
                mod.getItemStorage().hasItemInventoryOnly(Items.CHORUS_FRUIT) &&
                !mod.getItemStorage().hasItemInventoryOnly(Items.WATER_BUCKET)) {
            doingChorusFruit = true;
            mod.getSlotHandler().forceEquipItem(Items.CHORUS_FRUIT);
            mod.getInputControls().hold(Input.CLICK_RIGHT);
            mod.getExtraBaritoneSettings().setInteractionPaused(true);
        } else if (doingChorusFruit) {
            doingChorusFruit = false;
            mod.getInputControls().release(Input.CLICK_RIGHT);
            mod.getExtraBaritoneSettings().setInteractionPaused(false);
        }
    }
}
