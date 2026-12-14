package name.ulbricht.albedo.spi;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

final class LanguageCommandTest {

    @Test
    void aChangeOfTheTextReplacesIt() throws FormatException {
        final var command = LanguageCommand.replacing("upper", "Upper Case", String::toUpperCase);
        assertEquals(new CommandResult.Replace("ABC"), command.action().run(CommandContext.at("abc", 1)));
    }

    @Test
    void anActionSeesTheCaretAndTheSelection() throws FormatException {
        final var command = new LanguageCommand("selected", "Copy Selection",
                context -> new CommandResult.Copy(context.text().substring(context.selectionStart(),
                        context.selectionEnd())));
        assertEquals(new CommandResult.Copy("bc"), command.action().run(new CommandContext("abcd", 3, 1, 3)));
    }

    @Test
    void theContextLiesInTheText() {
        assertThrows(IllegalArgumentException.class, () -> CommandContext.at("abc", 4));
        assertThrows(IllegalArgumentException.class, () -> CommandContext.at("abc", -1));
        assertThrows(IllegalArgumentException.class, () -> new CommandContext("abc", 0, 2, 1));
        assertThrows(IllegalArgumentException.class, () -> new CommandContext("abc", 0, 0, 4));
        assertEquals(3, CommandContext.at("abc", 3).selectionEnd());
    }
}
