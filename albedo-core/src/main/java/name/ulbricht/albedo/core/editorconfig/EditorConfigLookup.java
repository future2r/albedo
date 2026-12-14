package name.ulbricht.albedo.core.editorconfig;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import name.ulbricht.albedo.core.task.Blocking;

/// Finds the EditorConfig properties of files.
///
/// The files named `.editorconfig` in the folder of a file and in every folder above it are read, up to one with
/// `root = true`. They apply from the one farthest away to the nearest one, and in each file from top to bottom:
/// a later section overrides an earlier one, and the value `unset` removes a property. An EditorConfig file that
/// cannot be read is left out. Parsed files are kept until they change on the disk. The lookup reads files, so it
/// runs in the background; it is thread-safe.
public final class EditorConfigLookup {

    /// The name of an EditorConfig file.
    public static final String FILE_NAME = ".editorconfig";

    private final Map<Path, Parsed> cache = new ConcurrentHashMap<>();

    /// Creates a lookup with an empty cache.
    public EditorConfigLookup() {
    }

    /// Finds the properties that apply to a file; the file itself need not exist.
    ///
    /// @param file the file
    /// @return the properties; [EditorConfig#NONE] if no EditorConfig file applies
    public EditorConfig lookup(final Path file) {
        Blocking.check("Reading EditorConfig files for " + file);
        final var target = file.toAbsolutePath().normalize();
        final var files = new ArrayDeque<Located>();
        for (var directory = target.getParent(); directory != null; directory = directory.getParent()) {
            final var config = directory.resolve(FILE_NAME);
            final var parsed = read(config);
            if (parsed != null) {
                files.addFirst(new Located(config, directory, parsed));
                if (parsed.root()) {
                    break;
                }
            }
        }
        final var values = new LinkedHashMap<String, String>();
        final var sources = new ArrayList<Path>();
        for (final var located : files) {
            final var path = relative(located.directory(), target);
            var used = false;
            for (final var section : located.parsed().sections()) {
                if (!section.matches(path)) {
                    continue;
                }
                for (final var pair : section.pairs().entrySet()) {
                    used = true;
                    // a key set again moves to the end, so the order shows what was set last
                    values.remove(pair.getKey());
                    if (!pair.getValue().toLowerCase(Locale.ROOT).equals("unset")) {
                        values.put(pair.getKey(), pair.getValue());
                    }
                }
            }
            if (used) {
                sources.add(located.config());
            }
        }
        return values.isEmpty() && sources.isEmpty() ? EditorConfig.NONE : new EditorConfig(values, sources);
    }

    /// Reads and parses an EditorConfig file, or takes it from the cache if it did not change.
    ///
    /// @return the file, or `null` if there is none or it cannot be read
    private EditorConfigFile read(final Path config) {
        try {
            if (!Files.isRegularFile(config)) {
                this.cache.remove(config);
                return null;
            }
            final var time = Files.getLastModifiedTime(config);
            final var cached = this.cache.get(config);
            if (cached != null && cached.time().equals(time)) {
                return cached.file();
            }
            final var parsed = EditorConfigFile.parse(
                    // bytes that are not UTF-8 become replacement characters: the file and its root flag still count
                    new String(Files.readAllBytes(config), StandardCharsets.UTF_8));
            this.cache.put(config, new Parsed(time, parsed));
            return parsed;
        } catch (IOException _) {
            return null;
        }
    }

    private static String relative(final Path directory, final Path file) {
        final var relative = directory.relativize(file).toString();
        return relative.replace(file.getFileSystem().getSeparator(), "/");
    }

    private record Parsed(FileTime time, EditorConfigFile file) {
    }

    private record Located(Path config, Path directory, EditorConfigFile parsed) {
    }
}
