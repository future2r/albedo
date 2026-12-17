package name.ulbricht.albedo.core.edit;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import java.util.Optional;

import name.ulbricht.albedo.spi.EditingRules;

import org.junit.jupiter.api.Test;

final class CommentsTest {

    private static final EditingRules LINE = EditingRules.NONE.withLineComment("#");
    private static final EditingRules BLOCK = EditingRules.NONE.withBlockComment("<!--", "-->");

    @Test
    void lineCommentsStartAtTheSmallestIndentation() {
        final var lines = List.of("  a = 1", "", "    b = 2");
        final var commented = Comments.toggle(lines, LINE).orElseThrow();
        assertEquals(List.of("  # a = 1", "", "  #   b = 2"), commented);
        assertEquals(Optional.of(lines), Comments.toggle(commented, LINE));
        assertEquals(List.of("# a", "# # b"), Comments.toggle(List.of("a", "# b"), LINE).orElseThrow(),
                "a line that is not commented out comments out all");
    }

    @Test
    void onlySpacesAndTabsMayStandBeforeALineComment() {
        assertEquals(List.of("# \f# a"), Comments.toggle(List.of("\f# a"), LINE).orElseThrow());
        assertEquals(List.of("\t a"), Comments.toggle(List.of("\t # a"), LINE).orElseThrow());
    }

    @Test
    void blockCommentsEncloseTheLines() {
        final var lines = List.of("  <a>", "  </a>");
        final var commented = Comments.toggle(lines, BLOCK).orElseThrow();
        assertEquals(List.of("  <!-- <a>", "  </a> -->"), commented);
        assertEquals(Optional.of(lines), Comments.toggle(commented, BLOCK));
        assertEquals(List.of("<!-- x -->"), Comments.toggle(List.of("x"), BLOCK).orElseThrow());
        assertEquals(List.of("x"), Comments.toggle(List.of("<!-- x -->"), BLOCK).orElseThrow());
    }

    @Test
    void withoutCommentsNothingChanges() {
        assertEquals(Optional.empty(), Comments.toggle(List.of("a"), EditingRules.NONE));
    }

    @Test
    void twoBlockCommentsOnALineAreCommentedOutTogether() {
        final var line = List.of("<!-- a --> <b/> <!-- c -->");
        assertEquals(List.of("<!-- <!-- a --> <b/> <!-- c --> -->"), Comments.toggle(line, BLOCK).orElseThrow());
    }
}
