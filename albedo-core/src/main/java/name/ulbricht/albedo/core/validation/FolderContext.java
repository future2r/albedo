package name.ulbricht.albedo.core.validation;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Predicate;

import name.ulbricht.albedo.core.task.Blocking;
import name.ulbricht.albedo.core.workspace.Folders;
import name.ulbricht.albedo.spi.ValidationContext;

/// The folder of a file, as a validator sees it: the other files there, and their texts, taken from an open editor if
/// there is one and from the disk otherwise.
///
/// It is made on the thread of the user interface with the texts of the open documents at that moment; its methods
/// read the disk, so they are called in the background. It notes whether the validator listed the folder and which
/// files it read, so the application knows which documents to check again when a file in the folder changes.
public final class FolderContext implements ValidationContext {

    private final Path file;
    private final Path folder;
    private final Map<String, List<String>> open;
    private final DiskTexts disk;
    private final AtomicBoolean listed = new AtomicBoolean();
    private final Set<String> read = ConcurrentHashMap.newKeySet();

    /// Creates the context of a file.
    ///
    /// @param file the file of the text that is checked
    /// @param open the lines of the other documents open in the same folder, by their file names; they count instead
    ///     of the files on the disk
    /// @param disk the texts of the files on the disk
    public FolderContext(final Path file, final Map<String, List<String>> open, final DiskTexts disk) {
        this.file = file.toAbsolutePath().normalize();
        this.folder = this.file.getParent();
        this.open = Map.copyOf(open);
        this.disk = disk;
    }

    /// Tells whether the validator asked for the siblings or read one, so its result depends on other files.
    ///
    /// @return `true` if the context was used
    public boolean used() {
        return this.listed.get() || !this.read.isEmpty();
    }

    /// Returns the files the validator read, so its result may change when one of them changes.
    ///
    /// @return the names passed to [#read(String)]
    public Set<String> readNames() {
        return Set.copyOf(this.read);
    }

    @Override
    public Optional<String> fileName() {
        return Optional.of(this.file.getFileName().toString());
    }

    /// Lists the folder; documents that are open there count even if their files are gone.
    @Override
    public List<String> siblings() {
        final var names = children(Files::isRegularFile);
        names.addAll(this.open.keySet());
        names.remove(this.file.getFileName().toString());
        return List.copyOf(names);
    }

    @Override
    public List<String> folders() {
        return List.copyOf(children(Files::isDirectory));
    }

    // the names of what the folder holds on the disk, sorted; none if it cannot be listed
    private Set<String> children(final Predicate<Path> filter) {
        this.listed.set(true);
        Blocking.check("Listing " + this.folder);
        final var names = new TreeSet<String>();
        try {
            Folders.children(this.folder).stream().filter(filter)
                    .map(path -> path.getFileName().toString()).forEach(names::add);
        } catch (IOException _) {
            // a folder that cannot be listed is as good as empty
        }
        return names;
    }

    @Override
    public Optional<String> read(final String name) {
        this.read.add(name);
        final var lines = this.open.get(name);
        if (lines != null) {
            return Optional.of(String.join("\n", lines));
        }
        final Path sibling;
        try {
            sibling = this.folder.resolve(name).normalize();
        } catch (InvalidPathException _) {
            return Optional.empty();
        }
        // only the files of the folder, never the file itself or anything outside
        if (!this.folder.equals(sibling.getParent()) || sibling.equals(this.file)) {
            return Optional.empty();
        }
        return this.disk.text(sibling);
    }
}
