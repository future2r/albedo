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

        assertEquals("3) a\n4) b\n", format("3) a\n7) b\n"));
    }

    @Test
    void numbersGoOnWhenTheyGrowWider() {
        assertEquals("1. x\n2. x\n3. x\n4. x\n5. x\n6. x\n7. x\n8. x\n9. x\n10. x\n11. x\n12. x\n",
                format("1. x\n".repeat(12)));
        assertEquals("""
                9. a
                10. b
                lazy

                    more

                    9. c
                    10. d

                        ```
                        code

                          deep
                        ```

                11. e
                """, format("""
                9. a
                9. b
                lazy

                   more

                   9. c
                   9. d

                      ```
                      code

                        deep
                      ```

                9. e
                """), "what belongs to an item moves with its text");
        assertEquals("3. a\n4. b\n\n   more\n5. c\n", format("3. a\n100. b\n\n     more\n7. c\n"));
    }

    @Test
    void anItemAfterTheTextOfTheOneBeforeIsNumbered() {
        assertEquals("1. a\n   more\n2. b\nlazy\n3. c\n", format("1. a\n   more\n1. b\nlazy\n7. c\n"));
        assertEquals("1. a\n   7. more\n", format("1. a\n   7. more\n"), "a number that is text of the item");
        assertEquals("Text\n7. more\n", format("Text\n7. more\n"));
        for (final var text : List.of("- a\nlazy\n* b\n", "- a\n\n  ```\n  x\n\n  y\n  ```\n* b\n")) {
            assertEquals(text, format(text), "two lists stay two lists");
        }
    }

    @Test
    void nestedItemsFarToTheRightAreNoCode() {
        for (final var text : List.of("10. a\n    - b\n    - c\n\n        more\n    - d\n11. e\n",
                "10. a\n\n    9. b\n    10. c\n    11. d\n", "- a\n  - b\n    - c\n      - d\n    - e\n  - f\n- g\n")) {
            assertEquals(List.of(), Document.parse(text).lines().stream()
                    .filter(entry -> entry.line().kind() == LineScanner.Kind.INDENTED_CODE).toList(), text);
            assertEquals(text, format(text));
        }
        assertEquals("10. a\n\n    9. b\n    10. c\n    11. d\n", format("10. a\n\n    9. b\n    9. c\n    9. d\n"));
        assertEquals(LineScanner.Kind.INDENTED_CODE,
                Document.parse("10. a\n\n        - b\n").lines().get(2).line().kind(), "four more than the content");
    }

    @Test
    void aNumberStaysWhereWhatBelongsToTheItemCannotMove() {
        assertEquals("9. a\n9. b\n\n\tmore\n11. c\n", format("9. a\n9. b\n\n\tmore\n9. c\n"), "a tab");
        assertEquals("9. a\n9.\tb\n11. c\n", format("9. a\n9.\tb\n9. c\n"), "a tab after the number");
        assertEquals("3. a\n100. b\n\n   more\n", format("3. a\n100. b\n\n   more\n"),
                "a line after the item would get into it");
        assertEquals("999999999. a\n1. b\n2. c\n", format("999999999. a\n1. b\n1. c\n"),
                "a number has at most nine digits");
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
        final var text = "Title\n===\n* a\n* b\n\n|a|b|\n|-|-|\n|1|2|\n```\ncode\n```\n***\n9. x\n9. y\n\n   |a|b|\n"
                + "   |-|-|\n   |1|2|\n\nEnd";
        final var once = format(text);
        assertEquals(once, format(once));
        assertEquals(List.of(), new MarkdownValidator().validate(once));
    }

    private String format(final String text) {
        return this.formatter.format(text, FormatSettings.defaults());
    }
}
