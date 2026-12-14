package name.ulbricht.albedo.lang.yaml;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Random;

import name.ulbricht.albedo.spi.FormatException;
import name.ulbricht.albedo.spi.FormatSettings;
import name.ulbricht.albedo.spi.Highlighter;

import org.junit.jupiter.api.Test;

/// Every part of the module works on texts while the user types them, so no text may make it fail: every start of the
/// sample texts and texts with characters changed at random are read without an exception, and the diagnostics,
/// fixes and parts lie within the text.
final class RobustnessTest {

    private static final String CHANGES = " \t\n:-?#'\"[]{},|>&*!%@\\x";

    @Test
    void everyStartOfTheSamples() {
        for (final var sample : List.of(YamlValidatorTest.WORKFLOW, YamlValidatorTest.COMPOSE,
                YamlValidatorTest.STREAM)) {
            for (var end = 0; end <= sample.length(); end++) {
                check(sample.substring(0, end));
            }
        }
    }

    @Test
    void randomChanges() {
        final var random = new Random(27);
        final var samples = List.of(YamlValidatorTest.WORKFLOW, YamlValidatorTest.COMPOSE, YamlValidatorTest.STREAM);
        for (var round = 0; round < 3000; round++) {
            final var text = new StringBuilder(samples.get(round % samples.size()));
            for (var change = 0; change < 1 + random.nextInt(4); change++) {
                final var at = random.nextInt(text.length());
                final var character = CHANGES.charAt(random.nextInt(CHANGES.length()));
                switch (random.nextInt(3)) {
                    case 0 -> text.insert(at, character);
                    case 1 -> text.deleteCharAt(at);
                    default -> text.setCharAt(at, character);
                }
            }
            check(text.toString());
        }
    }

    private static void check(final String text) {
        assertDoesNotThrow(() -> {
            for (final var diagnostic : new YamlValidator().validate(text)) {
                assertTrue(diagnostic.offset() + diagnostic.length() <= text.length(), text);
                for (final var fix : diagnostic.fixes()) {
                    for (final var replacement : fix.replacements()) {
                        assertTrue(replacement.offset() + replacement.length() <= text.length(), text);
                    }
                }
            }
            final var outline = new YamlOutliner().outline(text);
            outline.roots().forEach(symbol -> assertTrue(symbol.end() <= text.length(), text));
            highlight(text);
            YamlPath.at(text, text.length() / 2);
            try {
                final var formatted = new YamlFormatter().format(text, FormatSettings.defaults());
                assertTrue(new YamlValidator().validate(formatted).stream()
                        .noneMatch(problem -> problem.severity() == name.ulbricht.albedo.spi.Severity.ERROR), text);
                KeySorter.sortAll(text);
                KeySorter.sortAt(text, text.length() / 2);
            } catch (final FormatException expected) {
                // a text with an error is neither formatted nor sorted
            }
        }, text);
    }

    private static void highlight(final String text) {
        final var highlighter = new YamlHighlighter();
        Highlighter.State state = highlighter.initialState();
        for (final var line : text.split("\n", -1)) {
            final var result = highlighter.highlight(line, state);
            var end = 0;
            for (final var token : result.tokens()) {
                assertTrue(token.start() >= end && token.end() <= line.length(), line);
                end = token.end();
            }
            state = result.next();
        }
    }
}
