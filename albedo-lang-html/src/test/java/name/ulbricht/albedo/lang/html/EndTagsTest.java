package name.ulbricht.albedo.lang.html;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

import name.ulbricht.albedo.spi.Completer.Result;

import org.junit.jupiter.api.Test;

final class EndTagsTest {

    @Test
    void theOpenElementIsClosed() {
        assertEquals(Optional.of(new Result("p>", Optional.of("  "))), result("<div>", "  <p class=\"a\">text</"));
        assertEquals(Optional.of("li>"), complete("<ul><li>a<li>b</"));
        assertEquals(Optional.of("div>"), complete("<div><br><img src=x><p>a</p></"), "void and closed elements");
        assertEquals(Optional.of("linearGradient>"), complete("<svg><linearGradient></"), "as the start tag writes it");
        assertEquals(Optional.of("svg>"), complete("<svg><circle r=\"1\"/></"));
        assertEquals(Optional.of("script>"), complete("<script>", "  if (a < b) {}", "</"), "inside a script");
    }

    @Test
    void nothingIsCompletedInsideACommentOrATagOrWithoutAnOpenElement() {
        assertEquals(Optional.empty(), complete("<div><!-- </"));
        assertEquals(Optional.empty(), complete("<div title=\"</"));
        assertEquals(Optional.empty(), complete("<div></div></"));
        assertEquals(Optional.empty(), complete("</"));
        assertEquals(Optional.empty(), new EndTags().complete(_ -> "<a>x", 0, 4), "no trigger before the caret");
        assertEquals(Optional.of("b"), new EndTags().complete(_ -> "<b></>", 0, 5).map(Result::text),
                "a > that follows is kept");
    }

    @Test
    void nothingIsCompletedBeforeAName() {
        assertEquals(Optional.empty(), new EndTags().complete(_ -> "<b>text</b>", 0, 9));
        assertEquals(Optional.of("b>"), new EndTags().complete(_ -> "<b>text</ more", 0, 9).map(Result::text));
    }

    @Test
    void onlyTheLastLinesAreSearched() {
        final var lines = new ArrayList<String>(List.of("<div>"));
        lines.addAll(Collections.nCopies(EndTags.MAX_LINES, "<br>"));
        lines.add("</");
        assertEquals(Optional.empty(), complete(lines.toArray(String[]::new)));
    }

    private static Optional<String> complete(final String... lines) {
        return result(lines).map(Result::text);
    }

    private static Optional<Result> result(final String... lines) {
        final var last = lines.length - 1;
        return new EndTags().complete(index -> lines[index], last, lines[last].length());
    }
}
