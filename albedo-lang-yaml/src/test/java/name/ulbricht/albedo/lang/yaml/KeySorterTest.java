package name.ulbricht.albedo.lang.yaml;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import java.time.Duration;
import java.util.stream.IntStream;

import name.ulbricht.albedo.spi.FormatException;

import org.junit.jupiter.api.Test;

final class KeySorterTest {

    @Test
    void sortsEveryMappingWithItsCommentsAndValues() throws FormatException {
        assertEquals("""
                # head
                a: 1
                # about b
                b:
                  x: |
                    text
                  y: 2
                c:
                  - z: 1
                    k:
                      A: 1
                      a: 2
                """, KeySorter.sortAll("""
                # head
                c:
                  - z: 1
                    k:
                      a: 2
                      A: 1
                # about b
                b:
                  y: 2
                  x: |
                    text
                a: 1
                """));
    }

    @Test
    void blankLinesEndGroups() throws FormatException {
        assertEquals("b: 1\nc: 2\n\na: 3\nd: 4\n", KeySorter.sortAll("c: 2\nb: 1\n\nd: 4\na: 3\n"));
    }

    @Test
    void flowMappingsAndMappingsAfterADashKeepTheirOrder() throws FormatException {
        assertEquals("- n: 1\n  m: 2\n- {b: 1, a: 2}\n", KeySorter.sortAll("- n: 1\n  m: 2\n- {b: 1, a: 2}\n"));
    }

    @Test
    void sortsOnlyTheMappingAtTheCaret() throws FormatException {
        final var text = "b:\n  y: 1\n  x: 2\na: 3\n";
        assertEquals("b:\n  x: 2\n  y: 1\na: 3\n", KeySorter.sortAt(text, text.indexOf('y')));
        assertEquals("a: 3\nb:\n  y: 1\n  x: 2\n", KeySorter.sortAt(text, text.indexOf('a')));
        assertThrows(FormatException.class, () -> KeySorter.sortAt("- 1\n- 2", 1));
    }

    @Test
    void aMappingAtTheCaretThatCannotBeSortedIsRefusedInsteadOfTheOneAroundIt() throws FormatException {
        final var braces = "b: {y: 1, x: 2}\na: 3\n";
        final var refused = assertThrows(FormatException.class, () -> KeySorter.sortAt(braces, braces.indexOf('y')));
        assertEquals(Texts.get("error.keepsOrder"), refused.getMessage());
        assertEquals("a: 3\nb: {y: 1, x: 2}\n", KeySorter.sortAt(braces, 0), "the key belongs to the outer mapping");

        final var dash = "b:\n  - y: 1\n    x: 2\na: 3\n";
        assertEquals(Texts.get("error.keepsOrder"), assertThrows(FormatException.class,
                () -> KeySorter.sortAt(dash, dash.indexOf('x'))).getMessage());
        assertEquals(Texts.get("error.noMapping"), assertThrows(FormatException.class,
                () -> KeySorter.sortAt("- 1\n- 2", 1)).getMessage());
    }

    @Test
    void manyKeysAreSortedQuickly() {
        final var descending = IntStream.range(0, 20_000).mapToObj(key -> "k" + (99_999 - key) + ": 1\n").toList();
        assertEquals(String.join("", descending.reversed()), assertTimeoutPreemptively(Duration.ofSeconds(20),
                () -> KeySorter.sortAll(String.join("", descending))));
    }

    @Test
    void anAliasStaysBelowItsAnchor() throws FormatException {
        assertEquals("b: 2\nc: 3\nd: &x 4\na: *x\n", KeySorter.sortAll("d: &x 4\nc: 3\nb: 2\na: *x\n"));
        assertEquals("base: &b\n  y: 1\nuse:\n  <<: *b\n  z: 2\n",
                KeySorter.sortAll("base: &b\n  y: 1\nuse:\n  z: 2\n  <<: *b\n"));
        final var text = "b: &x 1\na: *x\n";
        assertEquals(text, KeySorter.sortAt(text, 0), "the alias keeps its place below the anchor");
    }

    @Test
    void eachDocumentOnItsOwn() throws FormatException {
        assertEquals("a: 1\nb: 2\n---\nc: 3\nd: 4", KeySorter.sortAll("b: 2\na: 1\n---\nd: 4\nc: 3"));
    }

    @Test
    void anAliasKeepsTheAnchorItMeansWhenItsNameIsDefinedAgain() throws FormatException {
        final var text = "a: &x 1\nc: *x\nb: &x 2\nd: *x\n";
        assertEquals(text, KeySorter.sortAll(text), "c means the first anchor, d the second one");
        assertEquals("a: 0\nc: &x 1\nd: *x\nb: &x 2\n", KeySorter.sortAll("c: &x 1\nd: *x\nb: &x 2\na: 0\n"),
                "entries without the anchor still move");
        assertEquals("first: &x 1\ngroup:\n  b: *x\n  a: &x 2\nlast: *x\n",
                KeySorter.sortAll("first: &x 1\ngroup:\n  b: *x\n  a: &x 2\nlast: *x\n"), "also defined outside");
    }

    @Test
    void aTextWithAnErrorIsNotSorted() {
        final var error = assertThrows(FormatException.class, () -> KeySorter.sortAll("b: 1\na: [\n"));
        assertEquals(8, error.offset());
    }
}
