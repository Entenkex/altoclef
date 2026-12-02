package adris.altoclef.tasksystem.layers;

import adris.altoclef.tasksystem.layers.TaskLayerScan.Violation;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * A task only creates tasks of its own or a lower layer (docs/task-architecture.md 2.5). What breaks the rule today is listed in
 * {@code src/test/resources/task-layer-violations.txt}; nothing may be added to it, and what is solved has to leave it.
 */
class TaskLayersTest {

    private static final Map<Layer, String> FOLDERS = Map.of(Layer.L0, "L0_Primitives", Layer.L1, "L1_Actions", Layer.L2, "L2_Processes",
            Layer.L3, "L3_Goals", Layer.L4, "L4_Plans");

    @Test
    void everyTaskHasALayer() throws IOException {
        TaskLayerScan scan = scanProject();
        assertTrue(scan.size() > 150, "found only " + scan.size() + " task classes");
        assertEquals(List.of(), scan.missing(), "task classes without @TaskLayer");
    }

    @Test
    void theFolderShowsTheLayer() throws IOException {
        assertEquals(List.of(), scanProject().inWrongFolder(FOLDERS));
    }

    @Test
    void onlyKnownViolations() throws IOException {
        List<Violation> violations = scanProject().violations();
        List<String> report = violations.stream().map(v -> v.where() + " " + v.from() + " (" + v.fromLayer() + ") -> "
                + v.to() + " (" + v.toLayer() + ")").toList();
        Path reportFile = Paths.get("build", "task-layers.txt");
        Files.createDirectories(reportFile.toAbsolutePath().getParent());
        Files.write(reportFile, report);

        TreeSet<String> known = new TreeSet<>();
        for (String line : Files.readAllLines(root().resolve("src/test/resources/task-layer-violations.txt"))) {
            if (!line.isBlank() && !line.startsWith("#")) known.add(line.trim());
        }
        TreeSet<String> now = TaskLayerScan.keys(violations);
        TreeSet<String> added = new TreeSet<>(now);
        added.removeAll(known);
        TreeSet<String> solved = new TreeSet<>(known);
        solved.removeAll(now);
        assertEquals(new TreeSet<>(), added, "a task creates a task of a higher layer, see " + reportFile.toAbsolutePath());
        assertEquals(new TreeSet<>(), solved, "solved, remove from task-layer-violations.txt");
    }

    // ------------------------------------------------------------------ the scan itself

    private static TaskLayerScan scan(String source) {
        return new TaskLayerScan(Map.of("A.java", source));
    }

    private static final String BASE = """
            @TaskLayer(Layer.L0) public class Low extends Task {}
            @TaskLayer(Layer.L3) public class High extends Task {}
            """;

    private static List<String> keys(String source) {
        return List.copyOf(TaskLayerScan.keys(scan(BASE + source).violations()));
    }

    @Test
    void findsWhatIsCreated() {
        assertEquals(List.of("A -> High"), keys("@TaskLayer(Layer.L1) class A extends Task { void f() { new Low(); new High(1); } }"));
        assertEquals(List.of("A -> High"), keys("@TaskLayer(Layer.L1) class A extends Task { Object o = High::new; }"));
        assertEquals(List.of("A -> High"), keys("@TaskLayer(Layer.L1) class A extends Task { Object o = new x.y.High(); }"));
        assertEquals(List.of("A -> TaskCatalogue"), keys("@TaskLayer(Layer.L1) class A extends Task { Object o = TaskCatalogue.getItemTask(1); }"));
        assertEquals(List.of(), keys("@TaskLayer(Layer.L1) class A extends Task { Object o = TaskCatalogue.getItemMatches(1); }"));
        assertEquals(List.of(), keys("@TaskLayer(Layer.L3) class A extends Task { void f() { new Low(); new High(); } }"));
    }

    @Test
    void extendingAHigherLayerCountsToo() {
        assertEquals(List.of("A -> High"), keys("@TaskLayer(Layer.L1) class A extends High {}"));
    }

    @Test
    void ignoresCommentsAndStringsButNotOtherVersions() {
        assertEquals(List.of(), keys("@TaskLayer(Layer.L1) class A extends Task { // new High()\n /* new High() */ String s = \"new High()\"; }"));
        assertEquals(List.of("A -> High"), keys("@TaskLayer(Layer.L1) class A extends Task {\n//#if MC<1\n//$$ Object o = new High();\n//#endif\n}"));
    }

    @Test
    void nestedClasses() {
        // a helper belongs to the task around it, a nested task counts for itself
        assertEquals(List.of("A -> High"), keys("@TaskLayer(Layer.L1) class A extends Task { class Helper { Object o = new High(); } }"));
        assertEquals(List.of("A -> B"), keys("@TaskLayer(Layer.L1) class A extends Task { Object b = new B();"
                + " @TaskLayer(Layer.L3) static class B extends Task { Object o = new High(); } }"));
    }

    @Test
    void findsTasksInTheWrongFolder() {
        TaskLayerScan scan = new TaskLayerScan(Map.of(
                "tasks/L3_Goals/A.java", "@TaskLayer(Layer.L1) class A extends Task { @TaskLayer(Layer.L0) class Nested extends Task {} }",
                "tasks/L1_Actions/move/B.java", "@TaskLayer(Layer.L1) class B extends Task {}",
                "commands/C.java", "@TaskLayer(Layer.L4) class C extends Task {}"));
        assertEquals(List.of("tasks/L3_Goals/A.java (L1)"), scan.inWrongFolder(FOLDERS));
    }

    @Test
    void generics() {
        assertEquals(List.of("A -> High"), keys("@TaskLayer(Layer.L1) abstract class A<T extends Comparable<T>> extends Task { Object o = new High<>(); }"));
    }

    @Test
    void missingLayer() {
        assertEquals(List.of("A.java:2 Sub"), scan("@TaskLayer(Layer.L1) class A extends Task {}\nclass Sub extends A {}").missing());
        assertEquals(List.of(), scan("class NoTask extends Something {}").missing());
    }

    private static TaskLayerScan scanProject() throws IOException {
        Path source = root().resolve("src/main/java/adris/altoclef");
        Map<String, String> files = new TreeMap<>();
        List<Path> paths;
        try (Stream<Path> all = Files.walk(source)) {
            paths = all.filter(p -> p.toString().endsWith(".java")).collect(Collectors.toList());
        }
        for (Path path : paths) files.put(source.relativize(path).toString(), Files.readString(path));
        return new TaskLayerScan(files);
    }

    /** The tests of every version run in their own folder, the sources are in the root. */
    private static Path root() {
        Path path = Paths.get("").toAbsolutePath();
        while (path != null && !Files.exists(path.resolve("settings.gradle.kts"))) path = path.getParent();
        if (path == null) throw new IllegalStateException("project root not found");
        return path;
    }
}
