package adris.altoclef.tasksystem;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Failure signal and stop reasons (docs/task-architecture.md 2.4a, step 1).
 */
class TaskFailureTest {

    private List<String> log;
    private TestSource chain;

    @BeforeEach
    void setUp() {
        log = new ArrayList<>();
        chain = new TestSource(new TaskRunner(null));
        Task.setRethrowExceptions(false);
    }

    @AfterEach
    void tearDown() {
        Task.setRethrowExceptions(false);
    }

    @Test
    void failingChildFailsTheParentByDefaultKeepingTheOrigin() {
        FailingTask child = new FailingTask("child", FailReason.NOT_POSSIBLE);
        Node parent = new Node("parent", () -> child);

        chain.tick(parent);

        assertTrue(child.isFailed());
        assertEquals(StopReason.FAILED, child.stopReason(), "failed child is stopped with reason FAILED");
        assertTrue(parent.isFailed());
        assertEquals(FailReason.NOT_POSSIBLE, parent.failure().reason());
        assertEquals("<child> ", parent.failure().origin());
        assertTrue(parent.failure().detail().startsWith("child failed: "));

        log.clear();
        chain.tick(parent);
        assertEquals(List.of(), log, "a failed task is not ticked any more");
    }

    @Test
    void parentCanHandleTheFailureAndRetry() {
        FailingTask child = new FailingTask("child", FailReason.NO_PROGRESS);
        Node parent = new Node("parent", () -> child) {
            @Override
            protected void onChildFailed(Task failedChild, Failure failure) {
                log.add("handled " + failure.reason());
            }
        };

        chain.tick(parent);
        assertFalse(parent.isFailed());
        assertTrue(log.contains("handled NO_PROGRESS"));

        // Next tick the same child instance is returned again: it restarts with the failure cleared.
        child.failNext = false;
        log.clear();
        chain.tick(parent);
        assertFalse(child.isFailed());
        assertEquals(List.of("parent.tick", "child.start", "child.tick"), log);
    }

    @Test
    void exceptionBecomesFailureError() {
        Node broken = new Node("broken", () -> {
            throw new IllegalStateException("boom");
        });
        Node parent = new Node("parent", () -> broken);

        chain.tick(parent);

        assertTrue(broken.isFailed());
        assertEquals(FailReason.ERROR, broken.failure().reason());
        assertTrue(broken.failure().detail().contains("boom"));
        assertTrue(parent.isFailed());
    }

    @Test
    void exceptionIsRethrownInDebugMode() {
        Task.setRethrowExceptions(true);
        Node broken = new Node("broken", () -> {
            throw new IllegalStateException("boom");
        });
        assertThrows(IllegalStateException.class, () -> chain.tick(broken));
    }

    @Test
    void stopReasons() {
        Node a = new Node("a", () -> null);
        Node b = new Node("b", () -> null);
        Task[] next = {a};
        Node parent = new Node("parent", () -> next[0]);

        chain.tick(parent);
        next[0] = b;
        chain.tick(parent);
        assertEquals(StopReason.REPLACED, a.stopReason());

        next[0] = null;
        chain.tick(parent);
        assertEquals(StopReason.CANCELLED, b.stopReason());

        Node finished = new Node("done", () -> null);
        finished.finished = true;
        next[0] = finished;
        chain.tick(parent);
        next[0] = null;
        chain.tick(parent);
        assertEquals(StopReason.FINISHED, finished.stopReason());

        parent.interrupt(null);
        assertEquals(StopReason.INTERRUPTED, parent.stopReason());
    }

    @Test
    void oldTasksThatNeverFailBehaveAsBefore() {
        Node child = new Node("child", () -> null);
        Node parent = new Node("parent", () -> child);
        chain.tick(parent);
        chain.tick(parent);
        assertFalse(parent.isFailed());
        assertNull(parent.failure());
        assertEquals(List.of("parent.start", "parent.tick", "child.start", "child.tick", "parent.tick", "child.tick"), log);
    }

    private class Node extends Task {
        final String name;
        final Supplier<Task> child;
        boolean finished;

        Node(String name, Supplier<Task> child) {
            this.name = name;
            this.child = child;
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
        }

        @Override
        public boolean isFinished() {
            return finished;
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

    private class FailingTask extends Node {
        final FailReason reason;
        boolean failNext = true;

        FailingTask(String name, FailReason reason) {
            super(name, () -> null);
            this.reason = reason;
        }

        @Override
        protected Task onTick() {
            log.add(name + ".tick");
            if (failNext) fail(reason, "cannot");
            return null;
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
