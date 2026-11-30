package adris.altoclef.diagnostics;

import adris.altoclef.AltoClef;
import adris.altoclef.Debug;
import adris.altoclef.eventbus.EventBus;
import adris.altoclef.eventbus.events.TaskFinishedEvent;
import adris.altoclef.mixins.DeathScreenAccessor;
import adris.altoclef.settings.SettingsService;
import adris.altoclef.tasksystem.Task;
import adris.altoclef.tasksystem.TaskSource;
import adris.altoclef.tasksystem.TaskSystemListener;
import adris.altoclef.tasksystem.scheduler.Proposal;
import adris.altoclef.tasksystem.scheduler.Scheduler;
import adris.altoclef.util.helpers.WorldHelper;
import baritone.api.utils.input.Input;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.DeathScreen;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.network.ServerInfo;
import net.minecraft.item.ItemStack;
import adris.altoclef.util.MinecraftItemIds;
import adris.altoclef.util.helpers.StorageHelper;
import net.minecraft.text.Text;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.TreeMap;
import java.util.Set;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Decision log, flight recorder and run summary in the game (docs/task-architecture.md 2.6, roadmap step 0).
 * <p>
 * A session lasts from world join to leave and gets its own {@code altoclef/logs/<session>.jsonl}.
 * The pure parts ({@link DecisionLog}, {@link FlightRecorder}, {@link ThrashDetector}, {@link RunSummary}, …) are
 * unit tested; this class only collects the game state for them.
 */
public final class Diagnostics implements TaskSystemListener {

    private static final Path LOG_DIR = Paths.get("altoclef", "logs");
    private static final long DUMP_COOLDOWN_MS = 60_000;
    private static Diagnostics instance;

    private final DiagnosticsConfig config = DiagnosticsConfig.get();
    private final LogDirectory directory = new LogDirectory(LOG_DIR);
    private final FlightRecorder recorder = new FlightRecorder(30 * 20);
    private final DumpLimiter dumpLimiter = new DumpLimiter(DUMP_COOLDOWN_MS, 20);
    private final ThrashDetector thrashDetector = new ThrashDetector(6, 10_000);
    private final RunSummary summary = new RunSummary();
    private final ObjectMapper dumpMapper = new ObjectMapper().enable(SerializationFeature.INDENT_OUTPUT);

    private DecisionLog log;
    private String sessionId;
    private long sessionStartMs;
    private long tick;
    private boolean wasInGame;
    private boolean wasOnDeathScreen;
    private String lastDimension;
    private boolean summaryRunning;
    private String lastUserTask = "";
    private final InventoryWatch inventoryWatch = new InventoryWatch();
    /** Items the bot threw away since the last inventory snapshot (id → count). */
    private final Map<String, Integer> droppedSinceSnapshot = new TreeMap<>();
    /** Item id → tick of the bot's last drop of it. */
    private final Map<String, Long> lastBotDrop = new HashMap<>();
    private String lastDropBlockedKey;
    private long lastDropBlockedTick;
    private int lastCheckedPathSize;
    private int loopEndsAt = -1;
    private Scheduler.Reason lastHeldReason;

    private Diagnostics() {
    }

