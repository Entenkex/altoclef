package adris.altoclef.recipes;

import adris.altoclef.recipes.VariantFamily.Action;
import adris.altoclef.recipes.VariantFamily.Choice;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** With the shipped fallback recipes. */
class VariantFamilyTest {

    private static final RecipeRegistry REGISTRY = new RecipeRegistry();

    static {
        REGISTRY.addAll(FallbackRecipes.loadFromClasspath(new ArrayList<>()));
    }

    private static final String[] WOODS = {"oak", "birch", "spruce", "jungle", "acacia", "dark_oak"};

    private static VariantFamily family(String suffix, String... kinds) {
        List<String> outputs = new ArrayList<>();
        for (String kind : kinds) outputs.add("minecraft:" + kind + "_" + suffix);
        return VariantFamily.of(REGISTRY, outputs).orElseThrow(() -> new AssertionError(suffix));
    }

    private static Map<String, Integer> inventory(Object... pairs) {
        Map<String, Integer> result = new LinkedHashMap<>();
        for (int i = 0; i < pairs.length; i += 2) result.put("minecraft:" + pairs[i], (Integer) pairs[i + 1]);
        return result;
    }

    /** What the old CraftWithMatching* classes knew by hand. */
    @Test
    void materialsComeFromTheRecipes() {
        assertEquals(3, family("bed", "white", "red", "blue").materialPerCraft());
        assertEquals(Set.of("minecraft:white_wool", "minecraft:red_wool", "minecraft:blue_wool"),
                family("bed", "white", "red", "blue").materials());
        Map<String, Integer> planks = Map.of("stairs", 6, "slab", 3, "door", 6, "trapdoor", 6, "fence", 4, "fence_gate", 2,
                "pressure_plate", 2, "button", 1, "sign", 6, "boat", 5);
        planks.forEach((suffix, count) -> {
            VariantFamily family = family(suffix, WOODS);
            assertEquals(count, family.materialPerCraft(), suffix);
            assertTrue(family.materials().contains("minecraft:birch_planks"), suffix);
        });
        VariantFamily signs = family("hanging_sign", WOODS);
        assertEquals(6, signs.materialPerCraft());
        assertTrue(signs.materials().contains("minecraft:stripped_oak_log"));
    }

    @Test
    void noFamilyWithoutOneDifferingMaterial() {
        assertEquals(Optional.empty(), VariantFamily.of(REGISTRY, Set.of("minecraft:oak_door")));
        assertEquals(Optional.empty(), VariantFamily.of(REGISTRY, Set.of("minecraft:diamond", "minecraft:nothing")));
        // Differs in a set of logs, any of which will do.
        assertEquals(Optional.empty(), VariantFamily.of(REGISTRY, Set.of("minecraft:oak_planks", "minecraft:birch_planks")));
    }

    @Test
    void collectsUntilOneColourIsEnough() {
        VariantFamily beds = family("bed", "white", "red", "blue");
        assertEquals(Action.COLLECT, beds.choose(inventory("white_wool", 2, "red_wool", 2), 1, null).action());
        Choice choice = beds.choose(inventory("white_wool", 2, "red_wool", 3), 1, null);
        assertEquals(Action.CRAFT, choice.action());
        assertEquals("minecraft:red_bed", choice.variant().output());
        assertEquals(1, choice.count());
        assertTrue(beds.hasMaterialForOne(inventory("red_wool", 3)));
        assertFalse(beds.hasMaterialForOne(inventory("red_wool", 2, "white_wool", 2)));
    }

    @Test
    void everythingTogetherHasToBeEnough() {
        VariantFamily beds = family("bed", "white", "red", "blue");
        // two beds: one is not started before the other one is possible
        assertEquals(Action.COLLECT, beds.choose(inventory("white_wool", 5), 2, null).action());
        // as many as are missing for the best one, not everything there is
        assertEquals(6, beds.choose(inventory("white_wool", 5), 2, null).count());
        assertEquals(5, beds.choose(inventory("white_wool", 2, "red_wool", 2), 1, null).count());
        assertEquals(Action.CRAFT, beds.choose(inventory("white_wool", 3, "red_wool", 3), 2, null).action());
        // what is there already counts, any colour
        assertEquals(Action.CRAFT, beds.choose(inventory("white_wool", 3, "blue_bed", 1), 2, null).action());
        assertEquals(Action.DONE, beds.choose(inventory("red_bed", 1, "blue_bed", 1), 2, null).action());
    }

    @Test
    void makesPlanksFromLogsOfTheSameWood() {
        VariantFamily doors = family("door", WOODS);
        Choice choice = doors.choose(inventory("oak_log", 1, "birch_log", 1, "birch_planks", 2), 1, null);
        assertEquals(Action.CONVERT, choice.action());
        assertEquals("minecraft:birch_planks", choice.variant().material());
        assertEquals("minecraft:birch_log", choice.source());
        assertEquals(6, choice.count());
        choice = doors.choose(inventory("oak_log", 1, "birch_planks", 6), 1, null);
        assertEquals(Action.CRAFT, choice.action());
        assertEquals(1, choice.count());
        assertEquals(Action.COLLECT, doors.choose(inventory("oak_log", 1, "birch_log", 1), 1, null).action());
    }

    @Test
    void countsOnTopOfWhatIsThere() {
        VariantFamily slabs = family("slab", WOODS);
        Choice choice = slabs.choose(inventory("oak_planks", 6, "oak_slab", 2, "birch_slab", 1), 10, null);
        // 7 missing, 2 crafts give 12
        assertEquals(9, choice.count());
    }

    @Test
    void staysWithTheVariantItStarted() {
        VariantFamily doors = family("door", WOODS);
        Map<String, Integer> inventory = inventory("oak_planks", 6, "birch_planks", 7);
        assertEquals("minecraft:birch_door", doors.choose(inventory, 1, null).variant().output());
        assertEquals("minecraft:oak_door", doors.choose(inventory, 1, "minecraft:oak_door").variant().output());
        assertEquals("minecraft:birch_door", doors.choose(inventory, 1, "minecraft:spruce_door").variant().output());
    }

    @Test
    void dyeingIsNoWayToGetMaterial() {
        for (VariantFamily.Variant variant : family("bed", "white", "red", "blue").variants()) {
            assertTrue(variant.sources().isEmpty(), variant.output());
        }
    }
}
