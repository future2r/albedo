package name.ulbricht.albedo.core.validation;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.FileTime;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

import name.ulbricht.albedo.core.io.BinaryFileException;
import name.ulbricht.albedo.core.task.Blocking;

/// The texts of files on the disk, kept until a file changes or its folder is forgotten, so that validators that
/// compare files do not read them again whenever the user stops typing. It reads files, so it runs in the background;
/// it is thread-safe.
public final class DiskTexts {

    /// Reads the text of a file.
    @FunctionalInterface
    public interface Source {

        /// Reads a file.
        ///
        /// @param file the file
        /// @return the text, lines separated by `\n`
        /// @throws IOException if the file cannot be read or is not text
        String read(Path file) throws IOException;
    }

    private final Source source;
    private final Map<Path, Kept> cache = new ConcurrentHashMap<>();

    /// Creates an empty cache.
    ///
    /// @param source how a file is read
    public DiskTexts(final Source source) {
        this.source = source;
    }

    /// Returns the text of a file, read again only if its time of change or its size differs from the last time.
    ///
    /// @param file the file
    /// @return the text, lines separated by `\n`; empty if the file does not exist, cannot be read or is not text
    public Optional<String> text(final Path file) {
        Blocking.check("Reading " + file);
        final var key = file.toAbsolutePath().normalize();
        final BasicFileAttributes attributes;
        try {
            attributes = Files.readAttributes(key, BasicFileAttributes.class);
        } catch (IOException _) {
            this.cache.remove(key);
            return Optional.empty();
        }
        if (!attributes.isRegularFile()) {
            return Optional.empty();
        }
        final var kept = this.cache.get(key);
        if (kept != null && kept.time().equals(attributes.lastModifiedTime()) && kept.size() == attributes.size()) {
            return kept.text();
        }
        Optional<String> text;
        try {
            text = Optional.of(this.source.read(key));
        } catch (BinaryFileException _) {
            text = Optional.empty();
        } catch (IOException _) {
            // not kept: another program may hold the file only for a moment
            return Optional.empty();
        }
        this.cache.put(key, new Kept(attributes.lastModifiedTime(), attributes.size(), text));
        return text;
    }

    /// Forgets the texts of the files in a folder: they are read again the next time. Called when the folder changed on
    /// the disk, since a change that keeps the time and the size of a file is not noticed otherwise, and when no
    /// document in the folder is open any more.
    ///
    /// @param folder the folder
    public void forget(final Path folder) {
        final var target = folder.toAbsolutePath().normalize();
        this.cache.keySet().removeIf(file -> target.equals(file.getParent()));
    }

    private record Kept(FileTime time, long size, Optional<String> text) {
    }
}
