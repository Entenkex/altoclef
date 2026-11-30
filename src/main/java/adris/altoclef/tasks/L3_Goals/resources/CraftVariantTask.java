package adris.altoclef.tasks.L3_Goals.resources;

import adris.altoclef.AltoClef;
import adris.altoclef.TaskCatalogue;
import adris.altoclef.multiversion.versionedfields.Items;
import adris.altoclef.recipes.RecipeRegistry;
import adris.altoclef.recipes.VariantFamily;
import adris.altoclef.tasks.L3_Goals.ResourceTask;
import adris.altoclef.tasksystem.FailReason;
import adris.altoclef.tasksystem.Task;
import adris.altoclef.util.ItemTarget;
import adris.altoclef.util.MinecraftItemIds;
import adris.altoclef.util.RegistryCrafting;
import adris.altoclef.tasksystem.layers.Layer;
import adris.altoclef.tasksystem.layers.TaskLayer;
import net.minecraft.item.Item;

import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * "Any bed / any stairs": collects any of the variants' material (any wool, any planks), then crafts the variant there is most
 * material for. Which variants there are and what they are made of comes from the recipes ({@link VariantFamily}).
 */
@TaskLayer(Layer.L3)
public class CraftVariantTask extends ResourceTask {

    private static final int AS_MUCH_AS_NEEDED = 999999;

    private final ItemTarget target;
    private VariantFamily family;
    private int recipesVersion = -1;
    /** Output of the variant being made. */
    private String chosen;

    public CraftVariantTask(Item[] variants, int count) {
        super(new ItemTarget(variants, count));
        target = new ItemTarget(variants, count);
    }

    @Override
    protected void onResourceStart(AltoClef mod) {
    }

    /** Empty if this version has no recipes for it. */
    protected Optional<VariantFamily> family(AltoClef mod) {
        RecipeRegistry registry = mod.getRecipeRegistryTracker().getRegistry();
        if (recipesVersion != registry.version()) {
            Set<String> outputs = new HashSet<>();
            for (Item item : target.getMatches()) {
                if (item != Items.UNSUPPORTED) outputs.add(MinecraftItemIds.id(item));
            }
            family = VariantFamily.of(registry, outputs).orElse(null);
            recipesVersion = registry.version();
        }
        return Optional.ofNullable(family);
    }

    @Override
    protected Task onResourceTick(AltoClef mod) {
        if (family(mod).isEmpty()) {
            fail(FailReason.NOT_POSSIBLE, "no recipe for any of " + target);
            return null;
        }
        Map<String, Integer> inventory = RegistryCrafting.inventoryAndGrid(mod);
        VariantFamily.Choice choice = family.choose(inventory, target.getTargetCount(), chosen);
        chosen = choice.variant() == null ? null : choice.variant().output();
        return switch (choice.action()) {
            case DONE -> null;
            case COLLECT -> {
                setDebugState("Collecting material");
                Optional<ItemTarget> material = RegistryCrafting.anyOf(family.materials(), AS_MUCH_AS_NEEDED);
                if (material.isEmpty()) fail(FailReason.NOT_POSSIBLE, "can't collect any of " + family.materials());
                yield material.map(TaskCatalogue::getItemTask).orElse(null);
            }
            case CONVERT -> {
                setDebugState("Making material for " + chosen);
                yield craft(choice.variant().material(), choice.count(), choice.source());
            }
            case CRAFT -> {
                setDebugState("Crafting " + chosen);
                // The variant's own recipe (birch stairs from birch planks), so the recipe book can craft it.
                yield craft(chosen, choice.count(), choice.variant().material());
            }
        };
    }

    private Task craft(String output, int count, String from) {
        Optional<Item> item = MinecraftItemIds.item(output);
        Optional<Item> ingredient = MinecraftItemIds.item(from);
        Task task = item.isEmpty() || ingredient.isEmpty() ? null
                : RegistryCrafting.craftTaskUsing(item.get(), count, ingredient.get());
        if (task == null) fail(FailReason.NOT_POSSIBLE, "can't craft " + output + " from " + from);
        return task;
    }

    @Override
    protected void onResourceStop(AltoClef mod, Task interruptTask) {
    }

    @Override
    protected boolean shouldAvoidPickingUp(AltoClef mod) {
        return false;
    }

    @Override
    protected boolean isEqualResource(ResourceTask other) {
        return other instanceof CraftVariantTask task && task.target.equals(target);
    }

    @Override
    protected String toDebugStringName() {
        return "Crafting any of " + target;
    }
}
