package name.ulbricht.albedo.spi;

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/// A text format that Albedo can edit.
///
/// Everything that concerns one format belongs to its implementation of this interface; the rest of
/// the IDE knows a format only through it. Implementations are found with [java.util.ServiceLoader],
/// so they need a public constructor without parameters. Texts are localized for the default locale.
///
/// Only the identifier, the display name and the extensions are required; every other method has a default
/// that leaves the feature out, so a language grows feature by feature and older modules keep working.
public interface Language {

    /// Returns the stable identifier of the language, used in settings.
    ///
    /// @return the identifier: lower case letters, digits and hyphens
    String id();

    /// Returns the name shown to the user.
    ///
    /// @return the display name
    String displayName();

    /// Returns the file name extensions of the language.
    ///
    /// @return the extensions without the dot, in lower case
    Set<String> extensions();

    /// Returns exact file names that belong to the language whatever their extension.
    ///
    /// @return the file names; empty by default
    default Set<String> fileNames() {
        return Set.of();
    }

    /// Rates how much the start of a text looks like this language; asked for documents whose file name no
    /// language knows. What the language looks for is its own business.
    ///
    /// @param head the first characters of the text, at most a few thousand
    /// @return the rating; [Match#NONE] by default
    default Match detect(final CharSequence head) {
        return Match.NONE;
    }

    /// Finds a charset that the file declares itself, for files without a byte order mark.
    ///
    /// @param head the first bytes of the file, at most a few thousand
    /// @return the declared charset; empty by default
    default Optional<Charset> declaredCharset(final byte[] head) {
        return Optional.empty();
    }

    /// Returns the charset of new files of this language.
    ///
    /// @return the charset; UTF-8 by default
    default Charset defaultCharset() {
        return StandardCharsets.UTF_8;
    }

    /// Returns the charset of files that are not valid UTF-8 and declare none.
    ///
    /// @return the charset; empty by default, then the charset of the operating system is used
    default Optional<Charset> fallbackCharset() {
        return Optional.empty();
    }

    /// Returns the highlighter that colours the text.
    ///
    /// @return the highlighter; empty by default, then the text stays plain
    default Optional<Highlighter> highlighter() {
        return Optional.empty();
    }

    /// Returns the validator that marks problems in the text. A problem may bring corrections ([Fix]), which the
    /// user applies from the editor.
    ///
    /// @return the validator; empty by default, then nothing is marked
    default Optional<Validator> validator() {
        return Optional.empty();
    }

    /// Returns the formatter that lays the text out.
    ///
    /// @return the formatter; empty by default, then the text cannot be formatted
    default Optional<Formatter> formatter() {
        return Optional.empty();
    }

    /// Returns the outliner that finds the structure of the text.
    ///
    /// @return the outliner; empty by default, then the text has no structure to show
    default Optional<Outliner> outliner() {
        return Optional.empty();
    }

    /// Returns the escaper that writes characters a charset cannot hold in the way of the format.
    ///
    /// @return the escaper; empty by default, then such characters can only be replaced by substitutes
    default Optional<CharacterEscaper> escaper() {
        return Optional.empty();
    }

    /// Adjusts a text to the charset it is about to be saved in, for a format that names its charset in the text,
    /// such as a declaration at its start. It runs in the background and should leave everything else as it is.
    ///
    /// @param text the text; lines are separated by `\n`
    /// @param charset the charset the text will be saved in
    /// @return the adjusted text; by default the text itself
    default String declareCharset(final String text, final Charset charset) {
        return text;
    }

    /// Returns how the editor helps to edit a text of this language: comments, brackets and indentation.
    ///
    /// @return the rules; by default no comments and no brackets, and a new line keeps the indentation
    default EditingRules editingRules() {
        return EditingRules.NONE;
    }

    /// Returns the commands of this language, for the Code menu: they may change the text or put a text on the
    /// clipboard.
    ///
    /// @return the commands, in the order of the menu; none by default
    default List<LanguageCommand> commands() {
        return List.of();
    }
}
