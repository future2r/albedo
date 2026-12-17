package name.ulbricht.albedo.spi;

import java.util.List;
import java.util.Optional;

/// What a [Validator] may know about the surroundings of a text: the name of its file and the other files in the same
/// folder, so it can compare files that belong together. Nothing outside that folder can be reached.
///
/// The methods may be slow, since they may read the disk; they are called only while the validator runs in the
/// background. The application checks the text again when a file in the folder changes, on the disk or in an open
/// editor.
public interface ValidationContext {

    /// A context without a file, for a text that was never saved: it has no name and no siblings.
    ValidationContext NONE = new ValidationContext() {

        @Override
        public Optional<String> fileName() {
            return Optional.empty();
        }

        @Override
        public List<String> siblings() {
            return List.of();
        }

        @Override
        public Optional<String> read(final String name) {
            return Optional.empty();
        }
    };

    /// Returns the name of the file of the text.
    ///
    /// @return the file name without folder; empty for a text that was never saved
    Optional<String> fileName();

    /// Returns the other files in the folder of the text.
    ///
    /// @return the names of the other regular files in the folder, sorted; empty if the text has no file or the folder
    ///     cannot be read
    List<String> siblings();

    /// Returns the folders in the folder of the text.
    ///
    /// @return the names of the folders, sorted; empty if the text has no file, the folder cannot be read or the
    ///     context does not know them
    default List<String> folders() {
        return List.of();
    }

    /// Reads the text of another file in the folder. If the file is open in an editor, its text there counts, with
    /// changes that are not saved yet; otherwise the file is read with the charset Albedo finds for it.
    ///
    /// @param name the name of a file in the folder, as [#siblings()] returns it
    /// @return the text, lines separated by `\n`; empty if there is no such file, or it cannot be read or is not text
    Optional<String> read(String name);
}
