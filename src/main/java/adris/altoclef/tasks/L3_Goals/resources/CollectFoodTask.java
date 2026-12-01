package adris.altoclef.tasks.L3_Goals.resources;

import adris.altoclef.AltoClef;
import adris.altoclef.util.RegistryCrafting;
import adris.altoclef.Debug;
import adris.altoclef.TaskCatalogue;
import adris.altoclef.multiversion.item.ItemVer;
import adris.altoclef.tasks.L3_Goals.resources.CraftInInventoryTask;
import adris.altoclef.tasks.L1_Actions.DoToClosestBlockTask;
import adris.altoclef.tasks.L1_Actions.construction.DestroyBlockTask;
import adris.altoclef.tasks.L3_Goals.resources.CraftInTableTask;
import adris.altoclef.tasks.L2_Processes.smelting.SmeltInSmokerTask;
import adris.altoclef.tasks.L1_Actions.movement.PickupDroppedItemTask;
import adris.altoclef.tasks.L1_Actions.movement.TravelExploreTask;
import adris.altoclef.tasksystem.IGetsFood;
import adris.altoclef.tasksystem.Task;
import adris.altoclef.tasksystem.selection.Score;
import adris.altoclef.tasksystem.strategy.Strategy;
import adris.altoclef.tasksystem.strategy.StrategyRunner;
import adris.altoclef.util.ItemTarget;
import adris.altoclef.util.SmeltTarget;
import adris.altoclef.util.CraftTarget;
import adris.altoclef.util.helpers.StorageHelper;
import adris.altoclef.util.helpers.WorldHelper;
import adris.altoclef.util.slots.Slot;
import adris.altoclef.util.slots.SmokerSlot;
import adris.altoclef.util.time.TimerGame;
import adris.altoclef.tasksystem.layers.Layer;
import adris.altoclef.tasksystem.layers.TaskLayer;
import net.minecraft.block.*;
import net.minecraft.entity.Entity;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.mob.HostileEntity;
import net.minecraft.entity.mob.SlimeEntity;
import net.minecraft.entity.passive.*;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.screen.SmokerScreenHandler;
import net.minecraft.util.math.BlockPos;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Predicate;

@TaskLayer(Layer.L3)
public class CollectFoodTask extends Task implements IGetsFood {


    // Represents order of preferred mobs to least preferred
    public static final CookableFoodTarget[] COOKABLE_FOODS = new CookableFoodTarget[]{
            new CookableFoodTarget("beef", CowEntity.class),
            new CookableFoodTarget("porkchop", PigEntity.class),
            new CookableFoodTarget("chicken", ChickenEntity.class),
            new CookableFoodTarget("mutton", SheepEntity.class),
            new CookableFoodTarget("rabbit", RabbitEntity.class)
    };

    public static final Item[] ITEMS_TO_PICK_UP = new Item[]{
            Items.ENCHANTED_GOLDEN_APPLE,
            Items.GOLDEN_APPLE,
            Items.GOLDEN_CARROT,
            Items.BREAD,
            Items.BAKED_POTATO
    };

    public static final CropTarget[] CROPS = new CropTarget[]{
            new CropTarget(Items.WHEAT, Blocks.WHEAT),
            new CropTarget(Items.CARROT, Blocks.CARROTS)
    };

    private final double unitsNeeded;
    private final TimerGame checkNewOptionsTimer = new TimerGame(10);
    private SmeltInSmokerTask smeltTask = null;
    private Task currentResourceTask = null;

    public CollectFoodTask(double unitsNeeded) {
        this.unitsNeeded = unitsNeeded;
    }

