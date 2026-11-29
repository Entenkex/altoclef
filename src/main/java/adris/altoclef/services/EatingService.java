package adris.altoclef.services;

import adris.altoclef.AltoClef;
import adris.altoclef.botstate.UseKeyArbiter;
import adris.altoclef.tasksystem.BackgroundService;
import adris.altoclef.settings.Setting;
import adris.altoclef.settings.SettingsManager;
import adris.altoclef.settings.SettingsService;
import adris.altoclef.multiversion.FoodComponentWrapper;
import adris.altoclef.multiversion.item.ItemVer;
import adris.altoclef.tasks.speedrun.DragonBreathTracker;
import adris.altoclef.util.helpers.*;
import adris.altoclef.util.slots.PlayerSlot;
import baritone.api.utils.input.Input;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.util.Pair;
import net.minecraft.util.math.BlockPos;

import java.util.Objects;
import java.util.Optional;

/**
 * Eats in the background, whoever controls the player. Collecting food is the food chain's job.
 */
public class EatingService implements BackgroundService {

    private static final EatingConfig config = new EatingConfig(SettingsService.manager());

    private final DragonBreathTracker dragonBreathTracker = new DragonBreathTracker();
    private boolean isTryingToEat = false;
    private boolean requestFillup = false;
    private boolean hasFood = false;
    private boolean shouldStop = false;
    private boolean blocked = true;
    private int foodScore = 0;
    private int lastFoodLevel = 20;
    /** When the needed meal in progress began, -1 if there is none. */
    private long mealStart = -1;
    private Optional<Item> cachedPerfectFood = Optional.empty();

    @Override
    public String getName() {
        return "Eating";
    }

    @Override
    public void tick() {
        AltoClef mod = AltoClef.getInstance();
        int foodLevel = mod.getPlayer().getHungerManager().getFoodLevel();
        boolean ateSomething = foodLevel > lastFoodLevel;
        lastFoodLevel = foodLevel;
        if (speaksAgainstEating(mod)) {
            blocked = true;
            stopEat();
            return;
        }
        blocked = false;

        Pair<Integer, Optional<Item>> calculation = calculateFood(mod);
        foodScore = calculation.getLeft();
        cachedPerfectFood = calculation.getRight();
        hasFood = foodScore > 0;
        // If we requested a fillup but we're full, stop.
        if (requestFillup && mod.getPlayer().getHungerManager().getFoodLevel() >= 20) {
            requestFillup = false;
        }
        // If we no longer have food, we no longer can eat.
        if (!hasFood) {
            requestFillup = false;
        }

        /*
        - Eats if:
        - We're hungry and have food that fits
            - We're low on health and maybe a little bit hungry
            - We're very low on health and are even slightly hungry
        - We're kind of hungry and have food that fits perfectly
         */
        //FIXME should check if currently fighting
        if (hasFood && (needsToEat() || requestFillup) && cachedPerfectFood.isPresent() &&
                !mod.getMLGBucketChain().isChorusFruiting()) {
            // The shield may go first. Asking also tells it that we are waiting.
            UseKeyArbiter useKey = mod.getBotState().useKey();
            boolean needed = needsToEat();
            if (!useKey.acquire(UseKeyArbiter.User.EAT, needed, mod.getBotState().tick(), mod.getPlayer().getHealth())) {
                blocked = true;
                stopEat();
                return;
            }
            boolean tookTooLong = mealStart >= 0 && mod.getBotState().tick() - mealStart >= UseKeyArbiter.MEAL_MAX_TICKS;
            if (ateSomething || tookTooLong) {
                if (ateSomething) useKey.mealFinished();
                mealStart = -1;
            } else if (needed && mealStart < 0) {
                mealStart = mod.getBotState().tick();
            }
            // Make sure we're not facing a container
            if (!LookHelper.tryAvoidingInteractable(mod)) {
                blocked = true;
                return;
            }
            startEat(mod, cachedPerfectFood.get());
        } else {
            stopEat();
        }
    }

