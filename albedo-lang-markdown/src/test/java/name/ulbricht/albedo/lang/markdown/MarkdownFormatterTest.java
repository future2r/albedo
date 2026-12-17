package name.ulbricht.albedo.lang.markdown;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import java.time.Duration;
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
        assertEquals("2. a\n10. b\n   ===\n", format("2. a\n10. b\n   ===\n"), "text would underline the item");
        assertEquals("2. a\n3. b\n   more\n", format("2. a\n10. b\n   more\n"), "other text stays text");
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
    void aParagraphBetweenItemsEndsTheList() {
        for (final var text : List.of("1. a\n\n b\n\n1. c\n", "1)\n b\n1) c\n")) {
            assertEquals(text, format(text));
        }
        assertEquals("1. a\n\n   b\n\n2. c\n", format("1. a\n\n   b\n\n1. c\n"), "a paragraph of the item");
    }

    @Test
    void aTableStandsWhereItsRowOfDashesStands() {
        assertEquals("a\n| b   |\n| --- |\n", format("a\n    | b |\n| - |\n"));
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

    @Test
    void dashesAfterALazyLineAreABreak() {
        assertEquals("- a\nlazy\n\n---\n\ntext\n", format("- a\nlazy\n---\ntext\n"));
        assertEquals("> a\nlazy\n\n---\n", format("> a\nlazy\n---\n"));
        assertEquals("1. Step one\n   with details\n\n---\n\n# Next\n",
                format("1. Step one\n   with details\n---\n\n# Next\n"));
        assertEquals("- a\nlazy\n===\ntext\n", format("- a\nlazy\n===\ntext\n"), "equals signs are text there");
        assertEquals("> a\n\n## text\n", format("> a\n\ntext\n---\n"), "a paragraph of its own");
        assertEquals("> ```\n> a\n> ```\n\n## text\n", format("> ```\n> a\n> ```\n\ntext\n---\n"));
        assertEquals("> # a\n\n## text\n", format("> # a\ntext\n---\n"),
                "a heading in the quote leaves no paragraph open");
    }

    @Test
    void aBreakAtTheStartDoesNotBecomeFrontMatter() {
        for (final var text : List.of("\n---\n\n# Title\n", "\n---\n\na\n\n---\n")) {
            assertEquals(text, format(text));
        }
        assertEquals("\n---\n\na\n\n---\n", format("\n\n\n--- \na\n\n---\n"));
        assertEquals("\n---\n\na\n\n---\n", format("--- \na\n\n---\n"), "white space goes from the first line");
        assertEquals("# Title\n", format("\n\n# Title\n"), "other blank lines at the start go");
        assertEquals("---\n\n# Title\n", format("---\n# Title\n"), "no second line of dashes, no front matter");
    }

    @Test
    void aTitleKeepsTheHashAtItsEnd() {
        assertEquals("# Learn C \\#\n", format("Learn C #\n===\n"));
        assertEquals("# C \\#\n", format("# C # #\n"));
        assertEquals("# C#\n", format("C#\n===\n"));
        for (final var text : List.of("# Learn C \\#\n", "# C \\#\n", "# C#\n", "# \\#\n")) {
            assertEquals(text, format(text));
        }
    }

    @Test
    void aTitleWithAHardLineBreakStaysUnderlined() {
        for (final var text : List.of("a\\\nb\n===\n", "a  \nb\n===\n")) {
            assertEquals(text, format(text));
        }
    }

    @Test
    void bulletsStayWhereADashMakesTheItemABreak() {
        for (final var text : List.of("* ---\n", "* a\n* - -\n* b\n", "+ --\n", "a |\n* |\n")) {
            assertEquals(text, format(text));
        }
    }

    @Test
    void manyBlankLinesTakeNoTime() {
        assertTimeoutPreemptively(Duration.ofSeconds(10),
                () -> assertEquals("a\n\nb", format("a" + "\n".repeat(150_000) + "b")));
    }

    @Test
    void codeThatStartsOnTheLineOfAnItemStays() {
        for (final var text : List.of(
                "1. ```sh\n   # install\n   npm i\n\n\n   * x  \n     1. y\n   ```\n2. next\n\n# Head\n\n- b\n",
                "- - ```\n    * x\n    ```\n  - b\n", "- > ```\n  > * x\n  > ```\n- b\n",
                "- ~~~\n  * x\n- the item ends the code\n")) {
            assertEquals(text, format(text));
            assertEquals(List.of(), new MarkdownValidator().validate(text));
        }
        assertEquals("9. ```\n   a\n   ```\n10. ```\n      b\n\n    c\n    ```\n",
                format("9. ```\n   a\n   ```\n9. ```\n     b\n\n   c\n   ```\n"), "code moves with its item");
    }

    @Test
    void listsNextToEachOtherStayApart() {
        assertEquals("- a\n* b\n", format("+ a\n- b\n"));
        assertEquals("- a\n* b\n- c\n", format("+ a\n- b\n* c\n"));
        assertEquals("- a\n * b\n", format("+ a\n - b\n"), "an item need not stand right below the one before");
        assertEquals("  - a\n* b\n", format("  + a\n* b\n"));
        assertEquals("- - a\n  - b\n  * c\n", format("* + a\n  + b\n  * c\n"), "a list on the line of an item");
        for (final var text : List.of("- a\n* b\n- c\n", "+ a\n- **\n", "+ + +\n+ - -\n")) {
            assertEquals(text, format(text));
        }
    }

    @Test
    void hardLineBreaksStay() {
        for (final var text : List.of("- > a  \n  > b\n", "- - > a  \n    > b\n", "foo\\ \nbar\n",
                "- foo\\\\\\ \n  bar\n", "foo\\\nbar\n", "> a\nb  \n> c\n")) {
            assertEquals(text, format(text));
        }
        assertEquals("foo\\ \nbar\n", format("foo\\\t\nbar\n"), "white space after a backslash makes it text");
        assertEquals("foo\\\\\nbar\n", format("foo\\\\ \nbar\n"), "two backslashes are one shown");
        assertEquals("foo\\\n\nbar\n", format("foo\\ \n\nbar\n"), "the paragraph ends");
    }

    @Test
    void htmlThatStartsOnTheLineOfAnItemStays() {
        for (final var text : List.of("- <pre>\n  a\n\n\n  b  \n  # c #\n  </pre>\n- d\n",
                "- <!-- a  \n\n\n  * b  \n  -->\n", "1. <div>  \n   * a  \n   </div>\n2. b\n")) {
            assertEquals(text, format(text));
        }
        assertEquals("9. a\n10. <pre>\n      b\n    </pre>\n", format("9. a\n9. <pre>\n     b\n   </pre>\n"),
                "it moves with its item");
        assertEquals("> quote\n    more\nSub\n\n---\n", format("> quote\n    more\nSub\n---\n"));
    }

    @Test
    void aNumberAfterATabBelongsToTheItemBefore() {
        assertEquals(" 1. one\n\t1. sub\n", format(" 1. one\n\t1. sub\n"));
        assertEquals("1. a\n\t1. b\n\t2. c\n2. d\n", format("1. a\n\t1. b\n\t1. c\n1. d\n"));
    }

    @Test
    void anotherListBetweenItemsEndsTheNumbers() {
        assertEquals("1. a\n  - b\n1. c\n2. d\n", format("1. a\n  - b\n1. c\n1. d\n"));
        assertEquals("1. a\n   - b\n2. c\n", format("1. a\n   - b\n1. c\n"), "a list in the item does not");
        assertEquals("- a\n  1. b\n1. c\n", format("- a\n  1. b\n1. c\n"), "a list in an item of another one");
        assertEquals("1. a\n 2. b\n3. c\n", format("1. a\n 1. b\n1. c\n"), "an item need not stand right below");
    }

    @Test
    void whatFollowsAnEmptyItemAndABlankLineIsNotPartOfIt() {
        assertEquals("-\n\n## b\n", format("-\n\nb\n---\n"));
        assertEquals("-\n\n  b\n---\n", format("-\n\n  b\n---\n"));
        assertEquals("1.\n\n   b\n\n1. c\n", format("1.\n\n   b\n\n1. c\n"), "the paragraph ends the list");
        assertEquals("-\n\n  * c\n", format("*\n\n  - c\n"), "another list");
        assertEquals("9. a\n10.\n\n   b\n", format("9. a\n9.\n\n   b\n"), "it does not move with the item");
        assertEquals("1.\n\n2. c\n", format("1.\n\n1. c\n"), "the list itself goes on");
    }

    private String format(final String text) {
        return this.formatter.format(text, FormatSettings.defaults());
    }
}