    /**
     * Called once after the settings are loaded.
     */
    public static void init() {
        if (instance != null) return;
        instance = new Diagnostics();
        TaskSystemListener.set(instance);
        EventBus.subscribe(TaskFinishedEvent.class, evt -> instance.onUserTaskFinished(evt));
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            try {
                instance.endSession("shutdown");
            } catch (RuntimeException ignored) {
                // The game is going down; losing the last summary line is fine.
            }
        }, "altoclef-decision-log-shutdown"));
    }

    public static Optional<Diagnostics> get() {
        return Optional.ofNullable(instance);
    }

    // ------------------------------------------------------------------ game hooks

    /**
     * Every client tick, also while the bot is idle.
     */
    public static void clientTick() {
        if (instance != null) instance.onClientTick();
    }

    /**
     * A command line the user (or the idle/death command) ran.
     */
    public static void command(String line) {
        if (instance != null && instance.config.logEvents.get()) {
            instance.event("command", line, Map.of("line", line));
        }
    }

    /**
     * The bot throws {@code stack} out of the inventory (slot click outside the window / throw).
     * Ordinary items are only summed up for the next inventory snapshot; tools, weapons and armor are logged at once.
     */
    public static void itemDropped(ItemStack stack) {
        if (instance == null || instance.log == null || stack == null || stack.isEmpty()) return;
        String id = MinecraftItemIds.id(stack.getItem());
        instance.droppedSinceSnapshot.merge(id, stack.getCount(), Integer::sum);
        instance.lastBotDrop.put(id, instance.tick);
        if (stack.isDamageable() && instance.config.logEvents.get()) {
            Map<String, Object> fields = new LinkedHashMap<>();
            fields.put("item", id);
            fields.put("count", stack.getCount());
            fields.put("durability", (stack.getMaxDamage() - stack.getDamage()) + "/" + stack.getMaxDamage());
            fields.put("path", currentPath());
            instance.event("item_drop", "Bot dropped " + id, fields);
        }
    }

    /**
     * The bot wanted to throw away {@code stack} (a tool, weapon or armor piece with nothing as good left in the
     * inventory) and {@code SlotHandler} refused. {@code caller} names the code that tried, so the culprit is found.
     */
    public static void itemDropBlocked(ItemStack stack, String caller) {
        if (instance == null || instance.log == null || stack == null || stack.isEmpty()) return;
        if (!instance.config.logEvents.get()) return;
        String id = MinecraftItemIds.id(stack.getItem());
        // A clean-up that keeps retrying would log every tick: once per item and caller every 10 s is enough.
        String key = id + "@" + caller;
        if (key.equals(instance.lastDropBlockedKey) && instance.tick - instance.lastDropBlockedTick < 200) return;
        instance.lastDropBlockedKey = key;
        instance.lastDropBlockedTick = instance.tick;
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("item", id);
        fields.put("caller", caller);
        fields.put("path", currentPath());
        instance.event("item_drop_blocked", "Kept " + id + " (drop by " + caller + ")", fields);
    }

    /**
     * Exploration decisions (heading chosen / changed with the scores, budget used up), see docs/task-architecture.md 2.7.
     */
    public static void exploration(String msg, Map<String, Object> fields) {
        if (instance == null || instance.log == null || !instance.config.logEvents.get()) return;
        instance.event("explore", msg, fields);
    }

    /**
     * Other decisions worth a line (hunt targets, ...).
     */
    public static void note(String type, String msg, Map<String, Object> fields) {
        if (instance == null || instance.log == null || !instance.config.logEvents.get()) return;
        instance.event(type, msg, fields);
    }

    /**
     * A user task was set ({@code idle} = the idle command's task).
     */
    public static void userTaskStarted(Task task, boolean idle) {
        if (instance == null) return;
        if (!idle) {
            instance.lastUserTask = String.valueOf(task);
            instance.summary.start(String.valueOf(task));
            instance.summaryRunning = true;
        }
        if (instance.config.logEvents.get()) {
            instance.event("user_task", (idle ? "Idle task: " : "User task: ") + task, Map.of("task", String.valueOf(task), "idle", idle));
        }
    }

    private void onClientTick() {
        boolean inGame = AltoClef.inGame();
        if (inGame && !wasInGame) startSession();
        if (!inGame && wasInGame) endSession("left world");
        wasInGame = inGame;
        if (!inGame || log == null) return;
        tick++;
        applySettings();

        String dimension = WorldHelper.getCurrentDimension().name();
        if (lastDimension != null && !lastDimension.equals(dimension) && config.logEvents.get()) {
            event("dimension", lastDimension + " -> " + dimension, Map.of("from", lastDimension, "to", dimension));
        }
        lastDimension = dimension;

        boolean onDeathScreen = MinecraftClient.getInstance().currentScreen instanceof DeathScreen;
        if (onDeathScreen && !wasOnDeathScreen) onDeath();
        wasOnDeathScreen = onDeathScreen;

        checkInventory(onDeathScreen);
    }

    /**
     * Tools / weapons / armor that disappear are logged at once ({@code item_lost}); the whole inventory is written
     * every {@code debug.inventorySnapshotSeconds} (with what the bot threw away since), so drops of ordinary items
     * don't flood the log.
     */
    private void checkInventory(boolean dead) {
        ClientPlayerEntity player = MinecraftClient.getInstance().player;
        if (player == null) return;
        if (dead || player.getHealth() <= 0) {
            inventoryWatch.reset();
            return;
        }
        Map<String, InventoryWatch.Tracked> damageable = new HashMap<>();
        List<ItemStack> stacks = inventoryStacks(player);
        for (ItemStack stack : stacks) {
            if (!stack.isDamageable()) continue;
            String id = MinecraftItemIds.id(stack.getItem());
            int remaining = stack.getMaxDamage() - stack.getDamage();
            InventoryWatch.Tracked old = damageable.get(id);
            damageable.put(id, old == null ? new InventoryWatch.Tracked(1, remaining)
                    : new InventoryWatch.Tracked(old.count() + 1, Math.min(old.minRemaining(), remaining)));
        }
        Set<String> recentDrops = new HashSet<>();
        lastBotDrop.forEach((id, dropTick) -> {
            if (tick - dropTick <= 20) recentDrops.add(id);
        });
        for (InventoryWatch.Loss loss : inventoryWatch.update(damageable, recentDrops)) {
            summary.itemLost(loss.item(), loss.reason());
            if (!config.logEvents.get()) continue;
            Map<String, Object> fields = new LinkedHashMap<>();
            fields.put("item", loss.item());
            fields.put("before", loss.before());
            fields.put("after", loss.after());
            fields.put("reason", loss.reason());
            fields.put("path", currentPath());
            event("item_lost", loss.item() + " lost (" + loss.reason() + ")", fields);
        }
        long interval = Math.max(1, config.inventorySnapshotSeconds.get()) * 20L;
        if (tick % interval == 1 && config.logEvents.get()) {
            Map<String, Object> fields = new LinkedHashMap<>();
            fields.put("items", itemCounts(stacks));
            fields.put("durability", durabilities(stacks));
            fields.put("droppedSinceLast", new TreeMap<>(droppedSinceSnapshot));
            event("inventory", "Inventory snapshot", fields);
            droppedSinceSnapshot.clear();
        }
    }

    /**
     * Main inventory, armor, offhand and the cursor stack.
     */
    private static List<ItemStack> inventoryStacks(ClientPlayerEntity player) {
        List<ItemStack> stacks = new ArrayList<>();
        for (int i = 0; i < player.getInventory().size(); i++) {
            ItemStack stack = player.getInventory().getStack(i);
            if (!stack.isEmpty()) stacks.add(stack);
        }
        ItemStack cursor = StorageHelper.getItemStackInCursorSlot();
        if (!cursor.isEmpty()) stacks.add(cursor);
        return stacks;
    }

    private static Map<String, Integer> itemCounts(List<ItemStack> stacks) {
        Map<String, Integer> counts = new TreeMap<>();
        for (ItemStack stack : stacks) counts.merge(MinecraftItemIds.id(stack.getItem()), stack.getCount(), Integer::sum);
        return counts;
    }

    private static Map<String, String> durabilities(List<ItemStack> stacks) {
        Map<String, String> result = new TreeMap<>();
        for (ItemStack stack : stacks) {
            if (!stack.isDamageable()) continue;
            String value = (stack.getMaxDamage() - stack.getDamage()) + "/" + stack.getMaxDamage();
            result.merge(MinecraftItemIds.id(stack.getItem()), value, (a, b) -> a + ", " + b);
        }
        return result;
    }

    private static List<String> currentPath() {
        AltoClef mod = AltoClef.getInstance();
        if (mod == null || mod.getTaskRunner() == null || mod.getTaskRunner().getCurrentTaskSource() == null) return List.of();
        return taskPath(mod.getTaskRunner().getCurrentTaskSource());
    }

    private void onDeath() {
        String cause = "unknown";
        if (MinecraftClient.getInstance().currentScreen instanceof DeathScreenAccessor accessor) {
            Text message = accessor.getMessage();
            if (message != null) cause = message.getString();
        }
        summary.death(cause);
        Map<String, Object> deathFields = new LinkedHashMap<>();
        deathFields.put("cause", cause);
        ClientPlayerEntity player = MinecraftClient.getInstance().player;
        if (player != null) {
            List<ItemStack> stacks = inventoryStacks(player);
            deathFields.put("items", itemCounts(stacks));
            deathFields.put("durability", durabilities(stacks));
        }
        event("death", "Died: " + cause, deathFields);
        if (config.dumpOnDeath.get()) dump("death", cause);
        writeSummary("death");
        if (config.summaryInChat.get()) Debug.logLines("Died (" + cause + "). Run summary:", summary.chatLines());
    }

    private void onUserTaskFinished(TaskFinishedEvent evt) {
        if (log == null) return;
        if (config.logEvents.get()) {
            // A cancelled task (@stop) arrives without the task; fall back to the last user task we saw start.
            String task = evt.lastTaskRan != null ? String.valueOf(evt.lastTaskRan) : lastUserTask;
            event("user_task_finished", "Finished " + task + " in " + RunSummary.formatDuration((long) evt.durationSeconds),
                    Map.of("task", task, "seconds", evt.durationSeconds));
        }
        if (summaryRunning) {
            writeSummary("user task finished");
            if (config.summaryInChat.get()) Debug.logLines("Run summary:", summary.chatLines());
            summaryRunning = false;
        }
    }

    // ------------------------------------------------------------------ task system

    @Override
    public void runnerTicked(Scheduler.Decision<TaskSource> decision, TaskSource previous, TaskSource chosen) {
        if (log == null) return;
        String chosenName = chosen == null ? null : chosen.getName();
        summary.tick(chosenName);
        ClientPlayerEntity player = MinecraftClient.getInstance().player;
        boolean inWater = player != null && player.isTouchingWater();
        if (player != null) summary.position(player.getX(), player.getZ(), inWater);

        Map<String, Object> priorities = new LinkedHashMap<>();
        for (Scheduler.Candidate<TaskSource> c : decision.candidates()) {
            priorities.put(c.key().getName(), proposalToLog(c));
        }
        String reason = decision.reason().name().toLowerCase(java.util.Locale.ROOT);

        Map<String, Object> snapshot = context();
        snapshot.put("chain", chosenName);
        snapshot.put("water", inWater);
        snapshot.put("reason", reason);
        snapshot.put("control", controlState());
        snapshot.put("priorities", priorities);
        snapshot.put("path", chosen == null ? List.of() : taskPath(chosen));
        recorder.record(snapshot);
        if (chosen != null) checkTaskLoop(chosen.getTasks());

        if (previous != chosen) {
            String from = previous == null ? null : previous.getName();
            summary.switched(from, chosenName);
            if (config.logChainSwitches.get()) {
                Map<String, Object> fields = new LinkedHashMap<>();
                fields.put("from", from);
                fields.put("to", chosenName);
                fields.put("reason", reason);
                fields.put("priorities", priorities);
                fields.put("path", chosen == null ? List.of() : taskPath(chosen));
                event("switch", (from == null ? "(none)" : from) + " -> " + (chosenName == null ? "(none)" : chosenName), fields);
            }
            int count = thrashDetector.onSwitch(from, chosenName, nowMs());
            if (count > 0) onThrashing(from, chosenName, count);
        }

        // A switch that was held back: once, when it starts.
        boolean held = decision.reason() == Scheduler.Reason.LINGERING || decision.reason() == Scheduler.Reason.PENDING_COMMITMENT;
        if (held && decision.reason() != lastHeldReason && config.logChainSwitches.get()) {
            Map<String, Object> fields = new LinkedHashMap<>();
            fields.put("chain", chosenName);
            fields.put("reason", reason);
            fields.put("best", decision.best() == null ? null : decision.best().getName());
            fields.put("priorities", priorities);
            event("hold", chosenName + " keeps control (" + reason + ")", fields);
        }
        lastHeldReason = held ? decision.reason() : null;
    }

    @Override
    public void sourceIdle(TaskSource source, String reason) {
        if (log == null) return;
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("source", source.getName());
        fields.put("reason", reason);
        event("source_idle", source.getName() + " kept control without a task (" + reason + ")", fields);
        dump("source_idle", source.getName() + " kept control without a task (" + reason + ")");
    }

    @Override
    public void taskStarted(Task task, TaskSource chain) {
        if (log != null && config.logTasks.get()) {
            event("task_start", String.valueOf(task), Map.of("task", String.valueOf(task), "chain", chain == null ? "" : chain.getName()));
        }
    }

    @Override
    public void taskStopped(Task task, Task interruptedBy) {
        if (log != null && config.logTasks.get()) {
            Map<String, Object> fields = new LinkedHashMap<>();
            fields.put("task", String.valueOf(task));
            fields.put("by", interruptedBy == null ? null : String.valueOf(interruptedBy));
            fields.put("reason", task.stopReason() == null ? null : task.stopReason().name());
            event("task_stop", task + (interruptedBy == null ? "" : " (replaced by " + interruptedBy + ")"), fields);
        }
    }

    @Override
    public void taskFailed(Task task, adris.altoclef.tasksystem.Failure failure) {
        if (log != null && config.logTasks.get()) {
            Map<String, Object> fields = new LinkedHashMap<>();
            fields.put("task", String.valueOf(task));
            fields.put("reason", failure.reason().name());
            fields.put("detail", failure.detail());
            fields.put("origin", failure.origin());
            event("task_failed", task + " failed: " + failure.reason(), fields);
        }
    }

    @Override
    public void strategySelected(Task owner, adris.altoclef.tasksystem.selection.Selector.Selection<String> selection) {
        if (log == null || !config.logTasks.get()) return;
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("owner", String.valueOf(owner));
        fields.put("chosen", selection.chosen());
        fields.put("reason", selection.reason().name());
        fields.put("best", selection.best());
        List<Map<String, Object>> candidates = new ArrayList<>();
        for (var c : selection.candidates()) {
            Map<String, Object> entry = new LinkedHashMap<>();
            entry.put("id", c.key());
            entry.put("score", c.score().map(adris.altoclef.tasksystem.selection.Score::toLog).orElse(null));
            candidates.add(entry);
        }
        fields.put("candidates", candidates);
        event("strategy", "Strategy " + selection.chosen() + " (" + selection.reason() + ")", fields);
    }

    @Override
    public void requirementMissing(Task task, adris.altoclef.tasksystem.requirements.Requirement requirement) {
        if (log == null || !config.logTasks.get()) return;
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("task", String.valueOf(task));
        fields.put("requirement", requirement.describe());
        event("requirement", task + " needs " + requirement.describe(), fields);
    }

    @Override
    public void strategyStalled(Task owner, String strategy, long ticks) {
        if (log == null || !config.logTasks.get()) return;
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("owner", String.valueOf(owner));
        fields.put("strategy", strategy);
        fields.put("ticks", ticks);
        event("strategy_stalled", "Strategy " + strategy + " made no progress for " + ticks + " ticks", fields);
    }

    /**
     * The user task ended because of an unhandled failure.
     */
    public static void userTaskFailed(Task task) {
        if (instance == null || task.failure() == null) return;
        if (instance.config.dumpOnTaskFailed.get()) instance.dump("task_failed", "User task failed: " + task.failure());
    }

    @Override
    public void taskInterrupted(Task task, Task interruptedBy) {
        if (log != null && config.logTasks.get()) {
            Map<String, Object> fields = new LinkedHashMap<>();
            fields.put("task", String.valueOf(task));
            fields.put("by", interruptedBy == null ? null : String.valueOf(interruptedBy));
            event("task_interrupt", String.valueOf(task), fields);
        }
    }

    /**
     * Planning loops (a segment of the task path that repeats itself) end in a stack overflow when the tree is
     * stopped; report them as soon as they appear. Only checked when the path got longer, and only the first 300
     * tasks (a loop shows up long before that).
     */
    private void checkTaskLoop(List<Task> path) {
        int size = path.size();
        if (loopEndsAt >= 0 && size < loopEndsAt) loopEndsAt = -1; // the loop was unwound
        if (size <= lastCheckedPathSize || loopEndsAt >= 0) {
            lastCheckedPathSize = Math.min(lastCheckedPathSize, size);
            return;
        }
        lastCheckedPathSize = size;
        List<Task> checked = size > 300 ? path.subList(0, 300) : path;
        Optional<TaskPathLoops.Loop> loop = TaskPathLoops.find(checked);
        if (loop.isEmpty()) return;
        TaskPathLoops.Loop l = loop.get();
        loopEndsAt = l.start() + 2 * l.length();
        List<String> segment = new ArrayList<>();
        for (Task task : checked.subList(l.start(), l.start() + l.length())) segment.add(String.valueOf(task));
        String msg = "Task loop: " + l.length() + " tasks repeat at depth " + l.start() + " (path depth " + size + ")";
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("start", l.start());
        fields.put("length", l.length());
        fields.put("depth", size);
        fields.put("segment", segment);
        event("task_loop", msg, fields);
        Debug.logWarning(msg + ", starting with " + segment.get(0) + " (see altoclef/logs)");
        if (config.dumpOnTaskLoop.get()) dump("task_loop", msg);
    }

    private void onThrashing(String a, String b, int count) {
        String msg = a + " <-> " + b + ": " + count + " switches in " + config.thrashWindowSeconds.get() + " s";
        event("thrashing", msg, Map.of("pair", ThrashDetector.pairKey(a, b), "switches", count));
        Debug.logWarning("Thrashing between chains " + msg + " (see altoclef/logs)");
        if (config.dumpOnThrashing.get()) dump("thrashing", msg);
    }

    /** One proposal for the log; typed, so a logged decision can be replayed ({@code Scheduler.replay}). */
    private static Map<String, Object> proposalToLog(Scheduler.Candidate<TaskSource> candidate) {
        Proposal p = candidate.proposal();
        if (p.kind() == Proposal.Kind.NONE) return null;
        Map<String, Object> m = new LinkedHashMap<>();
        if (p.wants()) {
            m.put("tier", p.priority().tier().name());
            m.put("score", Math.round(p.priority().score() * 1000) / 1000.0);
            m.put("reason", p.reason());
            if (p.linger()) m.put("linger", true);
        } else {
            m.put("released", true);
        }
        if (candidate.holdable()) m.put("holdable", true);
        return m;
    }

    /** What moves (or holds) the player in this tick: needed to tell "no path" from "paused" from "keys in the way". */
    private static Map<String, Object> controlState() {
        Map<String, Object> m = new LinkedHashMap<>();
        AltoClef mod = AltoClef.getInstance();
        ClientPlayerEntity player = MinecraftClient.getInstance().player;
        if (mod == null || player == null) return m;
        var pathing = mod.getClientBaritone().getPathingBehavior();
        m.put("pathing", pathing.isPathing());
        m.put("calculating", pathing.getInProgress().isPresent());
        m.put("goal", mod.getClientBaritone().getCustomGoalProcess().isActive());
        m.put("safeToCancel", pathing.isSafeToCancel());
        m.put("paused", mod.getExtraBaritoneSettings().isInteractionPaused());
        m.put("pausedBy", mod.getBotState().interactionPause().owners());
        m.put("useKey", mod.getBotState().useKey().owner() == null ? null : mod.getBotState().useKey().owner().name());
        m.put("shielding", mod.getBotState().is(adris.altoclef.botstate.BotState.Flag.SHIELDING));
        m.put("blocking", player.isBlocking());
        m.put("eating", mod.getBotState().isEating());
        var screen = MinecraftClient.getInstance().currentScreen;
        m.put("screen", screen == null ? null : screen.getClass().getSimpleName());
        m.put("usingItem", player.isUsingItem());
        m.put("hints", mod.getBotState().hints().toLog());
        m.put("lava", player.isInLava());
        m.put("ground", player.isOnGround());
        List<String> keys = new ArrayList<>();
        for (Input input : List.of(Input.MOVE_FORWARD, Input.JUMP, Input.SNEAK, Input.SPRINT, Input.CLICK_LEFT, Input.CLICK_RIGHT)) {
            if (mod.getInputControls().isHeldDown(input)
                    || mod.getClientBaritone().getInputOverrideHandler().isInputForcedDown(input)) keys.add(input.name());
        }
        m.put("keys", keys);
        m.put("hand", MinecraftItemIds.id(player.getMainHandStack().getItem()));
        return m;
    }

    private static List<String> taskPath(TaskSource chain) {
        List<String> path = new ArrayList<>();
        for (Task task : chain.getTasks()) path.add(String.valueOf(task));
        return path;
    }

    // ------------------------------------------------------------------ dumps and summary

    /**
     * Writes the flight recorder to a dump file.
     *
     * @return the file, empty if the limit was reached or there is no session
     */
    public Optional<Path> dump(String trigger, String detail) {
        if (log == null || !dumpLimiter.tryAcquire(trigger, nowMs())) return Optional.empty();
        Path file = directory.dumpFile(sessionId, tick, trigger);
        Map<String, Object> content = new LinkedHashMap<>();
        content.put("trigger", trigger);
        content.put("detail", detail);
        content.put("session", sessionId);
        content.putAll(context());
        content.put("summary", summary.toMap());
        content.put("snapshots", recorder.snapshots());
        try {
            Files.createDirectories(file.getParent());
            dumpMapper.writeValue(file.toFile(), content);
        } catch (IOException e) {
            Debug.logWarning("Could not write dump " + file + ": " + e.getMessage());
            return Optional.empty();
        }
        summary.dumped();
        event("dump", trigger + ": " + file.getFileName(), Map.of("trigger", trigger, "file", file.getFileName().toString()));
        return Optional.of(file);
    }

    public List<String> summaryLines() {
        return summary.chatLines();
    }

    public void writeSummary(String reason) {
        if (log == null) return;
        summary.suppressed(log.pendingSuppressed());
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("reason", reason);
        fields.putAll(summary.toMap());
        event("summary", "Summary (" + reason + ")", fields);
        log.flush();
    }

    public Optional<Path> currentLogFile() {
        return log == null ? Optional.empty() : Optional.of(directory.sessionLog(sessionId));
    }

    // ------------------------------------------------------------------ session

    private synchronized void startSession() {
        if (!config.decisionLog.get()) return;
        try {
            directory.prune(Math.max(config.keepSessions.get() - 1, 0));
        } catch (IOException e) {
            Debug.logWarning("Could not clean up old logs in " + LOG_DIR + ": " + e.getMessage());
        }
        sessionId = directory.newSessionId(LocalDateTime.now());
        sessionStartMs = System.currentTimeMillis();
        tick = 0;
        lastDimension = null;
        wasOnDeathScreen = false;
        recorder.clear();
        inventoryWatch.reset();
        droppedSinceSnapshot.clear();
        lastBotDrop.clear();
        lastCheckedPathSize = 0;
        loopEndsAt = -1;
        dumpLimiter.resetSession();
        thrashDetector.reset();
        summary.start("session " + sessionId);
        summaryRunning = false;
        log = new DecisionLog(new AsyncFileSink(directory.sessionLog(sessionId)), System::currentTimeMillis, config.maxLogLinesPerSecond.get());
        applySettings();

        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("session", sessionId);
        fields.put("mod", modVersion("altoclef"));
        fields.put("minecraft", modVersion("minecraft"));
        fields.put("profile", SettingsService.profiles().getActiveProfile());
        fields.put("modifiedSettings", SettingsService.manager().nonDefaultValues());
        ServerInfo server = MinecraftClient.getInstance().getCurrentServerEntry();
        fields.put("server", server == null ? "singleplayer" : server.address);
        event("session_start", "Session " + sessionId, fields);
    }

    private synchronized void endSession(String reason) {
        if (log == null) return;
        writeSummary(reason);
        event("session_end", reason, Map.of("reason", reason));
        log.close();
        log = null;
    }

    private void applySettings() {
        recorder.setCapacity(config.flightRecorderSeconds.get() * 20);
        dumpLimiter.configure(DUMP_COOLDOWN_MS, config.maxDumpsPerSession.get());
        thrashDetector.configure(config.thrashSwitches.get(), config.thrashWindowSeconds.get() * 1000L);
        if (log != null) log.setMaxLinesPerSecond(config.maxLogLinesPerSecond.get());
        adris.altoclef.tasksystem.Task.setRethrowExceptions(config.throwTaskExceptions.get());
    }

    // ------------------------------------------------------------------ helpers

    private void event(String type, String msg, Map<String, ?> fields) {
        if (log != null) log.event(type, msg, context(), fields);
    }

    /**
     * Fields every line carries: tick, time since session start, position, dimension, health, food.
     */
    private Map<String, Object> context() {
        Map<String, Object> ctx = new LinkedHashMap<>();
        ctx.put("tick", tick);
        ctx.put("t", nowMs() - sessionStartMs);
        ClientPlayerEntity player = MinecraftClient.getInstance().player;
        if (player != null) {
            ctx.put("pos", List.of(round(player.getX()), round(player.getY()), round(player.getZ())));
            ctx.put("dim", WorldHelper.getCurrentDimension().name());
            ctx.put("hp", round(player.getHealth()));
            ctx.put("food", player.getHungerManager().getFoodLevel());
        }
        return ctx;
    }

    private static double round(double v) {
        return Math.round(v * 10) / 10.0;
    }


    private static String modVersion(String modId) {
        return FabricLoader.getInstance().getModContainer(modId)
                .map(c -> c.getMetadata().getVersion().getFriendlyString())
                .orElse("unknown");
    }

    private long nowMs() {
        return System.currentTimeMillis();
    }
}
