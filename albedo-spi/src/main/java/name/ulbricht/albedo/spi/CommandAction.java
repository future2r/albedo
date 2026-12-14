package name.ulbricht.albedo.spi;

/// What a [LanguageCommand] does. It runs in the background, with the text, the caret and the selection the document
/// had when the command was chosen.
@FunctionalInterface
public interface CommandAction {

    /// Runs the command.
    ///
    /// @param context the text, the caret and the selection
    /// @return what to do with the document
    /// @throws FormatException if the command cannot work on the text, such as a text with an error; Albedo shows
    ///     the message and moves the caret to the offset of the exception, if it has one
    CommandResult run(CommandContext context) throws FormatException;
}
