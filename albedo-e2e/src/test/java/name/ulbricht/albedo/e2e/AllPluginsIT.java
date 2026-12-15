package name.ulbricht.albedo.e2e;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import javafx.scene.input.KeyCode;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/// Every language plugin Albedo is delivered with works inside the application: there it runs in a module layer of its
/// own, unlike in the tests of its module.
final class AllPluginsIT {

    private static final String ERROR = "1 error, no warnings";
    private static final String WARNING = "no errors, 1 warning";

    /// Files with a mistake, so that the plugin has something to say about each.
    private static final List<Sample> SAMPLES = List.of(
            new Sample("CSV", "a.csv", "a,b\n1\n", WARNING),
            new Sample("EditorConfig", ".editorconfig", "[*]\nindent_size = many\n", ERROR),
            new Sample("HTML", "a.html", "<!DOCTYPE html>\n<p>a</p></div>\n", ERROR),
            new Sample("INI", "a.ini", "[a]\nx=1\nx=2\n", WARNING),
            new Sample("JSON", "a.json", "{\"a\":}\n", ERROR),
            new Sample("JSON with Comments", "a.jsonc", "// a\n{\"a\":}\n", ERROR),
            new Sample("Markdown", "a.md", "[a](#missing)\n", WARNING),
            new Sample("Properties", "a.properties", "a=\\u00G1\n", ERROR),
            new Sample("TSV", "a.tsv", "a\tb\n1\n", WARNING),
            new Sample("XML", "a.xml", "<a><b></a>\n", ERROR),
            new Sample("YAML", "a.yaml", "a: 1\na: 2\n", ERROR));

    /// The language that checks nothing, but finds a structure.
    private static final String LOG = "Log";

    @TempDir
    private Path folder;

    @Test
    void everyLanguageWorksInTheApplication() throws Exception {
        for (final var sample : SAMPLES) {
            Files.writeString(this.folder.resolve(sample.file()), sample.text());
        }
        Files.writeString(this.folder.resolve("a.log"), "2026-12-15 08:00:00 ERROR Boom\n");
        final var albedo = RunningAlbedo.start(this.folder);

        final var problems = new ArrayList<Sample>();
        for (final var sample : SAMPLES) {
            albedo.doubleClick(RunningAlbedo.TREE, sample.file());
            albedo.awaitDocument(sample.file());
            albedo.awaitShown(RunningAlbedo.STATUS_BAR, sample.language());
            problems.add(new Sample(sample.language(), sample.file(), sample.text(), albedo.textOf("marks-field")));
        }
        assertEquals(SAMPLES, problems);

        albedo.doubleClick(RunningAlbedo.TREE, "a.log");
        albedo.awaitDocument("a.log");
        // a plugin this test does not know would be in the menu, one that was not loaded would be missing
        albedo.click(RunningAlbedo.STATUS_BAR, LOG);
        assertEquals(Stream.concat(Stream.of("Plain Text", LOG), SAMPLES.stream().map(Sample::language)).sorted()
                .toList(), albedo.menuTexts().stream().sorted().toList());
        albedo.press(KeyCode.ESCAPE);
        albedo.menu("View", "Structure");
        albedo.awaitShown("outline-view", "Error: Boom");

        albedo.exit();
    }

    /// A file with a mistake.
    ///
    /// @param language the name of its language
    /// @param file the name of the file
    /// @param text its content
    /// @param problems what the status bar says about it
    private record Sample(String language, String file, String text, String problems) {
    }
}
