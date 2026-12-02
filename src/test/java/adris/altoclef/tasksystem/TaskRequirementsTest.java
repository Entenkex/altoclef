package adris.altoclef.tasksystem;

import adris.altoclef.tasksystem.requirements.Requirement;
import adris.altoclef.tasksystem.requirements.RequirementProvider;
import adris.altoclef.tasksystem.requirements.Requirements;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.*;

/** A task only starts when what it requires is there (docs/material-ownership.md). */
class TaskRequirementsTest {

    private List<String> log;
    private TestSource source;
    private Set<String> there;
    /** Thing → task that gets it. */
    private Map<String, Node> getters;

    @BeforeEach
    void setUp() {
        log = new ArrayList<>();
        there = new HashSet<>();
        getters = new HashMap<>();
        source = new TestSource(new TaskRunner(null));
        RequirementProvider.set(requirement -> getters.get(requirement.describe()));
    }

    @AfterEach
    void tearDown() {
        RequirementProvider.set(null);
        TaskSystemListener.set(null);
        Task.setRethrowExceptions(false);
    }

    @Test
    void startsAtOnceIfEverythingIsThere() {
        there.add("bucket");
        Node task = new Node("task", "bucket");
        source.tick(task);
        assertEquals(List.of("task.start", "task.tick"), log);
    }

    @Test
    void getsItFirstAndStartsThen() {
        getters.put("bucket", new Node("getBucket"));
        Node task = new Node("task", "bucket");

        source.tick(task);
        source.tick(task);
        assertEquals(List.of("getBucket.start", "getBucket.tick", "getBucket.tick"), log);
        assertTrue(task.isActive());
        assertEquals(List.of(task, getters.get("bucket")), source.getTasks());

        there.add("bucket");
        log.clear();
        source.tick(task);
        assertEquals(List.of("getBucket.stop", "task.start", "task.tick"), log);
    }

    @Test
    void severalOneAfterTheOther() {
        getters.put("a", new Node("getA"));
        getters.put("b", new Node("getB"));
        Node task = new Node("task", "a", "b");
        assertEquals(List.of("a", "b"), task.missingRequirements().stream().map(Requirement::describe).toList());

        source.tick(task);
        there.add("a");
        source.tick(task);
        assertEquals(List.of("getA.start", "getA.tick", "getA.stop", "getB.start", "getB.tick"), log);
        there.add("b");
        source.tick(task);
        assertTrue(log.contains("task.tick"));
    }

    @Test
    void lostWhileRunningStopsTheTaskAndItsChild() {
        there.add("pickaxe");
        getters.put("pickaxe", new Node("getPickaxe"));
        Node child = new Node("child");
        Node task = new Node("task", () -> child, "pickaxe");
        source.tick(task);

        there.clear();
        log.clear();
        source.tick(task);
        assertEquals(List.of("task.stop", "child.stop", "getPickaxe.start", "getPickaxe.tick"), log);
        assertEquals(StopReason.INTERRUPTED, task.stopReason());
        assertTrue(task.isActive());

        there.add("pickaxe");
        log.clear();
        source.tick(task);
        assertEquals(List.of("getPickaxe.stop", "task.start", "task.tick", "child.start", "child.tick"), log);
    }

    @Test
    void stoppingWhileWaitingStopsWhatFetches() {
        getters.put("bucket", new Node("getBucket"));
        Node task = new Node("task", "bucket");
        source.tick(task);
        log.clear();

        task.stop();
        // never started, so nothing to stop in the task itself
        assertEquals(List.of("getBucket.stop"), log);
        assertFalse(task.isActive());

        log.clear();
        source.tick(task);
        assertEquals(List.of("getBucket.start", "getBucket.tick"), log);
    }

