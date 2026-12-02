package adris.altoclef.tasks;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Amounts decide when to stop and when to pick up: no made-up ones, and none left out (docs/procurement.md). Getting something goes by
 * the total that should be in the inventory.
 */
class AmountsTest {

    /** "As much as there is". Not the costs of smelting, they are no amounts. */
    private static final Pattern OPEN_END = Pattern.compile("\\(([^()]|\\([^()]*\\))*[ ,(](9{3,}|[1-9]\\d{4,})\\b");
    /** Any one of them, then the next: goes for every single drop. */
    private static final Pattern NO_AMOUNT = Pattern.compile("new (MineAndCollectTask|KillAndLootTask|CollectCropTask)\\([^;]*new ItemTarget\\([^,()]*(, Items\\.\\w+)*\\)");

    /** File → how many are left; only gets shorter. */
    private static final Map<String, Integer> KNOWN = new TreeMap<>(Map.of("CollectFoodTask.java", 2));

    @Test
    void everyAmountIsReal() throws IOException {
        Path folder = root().resolve("src/main/java/adris/altoclef/tasks/L3_Goals/resources");
        Map<String, Integer> found = new TreeMap<>();
        List<String> lines = new ArrayList<>();
        try (Stream<Path> files = Files.list(folder)) {
            for (Path file : files.sorted().toList()) {
                for (String line : Files.readAllLines(file)) {
                    String code = line.replaceAll("//.*", "");
                    if (!hit(OPEN_END, code) && !hit(NO_AMOUNT, code)) continue;
                    found.merge(file.getFileName().toString(), 1, Integer::sum);
                    lines.add(file.getFileName() + ": " + line.trim());
                }
            }
        }
        assertEquals(KNOWN, found, () -> String.join("\n", lines));
    }

    @Test
    void findsThem() {
        assertEquals(true, hit(OPEN_END, "return new MineAndCollectTask(Items.HAY_BLOCK, 99999999, blocks, HAND);"));
        assertEquals(true, hit(OPEN_END, "new CollectCropTask(Items.AIR, 999, Blocks.WHEAT)"));
        assertEquals(true, hit(NO_AMOUNT, "new MineAndCollectTask(new ItemTarget(Items.SANDSTONE, Items.SAND), blocks, WOOD)"));
        assertEquals(true, hit(NO_AMOUNT, "new MineAndCollectTask(new ItemTarget(_wools), woolBlocks, HAND)"));
        assertEquals(false, hit(NO_AMOUNT, "new MineAndCollectTask(new ItemTarget(_wools, _count), woolBlocks, HAND)"));
        assertEquals(false, hit(OPEN_END, "new MineAndCollectTask(Items.END_STONE, 100, blocks, WOOD)"));
    }

    private static boolean hit(Pattern pattern, String code) {
        Matcher matcher = pattern.matcher(code);
        return matcher.find();
    }

    private static Path root() {
        Path path = Paths.get("").toAbsolutePath();
        while (path != null && !Files.exists(path.resolve("settings.gradle.kts"))) path = path.getParent();
        if (path == null) throw new IllegalStateException("project root not found");
        return path;
    }
}
