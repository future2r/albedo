package name.ulbricht.albedo.lang.log;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import name.ulbricht.albedo.spi.CommandContext;
import name.ulbricht.albedo.spi.CommandResult;
import name.ulbricht.albedo.spi.FormatException;

import org.junit.jupiter.api.Test;

final class LogCommandsTest {

    private static final String LOG = """
            started by hand
            10:15:30.123 [main] INFO  com.example.App - Started
            10:15:31.001 [main] ERROR com.example.App - Failed
            java.lang.IllegalStateException: broken
            \tat com.example.App.run(App.java:12)

            10:15:32.000 [main] DEBUG com.example.App - Waiting
            10:15:33.000 [main] WARN  com.example.App - Retrying
            """;

    private static final String ERROR = """
            10:15:31.001 [main] ERROR com.example.App - Failed
            java.lang.IllegalStateException: broken
            \tat com.example.App.run(App.java:12)""";

    @Test
    void keepsOnlyWarningsAndErrorsWithTheirStackTraces() throws FormatException {
        assertEquals(new CommandResult.Replace(ERROR + "\n10:15:33.000 [main] WARN  com.example.App - Retrying\n"),
                LogCommands.keepWarnings(CommandContext.at(LOG, 0)));
    }

    @Test
    void keepsWarningsAndErrorsOfTheDefaultLayoutOfPython() throws FormatException {
        final var error = "ERROR:app.db:failed\nTraceback (most recent call last):\n  File \"a.py\", line 1";
        assertEquals(new CommandResult.Replace("WARNING:root:old\n" + error + "\n"),
                LogCommands.keepWarnings(CommandContext.at(
                        "INFO:root:started\nWARNING:root:old\n" + error + "\nDEBUG:root:done\n", 0)));
    }

    @Test
    void keepsWarningsAndErrorsOfAGermanLog() throws FormatException {
        final var warning = "Dez. 14, 2026 10:15:31 AM A main\nWARNUNG: b";
        final var error = "Dez. 14, 2026 10:15:32 AM A main\nSCHWERWIEGEND: c";
        assertEquals(new CommandResult.Replace(warning + "\n" + error), LogCommands.keepWarnings(CommandContext.at(
                "Dez. 14, 2026 10:15:30 AM A main\nINFORMATION: a\n" + warning + "\n" + error, 0)));
    }

    @Test
    void aTextWithoutFinalLineSeparatorGetsNone() throws FormatException {
        assertEquals(new CommandResult.Replace("10:15:30 WARN a\n10:15:32 ERROR c"),
                LogCommands.keepWarnings(CommandContext.at("10:15:30 WARN a\n10:15:31 INFO b\n10:15:32 ERROR c", 0)));
    }

    @Test
    void aLogWithoutWarningsStaysAsItIs() {
        assertThrows(FormatException.class,
                () -> LogCommands.keepWarnings(CommandContext.at("10:15:30 INFO fine\n", 0)));
    }

    @Test
    void copiesTheEntryAtTheCaretWithItsStackTrace() throws FormatException {
        assertEquals(new CommandResult.Copy(ERROR), LogCommands.copyEntry(CommandContext.at(LOG, LOG.indexOf("\tat"))));
    }

    @Test
    void copiesEveryEntryTheSelectionTouches() throws FormatException {
        final var start = LOG.indexOf("Started");
        final var end = LOG.indexOf("Failed");
        assertEquals(new CommandResult.Copy(LOG.substring(LOG.indexOf("10:15:30"), LOG.indexOf("\n\n"))),
                LogCommands.copyEntry(new CommandContext(LOG, end, start, end)));
    }

    @Test
    void thereIsNothingToCopyBeforeTheFirstEntry() {
        assertThrows(FormatException.class, () -> LogCommands.copyEntry(CommandContext.at(LOG, 3)));
    }
}