    private boolean speaksAgainstEating(AltoClef mod) {
        if (WorldHelper.isInNetherPortal()) return true;
        // do not interrupt defending from mobs by eating
        if (mod.getMobDefenseChain().isPuttingOutFire()
                || mod.getMobDefenseChain().isDoingAcrobatics()) {
            return true;
        }
        dragonBreathTracker.updateBreath(mod);
        for (BlockPos playerIn : WorldHelper.getBlocksTouchingPlayer()) {
            if (dragonBreathTracker.isTouchingDragonBreath(playerIn)) return true;
        }
        if (!mod.getModSettings().isAutoEat()) return true;
        // do NOT eat while in lava if we are escaping it
        if (mod.getPlayer().isInLava()) return true;
        // We're in danger, don't eat now!!
        return !mod.getMLGBucketChain().doneMLG() || mod.getMLGBucketChain().isFalling(mod) || shouldStop;
    }

    /** Something speaks against eating right now (shielding, falling, lava, portal, switched off, ...). */
    public boolean isBlocked() {
        return blocked;
    }

    /** Food units in the inventory, as of the last tick that was not blocked. */
    public int foodScore() {
        return foodScore;
    }

    public boolean isTryingToEat() {
        return isTryingToEat;
    }

    public boolean hasFood() {
        return hasFood;
    }

    public void shouldStop(boolean shouldStopInput) {
        shouldStop = shouldStopInput;
    }

    public boolean isShouldStop() {
        return shouldStop;
    }

    private void startEat(AltoClef mod, Item food) {
        //Debug.logInternal("EATING " + toUse.getTranslationKey() + " : " + test);
        if (mod.getPlayer().isBlocking()) {
            mod.log("want to eat, trying to stop shielding...");
            mod.getInputControls().release(Input.CLICK_RIGHT);
            return;
        }

        isTryingToEat = true;
        requestFillup = true;
        mod.getSlotHandler().forceEquipItem(new Item[]{food}, true); //"true" because it's food
        mod.getInputControls().hold(Input.CLICK_RIGHT);
        mod.getBotState().interactionPause().pause("eat");
    }

    public void stopEat() {
        mealStart = -1;
        if (isTryingToEat) {
            AltoClef altoClef = AltoClef.getInstance();

            if (altoClef.getItemStorage().hasItem(Items.SHIELD) || altoClef.getItemStorage().hasItemInOffhand(Items.SHIELD)) {
                if (StorageHelper.getItemStackInSlot(PlayerSlot.OFFHAND_SLOT).getItem() != Items.SHIELD) {
                    altoClef.getSlotHandler().forceEquipItemToOffhand(Items.SHIELD);
                } else {
                    isTryingToEat = false;
                    requestFillup = false;
                }
            } else {
                isTryingToEat = false;
                requestFillup = false;
            }
            UseKeyArbiter useKey = altoClef.getBotState().useKey();
            // Not if the shield already took the key over: this would lower it again.
            if (!useKey.isOwner(UseKeyArbiter.User.SHIELD)) altoClef.getInputControls().release(Input.CLICK_RIGHT);
            useKey.release(UseKeyArbiter.User.EAT);
            altoClef.getBotState().interactionPause().resume("eat");
        }
    }

    public boolean needsToEat() {
        if (!hasFood() || shouldStop) {
            return false;
        }

        ClientPlayerEntity player = MinecraftClient.getInstance().player;
        assert player != null;
        int foodLevel = player.getHungerManager().getFoodLevel();
        float health = player.getHealth();

        if (foodLevel >= 20) {
            // We can't eat.
            return false;
        }

        // Once begun it stays needed: "fits perfectly" ends as soon as the hunger drops by one, and mob defense would
        // swap the food for a sword (2026-11-29, hunger 12 -> 11 with a steak in hand).
        if (mealStart >= 0 && AltoClef.getInstance().getBotState().tick() - mealStart < UseKeyArbiter.MEAL_MAX_TICKS) {
            return true;
        }

        if (health <= 10) {
            return true;
        }
        //Debug.logMessage("FOOD: " + foodLevel + " -- HEALTH: " + health);

        // Eat if we're desperate/need to heal ASAP
        if (player.isOnFire() || player.hasStatusEffect(StatusEffects.WITHER) || health < config.alwaysEatWhenWitherOrFireAndHealthBelow.get()) {
            return true;
        } else if (foodLevel > config.alwaysEatWhenBelowHunger.get()) {
            if (health < config.alwaysEatWhenBelowHealth.get()) {
                return true;
            }
        } else {
            // We have half hunger
            return true;
        }

        // Eat if we're  units hungry and we have a perfect fit.
        if (foodLevel < config.alwaysEatWhenBelowHungerAndPerfectFit.get() && cachedPerfectFood.isPresent()) {
            int need = 20 - foodLevel;
            Item best = cachedPerfectFood.get();

            int fills = (ItemVer.getFoodComponent(best) != null) ? ItemVer.getFoodComponent(best).getHunger() : -1;
            return fills == need;
        }

        return false;
    }

