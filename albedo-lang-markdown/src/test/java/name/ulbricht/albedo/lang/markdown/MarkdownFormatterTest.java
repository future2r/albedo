package name.ulbricht.albedo.lang.markdown;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;

import name.ulbricht.albedo.spi.FormatSettings;

import org.junit.jupiter.api.Test;

final class MarkdownFormatterTest {

    private final MarkdownFormatter formatter = new MarkdownFormatter();

    @Test
    void blankLinesWhiteSpaceAndHeadings() {
        assertEquals("""
                # Title

                Text with a hard break \s
                next line.

                ## Part

                More.
                """, format("""
                #   Title   ##
                Text with a hard break   \s
                next line.  \s



                ## Part
                More.
                """));
    }

    @Test
    void underlinedHeadingsBecomeHashesIfWanted() {
        final var text = "Title\nover two\n=====\n\nPart\n----\n";
        assertEquals("# Title over two\n\n## Part\n", format(text));
        assertEquals(text, this.formatter.format(text, FormatSettings.defaults().with(MarkdownFormatter.ATX, false)));
    }

    @Test
    void bulletsBecomeDashesAndNumbersGoOn() {
        assertEquals("- a\n- b\n  - c\n\n1. x\n2. y\n3. z\n", format("* a\n* b\n  + c\n\n1. x\n1. y\n1. z\n"));
        assertEquals("- a\n\n* b\n", format("- a\n\n* b\n"), "two lists stay two lists");
        assertEquals("9. a\n9. b\n", format("9. a\n9. b\n"), "a number that grows wider stays");
        assertEquals("3) a\n4) b\n", format("3) a\n7) b\n"));
    }

    @Test
    void tablesAreAligned() {
        assertEquals("""
                | Name | Value |
                | :--- | ----: |
                | a    |     1 |
                | long |   2\\| |
                """, format("""
                Name|Value
                :-|-:
                a|1
                long|2\\||
                """));
    }

    @Test
    void codeHtmlAndFrontMatterStayAsTheyAre() {
        final var text = """
                ---
                title:   x  \s
                ---

                ```
                *  a  \s



                ```

                    indented


                    code

                <div>
                *  b  \s
                </div>
                """;
        assertEquals(text, format(text));
    }

    @Test
    void preScriptStyleAndTextareaStayUpToTheirEndTag() {
        for (final var tag : List.of("pre", "script", "STYLE", "textarea")) {
            final var html = "<" + tag + ">\na\n\n\n* x   \n#   y #\n\n</" + tag + ">\n";
            assertEquals(html, format(html));
            assertEquals(html + "- b\n", format(html + "* b   \n"), "the block ends with the end tag");
        }
        assertEquals("<pre>a</pre>\n- b\n", format("<pre>a</pre>\n* b\n"), "on one line");
        assertEquals("<div>\n\n- b\n", format("<div>\n\n* b\n"), "other tags end at a blank line");
    }

    @Test
    void aListOrHtmlAfterATableIsNoRow() {
        final var table = "| a   | b   |\n| --- | --- |\n| 1   | 2   |\n";
        for (final var next : List.of("- item\n", "1. item\n", "7. item\n", "<div>\n", "<!-- c -->\n")) {
            assertEquals(table + next, format(table + next));
            assertEquals(List.of(), new MarkdownValidator().validate(table + next));
        }
    }

    @Test
    void cellsWithoutAColumnStay() {
        final var text = "| a   | b   |\n| --- | --- |\n| 1   | 2   | lost | x |\n";
        assertEquals(text, format("|a|b|\n|-|-|\n|1|2|lost|x|\n"));
        assertEquals(text, format(text));
    }

    @Test
    void formattingTwiceChangesNothing() {
        final var text = "Title\n===\n* a\n* b\n\n|a|b|\n|-|-|\n|1|2|\n```\ncode\n```\n***\nEnd";
        final var once = format(text);
        assertEquals(once, format(once));
        assertEquals(List.of(), new MarkdownValidator().validate(once));
    }

    private String format(final String text) {
        return this.formatter.format(text, FormatSettings.defaults());
    }
}
