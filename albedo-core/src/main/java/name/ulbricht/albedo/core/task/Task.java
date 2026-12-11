package name.ulbricht.albedo.core.task;

import java.util.concurrent.CompletableFuture;

/// A piece of work that the user sees while it runs: its title, how far it got, and a way to cancel it.
///
/// The work itself reports its progress with [TaskService#progress(long, long)] and asks
/// [TaskService#checkCancelled()] whether to stop; both find the task through a scoped value. The methods may be
/// called from any thread.
///
/// @param <T> the type of the result
public final class Task<T> {

    private final String title;
    private final CompletableFuture<T> result = new CompletableFuture<>();
    private final long started = System.nanoTime();
    private volatile double progress = -1;
    private volatile boolean cancelled;
    private volatile Thread thread;

    Task(final String title) {
        this.title = title;
    }

    /// Returns what the task does, for the user.
    ///
    /// @return the title
    public String title() {
        return this.title;
    }

    /// Returns how far the task got.
    ///
    /// @return a value from 0 to 1, or a negative value while it is not known
    public double progress() {
        return this.progress;
    }

    /// Returns how long the task has run so far.
    ///
    /// @return the time in milliseconds
    public long runningMillis() {
        return (System.nanoTime() - this.started) / 1_000_000;
    }

    /// Returns the result of the work; a cancelled task fails with a [java.util.concurrent.CancellationException].
    ///
    /// @return the result
    public CompletableFuture<T> result() {
        return this.result;
    }

    /// Asks the task to stop. Its result fails with a [java.util.concurrent.CancellationException] once the work
    /// noticed it; work that is waiting, for example for the disk, is interrupted.
    public void cancel() {
        this.cancelled = true;
        final var running = this.thread;
        if (running != null) {
            running.interrupt();
        }
    }

    /// Tells whether the task was asked to stop.
    ///
    /// @return `true` after [#cancel()]
    public boolean isCancelled() {
        return this.cancelled;
    }

    void progress(final double value) {
        this.progress = value;
    }

    void thread(final Thread running) {
        this.thread = running;
    }
}
