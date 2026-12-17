package name.ulbricht.albedo.lang.yaml;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Objects;
import java.util.Random;
import java.util.stream.Collectors;

import name.ulbricht.albedo.spi.FormatException;
import name.ulbricht.albedo.spi.FormatSettings;
import name.ulbricht.albedo.spi.Highlighter;

import org.junit.jupiter.api.Test;

/// Every part of the module works on texts while the user types them, so no text may make it fail: every start of the
/// sample texts and texts with characters changed at random are read without an exception, and the diagnostics,
/// fixes and parts lie within the text. Formatting and sorting change no key and no value.
final class RobustnessTest {

    private static final String CHANGES = " \t\n:-?#'\"[]{},|>&*!%@\\x";

    private static final List<String> LINES = List.of("", "", "# note", "text", "a:", "b:", "c: 1", "d: |", "e: >-",
            "f: |+", "|", "&x", "&g g: |", "!!str h: >", "i: one", "? j", ": 2", ": |", "- 1", "- k: |", "- l:", "-",
            "- |");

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

    @Test
    void randomLines() {
        final var random = new Random(27);
        for (var round = 0; round < 20_000; round++) {
            final var text = new StringBuilder();
            for (var line = 0; line < 2 + random.nextInt(6); line++) {
                text.append(" ".repeat(random.nextInt(6))).append(LINES.get(random.nextInt(LINES.size()))).append('\n');
            }
            text.setLength(text.length() - random.nextInt(2));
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
            final var settings = FormatSettings.defaults();
            unchanged(text, changed -> new YamlFormatter().format(changed, settings));
            unchanged(text, changed -> new YamlFormatter().format(changed, settings.with(YamlFormatter.INDENT, 4)
                    .with(YamlFormatter.SEQUENCES, false)));
            unchanged(text, KeySorter::sortAll);
            unchanged(text, changed -> KeySorter.sortAt(changed, changed.length() / 2));
        }, text);
    }

    private static void unchanged(final String text, final Change change) {
        final String changed;
        try {
            changed = change.apply(text);
        } catch (final FormatException expected) {
            // a text with an error is neither formatted nor sorted
            return;
        }
        final var after = Parser.parse(changed);
        assertTrue(after.error().isEmpty(), text);
        assertEquals(values(Parser.parse(text)), values(after), text);
    }

    private static String values(final Parser.Result result) {
        return result.documents().stream().map(document -> values(result, document.root()))
                .collect(Collectors.joining("\n---\n"));
    }

    // the keys and values in a node as a program reads them, the entries of a mapping in the order of their keys
    private static String values(final Parser.Result result, final Node node) {
        return switch (node) {
            case null -> "null";
            case Node.Mapping mapping -> mapping.entries().stream()
                    .map(entry -> values(result, entry.key()) + ": " + values(result, entry.value()))
                    .sorted().collect(Collectors.joining(", ", "{", "}"));
            case Node.Sequence sequence -> sequence.items().stream().map(item -> values(result, item.value()))
                    .collect(Collectors.joining(", ", "[", "]"));
            case Node.Alias alias -> "*" + alias.name();
            case Node.Scalar scalar when scalar.style() == Node.Style.LITERAL || scalar.style() == Node.Style.FOLDED ->
                scalar.style() + "(" + block(result, scalar) + ")";
            case Node.Scalar scalar -> scalar.style() + "(" + scalar.value() + ")";
        };
    }

    // the content of a block scalar, read from the lines of the text
    private static String block(final Parser.Result result, final Node.Scalar scalar) {
        final var lines = result.text().split("\n", -1);
        final var last = result.line(scalar.end() - 1);
        var first = result.line(scalar.start());
        while (result.lines().get(first).stream().noneMatch(lexeme -> lexeme.kind() == Lexeme.Kind.HEADER
                && lexeme.start() >= scalar.start())) {
            first++;
        }
        final var header = result.lines().get(first).stream().filter(lexeme -> lexeme.kind() == Lexeme.Kind.HEADER)
                .map(lexeme -> result.text().substring(lexeme.start(), lexeme.end())).findFirst().orElseThrow();
        var indent = Integer.MAX_VALUE;
        for (var line = first + 1; line <= last; line++) {
            if (!lines[line].isBlank()) {
                indent = Math.min(indent, lines[line].length() - lines[line].stripLeading().length());
            }
        }
        final var content = new StringBuilder();
        for (var line = first + 1; line < lines.length && (line <= last || lines[line].isBlank()); line++) {
            content.append(lines[line].substring(Math.min(indent, lines[line].length())))
                    .append(line < lines.length - 1 ? "\n" : "");
        }
        final var end = content.toString().replaceFirst("\n+$", "").length();
        if (header.indexOf('+') < 0) {
            content.setLength(header.indexOf('-') >= 0 || end == 0 ? end : Math.min(end + 1, content.length()));
        }
        return header.charAt(0) + Objects.toString(content);
    }

    /// Formats or sorts a text.
    @FunctionalInterface
    private interface Change {

        /// Returns the changed text.
        ///
        /// @param text the text
        /// @return the formatted or sorted text
        /// @throws FormatException if the text cannot be changed
        String apply(String text) throws FormatException;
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