    private static double getFoodPotential(ItemStack food) {
        if (food == null) return 0;
        int count = food.getCount();
        if (count <= 0) return 0;
        for (CookableFoodTarget cookable : COOKABLE_FOODS) {
            if (food.getItem() == cookable.getRaw()) {
                assert ItemVer.getFoodComponent(cookable.getCooked()) != null;
                return count * ItemVer.getFoodComponent(cookable.getCooked()).getHunger();
            }
        }

        //bread logic
        assert ItemVer.getFoodComponent( Items.BREAD) != null;

        if (food.getItem().equals(Items.HAY_BLOCK)) {
            return 3* ItemVer.getFoodComponent(Items.BREAD).getHunger()*count;
        }
        if (food.getItem().equals(Items.WHEAT)) {
            return (double) (ItemVer.getFoodComponent(Items.BREAD).getHunger() * count) /3;
        }

        // We're just an ordinary item.
        if (ItemVer.isFood(food.getItem())) {
            assert ItemVer.getFoodComponent(food.getItem()) != null;
            return count * ItemVer.getFoodComponent(food.getItem()).getHunger();
        }
        return 0;
    }

    // Gets the units of food if we were to convert all of our raw resources to food.
    @SuppressWarnings("RedundantCast")
    public static double calculateFoodPotential(AltoClef mod) {
        double potentialFood = 0;
        for (ItemStack food : mod.getItemStorage().getItemStacksPlayerInventory(true)) {
            potentialFood += getFoodPotential(food);
        }
        // Hay and wheat are in getFoodPotential already (as the bread they make).
        // Check smelting
        ScreenHandler screen = mod.getPlayer().currentScreenHandler;
        if (screen instanceof SmokerScreenHandler) {
            potentialFood += getFoodPotential(StorageHelper.getItemStackInSlot(SmokerSlot.INPUT_SLOT_MATERIALS));
            potentialFood += getFoodPotential(StorageHelper.getItemStackInSlot(SmokerSlot.OUTPUT_SLOT));
        }
        return potentialFood;
    }

    @Override
    protected void onStart() {
        AltoClef mod = AltoClef.getInstance();

        mod.getBehaviour().push();
        strategies.start();
        lastStrategyTask = null;
        // Protect ALL food
        mod.getBehaviour().addProtectedItems(ITEMS_TO_PICK_UP);

        // Allow us to consume food.
        /*
        for (CookableFoodTarget food : COOKABLE_FOODS)
            mod.getBehaviour().addProtectedItems(food.getRaw(), food.getCooked());
            mod.getBehaviour().addProtectedItems(crop.cropItem);
        }
         */
        mod.getBehaviour().addProtectedItems(Items.HAY_BLOCK, Items.SWEET_BERRIES);
    }

    @Override
    protected Task onTick() {
        AltoClef mod = AltoClef.getInstance();

        blackListChickenJockeys(mod);

        List<BlockPos> haysPos = mod.getBlockScanner().getKnownLocations(Blocks.HAY_BLOCK);
        for (BlockPos HaysPos : haysPos) {
            BlockPos haysUpPos = HaysPos.up();
            if (mod.getWorld().getBlockState(haysUpPos).getBlock() == Blocks.CARVED_PUMPKIN) {
                Debug.logMessage("Blacklisting pillage hay bales.");
                mod.getBlockScanner().requestBlockUnreachable(HaysPos, 0);
            }
        }
        // If we were previously smelting, keep on smelting.
        if (smeltTask != null && smeltTask.isActive() && !smeltTask.isFinished()) {
            // TODO: If we don't have cooking materials, cancel.
            setDebugState("Cooking...");
            return smeltTask;
        }

        if (checkNewOptionsTimer.elapsed()) {
            // Try a new resource task
            checkNewOptionsTimer.reset();
            currentResourceTask = null;
        }

        if (currentResourceTask != null && currentResourceTask.isActive() && !currentResourceTask.isFinished() && !currentResourceTask.thisOrChildAreTimedOut()) {
            return currentResourceTask;
        }

        // Calculate potential
        double potentialFood = calculateFoodPotential(mod);
        if (potentialFood >= unitsNeeded) {
            // Convert our raw foods
            // PLAN:
            // - If we have hay/wheat, make it into bread
            // - If we have raw foods, smelt all of them

            // Convert Hay+Wheat -> Bread
            if (mod.getItemStorage().getItemCount(Items.WHEAT) >= 3) {
                setDebugState("Crafting Bread");
                // "Craft as many as possible": don't collect, just use the wheat we have.
                currentResourceTask = RegistryCrafting.craftTarget(Items.BREAD, 99999999, RegistryCrafting.uses(Items.WHEAT))
                        .map(t -> RegistryCrafting.craftTask(t, false, false)).orElse(null);
                return currentResourceTask;
            }
            if (mod.getItemStorage().getItemCount(Items.HAY_BLOCK) >= 1) {
                setDebugState("Crafting Wheat");
                currentResourceTask = RegistryCrafting.craftTarget(Items.WHEAT, 99999999, RegistryCrafting.uses(Items.HAY_BLOCK))
                        .map(t -> RegistryCrafting.craftTask(t, false, false)).orElse(null);
                return currentResourceTask;
            }
            // Convert raw foods -> cooked foods

            // We have enough food once it is cooked: cook it (before, this was commented out and the task wandered
            // around "Searching..." with an inventory full of raw meat).
            for (CookableFoodTarget cookable : COOKABLE_FOODS) {
                int rawCount = mod.getItemStorage().getItemCount(cookable.getRaw());
                if (rawCount > 0) {
                    int toSmelt = rawCount + mod.getItemStorage().getItemCount(cookable.getCooked());
                    smeltTask = new SmeltInSmokerTask(new SmeltTarget(new ItemTarget(cookable.cookedFood, toSmelt), new ItemTarget(cookable.rawFood, rawCount)));
                    smeltTask.ignoreMaterials();
                    setDebugState("Cooking " + cookable.rawFood);
                    return smeltTask;
                }
            }
        } else {
            Task child = strategies.tick(mod, lastStrategyTask);
            lastStrategyTask = child;
            if (child != null) return child;
        }

        // Look for food.
        setDebugState("Searching...");
        return new TravelExploreTask("food");
    }

