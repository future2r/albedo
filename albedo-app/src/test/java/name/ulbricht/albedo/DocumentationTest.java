package name.ulbricht.albedo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;

/// Checks what the documentation says about all modules of the project, by their sources.
final class DocumentationTest {

    private static final Path PROJECT = Path.of("..");
    private static final String LANGUAGE_MODULE = "albedo-lang-";

    @Test
    void everyPackageIsDescribed() throws IOException {
        for (final var module : modules()) {
            final var root = module.resolve("src/main/java");
            if (Files.isDirectory(root)) {
                final var packages = sources(root).stream().map(Path::getParent).filter(folder -> !folder.equals(root))
                        .distinct().toList();
                assertEquals(List.of(), packages.stream()
                        .filter(folder -> !Files.exists(folder.resolve("package-info.java"))).toList());
            }
        }
    }

    @Test
    void theReadmeSaysWhatTheStructureShowsForEveryLanguageModule() throws IOException {
        final var readme = Files.readString(PROJECT.resolve("README.md"));
        final var start = readme.indexOf("\nView > Structure ");
        final var paragraph = readme.substring(start, readme.indexOf("\n\n", start));
        final var withStructure = modules().stream()
                .filter(module -> module.getFileName().toString().startsWith(LANGUAGE_MODULE))
                .filter(DocumentationTest::hasOutliner)
                .map(module -> module.getFileName().toString().substring(LANGUAGE_MODULE.length()))
                .toList();
        assertFalse(withStructure.isEmpty());
        assertEquals(List.of(), withStructure.stream()
                .filter(id -> !Pattern.compile("(?i)\\b" + Pattern.quote(id) + "\\b").matcher(paragraph).find())
                .toList(), "not mentioned in the README");
    }

    private static boolean hasOutliner(final Path module) {
        try {
            for (final var source : sources(module.resolve("src/main/java"))) {
                if (Files.readString(source).contains(" outliner()")) {
                    return true;
                }
            }
            return false;
        } catch (final IOException e) {
            throw new AssertionError(e);
        }
    }

    private static List<Path> modules() throws IOException {
        try (var folders = Files.list(PROJECT)) {
            return folders.filter(folder -> folder.getFileName().toString().startsWith("albedo-"))
                    .filter(Files::isDirectory).sorted().toList();
        }
    }

    private static List<Path> sources(final Path root) throws IOException {
        try (Stream<Path> files = Files.walk(root)) {
            return files.filter(file -> file.toString().endsWith(".java")).toList();
        }
    }
}
