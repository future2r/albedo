package name.ulbricht.albedo.core.task;

import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.BooleanSupplier;

/// Runs work in the background, each piece on its own virtual thread.
///
/// The user interface hands slow work (reading and writing files) to this service and continues with the
/// result on its own thread. Work that may take long runs as a [Task] that the user sees, with its progress, and
/// may cancel; quick work runs unseen with [#submit(Callable)].
public final class TaskService implements AutoCloseable {

    private static final ScopedValue<Task<?>> CURRENT = ScopedValue.newInstance();
    // tells whether the work that runs the calling code should stop
    private static final ScopedValue<BooleanSupplier> STOPPED = ScopedValue.newInstance();

    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();
    private final List<Task<?>> running = new CopyOnWriteArrayList<>();
    private final List<Runnable> listeners = new CopyOnWriteArrayList<>();
    private volatile boolean closed;

    /// Creates the service.
    public TaskService() {
    }

    /// Runs work in the background, unseen by the user.
    ///
    /// @param <T> the type of the result
    /// @param work the work; [#checkCancelled()] stops it once the service is closed
    /// @return the result, or the exception or error the work threw; after [#close()] a
    ///     [RejectedExecutionException]
    public <T> CompletableFuture<T> submit(final Callable<T> work) {
        return submit(work, () -> false);
    }

    /// Runs work in the background, unseen by the user, whose result may no longer be needed before it is done.
    ///
    /// @param <T> the type of the result
    /// @param work the work; [#checkCancelled()] stops it once it is outdated or the service is closed
    /// @param outdated tells whether the result is no longer needed; called on the thread of the work
    /// @return the result, or the exception or error the work threw; after [#close()] a
    ///     [RejectedExecutionException]
    public <T> CompletableFuture<T> submit(final Callable<T> work, final BooleanSupplier outdated) {
        final var result = new CompletableFuture<T>();
        try {
            this.executor.execute(() -> {
                try {
                    result.complete(ScopedValue.where(STOPPED, () -> this.closed || outdated.getAsBoolean())
                            .call(work::call));
                } catch (final Throwable e) {
                    // errors too, such as a stack overflow: whoever waits for the result must not wait forever
                    result.completeExceptionally(e);
                }
            });
        } catch (final RejectedExecutionException e) {
            result.completeExceptionally(e);
        }
        return result;
    }

    /// Runs work in the background as a task the user sees until it is done.
    ///
    /// Work that returned counts even if the task was cancelled meanwhile: it may already have written a file.
    ///
    /// @param <T> the type of the result
    /// @param title what the work does, for the user
    /// @param work the work; it may report its progress and check for cancellation with the static methods
    /// @return the task; after [#close()] its result fails with a [RejectedExecutionException]
    public <T> Task<T> run(final String title, final Callable<T> work) {
        final var task = new Task<T>(title);
        this.running.add(task);
        changed();
        try {
            this.executor.execute(() -> execute(task, work));
        } catch (final RejectedExecutionException e) {
            ended(task);
            task.result().completeExceptionally(e);
        }
        return task;
    }

    /// Returns the tasks that are running.
    ///
    /// @return the tasks in the order they started
    public List<Task<?>> running() {
        return List.copyOf(this.running);
    }

    /// Adds a listener that is called when a task starts or ends, on the thread of the task or of its caller. One that
    /// fails is reported to the handler of uncaught exceptions; the task and the other listeners go on.
    ///
    /// @param listener the listener
    public void addListener(final Runnable listener) {
        this.listeners.add(listener);
    }

    /// Reports the progress of the task that runs the calling code; without one, nothing happens.
    ///
    /// @param done how much is done, for example bytes
    /// @param total how much there is in all; 0 or less while it is not known
    public static void progress(final long done, final long total) {
        if (CURRENT.isBound()) {
            CURRENT.get().progress(total > 0 ? Math.clamp((double) done / total, 0, 1) : -1);
        }
    }

    /// Stops the calling code if its task was cancelled, or if it was submitted and is outdated or its service was
    /// closed; code that no service runs goes on.
    ///
    /// @throws CancellationException if the work should stop
    public static void checkCancelled() {
        if (STOPPED.isBound() && STOPPED.get().getAsBoolean()) {
            throw new CancellationException();
        }
    }

    /// Stops taking work, cancels the running tasks and waits until all work has ended. Submitted work is not
    /// interrupted: it stops where it checks for cancellation.
    @Override
    public void close() {
        this.closed = true;
        this.executor.shutdown();
        this.running.forEach(Task::cancel);
        this.executor.close();
    }

    private <T> void execute(final Task<T> task, final Callable<T> work) {
        task.thread(Thread.currentThread());
        T value = null;
        Throwable error = null;
        try {
            value = ScopedValue.where(CURRENT, task).where(STOPPED, task::isCancelled).call(() -> {
                checkCancelled();
                return work.call();
            });
        } catch (final InterruptedException e) {
            error = task.isCancelled() ? new CancellationException() : e;
        } catch (final Throwable e) {
            // errors too, such as a stack overflow: whoever waits for the result must not wait forever
            error = task.isCancelled() && !(e instanceof CancellationException) ? cancelled(e) : e;
        } finally {
            task.thread(null);
            ended(task);
        }
        if (error == null) {
            task.result().complete(value);
        } else {
            task.result().completeExceptionally(error);
        }
    }

    /// Removes a task that ended from the running ones before its result is completed, so whoever waits for the
    /// result no longer finds it running.
    private void ended(final Task<?> task) {
        this.running.remove(task);
        changed();
    }

    private void changed() {
        for (final var listener : this.listeners) {
            try {
                listener.run();
            } catch (final Throwable e) {
                // errors too: whoever waits for the result of the task must not wait forever
                final var thread = Thread.currentThread();
                thread.getUncaughtExceptionHandler().uncaughtException(thread, e);
            }
        }
    }

    private static CancellationException cancelled(final Throwable cause) {
        final var e = new CancellationException();
        e.initCause(cause);
        return e;
    }
}
