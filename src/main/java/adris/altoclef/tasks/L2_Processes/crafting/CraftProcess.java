package adris.altoclef.tasks.L2_Processes.crafting;

import adris.altoclef.AltoClef;
import adris.altoclef.recipes.CraftNeeds;
import adris.altoclef.tasks.L1_Actions.slot.EnsureFreeCursorSlotTask;
import adris.altoclef.tasks.L1_Actions.slot.MoveInaccessibleItemToInventoryTask;
import adris.altoclef.tasksystem.Failure;
import adris.altoclef.tasksystem.ITaskCanForce;
import adris.altoclef.tasksystem.ITaskUsesCraftingGrid;
import adris.altoclef.tasksystem.Task;
import adris.altoclef.tasksystem.layers.Layer;
import adris.altoclef.tasksystem.layers.TaskLayer;
import adris.altoclef.tasksystem.requirements.Requirements;
import adris.altoclef.tasksystem.strategy.StrategyRunner;
import adris.altoclef.util.CraftTarget;
import adris.altoclef.util.ItemTarget;
import adris.altoclef.util.helpers.StorageHelper;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.screen.slot.SlotActionType;

import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Crafts exact amounts, in the inventory or at a table (docs/procurement.md). The table and the ingredients are required, it gets nothing itself.
 * It is done when the items are in the inventory, the cursor and the grid are empty and the screen is closed.
 */
@TaskLayer(Layer.L2)
public class CraftProcess extends Task implements ITaskUsesCraftingGrid, ITaskCanForce {

    /** Items are on the move while crafting: something is only missing if it stays that way. */
    private static final int MISSING_TICKS = 20;

    private final List<CraftTarget> targets;
    private final boolean requiresIngredients;
    /** Recipe book or by hand, per recipe; kept so that what didn't work stays penalised. */
    private final Map<CraftTarget, StrategyRunner> ways = new IdentityHashMap<>();
    private final CraftAtTableTask atTable;
    private StrategyRunner activeWay;
    private Task lastChild;
    private boolean started;
    private int missingTicks;
    private int tableMissingTicks;
    /** Decided before the start: to one that is standing, or get a new one. Null: not decided. */
    private Boolean walkToTable;

    /** @param targets how many of each there should be in the inventory, crafted in this order */
    public CraftProcess(List<CraftTarget> targets) {
        this(targets, true);
    }

    /** @param requiresIngredients false: as many as can be made */
    public CraftProcess(List<CraftTarget> targets, boolean requiresIngredients) {
        this.targets = List.copyOf(targets);
        this.requiresIngredients = requiresIngredients;
        atTable = new CraftAtTableTask(this);
    }

    @Override
    protected void requirements(Requirements requirements) {
        // First the table, it may take some of the ingredients. Not from within: that was a second craft process in the same grid
        // (run 2026-11-30 23:11).
        if (tableMissing()) requirements.items(new ItemTarget("crafting_table", 1));
        if (!requiresIngredients) return;
        Map<Item, Integer> stock = stock(targets);
        Requirements missing = new Requirements();
        Map<Item, Integer> left = new HashMap<>(stock);
        boolean any = false;
        for (CraftTarget target : targets) {
            for (Map.Entry<CraftNeeds.Group<Item>, Integer> entry : needs(target).take(crafts(target), left).entrySet()) {
                any = true;
                // As a total: what is there of it is used for this or for another part.
                int there = entry.getKey().items().stream().mapToInt(item -> stock.getOrDefault(item, 0)).sum();
                missing.items(new ItemTarget(cell(target, entry.getKey().items()), there + entry.getValue()));
            }
        }
        if (!any) {
            missingTicks = 0;
        } else if (!started || ++missingTicks > MISSING_TICKS) {
            missing.missing().forEach(requirements::add);
        }
    }

    private boolean tableMissing() {
        AltoClef mod = AltoClef.getInstance();
        if (next().map(target -> !target.isBig()).orElse(true) || mod.getItemStorage().hasItem(Items.CRAFTING_TABLE)) {
            tableMissingTicks = 0;
            return false;
        }
        if (!started) {
            walkToTable = CraftAtTableTask.worthWalking(mod, walkToTable);
            return !walkToTable;
        }
        // Under way it isn't decided anew, else it would stop and start while walking. A table just placed may not be known for a moment.
        if (atTable.anyTable(mod)) tableMissingTicks = 0;
        else tableMissingTicks++;
        return tableMissingTicks > MISSING_TICKS;
    }

    /** The grid cell for these items: it knows the catalogue name. */
    private static ItemTarget cell(CraftTarget target, Set<Item> items) {
        return Arrays.stream(target.getSlots()).filter(slot -> slot != null && !slot.isEmpty() && items(slot).equals(items)).findFirst().orElseThrow();
    }

    private static Set<Item> items(ItemTarget target) {
        return new LinkedHashSet<>(Arrays.asList(target.getMatches()));
    }

    static CraftNeeds<Item> needs(CraftTarget target) {
        return CraftNeeds.of(Arrays.stream(target.getSlots()).filter(slot -> slot != null && !slot.isEmpty()).map(CraftProcess::items).toList());
    }

    /** How often it still has to be crafted. */
    static int crafts(CraftTarget target) {
        return CraftNeeds.crafts(target.getTargetCount(), AltoClef.getInstance().getItemStorage().getItemCountInventoryOnly(target.getOutputItem()),
                target.outputCount());
    }

