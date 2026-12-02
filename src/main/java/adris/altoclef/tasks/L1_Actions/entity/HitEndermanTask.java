package adris.altoclef.tasks.L1_Actions.entity;

import adris.altoclef.AltoClef;
import adris.altoclef.tasksystem.Task;
import adris.altoclef.util.helpers.LookHelper;
import adris.altoclef.util.helpers.StorageHelper;
import adris.altoclef.util.slots.PlayerSlot;
import adris.altoclef.tasksystem.layers.Layer;
import adris.altoclef.tasksystem.layers.TaskLayer;
import net.minecraft.entity.Entity;
import net.minecraft.entity.mob.EndermanEntity;
import net.minecraft.item.AxeItem;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.item.SwordItem;

/**
 * Kills one enderman without provoking the others: looks at its body instead of its eyes, and does not let a sword
 * sweep hit a calm one next to it (an axe does not sweep; without one it waits a moment).
 */
@TaskLayer(Layer.L1)
public class HitEndermanTask extends KillEntityTask {

    private static final double SWEEP_RANGE = 2;
    private static final int MAX_WAIT_TICKS = 20;

    private static final Item[] AXES = {Items.NETHERITE_AXE, Items.DIAMOND_AXE, Items.IRON_AXE, Items.STONE_AXE};

    private int waited = 0;

    public HitEndermanTask(Entity enderman) {
        super(enderman);
    }

    /** A fully charged sword hit on {@code target} would also hit an enderman that is not angry yet. */
    public static boolean sweepHitsCalmOne(AltoClef mod, Entity target) {
        for (EndermanEntity other : mod.getEntityTracker().getTrackedEntities(EndermanEntity.class)) {
            if (other != target && other.isAlive() && !other.isAngry()
                    && other.squaredDistanceTo(target) < SWEEP_RANGE * SWEEP_RANGE) return true;
        }
        return false;
    }

    @Override
    protected Task onEntityInteract(AltoClef mod, Entity entity) {
        ItemStack hand = StorageHelper.getItemStackInSlot(PlayerSlot.getEquipSlot());
        if (sweepHitsCalmOne(mod, entity)) {
            if (!(hand.getItem() instanceof AxeItem)) {
                for (Item axe : AXES) {
                    if (mod.getItemStorage().hasItem(axe)) {
                        mod.getSlotHandler().forceEquipItem(axe);
                        return null;
                    }
                }
            }
            if (hand.getItem() instanceof SwordItem && waited < MAX_WAIT_TICKS) {
                waited++;
                setDebugState("Waiting, the sweep would hit a calm one");
                return null;
            }
        } else if (equipWeapon(mod)) {
            return null;
        }
        boolean mayHit = mod.getPlayer().isOnGround() || mod.getPlayer().getVelocity().getY() < 0 || mod.getPlayer().isTouchingWater();
        if (mayHit && mod.getPlayer().getAttackCooldownProgress(0) >= 1) {
            LookHelper.lookAt(mod, entity.getPos().add(0, entity.getHeight() * 0.4, 0));
            mod.getControllerExtras().attack(entity);
            waited = 0;
        }
        return null;
    }
}