    @Test
    void interruptedWhileWaitingGoesOnFetching() {
        getters.put("bucket", new Node("getBucket"));
        Node task = new Node("task", "bucket");
        source.tick(task);
        task.interrupt(null);
        log.clear();
        source.tick(task);
        assertEquals(List.of("getBucket.start", "getBucket.tick"), log);
        there.add("bucket");
        source.tick(task);
        assertTrue(log.contains("task.start"));
    }

    @Test
    void failsIfNobodyCanGetIt() {
        Node task = new Node("task", "dragon");
        source.tick(task);
        assertTrue(task.isFailed());
        assertEquals(FailReason.NOT_POSSIBLE, task.failure().reason());
        assertEquals(List.of(), log);
        source.tick(task);
        assertEquals(List.of(), log, "stays failed until it is stopped");
    }

    @Test
    void failsIfGettingItFails() {
        Node broken = new Node("getBucket", () -> {
            throw new IllegalStateException("boom");
        });
        getters.put("bucket", broken);
        Node task = new Node("task", "bucket");
        source.tick(task);
        assertEquals(FailReason.ERROR, task.failure().reason());

        // once stopped it tries again
        task.stop();
        getters.put("bucket", new Node("other"));
        log.clear();
        source.tick(task);
        assertFalse(task.isFailed());
        assertEquals(List.of("other.start", "other.tick"), log);
    }

    @Test
    void circleFailsInsteadOfNesting() {
        // planks need a table, a table needs planks
        Node needsPlanksAgain = new Node("placeTable", "planks");
        getters.put("table", needsPlanksAgain);
        getters.put("planks", new Node("craftPlanks", "table"));
        Node task = new Node("task", "planks");
        source.tick(task);
        assertTrue(task.isFailed());
        assertEquals(FailReason.NOT_POSSIBLE, task.failure().reason());
        assertEquals("<placeTable> ", task.failure().origin());
    }

    @Test
    void whatFetchesMayFinishWhatItForces() {
        Node getter = new ForcingNode("getBucket");
        getters.put("bucket", getter);
        Node task = new Node("task", "bucket");
        source.tick(task);
        there.add("bucket");
        log.clear();
        source.tick(task);
        assertEquals(List.of("getBucket.tick"), log);
        ((ForcingNode) getter).force = false;
        source.tick(task);
        assertTrue(log.contains("task.start"));
    }

    @Test
    void exceptionInRequirementsIsAFailure() {
        Node task = new Node("task") {
            @Override
            protected void requirements(Requirements requirements) {
                throw new IllegalStateException("boom");
            }
        };
        source.tick(task);
        assertEquals(FailReason.ERROR, task.failure().reason());
        Task.setRethrowExceptions(true);
        task.stop();
        assertThrows(IllegalStateException.class, () -> source.tick(task));
    }

    @Test
    void reportedOncePerRequirementAndStart() {
        List<String> events = new ArrayList<>();
        TaskSystemListener.set(new TaskSystemListener() {
            @Override
            public void taskStarted(Task task, TaskSource s) {
                events.add("start " + task);
            }

            @Override
            public void requirementMissing(Task task, Requirement requirement) {
                events.add("needs " + requirement.describe());
            }
        });
        getters.put("bucket", new Node("getBucket"));
        Node task = new Node("task", "bucket");
        source.tick(task);
        source.tick(task);
        there.add("bucket");
        source.tick(task);
        assertEquals(List.of("start <task> ", "needs bucket", "start <getBucket> "), events.subList(0, 3));
        assertEquals(3, events.size(), "no second start of the task: " + events);
    }

    @Test
    void theOneAboveGetsIt() {
        getters.put("bucket", new Node("getBucket"));
        Node task = new Node("task", "bucket");
        Collector list = new Collector("list", task, true);
        source.tick(list);
        source.tick(list);
        assertEquals(List.of("list.start", "list.tick", "list: bucket", "list.tick", "list: bucket"), log);
        there.add("bucket");
        log.clear();
        source.tick(list);
        assertEquals(List.of("list.tick", "task.start", "task.tick"), log);
    }