    // ------------------------------------------------------------------ strategies (docs/task-architecture.md 2.4)
    //
    // Before: a fixed cascade (pickup → hay up to 300 blocks → crops → animals → berries → wander). Now each source is
    // scored as weight × proximity, so a cow 10 blocks away beats a hay bale 200 blocks away; explore is the
    // lowest-weight strategy instead of a hidden fallback.

    private record Option(Task task, double distance, String label) {
    }

    private final StrategyRunner strategies = new StrategyRunner(this, List.of(
            new FoodStrategy("pickup", 1.0, 16, this::findPickup),
            new FoodStrategy("hay", 0.9, 64, this::findHay),
            new FoodStrategy("hunt", 0.6, 32, this::findHunt),
            new FoodStrategy("crops", 0.5, 32, this::findCrops),
            new FoodStrategy("berries", 0.08, 32, this::findBerries),
            new FoodStrategy("explore", 0.03, 1, m -> new Option(new TravelExploreTask("food"), 0, "Searching..."))))
            // No food gained for 30 s of own ticks → the strategy counts as failed (penalty).
            .watchProgress(() -> calculateFoodPotential(AltoClef.getInstance()), 600, "explore");
    private Task lastStrategyTask;

    private class FoodStrategy implements Strategy {
        private final String id;
        private final double weight;
        private final double halfDistance;
        private final java.util.function.Function<AltoClef, Option> find;

        FoodStrategy(String id, double weight, double halfDistance, java.util.function.Function<AltoClef, Option> find) {
            this.id = id;
            this.weight = weight;
            this.halfDistance = halfDistance;
            this.find = find;
        }

        @Override
        public String id() {
            return id;
        }

        @Override
        public Optional<Score> evaluate(AltoClef mod) {
            Option option = find.apply(mod);
            if (option == null) return Optional.empty();
            double extra = id.equals("hunt") ? huntValue : 1;
            return Optional.of(Score.of(weight * extra, 1, Score.proximity(option.distance(), halfDistance)));
        }

        @Override
        public Task task(AltoClef mod) {
            Option option = find.apply(mod);
            if (option == null) return null;
            setDebugState(option.label());
            return option.task();
        }
    }

    /** Hunger of the best animal found by the last {@link #findHunt} (cooked units / 8), part of hunt's weight. */
    private double huntValue = 1;
    private static final double NO_WEAPON_FACTOR = 0.5;

