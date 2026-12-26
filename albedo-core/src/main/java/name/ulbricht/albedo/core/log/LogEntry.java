package name.ulbricht.albedo.core.log;

import java.time.Instant;
import java.util.Objects;

/// An entry of the log.
///
/// @param time when it was written
/// @param level how serious it is
/// @param source what it is about, such as a plugin or a class
/// @param message what happened, in one line
/// @param details more about it, usually a stack trace; empty if there is no more
public record LogEntry(Instant time, Level level, String source, String message, String details) {

    /// Checks the values.
    ///
    /// @param time when it was written
    /// @param level how serious it is
    /// @param source what it is about
    /// @param message what happened
    /// @param details more about it, empty if there is no more
    public LogEntry {
        Objects.requireNonNull(time);
        Objects.requireNonNull(level);
        Objects.requireNonNull(source);
        Objects.requireNonNull(message);
        Objects.requireNonNull(details);
    }

    /// How serious an entry is.
    public enum Level {

        /// Something failed.
        ERROR,

        /// Something is missing or not as expected, but Albedo goes on without a loss.
        WARNING,

        /// Something happened as expected.
        INFO
    }
}
