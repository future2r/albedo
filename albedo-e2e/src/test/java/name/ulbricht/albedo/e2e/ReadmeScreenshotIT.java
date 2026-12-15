package name.ulbricht.albedo.e2e;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.io.TempDir;

/// Renders the picture at the top of `README.md`: a folder with files of several languages, one of them open with a
/// problem. `-Dscreenshot=<file>` names the PNG file, relative to the root of the project; without it the test is
/// skipped.
@EnabledIfSystemProperty(named = "screenshot", matches = ".+")
final class ReadmeScreenshotIT {

    private static final Path PROJECT = Path.of("..").toAbsolutePath().normalize();

    private static final String PLANETS = """
            {
              // the share of sunlight that a body reflects
              "title": "Albedo of the planets",
              "kind": "Bond albedo",
              "measured": true,
              "planets": [
                {
                  "name": "Venus",
                  "albedo": 0.76,
                  "moons": []
                },
                {
                  "name": "Earth",
                  "albedo": 0.306,
                  "moons": ["Moon"]
                },
                {
                  "name": "Mars",
                  "albedo": 0.25,
                  "moons": ["Phobos", "Deimos"],
                  "albedo": 0.25
                },
                {
                  "name": "Jupiter",
                  "albedo": 0.503,
                  "moons": ["Io", "Europa", "Ganymede", "Callisto"]
                }
              ],
              "source": null,
              "note": "4\\u03c0 \\u2013 all directions"
            }
            """;

    @TempDir
    private Path folder;

    @Test
    void theMainWindowIsRendered() throws Exception {
        final var root = this.folder.resolve("solar-system");
        final var planets = write(root, "data/planets.jsonc", PLANETS);
        write(root, "data/moons.csv", "name,planet\nMoon,Earth\n");
        write(root, "data/orbits.xml", "<orbits/>\n");
        write(root, "web/index.html", "<!DOCTYPE html>\n<title>Albedo</title>\n");
        write(root, ".editorconfig", "root = true\n");
        write(root, "build.yaml", "name: solar-system\n");
        final var notes = write(root, "notes.md", "# Solar system\n");
        write(root, "observations.log", "2026-12-15 08:00:00 INFO Clear sky\n");
        final var messages = write(root, "messages.properties", "title = Solar system\n");

        final var albedo = RunningAlbedo.start(root, planets, notes, messages);
        albedo.awaitDocument("planets.jsonc");
        albedo.awaitShown(RunningAlbedo.TREE, "planets.jsonc");
        assertEquals("no errors, 1 warning", albedo.textOf("marks-field"));
        albedo.screenshot(PROJECT.resolve(System.getProperty("screenshot")));
        albedo.exit();
    }

    private static Path write(final Path root, final String name, final String text) throws Exception {
        final var file = root.resolve(name);
        Files.createDirectories(file.getParent());
        return Files.writeString(file, text);
    }
}
