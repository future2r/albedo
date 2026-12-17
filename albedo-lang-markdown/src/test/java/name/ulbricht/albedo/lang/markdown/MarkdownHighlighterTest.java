package name.ulbricht.albedo.lang.markdown;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import name.ulbricht.albedo.spi.Highlighter;
import name.ulbricht.albedo.spi.Token;

import org.junit.jupiter.api.Test;

final class MarkdownHighlighterTest {

    private final MarkdownHighlighter highlighter = new MarkdownHighlighter();

    @Test
    void headingsAndTheirMarkers() {
        assertEquals(List.of(List.of("## PUNCTUATION", "Title HEADING")), pieces("## Title"));
        assertEquals(List.of(List.of("# PUNCTUATION", "A   HEADING", "`b` CODE", " ## PUNCTUATION")),
                pieces("# A  `b` ##"));
        assertEquals(List.of(), pieces("Title", "===").get(0), "the line before an underline stays a paragraph");
        assertEquals(List.of("=== PUNCTUATION"), pieces("Title", "===").get(1));
        assertEquals(List.of(), pieces("#hashtag").get(0), "a heading needs a space after its marker");
    }

    @Test
    void emphasisStrongCodeAndStrikethrough() {
        assertEquals(List.of("* PUNCTUATION", "a EMPHASIS", "* PUNCTUATION", "** PUNCTUATION", "b STRONG",
                "** PUNCTUATION", "`c` CODE", "~~ PUNCTUATION", "~~ PUNCTUATION"),
                pieces("*a* **b** `c` ~~d~~").get(0).stream().filter(piece -> !piece.startsWith(" ")).toList());
        assertEquals(List.of("_ PUNCTUATION", "x EMPHASIS", "_ PUNCTUATION"), pieces("_x_ snake_case_name").get(0)
                .subList(0, 3));
        assertEquals(3, pieces("_x_ snake_case_name").get(0).size(), "underscores inside words are text");
        assertEquals(List.of("`a*b*` CODE"), pieces("`a*b*`").get(0), "nothing inside code");
        assertEquals(List.of("\\* ESCAPE", "&amp; ESCAPE"), pieces("\\*a\\* &amp;").get(0).stream()
                .filter(piece -> piece.endsWith("ESCAPE")).distinct().toList());
    }

    @Test
    void linksImagesAndAutolinks() {
        assertEquals(List.of("[ PUNCTUATION", "text NAME", "]( PUNCTUATION", "url LINK",
                "\"t\" STRING", ") PUNCTUATION"), pieces("[text](url \"t\")").get(0));
        assertEquals(List.of("![ PUNCTUATION", "alt NAME", "][ PUNCTUATION", "ref LINK",
                "] PUNCTUATION"), pieces("![alt][ref]").get(0));
        assertEquals(List.of("<https://a.org> LINK"), pieces("<https://a.org>").get(0));
        assertEquals(List.of("https://a.org/x LINK"), pieces("see https://a.org/x.").get(0).stream()
                .filter(piece -> piece.endsWith("LINK")).toList());
    }

    @Test
    void anImageInALink() {
        assertEquals(List.of("[![ PUNCTUATION", "x NAME", "]( PUNCTUATION", "a.svg LINK", ")]( PUNCTUATION", "b LINK",
                ") PUNCTUATION"), pieces("[![x](a.svg)](b)").get(0));
    }

    @Test
    void listsQuotesTasksAndBreaks() {
        assertEquals(List.of("- PUNCTUATION", "[x] KEYWORD"), pieces("- [x] done").get(0));
        assertEquals(List.of("1. PUNCTUATION", "** PUNCTUATION", "a STRONG", "** PUNCTUATION"),
                pieces("1. **a**").get(0));
        assertEquals(List.of(">  PUNCTUATION"), pieces("> quote").get(0));
        assertEquals(List.of("*** PUNCTUATION"), pieces("***").get(0));
    }

    @Test
    void codeBlocksHtmlCommentsAndFrontMatter() {
        assertEquals(List.of(List.of("``` PUNCTUATION", "java ATTRIBUTE"), List.of("int *a* = 1; CODE"),
                List.of("``` PUNCTUATION"), List.of("* PUNCTUATION", "b EMPHASIS", "* PUNCTUATION")),
                merged("```java", "int *a* = 1;", "```", "*b*"));
        assertEquals(List.of(List.of("<!-- a COMMENT"), List.of("b --> COMMENT"), List.of()),
                pieces("<!-- a", "b -->", "text"));
        assertEquals(List.of(List.of("--- PUNCTUATION"), List.of("title ATTRIBUTE", ": PUNCTUATION"),
                List.of("--- PUNCTUATION"), List.of("# PUNCTUATION", "A HEADING")),
                pieces("---", "title: x", "---", "# A"));
        assertEquals(List.of("code CODE"), pieces("", "    code").get(1));
        assertEquals(List.of("<div> KEYWORD"), pieces("<div>").get(0));
    }

    @Test
    void whatTheContentOfAnItemStartsWith() {
        assertEquals(List.of(List.of("1. PUNCTUATION", "``` PUNCTUATION", "sh ATTRIBUTE"), List.of("   # a CODE"),
                List.of("``` PUNCTUATION"), List.of("* PUNCTUATION", "b EMPHASIS", "* PUNCTUATION")),
                pieces("1. ```sh", "   # a", "   ```", "*b*"));
        assertEquals(List.of(List.of("- PUNCTUATION", "+ PUNCTUATION", "~~~ PUNCTUATION"), List.of("    a CODE"),
                List.of("- PUNCTUATION")), pieces("- + ~~~", "    a", "- b"));
        assertEquals(List.of("- PUNCTUATION", ">  PUNCTUATION", "`a` CODE"), pieces("- > `a`").get(0));
    }

