package adris.altoclef.recipes;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class VariantSplitTest {

    private static final Recipe OAK = planks("oak"), BIRCH = planks("birch");

    private static Recipe planks(String wood) {
        return new Recipe(wood + "_planks", Station.CRAFTING, new RecipeShape.Shapeless(List.of(new Ingredient(Set.of(wood + "_log"), ""))),
                new ItemAmount(wood + "_planks", 4), Recipe.Source.GAME);
    }

    private static Recipe bed(String color) {
        List<Ingredient> cells = new ArrayList<>();
        for (int i = 0; i < 3; i++) cells.add(new Ingredient(Set.of(color + "_wool"), ""));
        for (int i = 0; i < 3; i++) cells.add(new Ingredient(Set.of("oak_planks", "birch_planks"), ""));
        return new Recipe(color + "_bed", Station.CRAFTING, new RecipeShape.Shapeless(cells), new ItemAmount(color + "_bed", 1), Recipe.Source.GAME);
    }

    @Test
    void whatThereIsMostOfFirst() {
        assertEquals(Map.of(BIRCH, 3), VariantSplit.split(List.of(OAK, BIRCH), 3, Map.of("oak_log", 2, "birch_log", 5)));
        assertEquals(Map.of(BIRCH, 5, OAK, 2), VariantSplit.split(List.of(OAK, BIRCH), 7, Map.of("oak_log", 3, "birch_log", 5)));
    }

    @Test
    void theRestGoesToOneOfThem() {
        assertEquals(Map.of(OAK, 4), VariantSplit.split(List.of(OAK, BIRCH), 4, Map.of("oak_log", 3)));
        assertEquals(4, VariantSplit.split(List.of(OAK, BIRCH), 4, Map.of()).values().stream().mapToInt(n -> n).sum());
    }

    @Test
    void coloursAreNotMixed() {
        Recipe white = bed("white"), black = bed("black");
        Map<String, Integer> stock = Map.of("white_wool", 3, "black_wool", 2, "oak_planks", 2, "birch_planks", 4);
        assertEquals(Map.of(white, 1), VariantSplit.split(List.of(white, black), 1, stock));
        // the second one isn't possible, it is said for which one something is missing
        assertEquals(2, VariantSplit.split(List.of(white, black), 2, stock).values().stream().mapToInt(n -> n).sum());
        assertEquals(Map.of(black, 1), VariantSplit.split(List.of(white, black), 1, Map.of("black_wool", 2, "white_wool", 1)));
    }

    @Test
    void missingOfAnyKind() {
        assertEquals(Map.of(), VariantSplit.missing(List.of(OAK, BIRCH), 3, Map.of("oak_log", 1, "birch_log", 2)));
        assertEquals(Map.of(new CraftNeeds.Group<>(Set.of("oak_log", "birch_log"), 1), 2), VariantSplit.missing(List.of(OAK, BIRCH), 3, Map.of("birch_log", 1)));
    }
}