    /** How much there is of each ingredient: inventory, cursor and what lies in the grid. */
    static Map<Item, Integer> stock(Collection<CraftTarget> targets) {
        Map<Item, Integer> result = new HashMap<>();
        for (CraftTarget target : targets) {
            for (ItemTarget slot : target.getSlots()) {
                if (slot == null) continue;
                for (Item item : slot.getMatches()) result.computeIfAbsent(item, i -> AltoClef.getInstance().getItemStorage().getItemCount(i));
            }
        }
        return result;
    }

    @Override
    protected void onStart() {
        AltoClef mod = AltoClef.getInstance();
        mod.getBehaviour().push();
        Set<Item> materials = new HashSet<>();
        for (CraftTarget target : targets) {
            materials.add(target.getOutputItem());
            for (ItemTarget slot : target.getSlots()) if (slot != null) materials.addAll(items(slot));
        }
        mod.getBehaviour().addProtectedItems(materials.toArray(new Item[0]));
        started = true;
        missingTicks = 0;
        tableMissingTicks = 0;
        lastChild = null;
    }

    @Override
    protected Task onTick() {
        AltoClef mod = AltoClef.getInstance();
        Optional<CraftTarget> next = next();
        if (next.isEmpty()) return cleanUp();
        CraftTarget target = next.get();
        if (target.isBig()) {
            if (!StorageHelper.isBigCraftingOpen()) {
                if (StorageHelper.isPlayerInventoryOpen() && !StorageHelper.isPlayerCraftingGridEmpty()) {
                    setDebugState("Emptying the 2x2 grid");
                    if (!StorageHelper.getItemStackInCursorSlot().isEmpty()) return new EnsureFreeCursorSlotTask();
                    StorageHelper.emptyPlayerCraftingGrid();
                    return null;
                }
                // Armor and offhand can't be reached at the table.
                for (ItemTarget slot : target.getSlots()) {
                    if (slot != null && StorageHelper.isItemInaccessibleToContainer(mod, slot)) return new MoveInaccessibleItemToInventoryTask(slot);
                }
            }
            setDebugState("At a table: " + target);
            return atTable;
        }
        if (!StorageHelper.isPlayerInventoryOpen()) {
            setDebugState("Closing the screen");
            if (!StorageHelper.getItemStackInCursorSlot().isEmpty()) return new EnsureFreeCursorSlotTask();
            StorageHelper.closeScreen();
            return null;
        }
        setDebugState("In the inventory: " + target);
        return craft(mod, this);
    }

    /** What to craft now. */
    private Optional<CraftTarget> next() {
        return targets.stream().filter(target -> crafts(target) > 0).findFirst();
    }

    /** The right grid is open: recipe book (if unlocked) or by hand, no output for 15 s switches to the other one. */
    Task craft(AltoClef mod, Task owner) {
        Optional<CraftTarget> target = next();
        if (target.isEmpty()) return null;
        activeWay = ways.computeIfAbsent(target.get(), t -> CraftStrategies.create(owner, t));
        lastChild = activeWay.tick(mod, lastChild);
        return lastChild;
    }

    /** @return true if a way of crafting failed, the other one is tried then */
    boolean craftFailed(Task child, Failure failure) {
        if (activeWay == null || !(child instanceof CraftGenericWithRecipeBooksTask) && !(child instanceof CraftGenericManuallyTask)) return false;
        activeWay.onChildFailed(failure);
        return true;
    }

    /** Everything is made; leave nothing lying around. */
    private Task cleanUp() {
        setDebugState("Cleaning up");
        if (!StorageHelper.getItemStackInCursorSlot().isEmpty()) return new EnsureFreeCursorSlotTask();
        if (StorageHelper.isPlayerInventoryOpen()) StorageHelper.emptyPlayerCraftingGrid();
        else StorageHelper.closeScreen();
        return null;
    }

    @Override
    public boolean isFinished() {
        return next().isEmpty() && StorageHelper.getItemStackInCursorSlot().isEmpty()
                && StorageHelper.isPlayerInventoryOpen() && StorageHelper.isPlayerCraftingGridEmpty();
    }

    @Override
    public boolean shouldForce(Task interruptingCandidate) {
        // What was made is on the cursor.
        return started && next().isEmpty() && makes(StorageHelper.getItemStackInCursorSlot().getItem());
    }

    @Override
    protected void onChildFailed(Task child, Failure failure) {
        if (!craftFailed(child, failure)) super.onChildFailed(child, failure);
    }

    @Override
    protected void onStop(Task interruptTask) {
        AltoClef mod = AltoClef.getInstance();
        started = false;
        walkToTable = null;
        ItemStack cursor = StorageHelper.getItemStackInCursorSlot();
        if (!cursor.isEmpty()) {
            mod.getItemStorage().getSlotThatCanFitInPlayerInventory(cursor, false)
                    .ifPresent(slot -> mod.getSlotHandler().clickSlot(slot, 0, SlotActionType.PICKUP));
        }
        if (StorageHelper.getItemStackInCursorSlot().isEmpty()) {
            if (StorageHelper.isBigCraftingOpen()) StorageHelper.closeScreen();
            else StorageHelper.emptyPlayerCraftingGrid();
        }
        mod.getBehaviour().pop();
    }

    public List<CraftTarget> targets() {
        return targets;
    }

    public boolean makes(ItemTarget target) {
        return targets.stream().anyMatch(t -> target.matches(t.getOutputItem()));
    }

    private boolean makes(Item item) {
        return targets.stream().anyMatch(t -> t.getOutputItem() == item);
    }

    @Override
    protected boolean isEqual(Task other) {
        return other instanceof CraftProcess process && process.targets.equals(targets) && process.requiresIngredients == requiresIngredients;
    }

    @Override
    protected String toDebugString() {
        return "Craft " + targets;
    }
}
