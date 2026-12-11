package name.ulbricht.albedo.tree;

import java.io.IOException;
import java.nio.file.Path;

/// What the system does with files beyond reading and writing them: its trash and its file manager. Every method
/// may take a while and is called in the background.
public interface FileManager {

    /// Tells whether the system has a trash files can be moved to.
    ///
    /// @return `true` if [#moveToTrash(Path)] works
    boolean hasTrash();

    /// Moves a file or folder to the trash, from where the user can restore it.
    ///
    /// @param path the file or folder
    /// @throws IOException if it cannot be moved
    void moveToTrash(Path path) throws IOException;

    /// Shows a file or folder in the file manager of the system, selected if the file manager can do that.
    ///
    /// @param path the file or folder
    /// @throws IOException if the file manager cannot be started
    void show(Path path) throws IOException;

    /// Opens a folder in the file manager of the system, showing what it contains.
    ///
    /// @param folder the folder
    /// @throws IOException if the file manager cannot be started
    void open(Path folder) throws IOException;

    /// Returns the file manager of the system Albedo runs on.
    ///
    /// @return the file manager
    static FileManager system() {
        return new SystemFileManager();
    }
}
