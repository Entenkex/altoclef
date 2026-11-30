package adris.altoclef.tasksystem.layers;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads task classes, their {@link TaskLayer} and which tasks they create from source text (all {@code //#if} branches).
 * Known gaps: tasks passed in as parameters, and tasks created by helper classes that are no tasks themselves.
 */
final class TaskLayerScan {

    /** Creates or extends something above its own layer. */
    record Violation(String from, Layer fromLayer, String to, Layer toLayer, String where) {
        /** Without the line, for the list of known ones. */
        String key() {
            return from + " -> " + to;
        }
    }

    private record TaskClass(String name, String parent, Layer layer, String file, int start, int end, int line) {
    }

    private static final Pattern CLASS = Pattern.compile(
            "\\bclass\\s+(\\w+)\\s*(<(?:[^<>{]|<[^<>]*>)*>)?\\s*(?:extends\\s+([\\w.]+))?");
    private static final Pattern LAYER = Pattern.compile("@TaskLayer\\(\\s*Layer\\.(L\\d)\\s*\\)");
    private static final Pattern CREATED = Pattern.compile("\\bnew\\s+(?:\\w+\\.)*(\\w+)\\s*(?:<[^>()]*>)?\\s*\\(|\\b(\\w+)\\s*::\\s*new\\b");
    /** Factories → the task class they hand out. */
    private static final Map<Pattern, String> FACTORIES = Map.of(
            Pattern.compile("\\bTaskCatalogue(?:\\.|::)(?:getItemTask|getSquashedItemTask)\\b"), "TaskCatalogue",
            Pattern.compile("\\bRegistryCrafting(?:\\.|::)(?:craftTask|craftTaskUsing)\\b"), "CraftInTableTask",
            Pattern.compile("\\bRegistryCrafting(?:\\.|::)smeltTask\\b"), "SmeltInFurnaceTask");

    private final Map<String, String> sources = new TreeMap<>();
    private final Map<String, TaskClass> tasks = new TreeMap<>();

    /**
     * @param files file name → source
     */
    TaskLayerScan(Map<String, String> files) {
        List<TaskClass> classes = new ArrayList<>();
        files.forEach((file, text) -> {
            String source = withoutCommentsAndStrings(text);
            sources.put(file, source);
            Matcher matcher = CLASS.matcher(source);
            while (matcher.find()) {
                int open = source.indexOf('{', matcher.end());
                if (open < 0 || matcher.group(3) == null) continue;
                classes.add(new TaskClass(matcher.group(1), simpleName(matcher.group(3)), layerBefore(source, matcher.start()), file,
                        matcher.start(), closing(source, open), line(source, matcher.start())));
            }
        });
        boolean found = true;
        while (found) {
            found = false;
            for (TaskClass c : classes) {
                if (tasks.containsKey(c.name()) || !c.parent().equals("Task") && !tasks.containsKey(c.parent())) continue;
                tasks.put(c.name(), c);
                found = true;
            }
        }
    }

    int size() {
        return tasks.size();
    }

    /** Task classes without a layer, as {@code file:line name}. */
    List<String> missing() {
        return tasks.values().stream().filter(t -> t.layer() == null)
                .map(t -> t.file() + ":" + t.line() + " " + t.name()).toList();
    }

    /** Tasks in {@code tasks/} whose folder is the one of another layer. Only the class the file is named after counts. */
    List<String> inWrongFolder(Map<Layer, String> folders) {
        List<String> result = new ArrayList<>();
        for (TaskClass task : tasks.values()) {
            String file = task.file().replace('\\', '/');
            if (task.layer() == null || !file.startsWith("tasks/") || !file.endsWith("/" + task.name() + ".java")) continue;
            if (!file.startsWith("tasks/" + folders.get(task.layer()) + "/")) result.add(file + " (" + task.layer() + ")");
        }
        return result;
    }

    Optional<Layer> layer(String task) {
        // "Get item x" is a goal, whatever task does it.
        if (task.equals("TaskCatalogue")) return Optional.of(Layer.L3);
        return Optional.ofNullable(tasks.get(task)).map(TaskClass::layer);
    }

    List<Violation> violations() {
        List<Violation> result = new ArrayList<>();
        for (TaskClass task : tasks.values()) {
            check(task, task.parent(), task.line(), result);
            String source = sources.get(task.file());
            Matcher created = CREATED.matcher(source).region(task.start(), task.end());
            while (created.find()) {
                if (innermost(task.file(), created.start()) != task) continue;
                check(task, created.group(1) != null ? created.group(1) : created.group(2), line(source, created.start()), result);
            }
            FACTORIES.forEach((pattern, made) -> {
                Matcher factory = pattern.matcher(source).region(task.start(), task.end());
                while (factory.find()) {
                    if (innermost(task.file(), factory.start()) == task) check(task, made, line(source, factory.start()), result);
                }
            });
        }
        result.sort(Comparator.comparing(Violation::key).thenComparing(Violation::where));
        return result;
    }

    private void check(TaskClass from, String to, int line, List<Violation> result) {
        Optional<Layer> layer = layer(to);
        if (from.layer() == null || layer.isEmpty() || layer.get().compareTo(from.layer()) <= 0) return;
        result.add(new Violation(from.name(), from.layer(), to, layer.get(), from.file() + ":" + line));
    }

    /** The task class the position belongs to; helper classes inside a task belong to the task. */
    private TaskClass innermost(String file, int position) {
        TaskClass best = null;
        for (TaskClass task : tasks.values()) {
            if (!task.file().equals(file) || position < task.start() || position > task.end()) continue;
            if (best == null || task.start() > best.start()) best = task;
        }
        return best;
    }

    /** The annotations of a class stand between it and the end of what comes before. */
    private static Layer layerBefore(String source, int classStart) {
        int from = classStart;
        while (from > 0 && ";{}".indexOf(source.charAt(from - 1)) < 0) from--;
        Matcher matcher = LAYER.matcher(source).region(from, classStart);
        return matcher.find() ? Layer.valueOf(matcher.group(1)) : null;
    }

    private static int closing(String source, int open) {
        int depth = 0;
        for (int i = open; i < source.length(); i++) {
            if (source.charAt(i) == '{') depth++;
            else if (source.charAt(i) == '}' && --depth == 0) return i;
        }
        return source.length();
    }

    private static int line(String source, int position) {
        return (int) source.substring(0, position).chars().filter(c -> c == '\n').count() + 1;
    }

    private static String simpleName(String name) {
        return name.substring(name.lastIndexOf('.') + 1);
    }

    /** Blanks them out, positions and lines stay. {@code //$$} is code for other versions. */
    static String withoutCommentsAndStrings(String text) {
        StringBuilder out = new StringBuilder(text.replace("//$$", "    "));
        int i = 0;
        while (i < out.length()) {
            char c = out.charAt(i);
            int end;
            if (c == '/' && next(out, i) == '/') {
                end = out.indexOf("\n", i);
            } else if (c == '/' && next(out, i) == '*') {
                end = out.indexOf("*/", i + 2);
                if (end >= 0) end += 2;
            } else if (c == '"' || c == '\'') {
                end = i + 1;
                while (end < out.length() && out.charAt(end) != c && out.charAt(end) != '\n') {
                    end += out.charAt(end) == '\\' ? 2 : 1;
                }
                end++;
            } else {
                i++;
                continue;
            }
            if (end < 0 || end > out.length()) end = out.length();
            for (int k = i; k < end; k++) {
                if (out.charAt(k) != '\n') out.setCharAt(k, ' ');
            }
            i = end;
        }
        return out.toString();
    }

    private static char next(CharSequence text, int i) {
        return i + 1 < text.length() ? text.charAt(i + 1) : ' ';
    }

    static TreeSet<String> keys(List<Violation> violations) {
        TreeSet<String> result = new TreeSet<>();
        for (Violation violation : violations) result.add(violation.key());
        return result;
    }
}
