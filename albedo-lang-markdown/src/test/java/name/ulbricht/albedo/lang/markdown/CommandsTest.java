package name.ulbricht.albedo.lang.markdown;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;

import name.ulbricht.albedo.spi.CommandContext;
import name.ulbricht.albedo.spi.CommandResult;
import name.ulbricht.albedo.spi.FormatException;

import org.junit.jupiter.api.Test;

final class CommandsTest {

    @Test
    void aTableOfContentsIsInsertedAndUpdated() throws FormatException {
        final var text = "# Doc\n\n## Getting Started\n### Step `1`\n";
        final var inserted = ((CommandResult.Replace) Commands.toc(CommandContext.at(text, text.indexOf("##"))))
                .text();
        assertEquals("""
                # Doc

                <!-- toc -->
                - [Doc](#doc)
                  - [Getting Started](#getting-started)
                    - [Step 1](#step-1)
                <!-- /toc -->

                ## Getting Started
                ### Step `1`
                """, inserted);
        final var changed = inserted.replace("### Step `1`", "### Next");
        assertEquals(changed.replace("[Step 1](#step-1)", "[Next](#next)"),
                ((CommandResult.Replace) Commands.toc(CommandContext.at(changed, 0))).text());
        assertThrows(FormatException.class, () -> Commands.toc(CommandContext.at("text", 0)));
    }

    @Test
    void theTableOfContentsIsIndentedByNesting() throws FormatException {
        assertEquals("""
                <!-- toc -->
                - [Deep](#deep)
                - [Doc](#doc)
                  - [X](#x)
                  - [Y](#y)
                    - [Z](#z)
                <!-- /toc -->

                """, toc("### Deep\n# Doc\n#### X\n## Y\n### Z\n"));
    }

    @Test
    void theTableOfContentsShowsTitlesAsTheyAre() throws FormatException {
        assertEquals("""
                <!-- toc -->
                - [\\_\\_init\\_\\_](#__init__)
                - [List\\<String\\>](#liststring)
                - [snake_case [x] a < b](#snake_case-x-a--b)
                - [a\\]b](#ab)
                <!-- /toc -->

                """, toc("# `__init__`\n# `List<String>`\n# snake_case [x] a < b\n# a\\]b\n"));
    }

    @Test
    void theTableOfContentsComesAfterTheFrontMatter() throws FormatException {
        final var front = "---\ntitle: x\n---\n";
        final var block = "\n<!-- toc -->\n- [A](#a)\n<!-- /toc -->\n\n";
        for (final var caret : List.of(0, front.indexOf("title"), front.length() - 1, front.length())) {
            for (final var blank : List.of("", "\n")) {
                assertEquals(new CommandResult.Replace(front + block + "# A\n"),
                        Commands.toc(CommandContext.at(front + blank + "# A\n", caret)));
            }
        }
        assertEquals(new CommandResult.Replace(front + "# A\n\n" + block.strip() + "\n"),
                Commands.toc(CommandContext.at(front + "# A\n\n", front.length() + 5)), "a caret after it counts");
    }

    /// Returns what the command puts before a text.
    private static String toc(final String text) throws FormatException {
        final var result = ((CommandResult.Replace) Commands.toc(CommandContext.at(text, 0))).text();
        return result.substring(0, result.length() - text.length());
    }

    @Test
    void aStartWithoutEndIsReplacedAndMarkersInCodeDoNotCount() throws FormatException {
        final var lone = "# A\n\n<!-- toc -->\n\ntext\n";
        assertEquals(new CommandResult.Replace("# A\n\n<!-- toc -->\n- [A](#a)\n<!-- /toc -->\n\ntext\n"),
                Commands.toc(CommandContext.at(lone, lone.length())));
        final var code = "# A\n\n```\n<!-- toc -->\n<!-- /toc -->\n```\n";
        assertEquals(new CommandResult.Replace("<!-- toc -->\n- [A](#a)\n<!-- /toc -->\n\n" + code),
                Commands.toc(CommandContext.at(code, 0)));
    }

    @Test
    void theTableAtTheCaretIsAligned() throws FormatException {
        final var text = "Intro\n\na|bb\n-|-\nccc|d\n\nEnd";
        assertEquals(new CommandResult.Replace("Intro\n\n| a   | bb  |\n| --- | --- |\n| ccc | d   |\n\nEnd"),
                Commands.alignTable(CommandContext.at(text, text.indexOf("ccc"))));
        assertThrows(FormatException.class, () -> Commands.alignTable(CommandContext.at(text, 0)));
    }

    @Test
    void theLinkToTheHeadingAboveIsCopied() throws FormatException {
        final var text = "# A\n\n## B c\ntext\n";
        assertEquals(new CommandResult.Copy("#b-c"), Commands.copyAnchor(CommandContext.at(text, text.length())));
        assertThrows(FormatException.class, () -> Commands.copyAnchor(CommandContext.at("text\n# A", 0)));
    }

    @Test
    void aTaskMayHoldALineSeparator() throws FormatException {
        for (final var separator : List.of(" ", " ", "\u0085")) {
            final var text = "a" + separator + "b";
            assertEquals(new CommandResult.Replace("- [x] " + text),
                    Commands.toggleTask(CommandContext.at("- [ ] " + text, 0)));
        }
    }

    @Test
    void tasksAreTickedAndUnticked() throws FormatException {
        final var text = "- [ ] a\n- [x] b\n- c\ntext";
        assertEquals(new CommandResult.Replace("- [x] a\n- [x] b\n- [ ] c\ntext"),
                Commands.toggleTask(new CommandContext(text, 0, 0, text.indexOf("text"))));
        assertEquals(new CommandResult.Replace("- [ ] a\n- [ ] b\n- c\ntext"),
                Commands.toggleTask(new CommandContext("- [x] a\n- [x] b\n- c\ntext", 0, 0, 10)));
        assertThrows(FormatException.class, () -> Commands.toggleTask(CommandContext.at(text, text.length())));
    }
}
