package name.ulbricht.albedo.lang.markdown;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Random;

import name.ulbricht.albedo.lang.markdown.LineScanner.Kind;
import name.ulbricht.albedo.spi.CommandContext;
import name.ulbricht.albedo.spi.FormatException;
import name.ulbricht.albedo.spi.FormatSettings;
import name.ulbricht.albedo.spi.Highlighter;
import name.ulbricht.albedo.spi.Symbol;

import org.junit.jupiter.api.Test;

/// Every part of the module works on texts while the user types them, so no text may make it fail: texts put together
/// at random are read without an exception, the tokens, diagnostics, fixes and headings lie within the text, and
/// formatting a formatted text changes nothing. Formatting keeps what every line is and the lines of code, apart from
/// blank lines and indentation.
final class RobustnessTest {

    private static final List<String> PIECES = List.of("\n", "\n", "\n", "\n\n", " ", "  ", "    ", "\t", "a", "b c",
            "#", "# ", "## ", "---", "---\n", "===", "--", "***", "* ", "- ", "+ ", "1. ", "7) ", "10. ", "> ", ">",
            "> \n", "```", "~~~", "`", "``", "*", "**", "_", "__", "~~", "[", "]", "(", ")", "![", "[![", "[x]: /y",
            "[a][x]", "[b](#a)", "[ ] ", "|", "| a | b |", "|-|-|", ":-", "\\", "\\\n", "<", ">", "<div>",
            "</div>", "<pre>", "</pre>", "<!--", "-->", "<b>", "&amp;", "&#0;", "&#xFFFFFF;", "https://a.org",
            "1. ``` ", "- ``` ", "\\ ", "- > ", "- <pre>", "- <!-- ", "1. <div>\n", "\n  <details>\n", "\n      b",
            "\n   ===\n", "\n  ---\n", "> q\nlazy\n", "\n-\n", "\n2. x\n",
            "<https://a.org>", "...", "\u00A0", "\u2028", "\uD83D\uDE00", "\uD83D");

    @Test
    void randomPieces() {
        final var random = new Random(27);
        for (var round = 0; round < 20_000; round++) {
            final var text = new StringBuilder();
            for (var piece = 0; piece < 1 + random.nextInt(16); piece++) {
                text.append(PIECES.get(random.nextInt(PIECES.size())));
            }
            check(text.toString());
        }
    }

    private static void check(final String text) {
        assertDoesNotThrow(() -> {
            for (final var diagnostic : new MarkdownValidator().validate(text)) {
                assertTrue(diagnostic.offset() + diagnostic.length() <= text.length(), text);
                for (final var fix : diagnostic.fixes()) {
                    for (final var replacement : fix.replacements()) {
                        assertTrue(replacement.offset() + replacement.length() <= text.length(), text);
                    }
                }
            }
            outline(new MarkdownOutliner().outline(text).roots(), 0, text.length(), text);
            highlight(text);
            for (final var command : Commands.all()) {
                try {
                    command.action().run(CommandContext.at(text, text.length() / 2));
                } catch (final FormatException expected) {
                    // nothing at the caret the command works on
                }
            }
            final var formatted = new MarkdownFormatter().format(text, FormatSettings.defaults());
            assertEquals(formatted, new MarkdownFormatter().format(formatted, FormatSettings.defaults()), text);
            final var underlined = FormatSettings.defaults().with(MarkdownFormatter.ATX, false);
            assertEquals(blocks(text), blocks(new MarkdownFormatter().format(text, underlined)), text);
        }, text);
    }

    /// Lists what the lines of a text are, with the code of those that are code.
    private static List<String> blocks(final String text) {
        return Document.parse(text).lines().stream().filter(entry -> !entry.text().isBlank()).map(entry -> {
            final var kind = entry.line().innermost().kind();
            final var code = kind == Kind.FENCE_CODE || kind == Kind.INDENTED_CODE;
            return entry.line().kind() + " " + kind + (code ? " " + entry.text().strip() : "");
        }).toList();
    }

    private static void outline(final List<Symbol> symbols, final int from, final int to, final String text) {
        var start = from;
        for (final var symbol : symbols) {
            assertTrue(symbol.start() >= start && symbol.end() <= to, text);
            outline(symbol.children(), symbol.start(), symbol.end(), text);
            start = symbol.end();
        }
    }

    private static void highlight(final String text) {
        final var highlighter = new MarkdownHighlighter();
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
