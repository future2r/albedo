package name.ulbricht.albedo.lang.json;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import name.ulbricht.albedo.spi.FormatException;
import name.ulbricht.albedo.spi.Severity;

import org.junit.jupiter.api.Test;

final class KeySorterTest {

    @Test
    void membersAreSortedInThePlacesOfTheMembersBefore() throws FormatException {
        assertSorted("""
                {
                  "b": 1,
                  "c": [true, null],
                  "a": "x"
                }
                """, """
                {
                  "a": "x",
                  "b": 1,
                  "c": [true, null]
                }
                """, false);
        assertSorted("{\"b\":1, \"a\" :2}", "{\"a\" :2, \"b\":1}", false);
    }

    @Test
    void objectsInObjectsAndArraysAreSortedButArraysKeepTheirOrder() throws FormatException {
        assertSorted("""
                {"z": {"y": 1, "x": 2}, "list": [{"d": 1, "c": 2}, 3, 1]}
                """, """
                {"list": [{"c": 2, "d": 1}, 3, 1], "z": {"x": 2, "y": 1}}
                """, false);
        assertSorted("[{\"b\": 1, \"a\": 2}]", "[{\"a\": 2, \"b\": 1}]", false);
    }

    @Test
    void aBlankLineSeparatesGroupsThatAreSortedOnTheirOwn() throws FormatException {
        assertSorted("""
                {
                  "name": "albedo",
                  "id": 1,

                  "zeta": true,
                  "alpha": false
                }
                """, """
                {
                  "id": 1,
                  "name": "albedo",

                  "alpha": false,
                  "zeta": true
                }
                """, false);
    }

    @Test
    void commentsMoveWithTheirMembersOrStayAtTheBrackets() throws FormatException {
        assertSorted("""
                { // settings
                  // the second
                  "b": 2, // after b
                  /* the first */
                  "a": 1 // after a
                  // at the end
                }
                """, """
                { // settings
                  /* the first */
                  "a": 1, // after a
                  // the second
                  "b": 2 // after b
                  // at the end
                }
                """, true);
    }

    @Test
    void aCommentOnTheLineOfTheNextMemberBelongsToIt() throws FormatException {
        assertSorted("{\"b\": 2, /* about a */ \"a\": 1}", "{/* about a */ \"a\": 1, \"b\": 2}", true);
        assertSorted("{ /* about b */ \"b\": 2, \"a\": 1}", "{ \"a\": 1, /* about b */ \"b\": 2}", true);
        assertSorted("{\"b\": 2, \"a\": 1 /* after a */}", "{\"a\": 1 /* after a */, \"b\": 2}", true);
    }

    @Test
    void aCommentToTheEndOfTheLineNeverHidesWhatFollowsIt() throws FormatException {
        assertSorted("{\"b\": 1, \"a\": 2 // x\n}", "{\"a\": 2, // x\n \"b\": 1\n}", true);
        assertSorted("{\"b\": 1, // x\n \"a\": 2}", "{\"a\": 2,\n \"b\": 1 // x\n}", true);
        assertSorted("  {\"b\": 1, \"a\": 2 // x\n  }", "  {\"a\": 2, // x\n   \"b\": 1\n  }", true);
    }

    @Test
    void aTrailingCommaStaysAtTheEnd() throws FormatException {
        assertSorted("{\n  \"b\": 1,\n  \"a\": 2,\n}", "{\n  \"a\": 2,\n  \"b\": 1,\n}", true);
    }

    @Test
    void namesAreComparedByTheirCharactersAndDuplicatesKeepTheirOrder() throws FormatException {
        assertSorted("{\"\\u0062\": 1, \"a\": 2, \"c\": 3}", "{\"a\": 2, \"\\u0062\": 1, \"c\": 3}", false);
        assertSorted("{\"k\": 1, \"a\": 0, \"k\": 2}", "{\"a\": 0, \"k\": 1, \"k\": 2}", false);
    }

    @Test
    void caseDoesNotMatterUnlessNamesDifferOnlyInCase() throws FormatException {
        assertSorted("{\"beta\": 1, \"Zeta\": 2, \"alpha\": 3}", "{\"alpha\": 3, \"beta\": 1, \"Zeta\": 2}", false);
        assertSorted("{\"id\": 1, \"ID\": 2, \"Id\": 3}", "{\"ID\": 2, \"Id\": 3, \"id\": 1}", false);
    }

