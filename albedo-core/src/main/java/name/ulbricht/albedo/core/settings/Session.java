package name.ulbricht.albedo.core.settings;

import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

/// What was open when Albedo was closed, to open it again on the next start.
///
/// @param folder the opened folder, empty if none was open
/// @param files the open files in the order of their tabs; new files that were never saved are not kept
/// @param selected the file whose tab was selected, empty if none was
public record Session(Optional<Path> folder, List<Path> files, Optional<Path> selected) {

    /// No folder and no files.
    public static final Session EMPTY = new Session(Optional.empty(), List.of(), Optional.empty());

    /// Creates a session.
    ///
    /// @param folder the opened folder, empty if none was open
    /// @param files the open files in the order of their tabs
    /// @param selected the file whose tab was selected, empty if none was
    public Session {
        files = List.copyOf(files);
    }
}
