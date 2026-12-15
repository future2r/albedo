package name.ulbricht.albedo.core.editorconfig;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;

import name.ulbricht.albedo.core.editorconfig.EditorConfig.IndentStyle;
import name.ulbricht.albedo.core.settings.EditorSettings;
import name.ulbricht.albedo.core.settings.IndentChoice;
import name.ulbricht.albedo.core.text.Encoding;
import name.ulbricht.albedo.core.text.LineSeparator;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

final class EditorConfigLookupTest {

    private final EditorConfigLookup lookup = new EditorConfigLookup();

    @TempDir
    private Path directory;

    @Test
    void withoutAFileNothingApplies() {
        // the temporary folder may lie below an EditorConfig file of its own; a root file stops the search
        write(this.directory.resolve(".editorconfig"), "root = true\n");
        assertSame(EditorConfig.NONE, this.lookup.lookup(this.directory.resolve("a.txt")));
    }

    @Test
    void nearerFilesAndLaterSectionsWin() {
        final var top = write(this.directory.resolve(".editorconfig"), """
                root = true
                [*]
                indent_style = space
                indent_size = 4
                end_of_line = lf
                [*.txt]
                indent_size = 2
                """);
        final var sub = this.directory.resolve("sub");
        final var near = write(sub.resolve(".editorconfig"), """
                [*]
                end_of_line = crlf
                [other/*]
                indent_style = tab
                """);
        final var config = this.lookup.lookup(sub.resolve("a.txt"));
        assertEquals(Map.of("indent_style", "space", "indent_size", "2", "end_of_line", "crlf"), config.values());
        assertEquals(List.of(top, near), config.sources());
        assertEquals(Optional.of(LineSeparator.CRLF), config.endOfLine());
        assertEquals(Optional.of(IndentStyle.TAB), this.lookup.lookup(sub.resolve("other/b.md")).indentStyle());
    }

    @Test
    void theSearchStopsAtTheRoot() {
        write(this.directory.resolve(".editorconfig"), "root = true\n[*]\ncharset = latin1\n");
        final var middle = write(this.directory.resolve("a/.editorconfig"), "root = true\n[*]\ntab_width = 8\n");
        final var config = this.lookup.lookup(this.directory.resolve("a/b/c.txt"));
        assertEquals(Map.of("tab_width", "8"), config.values());
        assertEquals(List.of(middle), config.sources());
    }

    @Test
    void aFileThatIsNotUtf8StillCounts() throws IOException {
        write(this.directory.resolve(".editorconfig"), "[*]\ncharset = latin1\n");
        final var middle = this.directory.resolve("a/.editorconfig");
        Files.createDirectories(middle.getParent());
        // a comment in ISO 8859-1, not valid UTF-8
        Files.write(middle,
                "# Gr\u00FC\u00DFe\nroot = true\n[*]\ntab_width = 8\n".getBytes(StandardCharsets.ISO_8859_1));
        final var config = this.lookup.lookup(this.directory.resolve("a/c.txt"));
        assertEquals(Map.of("tab_width", "8"), config.values());
    }

    @Test
    void unsetRemovesAProperty() {
        write(this.directory.resolve(".editorconfig"), """
                root = true
                [*]
                indent_style = space
                [mvnw]
                indent_style = UNSET
                """);
        assertEquals(Optional.empty(), this.lookup.lookup(this.directory.resolve("mvnw")).indentStyle());
        assertEquals(Optional.of(IndentStyle.SPACE), this.lookup.lookup(this.directory.resolve("x")).indentStyle());
    }

    @Test
    void aChangedFileIsReadAgain() throws IOException {
        final var file = write(this.directory.resolve(".editorconfig"), "root = true\n[*]\nindent_size = 2\n");
        assertEquals(OptionalInt.of(2), this.lookup.lookup(this.directory.resolve("a")).indentSize());
        write(file, "root = true\n[*]\nindent_size = 3\n");
        Files.setLastModifiedTime(file, FileTime.from(Instant.now().plusSeconds(10)));
        assertEquals(OptionalInt.of(3), this.lookup.lookup(this.directory.resolve("a")).indentSize());
    }

    @Test
    void valuesAreReadAsAlbedoUnderstandsThem() {
        final var config = new EditorConfig(Map.of("indent_style", "Tab", "indent_size", "tab", "tab_width", "8",
                "charset", "UTF-8-BOM", "insert_final_newline", "true", "trim_trailing_whitespace", "maybe"),
                List.of());
        assertEquals(Optional.of(IndentStyle.TAB), config.indentStyle());
        assertEquals(OptionalInt.of(8), config.indentSize());
        assertEquals(OptionalInt.of(8), config.tabWidth());
        assertEquals(Optional.of(new Encoding(StandardCharsets.UTF_8, true)), config.charset());
        assertEquals(Optional.of(true), config.insertFinalNewline());
        assertEquals(Optional.empty(), config.trimTrailingWhitespace());
        assertEquals(Optional.of(new Encoding(StandardCharsets.UTF_16LE, true)),
                values("charset", "utf-16le").charset());
        assertEquals(OptionalInt.empty(), values("indent_size", "0").indentSize());
        assertEquals(OptionalInt.empty(), values("indent_size", "x").indentSize());
        final var widest = EditorSettings.MAX_TAB_WIDTH;
        assertEquals(IndentChoice.MAX_SPACES, widest, "one limit for the settings and EditorConfig");
        assertEquals(OptionalInt.of(widest), values("indent_size", "" + widest).indentSize());
        assertEquals(OptionalInt.empty(), values("indent_size", "" + (widest + 1)).indentSize());
        assertEquals(OptionalInt.of(widest), values("tab_width", "" + widest).tabWidth());
        assertEquals(OptionalInt.empty(), values("tab_width", "" + (widest + 1)).tabWidth());
        assertEquals(OptionalInt.of(3), values("indent_size", "3").tabWidth(), "the indentation without a tab width");
    }

    @Test
    void theIndentUnitComesFromStyleAndSize() {
        assertEquals(Optional.of("\t"), values("indent_style", "tab").indentUnit("  "));
        assertEquals(Optional.of("   "), new EditorConfig(Map.of("indent_style", "space", "indent_size", "3"),
                List.of()).indentUnit("\t"));
        assertEquals(Optional.of("  "), values("indent_style", "space").indentUnit("  "), "the size of the language");
        assertEquals(Optional.of("    "), values("indent_style", "space").indentUnit("\t"));
        assertEquals(Optional.of("      "), values("indent_style", "space").indentUnit("\t", 6), "the width asked for");
        assertEquals(Optional.of("    "), values("indent_size", "4").indentUnit("  "));
        assertEquals(Optional.empty(), values("indent_size", "4").indentUnit("\t"), "tabs stay tabs");
        assertEquals(Optional.empty(), EditorConfig.NONE.indentUnit("  "));
    }

    private static EditorConfig values(final String key, final String value) {
        return new EditorConfig(Map.of(key, value), List.of());
    }

    private static Path write(final Path file, final String text) {
        try {
            Files.createDirectories(file.getParent());
            Files.writeString(file, text, StandardCharsets.UTF_8);
            return file.toAbsolutePath().normalize();
        } catch (final IOException e) {
            throw new IllegalStateException(e);
        }
    }
}
