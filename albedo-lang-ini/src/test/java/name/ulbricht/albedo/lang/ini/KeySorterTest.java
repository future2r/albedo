package name.ulbricht.albedo.lang.ini;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

final class KeySorterTest {

    @Test
    void eachBlockIsSortedOnItsOwnAndCommentsMoveWithTheirKey() {
        assertEquals("""
                top=1
                [s]
                ; about a
                a=1
                b=2

                c=3
                d=4
                # tail
                [t]
                y=2
                z=1
                """, KeySorter.sort("""
                top=1
                [s]
                b=2
                ; about a
                a=1

                d=4
                c=3
                # tail
                [t]
                z=1
                y=2
                """, Dialect.INI));
    }

    @Test
    void commentsThatStartASectionOrTheTextStay() {
        assertEquals("[db]\n; database settings\n; about host\nhost=x\nport=5432",
                KeySorter.sort("[db]\n; database settings\nport=5432\n; about host\nhost=x", Dialect.INI));
        assertEquals("# head\na=1\nb=2", KeySorter.sort("# head\nb=2\na=1", Dialect.EDITORCONFIG));
    }

    @Test
    void anEntryMovesWithTheLinesItsValueGoesOnIn() {
        assertEquals("[testenv]\ncommands =\n    pytest\n    ; note\n    flake8\ndeps = x",
                KeySorter.sort("[testenv]\ndeps = x\ncommands =\n    pytest\n    ; note\n    flake8", Dialect.INI));
    }

    @Test
    void anEntryMovesWithTheLinesItsValueGoesOnInAfterBlankLines() {
        assertEquals("[o]\na = 2\nb =\n  1\n\n; note\n\n  3: x\n\nd = 5\n",
                KeySorter.sort("[o]\nb =\n  1\n\n; note\n\n  3: x\na = 2\n\nd = 5\n", Dialect.INI),
                "the blank line after the block stays");
        assertEquals("b = 1\n\n; about a\na = 2", KeySorter.sort("b = 1\n\n; about a\na = 2", Dialect.INI));
        assertEquals("b = 1\n\n  a = 2", KeySorter.sort("b = 1\n\n  a = 2", Dialect.EDITORCONFIG));
    }

    @Test
    void theSortIgnoresCaseAndIsStable() {
        assertEquals("a=2\nB=1\nb=3", KeySorter.sort("B=1\na=2\nb=3", Dialect.INI));
    }

    @Test
    void invalidLinesStayAndEndABlock() {
        assertEquals("b=1\nbad\na=2", KeySorter.sort("b=1\nbad\na=2", Dialect.INI));
        assertEquals("b=1\nkey: x\na=2", KeySorter.sort("b=1\nkey: x\na=2", Dialect.EDITORCONFIG),
                "a colon does not separate in EditorConfig");
    }

    @Test
    void anEntryNeverBecomesPartOfTheValueAboveIt() {
        assertEquals("[s]\na = 2\nb = 1\n", KeySorter.sort("[s]\n  b = 1\na = 2\n", Dialect.INI),
                "an entry indented deeper than the one above it would go on with its value");
        assertEquals("[s]\n a = 2\nb = 1\nc = x\n    more\nd = 3\n",
                KeySorter.sort("[s]\n  c = x\n    more\n a = 2\nd = 3\nb = 1\n", Dialect.INI),
                "the lines a value goes on in stay with it");
        assertEquals("  a = 1\nb = 2", KeySorter.sort("  a = 1\nb = 2", Dialect.INI), "sorted already");
        assertEquals("a = 2\n  b = 1", KeySorter.sort("  b = 1\na = 2", Dialect.EDITORCONFIG),
                "indentation has no meaning in EditorConfig");
    }

    @Test
    void aTextWithoutKeysStays() {
        assertEquals("", KeySorter.sort("", Dialect.INI));
        assertEquals("; a\n\n[s]\n", KeySorter.sort("; a\n\n[s]\n", Dialect.INI));
    }
}
