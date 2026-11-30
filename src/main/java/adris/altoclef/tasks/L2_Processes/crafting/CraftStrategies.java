package adris.altoclef.tasks.L2_Processes.crafting;

import adris.altoclef.AltoClef;
import adris.altoclef.tasksystem.Task;
import adris.altoclef.tasksystem.selection.Score;
import adris.altoclef.tasksystem.strategy.Strategy;
import adris.altoclef.tasksystem.strategy.StrategyRunner;
import adris.altoclef.util.CraftTarget;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;

import java.util.List;
import java.util.Optional;

/**
 * Recipe book vs. manual crafting as strategies (docs/task-architecture.md 2.4, step 3), shared by
 * {@link CraftInInventoryTask} and {@code CraftInTableTask}.
 * <ul>
 *   <li>{@code recipe_book} (1.0): the setting is on, the game's recipe is known and unlocked, nothing it could take has to be kept.</li>
 *   <li>{@code manual} (0.5): always.</li>
 * </ul>
 * Before, the choice was fixed per call; a recipe book craft that did not produce anything (server ignores the
 * request, recipe not matching) kept waiting. Now no new output for {@link #STALL_TICKS} penalises the active way, and
 * the other one takes over.
 */
public final class CraftStrategies {

    static final double RECIPE_BOOK_WEIGHT = 1.0;
    static final double MANUAL_WEIGHT = 0.5;
    static final long STALL_TICKS = 300;

    private CraftStrategies() {
    }

    public static StrategyRunner create(Task owner, CraftTarget target) {
        return new StrategyRunner(owner, List.of(new RecipeBook(target), new Manual(target)))
                .watchProgress(() -> AltoClef.getInstance().getItemStorage().getItemCount(target.getOutputItem()), STALL_TICKS);
    }

    private record RecipeBook(CraftTarget target) implements Strategy {
        @Override
        public String id() {
            return "recipe_book";
        }

        @Override
        public Optional<Score> evaluate(AltoClef mod) {
            if (!mod.getModSettings().shouldUseCraftingBookToCraft()) return Optional.empty();
            // The server takes what it likes.
            if (target.kept().stream().anyMatch(item -> mod.getItemStorage().hasItem(item))) return Optional.empty();
            var recipe = target.gameRecipe();
            ClientPlayerEntity player = MinecraftClient.getInstance().player;
            if (recipe.isEmpty() || player == null || !player.getRecipeBook().contains(recipe.get().id())) {
                return Optional.empty();
            }
            return Optional.of(Score.of(RECIPE_BOOK_WEIGHT, 1, 1));
        }

        @Override
        public Task task(AltoClef mod) {
            return new CraftGenericWithRecipeBooksTask(target);
        }
    }

    private record Manual(CraftTarget target) implements Strategy {
        @Override
        public String id() {
            return "manual";
        }

        @Override
        public Optional<Score> evaluate(AltoClef mod) {
            return Optional.of(Score.of(MANUAL_WEIGHT, 1, 1));
        }

        @Override
        public Task task(AltoClef mod) {
            return new CraftGenericManuallyTask(target);
        }
    }
}
