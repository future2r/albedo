package name.ulbricht.albedo.lang.html;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;
import java.util.Optional;

import name.ulbricht.albedo.spi.FormatException;
import name.ulbricht.albedo.spi.FormatSettings;

import org.junit.jupiter.api.Test;

final class HtmlFormatterTest {

    private static final String MESSY = """
            <!DOCTYPE html>
            <html>
            <head>
            <title>T</title>
            <meta charset="utf-8">
            </head>
            <body>
            <div class="a"><p>Some <b>bold</b>   text.</p>


            <ul><li>one</li><li>two
            <li>three</ul></div>
            <pre>
              kept
            </pre>
            <script>
            if (a) { b(); }
            </script>
            </body>
            </html>
            """;

    private static final String FORMATTED = """
            <!DOCTYPE html>
            <html>
              <head>
                <title>T</title>
                <meta charset="utf-8">
              </head>
              <body>
                <div class="a">
                  <p>Some <b>bold</b>   text.</p>

                  <ul>
                    <li>one</li>
                    <li>two
                    <li>three
                  </ul>
                </div>
                <pre>
              kept
            </pre>
                <script>
            if (a) { b(); }
            </script>
              </body>
            </html>
            """;

    private final HtmlFormatter formatter = new HtmlFormatter();

    @Test
    void blocksGetLinesOfTheirOwnAndTheRestStays() throws FormatException {
        assertEquals(FORMATTED, this.formatter.format(MESSY, FormatSettings.defaults()));
    }

    @Test
    void formattingTwiceChangesNothing() throws FormatException {
        assertEquals(FORMATTED, this.formatter.format(FORMATTED, FormatSettings.defaults()));
    }

    @Test
    void theIndentationComesFromTheOptionOrIsPrescribed() throws FormatException {
        final var text = "<div><p>x</p></div>";
        assertEquals("<div>\n    <p>x</p>\n</div>",
                this.formatter.format(text, FormatSettings.defaults().with(HtmlFormatter.INDENT, 4)));
        assertEquals("<div>\n\t<p>x</p>\n</div>",
                this.formatter.format(text, FormatSettings.defaults().withIndent(Optional.of("\t"))));
    }

    @Test
    void elementsWithTextInlineElementsOrNothingStayAsTheyAre() throws FormatException {
        assertEquals("<div>\n  <p>a</p>\n  <div></div>\n  <div>\n  </div>\n  <form><input name=q> go</form>\n</div>",
                this.formatter.format("<div><p>a</p><div></div><div>\n</div><form><input name=q> go</form></div>",
                        FormatSettings.defaults()));
        final var graphic = "<div>\n  <p>a</p><svg><g><circle r=\"1\"/></g></svg></div>";
        assertEquals(graphic, this.formatter.format(graphic, FormatSettings.defaults()), "a graphic is inline");
        final var inline = "Hello <b>world</b>\n<div>x</div>\n";
        assertEquals(inline, this.formatter.format(inline, FormatSettings.defaults()));
        assertEquals("  \n", this.formatter.format("  \n", FormatSettings.defaults()));
    }

    @Test
    void aTextNestedTooDeeplyIsNotFormatted() throws FormatException {
        final var within = "<div>".repeat(Tree.MAX_DEPTH) + "</div>".repeat(Tree.MAX_DEPTH);
        assertEquals(Tree.MAX_DEPTH * 2 - 1, this.formatter.format(within, FormatSettings.defaults()).lines().count());
        final var text = "<div>".repeat(10_000) + "</div>".repeat(10_000);
        final var error = assertThrows(FormatException.class,
                () -> this.formatter.format(text, FormatSettings.defaults()));
        assertEquals(Texts.get("format.depth"), error.getMessage());
        assertEquals((Tree.MAX_DEPTH + 1) * "<div>".length(), error.offset());
    }

    @Test
    void aTextWithMistakesIsNotFormatted() {
        final var nested = assertThrows(FormatException.class,
                () -> this.formatter.format("<div><span></div>", FormatSettings.defaults()));
        assertEquals(11, nested.offset());
        final var comment = assertThrows(FormatException.class,
                () -> this.formatter.format("<div><!-- x", FormatSettings.defaults()));
        assertEquals(5, comment.offset());
    }

    @Test
    void anEndTagOnALineOfItsOwnFollowsItsStartTagButNotInPre() throws FormatException {
        assertEquals("<div>\n  <p>one\n    two\n  </p>\n  <pre>x\n    </pre>\n</div>", this.formatter.format(
                "<div>\n<p>one\n    two\n    </p>\n<pre>x\n    </pre>\n</div>", FormatSettings.defaults()));
    }

    @Test
    void aBlankLineAfterAnElementWithoutEndTagStays() throws FormatException {
        for (final var text : List.of("<ul>\n  <li>a\n\n  <li>b\n</ul>",
                "<table>\n  <tr>\n    <td>1\n\n    <td>2\n\n  <tr>\n    <td>3\n</table>",
                "<div>\n  <p>a\n\n  <p>b\n\n  <ul></ul>\n</div>")) {
            assertEquals(text, this.formatter.format(text, FormatSettings.defaults()));
        }
        assertEquals("<ul>\n  <li>a\n\n  <li>b\n</ul>",
                this.formatter.format("<ul><li>a\n\n\n<li>b\n\n</ul>", FormatSettings.defaults()), "one at most");
    }

    @Test
    void aSelfClosingHtmlElementStaysOpenAndIsFormatted() throws FormatException {
        assertEquals("<section>\n  <div/>\n    <p>x</p>\n</section>",
                this.formatter.format("<section><div/><p>x</p></section>", FormatSettings.defaults()));
    }
}
