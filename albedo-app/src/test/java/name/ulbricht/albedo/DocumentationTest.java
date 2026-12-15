package name.ulbricht.albedo;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;

/// Checks the documentation of all modules of the project, by their sources.
final class DocumentationTest {

    private static final Path PROJECT = Path.of("..");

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
