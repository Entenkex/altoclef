package adris.altoclef.tasks.L2_Processes.crafting;

import adris.altoclef.AltoClef;
import adris.altoclef.multiversion.recipemanager.WrappedRecipeEntry;
import adris.altoclef.recipes.CraftNeeds;
import adris.altoclef.tasks.L1_Actions.slot.EnsureFreeCursorSlotTask;
import adris.altoclef.tasks.L1_Actions.slot.ReceiveCraftingOutputSlotTask;
import adris.altoclef.tasksystem.ITaskUsesCraftingGrid;
import adris.altoclef.tasksystem.Task;
import adris.altoclef.tasksystem.layers.Layer;
import adris.altoclef.tasksystem.layers.TaskLayer;
import adris.altoclef.util.CraftTarget;
import adris.altoclef.util.helpers.ItemHelper;
import adris.altoclef.util.helpers.StorageHelper;
import adris.altoclef.util.slots.CraftingTableSlot;
import adris.altoclef.util.slots.PlayerSlot;
import adris.altoclef.util.slots.Slot;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.item.ItemStack;

import java.util.List;
import java.util.Optional;

/**
 * Crafts with the recipe book, the right grid has to be open. The grid is filled for exactly as many as are needed: one click puts in
 * one more. Filling it up (which the game does with shift) left the rest lying in the grid, and what was made had to be taken one by one.
 */
@TaskLayer(Layer.L2)
public class CraftGenericWithRecipeBooksTask extends Task implements ITaskUsesCraftingGrid {

    /** The server answers within this time. */
    private static final int ANSWER_TICKS = 10;

    private final CraftTarget target;
    private int waited;
    /** The grid before the last click, -1: no answer is awaited. */
    private int clickedAt = -1;

    public CraftGenericWithRecipeBooksTask(CraftTarget target) {
        this.target = target;
    }

    @Override
    protected void onStart() {
        waited = 0;
        clickedAt = -1;
    }

    @Override
    protected Task onTick() {
        AltoClef mod = AltoClef.getInstance();
        boolean big = StorageHelper.isBigCraftingOpen();
        if (!big && !StorageHelper.isPlayerInventoryOpen()) {
            if (!StorageHelper.getItemStackInCursorSlot().isEmpty()) return new EnsureFreeCursorSlotTask();
            StorageHelper.closeScreen();
            return null;
        }
        Slot outputSlot = big ? CraftingTableSlot.OUTPUT_SLOT : PlayerSlot.CRAFT_OUTPUT_SLOT;
        ItemStack output = StorageHelper.getItemStackInSlot(outputSlot);
        boolean ready = output.getItem() == target.getOutputItem();
        ItemStack cursor = StorageHelper.getItemStackInCursorSlot();
        if (!cursor.isEmpty() && !(ready && ItemHelper.canStackTogether(output, cursor))) return new EnsureFreeCursorSlotTask();

        int inGrid = ready ? inGrid(big) : 0;
        // Taking it is answered by an empty output; what is left of the grid then comes in a moment.
        boolean awaiting = clickedAt >= 0 ? inGrid <= clickedAt : inGrid == 0 && inGrid(big) > 0;
        if (awaiting && ++waited < ANSWER_TICKS) {
            setDebugState("Waiting for the server");
            return null;
        }
        boolean full = clickedAt > 0 && inGrid <= clickedAt;
        waited = 0;
        clickedAt = -1;

        CraftNeeds.Fill fill = CraftProcess.needs(target).fill(CraftProcess.crafts(target), inGrid, full, CraftProcess.stock(List.of(target)));
        if (fill == CraftNeeds.Fill.TAKE) {
            setDebugState("Taking " + inGrid);
            return new ReceiveCraftingOutputSlotTask(outputSlot, target.getTargetCount());
        }
        Optional<WrappedRecipeEntry> recipe = target.gameRecipe();
        ClientPlayerEntity player = MinecraftClient.getInstance().player;
        if (recipe.isPresent() && player != null && mod.getSlotHandler().canDoSlotAction()) {
            setDebugState("Recipe book: " + fill);
            mod.getController().clickRecipe(player.currentScreenHandler.syncId, recipe.get().asRecipe(), fill == CraftNeeds.Fill.ALL);
            mod.getSlotHandler().registerSlotAction();
            clickedAt = inGrid;
        }
        return null;
    }

    /** For how many crafts something lies in the grid. */
    private static int inGrid(boolean big) {
        int result = 0;
        for (Slot slot : big ? CraftingTableSlot.INPUT_SLOTS : PlayerSlot.CRAFT_INPUT_SLOTS) {
            int count = StorageHelper.getItemStackInSlot(slot).getCount();
            if (count > 0) result = result == 0 ? count : Math.min(result, count);
        }
        return result;
    }

    @Override
    protected void onStop(Task interruptTask) {
    }

    @Override
    protected boolean isEqual(Task other) {
        return other instanceof CraftGenericWithRecipeBooksTask task && task.target.equals(target);
    }

    @Override
    protected String toDebugString() {
        return "Recipe book: " + target;
    }
}
