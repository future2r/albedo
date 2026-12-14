package name.ulbricht.albedo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.MalformedInputException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Test;

/// Everything that concerns one file format lives in its language module. This test reads the main sources and
/// resources of the SPI, the core and the application and fails on names and markers of file formats.
final class FormatNeutralityTest {

    /// The modules whose main code must not know any file format, relative to this module.
    private static final List<Path> ROOTS = List.of(
            Path.of("../albedo-spi/src/main"),
            Path.of("../albedo-core/src/main"),
            Path.of("src/main"));

    private static final List<Pattern> FORBIDDEN = List.of(
            // names and extensions of formats
            Pattern.compile("(?i)\\b(?:jsonc?|xml|xsd|xslt?|ini|markdown|md|csv|tsv|html?|ya?ml)\\b"),
            // a format's extension or identifier as a string
            Pattern.compile("(?i)\"\\.?(?:properties|log)\""),
            // markers of formats in the text
            Pattern.compile("<\\?xml"),
            // packages of the language modules
            Pattern.compile("name\\.ulbricht\\.albedo\\.lang\\b"));

    private static final List<String> BINARY = List.of(".png", ".ico", ".icns");

    @Test
    void sourcesExist() {
        for (final var root : ROOTS) {
            assertTrue(Files.isDirectory(root), root + " is missing");
        }
    }

    @Test
    void coreAndApplicationKnowNoFileFormat() throws IOException {
        final var findings = new ArrayList<String>();
        for (final var root : ROOTS) {
            try (var files = Files.walk(root)) {
                final var texts = files.filter(Files::isRegularFile).filter(FormatNeutralityTest::isText).toList();
                for (final var file : texts) {
                    check(file, findings);
                }
            }
        }
        assertEquals(List.of(), findings, "File formats outside of their language modules");
    }

    private static boolean isText(final Path file) {
        final var name = file.getFileName().toString();
        return BINARY.stream().noneMatch(name::endsWith);
    }

    private static void check(final Path file, final List<String> findings) throws IOException {
        final List<String> lines;
        try {
            lines = Files.readAllLines(file);
        } catch (final MalformedInputException e) {
            throw new IOException(file + " is not UTF-8", e);
        }
        for (var number = 0; number < lines.size(); number++) {
            for (final var pattern : FORBIDDEN) {
                final var matcher = pattern.matcher(lines.get(number));
                if (matcher.find()) {
                    findings.add(file + ":" + (number + 1) + ": " + matcher.group());
                }
            }
        }
    }
}
