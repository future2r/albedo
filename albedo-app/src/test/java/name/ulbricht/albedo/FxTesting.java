package name.ulbricht.albedo;

import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import javafx.application.Platform;

import name.ulbricht.albedo.core.task.Blocking;

/// Runs test code on the JavaFX thread, without a window.
public final class FxTesting {

    private static final long TIMEOUT = 30;
    private static final long POLL_MILLIS = 20;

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
            } catch (final Throwable e) {
                // a failed assertion, too
                result.completeExceptionally(e);
            }
        });
        return result.get(TIMEOUT, TimeUnit.SECONDS);
    }

    /// Runs code without a result on the JavaFX thread, like [#onFx(Callable)].
    ///
    /// @param code the code
    /// @throws Exception what the code threw, or a timeout
    public static void runOnFx(final Code code) throws Exception {
        onFx(() -> {
            code.run();
            return null;
        });
    }

    /// Code without a result that may fail.
    @FunctionalInterface
    public interface Code {

        /// Runs the code.
        ///
        /// @throws Exception if it fails
        void run() throws Exception;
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

    /// Waits until a condition, checked on the JavaFX thread, holds, for example after work in the background.
    ///
    /// @param message what is awaited, for the failure
    /// @param condition the condition
    /// @throws Exception what the condition threw, or an [AssertionError] after the timeout
    public static void eventually(final String message, final Callable<Boolean> condition) throws Exception {
        final var end = System.nanoTime() + TimeUnit.SECONDS.toNanos(TIMEOUT);
        while (!onFx(condition)) {
            if (System.nanoTime() > end) {
                throw new AssertionError("not reached: " + message);
            }
            Thread.sleep(POLL_MILLIS);
        }
    }

    /// Starts JavaFX, unless it runs already.
    static void start() {
        try {
            // file access on the JavaFX thread fails, so every test proves that it never blocks
            Platform.startup(() -> Blocking.forbid(Thread.currentThread()));
        } catch (IllegalStateException _) {
            // already running
        }
    }
}