    @Test
    void ifItDoesNotWantItIsFetchedBelow() {
        getters.put("bucket", new Node("getBucket"));
        Node task = new Node("task", "bucket");
        Collector list = new Collector("list", task, false);
        source.tick(list);
        assertEquals(List.of("list.start", "list.tick", "list: bucket", "getBucket.start", "getBucket.tick"), log);
    }

    @Test
    void onlyTheNearestIsAsked() {
        Node task = new Node("task", "bucket");
        Collector inner = new Collector("inner", task, true);
        Collector outer = new Collector("outer", inner, true);
        source.tick(outer);
        assertTrue(log.contains("inner: bucket"));
        assertFalse(log.contains("outer: bucket"));
    }

    @Test
    void lostWhileRunningItAsksTheOneAbove() {
        there.add("pickaxe");
        Node child = new Node("child");
        Node task = new Node("task", () -> child, "pickaxe");
        Collector list = new Collector("list", task, true);
        source.tick(list);
        there.clear();
        log.clear();
        source.tick(list);
        assertEquals(List.of("list.tick", "task.stop", "child.stop", "list: pickaxe"), log);
    }

    @Test
    void theProviderIsAskedOnce() {
        int[] times = {0};
        RequirementProvider.set(requirement -> {
            times[0]++;
            return new Node("get");
        });
        Node task = new Node("task", "bucket");
        for (int i = 0; i < 5; i++) source.tick(task);
        assertEquals(1, times[0]);
    }

    private class Collector extends Node implements adris.altoclef.tasksystem.requirements.RequirementCollector {
        final boolean takes;

        Collector(String name, Task child, boolean takes) {
            super(name, () -> child);
            this.takes = takes;
        }

        @Override
        public boolean collect(Task asking, Requirement requirement) {
            log.add(name + ": " + requirement.describe());
            return takes;
        }
    }

    private record Thing(String name, Set<String> there) implements Requirement {
        @Override
        public boolean isMet() {
            return there.contains(name);
        }

        @Override
        public String describe() {
            return name;
        }
    }

    private class Node extends Task {
        final String name;
        final Supplier<Task> child;
        final String[] needs;

        Node(String name, String... needs) {
            this(name, () -> null, needs);
        }

        Node(String name, Supplier<Task> child, String... needs) {
            this.name = name;
            this.child = child;
            this.needs = needs;
        }

        @Override
        protected void requirements(Requirements requirements) {
            for (String need : needs) requirements.add(new Thing(need, there));
        }

        @Override
        protected void onStart() {
            log.add(name + ".start");
        }

        @Override
        protected Task onTick() {
            log.add(name + ".tick");
            return child.get();
        }

        @Override
        protected void onStop(Task interruptTask) {
            log.add(name + ".stop");
        }

        @Override
        protected boolean isEqual(Task other) {
            return other instanceof Node n && n.name.equals(name);
        }

        @Override
        protected String toDebugString() {
            return name;
        }
    }

    private class ForcingNode extends Node implements ITaskCanForce {
        boolean force = true;

        ForcingNode(String name) {
            super(name);
        }

        @Override
        public boolean shouldForce(Task interruptingCandidate) {
            return force;
        }
    }

    private static class TestSource extends TaskSource {
        TestSource(TaskRunner runner) {
            super(runner);
        }

        void tick(Task root) {
            getTasks().clear();
            root.tick(this);
        }

        @Override
        protected void onStop() {
        }

        @Override
        public void onInterrupt(TaskSource other) {
        }

        @Override
        protected void onTick() {
        }

        @Override
        public adris.altoclef.tasksystem.scheduler.Proposal propose() {
            return adris.altoclef.tasksystem.scheduler.Proposal.NONE;
        }

        @Override
        public boolean isActive() {
            return true;
        }

        @Override
        public String getName() {
            return "test";
        }
    }
}
