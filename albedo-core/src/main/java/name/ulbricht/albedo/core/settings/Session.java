package name.ulbricht.albedo.core.settings;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/// What was open when Albedo was closed, to open it again on the next start.
///
/// @param folder the opened folder, empty if none was open
/// @param files the open files in the order of their tabs; new files that were never saved are not kept
/// @param selected the file whose tab was selected, empty if none was
/// @param languages the languages the user chose for open files, by identifier; an empty identifier stands for
///     plain text
public record Session(Optional<Path> folder, List<Path> files, Optional<Path> selected,
        Map<Path, String> languages) {

    /// No folder and no files.
    public static final Session EMPTY = new Session(Optional.empty(), List.of(), Optional.empty());

    /// Creates a session.
    ///
    /// @param folder the opened folder, empty if none was open
    /// @param files the open files in the order of their tabs
    /// @param selected the file whose tab was selected, empty if none was
    /// @param languages the languages the user chose for open files, by identifier
    /// @throws IllegalArgumentException if there is a language for a file that is not open
    public Session {
        files = List.copyOf(files);
        languages = Map.copyOf(languages);
        if (!files.containsAll(languages.keySet())) {
            throw new IllegalArgumentException("Languages of files that are not open: " + languages.keySet());
        }
    }

    /// Creates a session without languages chosen by the user.
    ///
    /// @param folder the opened folder, empty if none was open
    /// @param files the open files in the order of their tabs
    /// @param selected the file whose tab was selected, empty if none was
    public Session(final Optional<Path> folder, final List<Path> files, final Optional<Path> selected) {
        this(folder, files, selected, Map.of());
    }
}
