package name.ulbricht.albedo.core.search;

import java.io.IOException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.regex.Pattern;

import name.ulbricht.albedo.core.edit.Search;
import name.ulbricht.albedo.core.edit.Search.Match;
import name.ulbricht.albedo.core.editorconfig.EditorConfigLookup;
import name.ulbricht.albedo.core.io.BinaryFileException;
import name.ulbricht.albedo.core.io.DocumentReader;
import name.ulbricht.albedo.core.task.Blocking;
import name.ulbricht.albedo.core.task.TaskService;
import name.ulbricht.albedo.spi.Language;

/// Finds text in the files of a folder.
///
/// The folder is walked first: hidden files and folders (whose name starts with `.` or that the system hides) and
/// what the [FileFilter] leaves out are skipped, a folder that is left out is not entered. Then the files are
/// searched one after the other, in the order of their paths. Each file is read with the same rules for its charset
/// as when it is opened: its byte order mark, the charset its language finds declared, its EditorConfig files, then
/// UTF-8 and the fallback. Binary files, files larger than [#MAX_FILE_SIZE] and files that cannot be read are skipped
/// and counted. An open document is searched in the text of its editor instead of its file.
///
/// Inside a task the search reports how many files are done and stops when the task is cancelled. It stops after
/// [#MAX_MATCHES] matches.
public final class FileSearch {

    /// The size of the largest file that is searched, in bytes.
    public static final long MAX_FILE_SIZE = 10L << 20;

    /// How many matches a search finds at most.
    public static final int MAX_MATCHES = 10_000;

    private static final Comparator<Path> ORDER =
            Comparator.comparing(path -> path.toString().toLowerCase(Locale.ROOT));

    private final DocumentReader reader;
    private final Function<Path, Optional<Language>> languages;
    private final EditorConfigLookup configs;
    private final long maxFileSize;
    private final int maxMatches;

    /// Creates a search.
    ///
    /// @param reader reads and decodes the files
    /// @param languages finds the language of a file from its name, for a charset it declares
    /// @param configs finds the EditorConfig properties of a file, for its charset
    public FileSearch(final DocumentReader reader, final Function<Path, Optional<Language>> languages,
            final EditorConfigLookup configs) {
        this(reader, languages, configs, MAX_FILE_SIZE, MAX_MATCHES);
    }

    /// Creates a search with other limits, for tests.
    FileSearch(final DocumentReader reader, final Function<Path, Optional<Language>> languages,
            final EditorConfigLookup configs, final long maxFileSize, final int maxMatches) {
        this.reader = Objects.requireNonNull(reader, "reader");
        this.languages = Objects.requireNonNull(languages, "languages");
        this.configs = Objects.requireNonNull(configs, "configs");
        this.maxFileSize = maxFileSize;
        this.maxMatches = maxMatches;
    }

    /// Searches the files of a folder.
    ///
    /// @param root the folder, absolute and normalized
    /// @param pattern what to look for; a match lies within one line
    /// @param filter which files to search
    /// @param open the texts of the open documents by their files, absolute and normalized
    /// @param results receives the matches of each file that has some, in the order of the files, on the thread of
    ///     the search
    /// @return what was searched and found
    /// @throws IOException if the folder cannot be read
    public Summary search(final Path root, final Pattern pattern, final FileFilter filter,
            final Map<Path, OpenText> open, final Consumer<FileResult> results) throws IOException {
        Blocking.check("Searching in " + root);
        final var skipped = new ArrayList<Skipped>();
        final var files = files(root, filter, skipped);
        var found = 0;
        var withMatches = 0;
        var truncated = false;
        var looked = 0;
        for (var index = 0; index < files.size() && !truncated; index++) {
            looked++;
            TaskService.checkCancelled();
            TaskService.progress(index, files.size());
            final var file = files.get(index);
            final var text = open.get(file);
            final List<String> lines;
            if (text != null) {
                lines = text.lines();
            } else {
                final var read = read(file, skipped);
                if (read.isEmpty()) {
                    continue;
                }
                lines = read.get();
            }
            var matches = Search.all(lines, pattern);
            if (matches.isEmpty()) {
                continue;
            }
            if (matches.size() > this.maxMatches - found) {
                matches = matches.subList(0, this.maxMatches - found);
                truncated = true;
            }
            found += matches.size();
            withMatches++;
            results.accept(new FileResult(file, text != null && text.unsaved(), byLine(lines, matches)));
        }
        TaskService.progress(files.size(), files.size());
        return new Summary(looked, withMatches, found, skipped, truncated);
    }

