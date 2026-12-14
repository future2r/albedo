package name.ulbricht.albedo.lang.markdown;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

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
    void tasksAreTickedAndUnticked() throws FormatException {
        final var text = "- [ ] a\n- [x] b\n- c\ntext";
        assertEquals(new CommandResult.Replace("- [x] a\n- [x] b\n- [ ] c\ntext"),
                Commands.toggleTask(new CommandContext(text, 0, 0, text.indexOf("text"))));
        assertEquals(new CommandResult.Replace("- [ ] a\n- [ ] b\n- c\ntext"),
                Commands.toggleTask(new CommandContext("- [x] a\n- [x] b\n- c\ntext", 0, 0, 10)));
        assertThrows(FormatException.class, () -> Commands.toggleTask(CommandContext.at(text, text.length())));
    }
}