    private static boolean hasWeapon(AltoClef mod) {
        for (ItemStack stack : mod.getItemStorage().getItemStacksPlayerInventory(true)) {
            if (stack.getItem() instanceof net.minecraft.item.SwordItem || stack.getItem() instanceof net.minecraft.item.AxeItem) {
                return true;
            }
        }
        return false;
    }
    @SuppressWarnings("rawtypes")
    private Class lastHuntClass;

    private Option findPickup(AltoClef mod) {
        for (Item item : ITEMS_TO_PICK_UP) {
            Task t = pickupTaskOrNull(mod, item);
            if (t != null) return new Option(t, dropDistance(mod, item), "Picking up Food: " + item.getTranslationKey());
        }
        for (CookableFoodTarget cookable : COOKABLE_FOODS) {
            Item item = cookable.getRaw();
            // Ranges were 20 / 40: the bot left mutton from its own kill lying and ran to berry bushes.
            Task t = pickupTaskOrNull(mod, item, 48);
            if (t == null) {
                item = cookable.getCooked();
                t = pickupTaskOrNull(mod, item, 64);
            }
            if (t != null) return new Option(t, dropDistance(mod, item), "Picking up Cookable food");
        }
        return null;
    }

    private Option findHay(AltoClef mod) {
        return blockOption(mod, Blocks.HAY_BLOCK, Items.HAY_BLOCK, pos -> true, 300, "Collecting Hay");
    }

    private Option findCrops(AltoClef mod) {
        for (CropTarget target : CROPS) {
            Option o = blockOption(mod, target.cropBlock, target.cropItem, blockPos -> {
                BlockState s = mod.getWorld().getBlockState(blockPos);
                Block b = s.getBlock();
                if (b instanceof CropBlock) {
                    boolean isWheat = !(b instanceof PotatoesBlock || b instanceof CarrotsBlock || b instanceof BeetrootsBlock);
                    if (isWheat) {
                        // Chunk needs to be loaded for wheat maturity to be checked; only fully grown wheat.
                        if (!mod.getChunkTracker().isChunkLoaded(blockPos)) return false;
                        return ((CropBlock) b).isMature(s);
                    }
                }
                return WorldHelper.canBreak(blockPos);
            }, 96, "Harvesting " + target.cropItem.getTranslationKey());
            if (o != null) return o;
        }
        return null;
    }

    private Option findBerries(AltoClef mod) {
        return blockOption(mod, Blocks.SWEET_BERRY_BUSH, Items.SWEET_BERRIES, pos -> true, 96,
                "Getting sweet berries (no better foods are present)");
    }

    private Option findHunt(AltoClef mod) {
        Predicate<Entity> notBaby = entity -> entity instanceof LivingEntity livingEntity && !livingEntity.isBaby();
        double bestScore = 0;
        Entity bestEntity = null;
        Item bestRawFood = null;
        int bestUnits = 0;
        Class<?> bestMob = null;
        for (CookableFoodTarget cookable : COOKABLE_FOODS) {
            if (cookable.isFish()) continue;
            if (!mod.getEntityTracker().entityFound(cookable.mobToKill)) continue;
            Optional<Entity> nearest = mod.getEntityTracker().getClosestEntity(mod.getPlayer().getPos(), notBaby, cookable.mobToKill);
            if (nearest.isEmpty()) continue;
            int units = cookable.getCookedUnits();
            double score = units * Score.proximity(nearest.get().distanceTo(mod.getPlayer()), 32);
            // Stick to the animal kind we already hunt unless another is clearly better: the kill task is replaced
            // whenever the kind changes (before, a 10 s timer hid this).
            if (cookable.mobToKill == lastHuntClass) score *= 1.25;
            if (score > bestScore) {
                bestScore = score;
                bestEntity = nearest.get();
                bestRawFood = cookable.getRaw();
                bestUnits = units;
                bestMob = cookable.mobToKill;
            }
        }
        if (bestEntity == null) return null;
        // Without a weapon killing takes several times longer (and the animal runs away): hunting counts half.
        huntValue = Math.min(1, bestUnits / 8.0) * (hasWeapon(mod) ? 1 : NO_WEAPON_FACTOR);
        lastHuntClass = bestMob;
        return new Option(killTaskOrNull(bestEntity, notBaby, bestRawFood), bestEntity.distanceTo(mod.getPlayer()),
                "Killing " + bestEntity.getType().getTranslationKey());
    }

