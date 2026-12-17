package name.ulbricht.albedo.lang.json;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Random;

import name.ulbricht.albedo.spi.CommandContext;
import name.ulbricht.albedo.spi.FormatException;
import name.ulbricht.albedo.spi.FormatSettings;
import name.ulbricht.albedo.spi.Highlighter;
import name.ulbricht.albedo.spi.Language;
import name.ulbricht.albedo.spi.Severity;

import org.junit.jupiter.api.Test;

/// Every part of the module works on texts while the user types them, so no text may make it fail: every start of the
/// sample texts and texts with characters changed at random are read without an exception, and the diagnostics,
/// fixes and parts lie within the text.
final class RobustnessTest {

    private static final String CHANGES = " \t\n:,\"[]{}/*\\\\u0-.eEtx";

    private static final List<Language> LANGUAGES = List.of(new JsonLanguage(), new JsoncLanguage());

    private static final List<String> SAMPLES = List.of("""
            {
              "": 1, "": [],
              "name": "Albedo \\u20AC \\"IDE\\"",
              "list": [1, -2.5e3, true, false, null, {}, {"a": {"b": []}}],

              "name": {"x": 1, "X": 2, "x": 3},
              "": ""
            }
            """, """
            // settings
            /* on
               two lines */
            {
              "b": 1, // one
              /* before */ "a": [1, /* in */ 2,], "b": 2,
              // at the end
            }
            // after it
            """, """
            // only comments
            /* here */
            """, "[[[{\"a\": [\"\"]}]]]", "\"text\"");

    @Test
    void everyStartOfTheSamples() {
        for (final var sample : SAMPLES) {
            for (var end = 0; end <= sample.length(); end++) {
                check(sample.substring(0, end));
            }
        }
    }

    @Test
    void randomChanges() {
        final var random = new Random(27);
        for (var round = 0; round < 5000; round++) {
            final var text = new StringBuilder(SAMPLES.get(round % SAMPLES.size()));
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
        for (final var language : LANGUAGES) {
            assertDoesNotThrow(() -> check(language, text), () -> language.id() + ": " + text);
        }
    }

    private static void check(final Language language, final String text) {
        final var diagnostics = language.validator().orElseThrow().validate(text);
        for (final var diagnostic : diagnostics) {
            assertTrue(diagnostic.offset() + diagnostic.length() <= text.length(), text);
            for (final var fix : diagnostic.fixes()) {
                for (final var replacement : fix.replacements()) {
                    assertTrue(replacement.offset() + replacement.length() <= text.length(), text);
                }
            }
        }
        language.outliner().orElseThrow().outline(text).roots()
                .forEach(symbol -> assertTrue(symbol.end() <= text.length(), text));
        highlight(language.highlighter().orElseThrow(), text);
        language.detect(text);
        final var valid = diagnostics.stream().noneMatch(problem -> problem.severity() == Severity.ERROR);
        try {
            final var formatted = language.formatter().orElseThrow().format(text, FormatSettings.defaults());
            assertTrue(valid, text);
            assertTrue(language.validator().orElseThrow().validate(formatted).stream()
                    .noneMatch(problem -> problem.severity() == Severity.ERROR), text);
        } catch (final FormatException refused) {
            assertFalse(valid, text);
        }
        for (final var command : language.commands()) {
            for (final var caret : List.of(0, text.length() / 2, text.length())) {
                try {
                    command.action().run(CommandContext.at(text, caret));
                } catch (final FormatException refused) {
                    // a text with an error, or no object at the caret
                }
            }
        }
    }

    private static void highlight(final Highlighter highlighter, final String text) {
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