    @Test
    void htmlOnTheLineOfAnItem() {
        assertEquals(List.of(List.of("- PUNCTUATION", "<div> KEYWORD"), List.of(), List.of("- PUNCTUATION")),
                pieces("- <div>", "  a", "- b"));
        assertEquals(List.of(List.of("- PUNCTUATION", "<!-- `a` COMMENT"), List.of("  b --> COMMENT")),
                pieces("- <!-- `a`", "  b -->"));
    }

    @Test
    void tablesAndDefinitions() {
        assertEquals(List.of(List.of("| PUNCTUATION", "| PUNCTUATION", "| PUNCTUATION"),
                List.of("|---|---| PUNCTUATION"), List.of("| PUNCTUATION", "`x` CODE", "| PUNCTUATION",
                        "| PUNCTUATION")), pieces("| a | b |", "|---|---|", "| `x` | y |"));
        assertEquals(List.of("[ PUNCTUATION", "id NAME", "]: PUNCTUATION", "https://a.org LINK", "\"T\" STRING"),
                pieces("[id]: https://a.org \"T\"").get(0));
    }

    @Test
    void emptyLinesOfQuotesAndItems() {
        assertEquals(List.of(List.of(">  PUNCTUATION"), List.of(">  PUNCTUATION"), List.of(">  PUNCTUATION")),
                pieces("> a", "> ", "> b"));
        assertEquals(List.of("- PUNCTUATION"), pieces("- ").get(0));
    }

    @Test
    void aDefinitionInAQuote() {
        assertEquals(List.of(">  PUNCTUATION", "[ PUNCTUATION", "id NAME", "]: PUNCTUATION", "/x LINK"),
                pieces("> [id]: /x").get(0));
        assertEquals(List.of(">  PUNCTUATION"), pieces("> a", "> [id]: /x").get(1), "text of the paragraph");
    }

    @Test
    void longLines() {
        final var count = 20_000;
        for (final var line : List.of("[" + "a".repeat(count), "[" + "a".repeat(count) + "]: /x", "-".repeat(count),
                "- ".repeat(count), "<b" + " c=\"d\"".repeat(count) + ">", "<b" + " c".repeat(count),
                "a <b" + " c".repeat(count) + ">", "> ".repeat(count) + "a", ">   ".repeat(count) + "a",
                ">\t".repeat(count) + "a", "- ".repeat(count) + "a", "- > ".repeat(count) + "a",
                "1. + ".repeat(count) + "```")) {
            assertEquals(1, pieces(line).size());
        }
        assertEquals(List.of("|-".repeat(count) + "| PUNCTUATION"),
                pieces("|a".repeat(count) + "|", "|-".repeat(count) + "|").get(1));
        assertEquals(List.of("[ PUNCTUATION", "a".repeat(999) + " NAME", "]: PUNCTUATION", "/x LINK"),
                pieces("[" + "a".repeat(999) + "]: /x").get(0));
        assertEquals(List.of(), pieces("[" + "a".repeat(1000) + "]: /x").get(0), "a label has at most 999 characters");
    }

    @Test
    void theStateAfterAClosedFenceIsTheStateAfterAnyBlock() {
        var state = this.highlighter.initialState();
        for (final var line : List.of("text", "", "```", "code", "```")) {
            state = this.highlighter.highlight(line, state).next();
        }
        assertEquals(this.highlighter.highlight("", this.highlighter.highlight("x", this.highlighter
                .initialState()).next()).next(), state);
    }

    @Test
    void manyOpenCommentsTakeNoTime() {
        final var line = "a " + "<!-- ".repeat(200_000);
        assertTimeoutPreemptively(Duration.ofSeconds(10), () -> assertEquals(List.of(), pieces(line).get(0)));
        assertEquals(List.of("<!-- <!-- b --> COMMENT"), pieces("a <!-- <!-- b --> <!-- c").get(0));
    }

    /// Highlights lines one after another and lists the pieces of each as "text TYPE".
    private List<List<String>> pieces(final String... lines) {
        final var result = new ArrayList<List<String>>();
        Highlighter.State state = this.highlighter.initialState();
        for (final var line : lines) {
            final var highlighted = this.highlighter.highlight(line, state);
            result.add(highlighted.tokens().stream().map(token -> piece(line, token)).toList());
            state = highlighted.next();
        }
        return result;
    }

    private List<List<String>> merged(final String... lines) {
        return pieces(lines).stream().map(MarkdownHighlighterTest::merge).toList();
    }

    /// Joins neighbouring pieces of the same type, which the highlighter may split.
    private static List<String> merge(final List<String> pieces) {
        final var result = new ArrayList<String>();
        for (final var piece : pieces) {
            final var type = piece.substring(piece.lastIndexOf(' ') + 1);
            final var last = result.isEmpty() ? "" : result.get(result.size() - 1);
            if (last.endsWith(" " + type) && !type.equals("PUNCTUATION")) {
                result.set(result.size() - 1, last.substring(0, last.lastIndexOf(' '))
                        + piece.substring(0, piece.lastIndexOf(' ')) + " " + type);
            } else {
                result.add(piece);
            }
        }
        return result;
    }

    private static String piece(final String line, final Token token) {
        return line.substring(token.start(), token.end()) + " " + token.type();
    }
}
