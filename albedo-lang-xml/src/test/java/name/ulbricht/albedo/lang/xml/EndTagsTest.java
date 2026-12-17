package name.ulbricht.albedo.lang.xml;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

import name.ulbricht.albedo.spi.Completer.Result;

import org.junit.jupiter.api.Test;

final class EndTagsTest {

    @Test
    void theOpenElementIsClosed() {
        assertEquals(Optional.of("b>"), complete("<a>", "  <b x=\"1\">text</"));
        assertEquals(Optional.of("a>"), complete("<a>", "  <b/><c></c>", "</"), "closed and empty elements");
        assertEquals(Optional.of("a"), complete("<a></>"), "a > that follows is kept");
        assertEquals(Optional.of("a>"), complete("<a><b><c></b></"),
                "an element without its end tag ends with its parent");
    }

    @Test
    void commentsCdataAndInstructionsOpenNothing() {
        assertEquals(Optional.of("a>"), complete("<a><!-- <b> --><![CDATA[<c>]]><?pi <d>?></"));
        assertEquals(Optional.empty(), complete("<a><!-- </"), "inside a comment");
        assertEquals(Optional.empty(), complete("<a><![CDATA[</"), "inside a CDATA section");
        assertEquals(Optional.empty(), complete("<a x=\"</"), "inside a tag");
        assertEquals(Optional.empty(), complete("<a><b title=\"x></"), "inside a value with a >");
        assertEquals(Optional.empty(), complete("<a><!--></"), "a comment does not end in its start");
    }

    @Test
    void nothingIsCompletedWithoutAnOpenElement() {
        assertEquals(Optional.empty(), complete("<a></a></"));
        assertEquals(Optional.of("a>"), complete("<a>x < y >", "</"), "a tag without a name opens nothing");
        assertEquals(Optional.empty(), complete("</"));
        assertEquals(Optional.empty(), new EndTags().complete(_ -> "<a>x", 0, 4), "no trigger before the caret");
    }

    @Test
    void nothingIsCompletedBeforeAName() {
        assertEquals(Optional.empty(), complete("<b>text</b>"));
        assertEquals(Optional.empty(), complete("<\u00E4>text</\u00E4>"));
        assertEquals(Optional.of("b>"), complete("<b>text</ more"));
    }

    @Test
    void aVeryLongLineIsCompletedQuickly() {
        final var line = "<r>" + "<a></a>".repeat(200_000) + "</";
        assertEquals(Optional.of("r>"), assertTimeoutPreemptively(Duration.ofSeconds(20), () -> complete(line)));
    }

    @Test
    void onlyTheLastLinesAreSearched() {
        final var lines = new ArrayList<String>(List.of("<a>"));
        lines.addAll(Collections.nCopies(EndTags.MAX_LINES, "<b/>"));
        lines.add("</");
        assertEquals(Optional.empty(), new EndTags().complete(lines::get, lines.size() - 1, 2).map(Result::text));
        lines.remove(1);
        assertEquals(Optional.of("a>"), new EndTags().complete(lines::get, lines.size() - 1, 2).map(Result::text));
    }

    /// Completes after the `</` that the last line ends with, or before the `>` that follows it.
    private static Optional<String> complete(final String... lines) {
        return result(lines).map(Result::text);
    }

    private static Optional<Result> result(final String... lines) {
        final var last = lines[lines.length - 1];
        final var at = last.lastIndexOf("</") + 2;
        return new EndTags().complete(index -> lines[index], lines.length - 1, at);
    }

    @Test
    void anEndTagOnALineOfItsOwnGetsTheIndentationOfItsStartTag() {
        assertEquals(Optional.of(new Result("p>", Optional.of("  "))), result("<root>", "  <p>text", "  </"));
        assertEquals(Optional.of(new Result("root>", Optional.of(""))), result("<root>", "  <p/>", "  </"));
        assertEquals(Optional.of(new Result("b>", Optional.of("\t"))),
                result("<a>", "\t<b x=\"1\"", "\t   y=\"2\">", "</"),
                "the line where the start tag begins");
    }
}
