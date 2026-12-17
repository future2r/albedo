package name.ulbricht.albedo.core.task;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;

final class TaskServiceTest {

    @Test
    void workRunsOnAVirtualThread() throws Exception {
        try (var tasks = new TaskService()) {
            assertEquals(Boolean.TRUE, tasks.submit(() -> Thread.currentThread().isVirtual()).get(5, TimeUnit.SECONDS));
        }
    }

    @Test
    void exceptionsReachTheResult() {
        try (var tasks = new TaskService()) {
            final var result = tasks.submit(() -> {
                throw new IOException("broken");
            });
            final var e = assertThrows(ExecutionException.class, () -> result.get(5, TimeUnit.SECONDS));
            assertInstanceOf(IOException.class, e.getCause());
        }
    }

    @Test
    void errorsReachTheResultToo() {
        try (var tasks = new TaskService()) {
            final var submitted = tasks.submit(() -> {
                throw new StackOverflowError();
            });
            final var e = assertThrows(ExecutionException.class, () -> submitted.get(5, TimeUnit.SECONDS));
            assertInstanceOf(StackOverflowError.class, e.getCause());
            final var task = tasks.run("Overflowing", () -> {
                throw new StackOverflowError();
            });
            final var f = assertThrows(ExecutionException.class, () -> task.result().get(5, TimeUnit.SECONDS));
            assertInstanceOf(StackOverflowError.class, f.getCause());
            assertTrue(tasks.running().isEmpty(), "a task that failed is no longer listed");
        }
    }

    @Test
    void aTaskReportsItsProgressAndIsListedWhileItRuns() throws Exception {
        try (var tasks = new TaskService()) {
            final var changes = new AtomicInteger();
            tasks.addListener(changes::incrementAndGet);
            final var halfway = new CountDownLatch(1);
            final var finish = new CountDownLatch(1);
            final var task = tasks.run("Counting", () -> {
                TaskService.progress(50, 100);
                halfway.countDown();
                finish.await();
                return "done";
            });
            halfway.await(5, TimeUnit.SECONDS);
            assertEquals(List.of(task), tasks.running());
            assertEquals(0.5, task.progress());
            assertEquals("Counting", task.title());
            finish.countDown();
            assertEquals("done", task.result().get(5, TimeUnit.SECONDS));
            assertTrue(tasks.running().isEmpty(), "a finished task is no longer listed");
            assertEquals(2, changes.get(), "start and end");
        }
    }

    @Test
    void aFailingListenerLeavesNoResultOpen() throws Exception {
        try (var tasks = new TaskService()) {
            final var changes = new AtomicInteger();
            tasks.addListener(() -> {
                throw new IllegalStateException("broken listener (expected by the test)");
            });
            tasks.addListener(changes::incrementAndGet);
            final var task = tasks.run("Counting", () -> "done");
            assertEquals("done", task.result().get(5, TimeUnit.SECONDS));
            assertTrue(tasks.running().isEmpty());
            assertEquals(2, changes.get(), "the other listener hears of start and end");
        }
    }

    @Test
    void aCancelledTaskStopsEvenWhileItWaits() throws Exception {
        try (var tasks = new TaskService()) {
            final var started = new CountDownLatch(1);
            final var task = tasks.run("Waiting", () -> {
                started.countDown();
                new CountDownLatch(1).await();
                return "never";
            });
            started.await(5, TimeUnit.SECONDS);
            task.cancel();
            assertThrows(CancellationException.class, () -> task.result().get(5, TimeUnit.SECONDS));
            assertTrue(task.isCancelled());
        }
    }

    @Test
    void workChecksForCancellation() throws Exception {
        try (var tasks = new TaskService()) {
            final var cancelled = new CountDownLatch(1);
            final var task = tasks.run("Looping", () -> {
                cancelled.await();
                Thread.interrupted();
                TaskService.checkCancelled();
                return "not stopped";
            });
            task.cancel();
            cancelled.countDown();
            assertThrows(CancellationException.class, () -> task.result().get(5, TimeUnit.SECONDS));
        }
    }

    @Test
    void workThatReturnedCountsEvenIfTheTaskWasCancelledMeanwhile() throws Exception {
        try (var tasks = new TaskService()) {
            final var started = new CountDownLatch(1);
            final var cancelled = new AtomicBoolean();
            final var task = tasks.run("Writing", () -> {
                started.countDown();
                // like a file that is moved into place: the work does not notice the cancel
                while (!cancelled.get()) {
                    Thread.onSpinWait();
                }
                return "written";
            });
            started.await(5, TimeUnit.SECONDS);
            task.cancel();
            cancelled.set(true);
            assertEquals("written", task.result().get(5, TimeUnit.SECONDS));
        }
    }

    @Test
    void closingCancelsTheRunningTasksAndRejectsNewWork() throws Exception {
        final var tasks = new TaskService();
        final var started = new CountDownLatch(1);
        final var task = tasks.run("Waiting", () -> {
            started.countDown();
            new CountDownLatch(1).await();
            return null;
        });
        started.await(5, TimeUnit.SECONDS);
        tasks.close();
        assertThrows(CancellationException.class, () -> task.result().get(5, TimeUnit.SECONDS));

        final var late = tasks.run("Late", () -> null);
        final var e = assertThrows(ExecutionException.class, () -> late.result().get(5, TimeUnit.SECONDS));
        assertInstanceOf(RejectedExecutionException.class, e.getCause());
        assertTrue(tasks.running().isEmpty(), "a rejected task is not listed");
        final var unseen = assertThrows(ExecutionException.class,
                () -> tasks.submit(() -> null).get(5, TimeUnit.SECONDS));
        assertInstanceOf(RejectedExecutionException.class, unseen.getCause());
    }

    @Test
    void submittedWorkStopsWhenItIsOutdatedOrTheServiceIsClosed() throws Exception {
        final var tasks = new TaskService();
        final var outdated = new AtomicBoolean();
        final var started = new CountDownLatch(2);
        final Callable<Void> endless = () -> {
            started.countDown();
            while (!Thread.currentThread().isInterrupted()) {
                TaskService.checkCancelled();
                Thread.onSpinWait();
            }
            throw new IllegalStateException("interrupted");
        };
        final var first = tasks.submit(endless, outdated::get);
        final var second = tasks.submit(endless);
        assertTrue(started.await(5, TimeUnit.SECONDS));
        outdated.set(true);
        assertThrows(CancellationException.class, () -> first.get(5, TimeUnit.SECONDS));
        assertFalse(second.isDone());
        tasks.close();
        assertThrows(CancellationException.class, () -> second.get(5, TimeUnit.SECONDS));
    }

    @Test
    void outsideOfATaskProgressAndCancellationDoNothing() {
        TaskService.progress(1, 2);
        TaskService.checkCancelled();
        assertFalse(Thread.currentThread().isInterrupted());
    }

    @Test
    void blockingWorkFailsOnTheForbiddenThread() throws Exception {
        try {
            Blocking.forbid(Thread.currentThread());
            assertThrows(IllegalStateException.class, () -> Blocking.check("Reading"));
            try (var tasks = new TaskService()) {
                tasks.submit(() -> {
                    Blocking.check("Reading");
                    return null;
                }).get(5, TimeUnit.SECONDS);
            }
        } finally {
            Blocking.forbid(null);
        }
    }
}