    /// Lists the files to search, sorted by their paths.
    private static List<Path> files(final Path root, final FileFilter filter, final List<Skipped> skipped)
            throws IOException {
        final var files = new ArrayList<Path>();
        Files.walkFileTree(root, new SimpleFileVisitor<>() {

            @Override
            public FileVisitResult preVisitDirectory(final Path directory, final BasicFileAttributes attributes) {
                TaskService.checkCancelled();
                if (directory.equals(root)) {
                    return FileVisitResult.CONTINUE;
                }
                return isHidden(directory) || !filter.acceptsFolder(relative(root, directory))
                        ? FileVisitResult.SKIP_SUBTREE : FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFile(final Path file, final BasicFileAttributes attributes) {
                if (attributes.isRegularFile() && !isHidden(file) && filter.acceptsFile(relative(root, file))) {
                    files.add(file);
                }
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFileFailed(final Path file, final IOException error) throws IOException {
                if (file.equals(root)) {
                    throw error;
                }
                skipped.add(new Skipped(file, Skipped.Reason.UNREADABLE));
                return FileVisitResult.CONTINUE;
            }
        });
        files.sort(ORDER);
        return files;
    }

    /// Reads the lines of a file; one that is left out is added to the skipped files.
    private Optional<List<String>> read(final Path file, final List<Skipped> skipped) {
        try {
            if (Files.size(file) > this.maxFileSize) {
                skipped.add(new Skipped(file, Skipped.Reason.TOO_LARGE));
                return Optional.empty();
            }
            final var bytes = Files.readAllBytes(file);
            final var content = this.reader.with(this.configs.lookup(file))
                    .decode(file, bytes, this.languages.apply(file));
            return Optional.of(List.of(content.text().split("\n", -1)));
        } catch (BinaryFileException _) {
            skipped.add(new Skipped(file, Skipped.Reason.BINARY));
        } catch (IOException _) {
            skipped.add(new Skipped(file, Skipped.Reason.UNREADABLE));
        }
        return Optional.empty();
    }

    /// Groups the matches by their lines.
    private static List<LineResult> byLine(final List<String> lines, final List<Match> matches) {
        final var results = new ArrayList<LineResult>();
        var start = 0;
        for (var i = 1; i <= matches.size(); i++) {
            if (i == matches.size() || matches.get(i).line() != matches.get(start).line()) {
                final var line = matches.get(start).line();
                results.add(new LineResult(line, lines.get(line), matches.subList(start, i)));
                start = i;
            }
        }
        return results;
    }

    private static boolean isHidden(final Path path) {
        final var name = path.getFileName();
        if (name != null && name.toString().startsWith(".")) {
            return true;
        }
        try {
            return Files.isHidden(path);
        } catch (IOException _) {
            return false;
        }
    }

    private static String relative(final Path root, final Path path) {
        return root.relativize(path).toString().replace(path.getFileSystem().getSeparator(), "/");
    }

    /// The text of an open document.
    ///
    /// @param lines the lines of its editor
    /// @param unsaved `true` if it has changes that are not saved
    public record OpenText(List<String> lines, boolean unsaved) {

        /// Copies the lines.
        public OpenText {
            lines = List.copyOf(lines);
        }
    }

    /// What a search looked at and found.
    ///
    /// @param files how many files were searched or skipped while reading; less than all when the search stopped at
    ///     the most matches it finds
    /// @param filesWithMatches how many files have matches
    /// @param matches how many matches were found
    /// @param skipped the files that were left out, in the order they were met
    /// @param truncated `true` if the search stopped at the most matches it finds
    public record Summary(int files, int filesWithMatches, int matches, List<Skipped> skipped,
            boolean truncated) {

        /// Copies the skipped files.
        public Summary {
            skipped = List.copyOf(skipped);
        }
    }
}
