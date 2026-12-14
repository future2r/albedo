package name.ulbricht.albedo.tree;

import java.nio.file.Path;

/// Receives the files and folders that were renamed or deleted in the tree, beside the open documents.
public interface PathChanges {

    /// Nothing follows the changes.
    PathChanges NONE = new PathChanges() {
    };

    /// A file or folder was renamed.
    ///
    /// @param from the file or folder before
    /// @param to the file or folder now
    default void moved(final Path from, final Path to) {
    }

    /// A file or folder was deleted completely.
    ///
    /// @param path the file or folder
    default void deleted(final Path path) {
    }
}