    private Option blockOption(AltoClef mod, Block block, Item item, Predicate<BlockPos> accept, double maxRange, String label) {
        Task t = pickupBlockTaskOrNull(mod, block, item, accept, maxRange);
        if (t == null) return null;
        double distance = dropDistance(mod, item);
        if (Double.isInfinite(distance)) {
            Predicate<BlockPos> acceptPlus = pos -> WorldHelper.canBreak(pos) && accept.test(pos);
            distance = mod.getBlockScanner().getNearestBlock(mod.getPlayer().getPos(), acceptPlus, block)
                    .map(pos -> Math.sqrt(pos.getSquaredDistance(mod.getPlayer().getBlockPos()))).orElse(maxRange);
        }
        return new Option(t, distance, label);
    }

    private static double dropDistance(AltoClef mod, Item item) {
        if (!mod.getEntityTracker().itemDropped(item)) return Double.POSITIVE_INFINITY;
        return mod.getEntityTracker().getClosestItemDrop(mod.getPlayer().getPos(), item)
                .map(drop -> (double) drop.distanceTo(mod.getPlayer())).orElse(Double.POSITIVE_INFINITY);
    }

    static void blackListChickenJockeys(AltoClef mod) {
        if (mod.getEntityTracker().entityFound(ChickenEntity.class)) {
            Optional<Entity> chickens = mod.getEntityTracker().getClosestEntity(ChickenEntity.class);
            if (chickens.isPresent()) {
                Iterable<Entity> entities = mod.getWorld().getEntities();
                for (Entity entity : entities) {
                    if (entity instanceof HostileEntity || entity instanceof SlimeEntity) {
                        if (chickens.get().hasPassenger(entity)) {
                            if (mod.getEntityTracker().isEntityReachable(entity)) {
                                Debug.logMessage("Blacklisting chicken jockey.");
                                mod.getEntityTracker().requestEntityUnreachable(chickens.get());
                            }
                        }
                    }
                }
            }
        }
    }

    @Override
    protected void onStop(Task interruptTask) {
        AltoClef.getInstance().getBehaviour().pop();
    }

    @Override
    public boolean isFinished() {
        return StorageHelper.calculateInventoryFoodScore() >= unitsNeeded;
    }

    @Override
    protected boolean isEqual(Task other) {
        if (other instanceof CollectFoodTask task) {
            return task.unitsNeeded == unitsNeeded;
        }
        return false;
    }

    @Override
    protected String toDebugString() {
        return "Collect " + unitsNeeded + " units of food.";
    }

    /**
     * Returns a task that mines a block and picks up its output.
     * Returns null if task cannot reasonably run.
     */
    private Task pickupBlockTaskOrNull(AltoClef mod, Block blockToCheck, Item itemToGrab, Predicate<BlockPos> accept, double maxRange) {
        Predicate<BlockPos> acceptPlus = (blockPos) -> {
            if (!WorldHelper.canBreak(blockPos)) return false;
            return accept.test(blockPos);
        };
        Optional<BlockPos> nearestBlock = mod.getBlockScanner().getNearestBlock(mod.getPlayer().getPos(), acceptPlus, blockToCheck);

        if (nearestBlock.isPresent() && !nearestBlock.get().isWithinDistance(mod.getPlayer().getPos(), maxRange)) {
            nearestBlock = Optional.empty();
        }

        Optional<ItemEntity> nearestDrop = Optional.empty();
        if (mod.getEntityTracker().itemDropped(itemToGrab)) {
            nearestDrop = mod.getEntityTracker().getClosestItemDrop(mod.getPlayer().getPos(), itemToGrab);
        }

        if (nearestDrop.isPresent()) {
            return pickupTaskOrNull(mod,itemToGrab);
        }
        if (nearestBlock.isPresent()) {
            return new DoToClosestBlockTask(DestroyBlockTask::new, acceptPlus, blockToCheck);
        }

        return null;
    }

    private Task pickupBlockTaskOrNull(AltoClef mod, Block blockToCheck, Item itemToGrab, double maxRange) {
        return pickupBlockTaskOrNull(mod, blockToCheck, itemToGrab, toAccept -> true, maxRange);
    }