    private Pair<Integer, Optional<Item>> calculateFood(AltoClef mod) {
        Item bestFood = null;
        double bestFoodScore = Double.NEGATIVE_INFINITY;
        int foodTotal = 0;
        ClientPlayerEntity player = mod.getPlayer();
        float health = player != null ? player.getHealth() : 20;
        //float toHeal = player != null? 20 - player.getHealth() : 0;
        float hunger = player != null ? player.getHungerManager().getFoodLevel() : 20;
        float saturation = player != null ? player.getHungerManager().getSaturationLevel() : 20;
        // Get best food item + calculate food total
        for (ItemStack stack : mod.getItemStorage().getItemStacksPlayerInventory(true)) {
            if (ItemVer.isFood(stack)) {
                // Ignore protected items
                if (!ItemHelper.canThrowAwayStack(mod, stack)) continue;

                // Ignore spider eyes
                if (stack.getItem() == Items.SPIDER_EYE) {
                    continue;
                }

                FoodComponentWrapper food = ItemVer.getFoodComponent(stack.getItem());

                assert food != null;
                float hungerIfEaten = Math.min(hunger + food.getHunger(), 20);
                float saturationIfEaten = Math.min(hungerIfEaten, saturation + food.getSaturationModifier());
                float gainedSaturation = (saturationIfEaten - saturation);
                float gainedHunger = (hungerIfEaten - hunger);
                float hungerNotFilled = 20 - hungerIfEaten;

                float saturationWasted = food.getSaturationModifier() - gainedSaturation;
                float hungerWasted = food.getHunger() - gainedHunger;

                boolean prioritizeSaturation = health < config.prioritizeSaturationWhenBelowHealth.get();
                float saturationGoodScore = prioritizeSaturation ? gainedSaturation * config.foodPickPrioritizeSaturationSaturationMultiplier.get() : gainedSaturation;
                float saturationLossPenalty = prioritizeSaturation ? 0 : saturationWasted * config.foodPickSaturationWastePenaltyMultiplier.get();
                float hungerLossPenalty = hungerWasted * config.foodPickHungerWastePenaltyMultiplier.get();
                float hungerNotFilledPenalty = hungerNotFilled * config.foodPickHungerNotFilledPenaltyMultiplier.get();

                float score = saturationGoodScore - saturationLossPenalty - hungerLossPenalty - hungerNotFilledPenalty;

                if (stack.getItem() == Items.ROTTEN_FLESH) {
                    score -= config.foodPickRottenFleshPenalty.get();
                }
                if (score > bestFoodScore) {
                    bestFoodScore = score;
                    bestFood = stack.getItem();
                }

                foodTotal += Objects.requireNonNull(ItemVer.getFoodComponent(stack.getItem())).getHunger() * stack.getCount();
            }
        }

        return new Pair<>(foodTotal, Optional.ofNullable(bestFood));
    }