    @Test
    void sortingTwiceChangesNothingAndLeavesValidJson() throws FormatException {
        final var text = """
                // a comment before
                {"c": {"f": [1, {"h": 0, "g": 1}], "e": 2}, "b": 3,

                 "a": 4}
                """;
        final var sorted = KeySorter.sortAll(text, true);
        assertEquals(sorted, KeySorter.sortAll(sorted, true));
        assertTrue(Parser.check(sorted, true).stream().noneMatch(problem -> problem.severity() == Severity.ERROR));
        assertTrue(sorted.startsWith("// a comment before\n"), "the text around the value stays");
    }

    @Test
    void aTextWithAnErrorIsNotSorted() {
        final var error = assertThrows(FormatException.class, () -> KeySorter.sortAll("{\"b\": 1 \"a\": 2}", false));
        assertEquals(8, error.offset());
        assertThrows(FormatException.class, () -> KeySorter.sortAll("{\"a\": 1} // no comments", false));
        assertThrows(FormatException.class, () -> KeySorter.sortAt("{\"b\": 1,, \"a\": 2}", false, 3));
    }

    @Test
    void atTheCaretOnlyTheInnermostObjectIsSorted() throws FormatException {
        final var text = "{\"b\": {\"y\": 1, \"x\": 2}, \"a\": {\"d\": 3, \"c\": 4}}";
        // the caret inside the value of "b"
        assertEquals("{\"b\": {\"x\": 2, \"y\": 1}, \"a\": {\"d\": 3, \"c\": 4}}",
                KeySorter.sortAt(text, false, text.indexOf("\"y\"")));
        // the caret between the members of the outer object
        assertEquals("{\"a\": {\"d\": 3, \"c\": 4}, \"b\": {\"y\": 1, \"x\": 2}}",
                KeySorter.sortAt(text, false, text.indexOf(", \"a\"") + 1));
        // the caret in an array in an object sorts that object
        assertEquals("{\"a\": 0, \"b\": [1, 2]}", KeySorter.sortAt("{\"b\": [1, 2], \"a\": 0}", false, 8));
    }

    @Test
    void manyMembersOnOneLineAreSortedQuickly() {
        final var count = 250_000;
        final var text = IntStream.range(0, count).mapToObj(key -> "\"" + (999_999 - key) + "\":1")
                .collect(Collectors.joining(",", "{", "}"));
        final var sorted = IntStream.range(0, count).mapToObj(key -> "\"" + (1_000_000 - count + key) + "\":1")
                .collect(Collectors.joining(",", "{", "}"));
        assertEquals(sorted, assertTimeoutPreemptively(Duration.ofSeconds(20), () -> KeySorter.sortAll(text, false)));
    }

    @Test
    void outsideOfAnObjectNothingCanBeSorted() {
        assertThrows(FormatException.class, () -> KeySorter.sortAt("[1, 2]", false, 2));
        assertThrows(FormatException.class, () -> KeySorter.sortAt("{\"a\": 1}", false, 0), "before the bracket");
        assertThrows(FormatException.class, () -> KeySorter.sortAt("{\"a\": 1}", false, 8), "after the bracket");
        assertThrows(FormatException.class, () -> KeySorter.sortAt("  ", false, 1));
        assertThrows(FormatException.class, () -> KeySorter.sortAt("// c\n", true, 1));
    }

    @Test
    void emptyTextsAndSmallObjectsStayAsTheyAre() throws FormatException {
        assertEquals("", KeySorter.sortAll("", false));
        assertEquals("// c\n/* d */", KeySorter.sortAll("// c\n/* d */", true));
        assertEquals("{}", KeySorter.sortAll("{}", false));
        assertEquals("{ \"a\": 1 }", KeySorter.sortAll("{ \"a\": 1 }", false));
        assertEquals("\"text\"", KeySorter.sortAll("\"text\"", false));
    }

    private static void assertSorted(final String text, final String expected, final boolean comments)
            throws FormatException {
        assertEquals(expected, KeySorter.sortAll(text, comments));
    }
}
