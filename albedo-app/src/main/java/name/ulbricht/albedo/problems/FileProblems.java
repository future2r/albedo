package name.ulbricht.albedo.problems;

import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

import name.ulbricht.albedo.editor.Mark;
import name.ulbricht.albedo.tabs.EditorTab;

/// The problems of one open document.
///
/// @param tab the document
/// @param name its name
/// @param path its file, empty while it was never saved
/// @param marks where its problems start, at least one, ordered by line
public record FileProblems(EditorTab tab, String name, Optional<Path> path, List<Mark> marks) {

    /// Copies the marks.
    ///
    /// @param tab the document
    /// @param name its name
    /// @param path its file, empty while it was never saved
    /// @param marks where its problems start, at least one, ordered by line
    public FileProblems {
        marks = List.copyOf(marks);
    }

    /// Returns the name of the folder of the file, which tells documents with the same name apart.
    ///
    /// @return the name, empty without a file or a folder with a name
    public String folder() {
        return this.path.map(Path::getParent).map(Path::getFileName).map(Path::toString).orElse("");
    }
}