    /**
     * Eating behaviour (key prefix {@code foodChain.}). Health and hunger are in half hearts / half drumsticks (0-20).
     */
    static class EatingConfig {
        private static final String P = "foodChain.";
        final Setting<Integer> alwaysEatWhenWitherOrFireAndHealthBelow;
        final Setting<Integer> alwaysEatWhenBelowHunger;
        final Setting<Integer> alwaysEatWhenBelowHealth;
        final Setting<Integer> alwaysEatWhenBelowHungerAndPerfectFit;
        final Setting<Integer> prioritizeSaturationWhenBelowHealth;
        final Setting<Float> foodPickPrioritizeSaturationSaturationMultiplier;
        final Setting<Float> foodPickSaturationWastePenaltyMultiplier;
        final Setting<Float> foodPickHungerWastePenaltyMultiplier;
        final Setting<Float> foodPickHungerNotFilledPenaltyMultiplier;
        final Setting<Float> foodPickRottenFleshPenalty;
        final Setting<Float> runDontEatMaxHealth;
        final Setting<Integer> runDontEatMaxHunger;
        final Setting<Integer> canTankHitsAndEatArmor;
        final Setting<Integer> canTankHitsAndEatMaxHunger;

        EatingConfig(SettingsManager m) {
            alwaysEatWhenWitherOrFireAndHealthBelow = Setting.integer(P + "alwaysEatWhenWitherOrFireAndHealthBelow", 6).range(0, 20)
                    .description("Always eat when burning or withering and health is below this.").register(m);
            alwaysEatWhenBelowHunger = Setting.integer(P + "alwaysEatWhenBelowHunger", 10).range(0, 20)
                    .description("Always eat when hunger is below this.").register(m);
            alwaysEatWhenBelowHealth = Setting.integer(P + "alwaysEatWhenBelowHealth", 14).range(0, 20)
                    .description("Eat (if hunger allows) when health is below this.").register(m);
            alwaysEatWhenBelowHungerAndPerfectFit = Setting.integer(P + "alwaysEatWhenBelowHungerAndPerfectFit", 20 - 5).range(0, 20)
                    .description("Eat when hunger is below this and a food fits perfectly.").register(m);
            prioritizeSaturationWhenBelowHealth = Setting.integer(P + "prioritizeSaturationWhenBelowHealth", 8).range(0, 20)
                    .description("Below this health, prefer food with high saturation.").register(m);
            foodPickPrioritizeSaturationSaturationMultiplier = Setting.floating(P + "foodPickPrioritizeSaturationSaturationMultiplier", 8f).range(0f, 1000f)
                    .description("Food choice: weight of gained saturation when saturation is prioritized.").register(m);
            foodPickSaturationWastePenaltyMultiplier = Setting.floating(P + "foodPickSaturationWastePenaltyMultiplier", 1f).range(0f, 1000f)
                    .description("Food choice: penalty per wasted saturation point.").register(m);
            foodPickHungerWastePenaltyMultiplier = Setting.floating(P + "foodPickHungerWastePenaltyMultiplier", 2f).range(0f, 1000f)
                    .description("Food choice: penalty per wasted hunger point.").register(m);
            foodPickHungerNotFilledPenaltyMultiplier = Setting.floating(P + "foodPickHungerNotFilledPenaltyMultiplier", 1f).range(0f, 1000f)
                    .description("Food choice: penalty per hunger point that stays unfilled.").register(m);
            foodPickRottenFleshPenalty = Setting.floating(P + "foodPickRottenFleshPenalty", 100f).range(0f, 10_000f)
                    .description("Food choice: penalty for rotten flesh.").register(m);
            runDontEatMaxHealth = Setting.floating(P + "runDontEatMaxHealth", 3f).range(0f, 20f)
                    .description("With enemies close and health at or below this, run instead of eating.").register(m);
            runDontEatMaxHunger = Setting.integer(P + "runDontEatMaxHunger", 3).range(0, 20)
                    .description("With enemies close and hunger at or below this, run instead of eating.").register(m);
            canTankHitsAndEatArmor = Setting.integer(P + "canTankHitsAndEatArmor", 15).range(0, 30)
                    .description("With at least this much armor the bot eats even while being hit.").register(m);
            canTankHitsAndEatMaxHunger = Setting.integer(P + "canTankHitsAndEatMaxHunger", 3).range(0, 20)
                    .description("Max hunger at which the bot eats while tanking hits.").register(m);
        }
    }
}