    private Task killTaskOrNull(Entity entity, Predicate<Entity> entityPredicate, Item itemToGrab) {
        return new KillAndLootTask(entity.getClass(), entityPredicate, new ItemTarget(itemToGrab, 1));
    }

    /**
     * Returns a task that picks up a dropped item.
     * Returns null if task cannot reasonably run.
     */
    private Task pickupTaskOrNull(AltoClef mod, Item itemToGrab, double maxRange) {
        Optional<ItemEntity> nearestDrop = Optional.empty();
        if (mod.getEntityTracker().itemDropped(itemToGrab)) {
            nearestDrop = mod.getEntityTracker().getClosestItemDrop(mod.getPlayer().getPos(), itemToGrab);
        }
        if (nearestDrop.isPresent()) {
            if (nearestDrop.get().isInRange(mod.getPlayer(), maxRange)) {
                if (mod.getItemStorage().getSlotsThatCanFitInPlayerInventory(nearestDrop.get().getStack(), false).isEmpty()) {
                    Optional<Slot> slot = StorageHelper.getGarbageSlot(mod);

                    // tf am I supposed to do if its empty
                    if (slot.isPresent()) {
                        ItemStack stack = StorageHelper.getItemStackInSlot(slot.get());
                        if (ItemVer.isFood(stack.getItem())) {
                            // calculate priority, if the item laying on the ground has lower priority than the one we are gonna throw out because of it
                            // dont pick it up, otherwise we would get stuck in an infinite loop
                            int inventoryCost = ItemVer.getFoodComponent(stack.getItem()).getHunger() * stack.getCount();

                            double hunger = 0;
                            if (ItemVer.isFood(itemToGrab)) {
                                hunger = ItemVer.getFoodComponent(itemToGrab).getHunger();
                            } else if (itemToGrab.equals(Items.WHEAT)) {
                                hunger += ItemVer.getFoodComponent(Items.BREAD).getHunger()/3d;
                            } else {
                                mod.log("unknown food item: "+itemToGrab);
                            }
                            int groundCost = (int) (hunger * nearestDrop.get().getStack().getCount());

                            if (inventoryCost > groundCost) return null;
                        }
                    }
                }
                return new PickupDroppedItemTask(new ItemTarget(itemToGrab), true);
            }
        }
        return null;
    }

    private Task pickupTaskOrNull(AltoClef mod, Item itemToGrab) {
        return pickupTaskOrNull(mod, itemToGrab, Double.POSITIVE_INFINITY);
    }

    @SuppressWarnings("rawtypes")
    public static class CookableFoodTarget {
        public String rawFood;
        public String cookedFood;
        public Class mobToKill;

        public CookableFoodTarget(String rawFood, String cookedFood, Class mobToKill) {
            this.rawFood = rawFood;
            this.cookedFood = cookedFood;
            this.mobToKill = mobToKill;
        }

        public CookableFoodTarget(String rawFood, Class mobToKill) {
            this(rawFood, "cooked_" + rawFood, mobToKill);
        }

        public Item getRaw() {
            return Objects.requireNonNull(TaskCatalogue.getItemMatches(rawFood))[0];
        }

        public Item getCooked() {
            return Objects.requireNonNull(TaskCatalogue.getItemMatches(cookedFood))[0];
        }

        public int getCookedUnits() {
            assert ItemVer.getFoodComponent(getCooked()) != null;
            return ItemVer.getFoodComponent(getCooked()).getHunger();
        }

        public boolean isFish() {
            return false;
        }
    }

    @SuppressWarnings("rawtypes")
    private static class CookableFoodTargetFish extends CookableFoodTarget {

        public CookableFoodTargetFish(String rawFood, Class mobToKill) {
            super(rawFood, mobToKill);
        }

        @Override
        public boolean isFish() {
            return true;
        }
    }

    public static class CropTarget {
        public Item cropItem;
        public Block cropBlock;

        public CropTarget(Item cropItem, Block cropBlock) {
            this.cropItem = cropItem;
            this.cropBlock = cropBlock;
        }
    }
}
