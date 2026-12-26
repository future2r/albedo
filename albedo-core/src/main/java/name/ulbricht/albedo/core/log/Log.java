package name.ulbricht.albedo.core.log;

import java.io.PrintStream;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Supplier;

import name.ulbricht.albedo.core.log.LogEntry.Level;

/// Keeps the newest entries in memory; errors and warnings also go to the standard error stream. It may be used on any
/// thread.
public final class Log {

    /// How many entries are kept; older ones are dropped.
    public static final int MAX = 500;

    // asked for each time, since it may be replaced
    private static final Log APPLICATION = new Log(() -> System.err);

    private final Deque<LogEntry> entries = new ArrayDeque<>();
    private final List<Runnable> listeners = new CopyOnWriteArrayList<>();
    private final Supplier<PrintStream> console;

    /// Creates an empty log.
    ///
    /// @param console where errors and warnings are printed, too
    public Log(final Supplier<PrintStream> console) {
        this.console = console;
    }

    /// Returns the log of the application.
    ///
    /// @return the log
    public static Log application() {
        return APPLICATION;
    }

    /// Adds an error.
    ///
    /// @param source what it is about
    /// @param message what failed
    /// @param cause why it failed; its stack trace becomes the details
    public void error(final String source, final String message, final Throwable cause) {
        add(Level.ERROR, source, message + ": " + cause, trace(cause));
    }

    /// Adds an error without an exception.
    ///
    /// @param source what it is about
    /// @param message what failed
    public void error(final String source, final String message) {
        add(Level.ERROR, source, message, "");
    }

    /// Adds a warning.
    ///
    /// @param source what it is about
    /// @param message what is missing
    /// @param cause why; its stack trace becomes the details
    public void warning(final String source, final String message, final Throwable cause) {
        add(Level.WARNING, source, message + ": " + cause, trace(cause));
    }

    /// Adds an information.
    ///
    /// @param source what it is about
    /// @param message what happened
    public void info(final String source, final String message) {
        add(Level.INFO, source, message, "");
    }

    /// Returns the entries that are kept.
    ///
    /// @return the entries, the oldest first
    public List<LogEntry> entries() {
        synchronized (this.entries) {
            return List.copyOf(this.entries);
        }
    }

    /// Removes every entry.
    public void clear() {
        synchronized (this.entries) {
            this.entries.clear();
        }
        this.listeners.forEach(Runnable::run);
    }

    /// Adds a listener that is told about every change, on the thread that made it.
    ///
    /// @param listener the listener
    public void onChange(final Runnable listener) {
        this.listeners.add(listener);
    }

    private void add(final Level level, final String source, final String text, final String details) {
        // the message of an exception may have several lines; the stack trace keeps them
        final var message = text.strip().replaceAll("\\s*\\R\\s*", " ");
        synchronized (this.entries) {
            if (this.entries.size() == MAX) {
                this.entries.removeFirst();
            }
            this.entries.addLast(new LogEntry(Instant.now(), level, source, message, details));
        }
        if (level != Level.INFO) {
            this.console.get().println("Albedo: " + source + ": " + message);
        }
        this.listeners.forEach(Runnable::run);
    }

    private static String trace(final Throwable cause) {
        final var writer = new StringWriter();
        cause.printStackTrace(new PrintWriter(writer, true));
        // the same on every system
        return writer.toString().replace("\r\n", "\n");
    }
}
