package name.ulbricht.albedo.core.settings;

import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.UnaryOperator;
import java.util.prefs.BackingStoreException;
import java.util.prefs.Preferences;

/// The files or folders that were used last, the most recent first.
///
/// The list keeps at most [#LIMIT] paths, each one once, and leaves out paths too long for the preferences; whether
/// they still exist is not checked. Every change is written to the preferences node at once.
public final class RecentPaths {

    /// How many paths the list keeps.
    public static final int LIMIT = 10;

    private final Preferences node;

    RecentPaths(final Preferences node) {
        this.node = node;
    }

    /// Returns the paths, the most recent first; stored values that are no longer valid paths are left out.
    ///
    /// @return the absolute paths
    public List<Path> paths() {
        final var paths = new ArrayList<Path>();
        for (var i = 0; i < LIMIT; i++) {
            final var value = this.node.get(String.valueOf(i), null);
            if (value == null) {
                break;
            }
            try {
                final var path = normalize(Path.of(value));
                if (!paths.contains(path)) {
                    paths.add(path);
                }
            } catch (InvalidPathException _) {
                // left out
            }
        }
        return List.copyOf(paths);
    }

    /// Puts a path at the top of the list; if it was in the list, it moves there.
    ///
    /// @param path the file or folder that was used
    public void add(final Path path) {
        final var target = normalize(path);
        final var paths = new ArrayList<>(paths());
        paths.remove(target);
        paths.addFirst(target);
        write(paths);
    }

    /// Follows a file or folder that was renamed or moved: every path in it points to the new place.
    ///
    /// @param from the file or folder before
    /// @param to the file or folder now
    public void moved(final Path from, final Path to) {
        final var source = normalize(from);
        final var target = normalize(to);
        rewrite(path -> path.startsWith(source) ? target.resolve(source.relativize(path)) : path);
    }

    /// Removes a deleted file or folder and every path in it.
    ///
    /// @param path the file or folder that was deleted
    public void removed(final Path path) {
        final var gone = normalize(path);
        write(paths().stream().filter(entry -> !entry.startsWith(gone)).toList());
    }

    /// Removes exactly one path, but not the paths in it.
    ///
    /// @param path the path
    public void remove(final Path path) {
        final var target = normalize(path);
        write(paths().stream().filter(entry -> !entry.equals(target)).toList());
    }

    /// Removes every path.
    public void clear() {
        write(List.of());
    }

    private void rewrite(final UnaryOperator<Path> change) {
        final var paths = new ArrayList<Path>();
        for (final var path : paths()) {
            final var changed = change.apply(path);
            // a path that now equals one before it is kept only once, at the higher place
            if (!paths.contains(changed)) {
                paths.add(changed);
            }
        }
        write(paths);
    }

    private void write(final List<Path> paths) {
        try {
            this.node.clear();
        } catch (BackingStoreException _) {
            // the keys are overwritten below; an old key behind the last path could remain
        }
        // a path longer than the preferences can keep is left out
        final var values = paths.stream().map(Path::toString)
                .filter(value -> value.length() <= Preferences.MAX_VALUE_LENGTH).limit(LIMIT).toList();
        for (var i = 0; i < values.size(); i++) {
            this.node.put(String.valueOf(i), values.get(i));
        }
    }

    private static Path normalize(final Path path) {
        return path.toAbsolutePath().normalize();
    }
}
