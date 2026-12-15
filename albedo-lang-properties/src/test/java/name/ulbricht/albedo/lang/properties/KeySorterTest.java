package name.ulbricht.albedo.lang.properties;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.io.StringReader;
import java.util.List;
import java.util.Properties;
import java.util.function.UnaryOperator;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

final class KeySorterTest {

    @Test
    void blocksAreSortedEachOnTheirOwn() {
        assertEquals("""
                # head
                a = 1
                c = 3

                b = 2
                # mid
                y = 25
                z = 26
                """, KeySorter.sortBlocks("""
                # head
                c = 3
                a = 1

                b = 2
                # mid
                z = 26
                y = 25
                """));
    }

    @Test
    void theWholeFileIsSortedWithTheCommentsAboveEachProperty() {
        assertEquals("""
                # header

                a = 1

                # about b
                b = 2

                # about c
                c = 3

                # end
                """, KeySorter.sortFile("""
                # header

                # about c
                c = 3

                a = 1
                # about b
                b = 2

                # end
                """));
    }

    @Test
    void theCommentsThatStartTheTextStayAtItsStart() {
        // as Properties.store writes them: the comments and the date right before the properties
        assertEquals("#Settings\n#Mon Dec 14 10:00:00 CET 2026\na=2\nb=1\n",
                KeySorter.sortFile("#Settings\n#Mon Dec 14 10:00:00 CET 2026\nb=1\na=2\n"));
    }

    @Test
    void continuedLinesMoveWithTheirProperty() {
        final var text = "c = 3\nb = two \\\n    lines\na = 1";
        assertEquals("a = 1\nb = two \\\n    lines\nc = 3", KeySorter.sortBlocks(text));
        assertEquals("a = 1\nb = two \\\n    lines\nc = 3", KeySorter.sortFile(text));
    }

    @Test
    void aBackslashAtTheEndOfTheTextJoinsNothingOnceMoved() {
        final var text = "b = two \\\n    lines\nc = 3\na = 1 \\";
        assertEquals("a = 1 \nb = two \\\n    lines\nc = 3", KeySorter.sortBlocks(text));
        assertEquals("a = 1 \nb = two \\\n    lines\nc = 3", KeySorter.sortFile(text));
    }

    @Test
    void keysAreComparedWithoutTheirEscapesAndDuplicatesKeepTheirOrder() {
        assertEquals("a\\ b = 2\nb = 1\n\\u00e4 = ae", KeySorter.sortBlocks("\\u00e4 = ae\nb = 1\na\\ b = 2"));
        assertEquals("a = 1\na = 2\nb = 0\n", KeySorter.sortFile("b = 0\na = 1\na = 2\n"));
    }

    @Test
    void keysAreSortedWithoutRegardToCase() {
        final var text = "b = 1\nC = 2\na = 3\nB = 4\nA = 5\nb = 6";
        assertEquals("A = 5\na = 3\nB = 4\nb = 1\nb = 6\nC = 2", KeySorter.sortBlocks(text));
        assertEquals("A = 5\na = 3\nB = 4\nb = 1\nb = 6\nC = 2", KeySorter.sortFile(text));
    }

    @Test
    void aTextWithoutPropertiesStaysAsItIs() {
        assertEquals("# only\n\n", KeySorter.sortFile("# only\n\n"));
        assertEquals("", KeySorter.sortBlocks(""));
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "c = 3\nb = 2\na = 1\n",
        "# head\n\nz : 1\n! bang\ny 2\n\n\nx=3\n# tail",
        "b = x \\\n\na = 1",
        "b = 0\na = 1\na = 2\n\nb = 3",
        "d = long \\\n  value \\\n  here\nc\n  b = \\u0041\na = 1 \\",
        "b=1\n\\\n\na=2",
        "b=1\n\\",
        "b=1\n\\\n",
        "\\\n# c\nb=1\na=2",
        "\\u00e4 = ae\n\\# = hash\n\\ space = s\n"})
    void whatPropertiesReadStaysTheSameAndSortingTwiceChangesNothing(final String text) throws IOException {
        for (final var sort : List.<UnaryOperator<String>>of(KeySorter::sortBlocks,
                KeySorter::sortFile)) {
            final var sorted = sort.apply(text);
            assertEquals(load(text), load(sorted), sorted);
            assertEquals(sorted, sort.apply(sorted), "sorting twice changes nothing");
        }
    }

    private static Properties load(final String text) throws IOException {
        final var properties = new Properties();
        properties.load(new StringReader(text));
        return properties;
    }
}
