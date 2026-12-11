package name.ulbricht.albedo.core.task;

/// Guards the thread of the user interface against slow work: file access and other work that may block calls
/// [#check(String)] first and fails on that thread.
///
/// The application names its thread once; tests do the same, so every test that touches the user interface also
/// proves that the thread is never blocked by the disk.
public final class Blocking {

    private static volatile Thread forbidden;

    private Blocking() {
    }

    /// Names the thread on which blocking work is not allowed.
    ///
    /// @param thread the thread of the user interface
    public static void forbid(final Thread thread) {
        forbidden = thread;
    }

    /// Fails if the calling thread is the one on which blocking work is not allowed.
    ///
    /// @param operation what would block, for the message
    /// @throws IllegalStateException on the thread of the user interface
    public static void check(final String operation) {
        if (Thread.currentThread() == forbidden) {
            throw new IllegalStateException(operation + " would block the thread of the user interface");
        }
    }
}
