package name.ulbricht.albedo;

import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import javafx.application.Platform;

/// Runs test code on the JavaFX thread, without a window.
public final class FxTesting {

    private static final long TIMEOUT = 30;

    private FxTesting() {
    }

    /// Starts JavaFX once, then runs code on its thread and waits for the result.
    ///
    /// @param <T> the type of the result
    /// @param code the code
    /// @return the result of the code
    /// @throws Exception what the code threw, or a timeout
    public static <T> T onFx(final Callable<T> code) throws Exception {
        start();
        final var result = new CompletableFuture<T>();
        Platform.runLater(() -> {
            try {
                result.complete(code.call());
            } catch (final Exception e) {
                result.completeExceptionally(e);
            }
        });
        return result.get(TIMEOUT, TimeUnit.SECONDS);
    }

    /// Waits for a future that completes on the JavaFX thread.
    ///
    /// @param <T> the type of the result
    /// @param future the future
    /// @return its result
    /// @throws Exception what the future failed with, or a timeout
    public static <T> T await(final CompletableFuture<T> future) throws Exception {
        return future.get(TIMEOUT, TimeUnit.SECONDS);
    }

    private static void start() {
        try {
            Platform.startup(() -> { });
        } catch (IllegalStateException _) {
            // already running
        }
    }
}
