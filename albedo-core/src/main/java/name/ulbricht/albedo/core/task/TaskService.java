package name.ulbricht.albedo.core.task;

import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/// Runs work in the background, each piece on its own virtual thread.
///
/// The user interface hands slow work (reading and writing files) to this service and continues with the
/// result on its own thread.
public final class TaskService implements AutoCloseable {

    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();

    /// Creates the service.
    public TaskService() {
    }

    /// Runs work in the background.
    ///
    /// @param <T> the type of the result
    /// @param work the work
    /// @return the result, or the exception the work threw
    public <T> CompletableFuture<T> submit(final Callable<T> work) {
        final var result = new CompletableFuture<T>();
        this.executor.execute(() -> {
            try {
                result.complete(work.call());
            } catch (final Exception e) {
                result.completeExceptionally(e);
            }
        });
        return result;
    }

    /// Stops taking work and waits until the running work is done.
    @Override
    public void close() {
        this.executor.close();
    }
}
