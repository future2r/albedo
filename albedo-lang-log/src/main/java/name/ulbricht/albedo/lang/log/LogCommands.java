package name.ulbricht.albedo.lang.log;

import name.ulbricht.albedo.spi.CommandContext;
import name.ulbricht.albedo.spi.CommandResult;
import name.ulbricht.albedo.spi.FormatException;

/// The commands of the log language.
final class LogCommands {

    private LogCommands() {
    }

    /// Keeps only the entries of level warning or error, each with its stack trace; lines before the first entry and
    /// blank lines between the entries go. The text keeps its final line separator, if it has one.
    ///
    /// @param context the text of the document
    /// @return the new text
    /// @throws FormatException if the log has no warning and no error
    static CommandResult keepWarnings(final CommandContext context) throws FormatException {
        final var text = context.text();
        final var kept = new StringBuilder();
        Entries.forEach(text, entry -> {
            if (entry.level().filter(Level::atLeastWarning).isPresent()) {
                if (!kept.isEmpty()) {
                    kept.append('\n');
                }
                kept.append(text, entry.start(), entry.end());
            }
            return true;
        });
        if (kept.isEmpty()) {
            throw new FormatException(Texts.get("command.noWarnings"), -1);
        }
        if (text.endsWith("\n")) {
            kept.append('\n');
        }
        return new CommandResult.Replace(kept.toString());
    }

    /// Puts the entry at the caret on the clipboard, with its stack trace; with a selection, every entry it touches.
    ///
    /// @param context the text, the caret and the selection
    /// @return the text for the clipboard
    /// @throws FormatException if no entry is at the caret or in the selection
    static CommandResult copyEntry(final CommandContext context) throws FormatException {
        final var text = context.text();
        final var selected = context.selectionStart() < context.selectionEnd();
        final var entries = Entries.touching(text, selected ? context.selectionStart() : context.caret(),
                selected ? context.selectionEnd() : context.caret());
        if (entries.isEmpty()) {
            throw new FormatException(Texts.get("command.noEntry"), -1);
        }
        return new CommandResult.Copy(text.substring(entries.getFirst().start(), entries.getLast().end()));
    }
}
