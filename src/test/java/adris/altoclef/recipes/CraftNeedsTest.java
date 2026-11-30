package adris.altoclef.recipes;

import adris.altoclef.recipes.CraftNeeds.Fill;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class CraftNeedsTest {

    private static final Set<String> PLANKS = Set.of("oak", "birch"), OAK = Set.of("oak"), STICK = Set.of("stick");
    private static final CraftNeeds<String> PICKAXE = CraftNeeds.of(List.of(PLANKS, PLANKS, PLANKS, STICK, STICK));

    private static Map<String, Integer> stock(Object... pairs) {
        Map<String, Integer> result = new HashMap<>();
        for (int i = 0; i < pairs.length; i += 2) result.put((String) pairs[i], (Integer) pairs[i + 1]);
        return result;
    }

    @Test
    void craftsForTheRest() {
        assertEquals(2, CraftNeeds.crafts(8, 1, 4));
        assertEquals(1, CraftNeeds.crafts(8, 4, 4));
        assertEquals(0, CraftNeeds.crafts(8, 9, 4));
    }

    @Test
    void nothingMissing() {
        assertEquals(Map.of(), PICKAXE.take(1, stock("oak", 2, "birch", 1, "stick", 2)));
    }

    @Test
    void missingPerGroup() {
        assertEquals(Map.of(new CraftNeeds.Group<>(PLANKS, 3), 4, new CraftNeeds.Group<>(STICK, 2), 3), PICKAXE.take(2, stock("oak", 2, "stick", 1)));
    }

    @Test
    void itemsAreCountedOnce() {
        CraftNeeds<String> needs = CraftNeeds.of(List.of(PLANKS, PLANKS, OAK));
        assertEquals(Map.of(new CraftNeeds.Group<>(PLANKS, 2), 1), needs.take(1, stock("oak", 2)));
        assertEquals(Map.of(), needs.take(1, stock("oak", 1, "birch", 2)));
    }

    @Test
    void severalCraftsShareTheStock() {
        Map<String, Integer> left = stock("oak", 5, "stick", 4);
        assertEquals(Map.of(), PICKAXE.take(1, left));
        assertEquals(Map.of(new CraftNeeds.Group<>(PLANKS, 3), 1), PICKAXE.take(1, left));
    }

    @Test
    void recipeBookNeverFillsTooMuch() {
        // four stone tools at once, cobblestone for two axes (run 2026-11-30 13:07)
        Map<String, Integer> much = stock("oak", 30, "stick", 8);
        assertEquals(Fill.ONE, PICKAXE.fill(1, 0, false, much));
        assertEquals(Fill.TAKE, PICKAXE.fill(1, 1, false, much));
        assertEquals(Fill.ONE, PICKAXE.fill(3, 2, false, much));
        assertEquals(Fill.TAKE, PICKAXE.fill(3, 3, false, much));
    }

    @Test
    void recipeBookFillsUpIfAllIsNeeded() {
        assertEquals(Fill.ALL, PICKAXE.fill(4, 0, false, stock("oak", 12, "stick", 9)));
        assertEquals(Fill.TAKE, PICKAXE.fill(5, 4, false, stock("oak", 12, "stick", 9)));
    }

    @Test
    void takenIfNoMoreGoesIn() {
        // unstackable ingredients
        assertEquals(Fill.TAKE, PICKAXE.fill(3, 1, true, stock("oak", 30, "stick", 8)));
    }
}
