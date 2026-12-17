package name.ulbricht.albedo.core.settings;

import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Optional;
import java.util.prefs.Preferences;

import name.ulbricht.albedo.core.task.Blocking;

/// The directories the file dialogs showed last, one for each kind of dialog.
///
/// A directory is offered only while it still exists.
public final class LastDirectories {

    /// The kinds of file dialogs.
    public enum Kind {

        /// The dialog that chooses a folder to open.
        FOLDER,

        /// The dialogs that open and save files.
        FILE
    }

    private final Preferences node;

    LastDirectories(final Preferences node) {
        this.node = node;
    }

    /// Returns the directory a dialog showed last. It looks for the directory on the disk, so it is called in the
    /// background.
    ///
    /// @param kind the kind of dialog
    /// @return the directory, or empty if none is known or it no longer exists
    public Optional<Path> get(final Kind kind) {
        Blocking.check("Looking for the last directory");
        final var value = this.node.get(key(kind), null);
        if (value == null) {
            return Optional.empty();
        }
        try {
            return Optional.of(Path.of(value)).filter(Files::isDirectory);
        } catch (InvalidPathException _) {
            return Optional.empty();
        }
    }

    /// Remembers the directory of a file or folder that was chosen in a dialog.
    ///
    /// @param kind the kind of dialog
    /// @param directory the directory
    public void remember(final Kind kind, final Path directory) {
        SettingsStore.put(this.node, key(kind), Optional.of(directory.toAbsolutePath()));
    }

    private static String key(final Kind kind) {
        return kind.name().toLowerCase(Locale.ROOT);
    }
}
