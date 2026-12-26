package name.ulbricht.albedo.core.language;

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

import name.ulbricht.albedo.core.log.Log;
import name.ulbricht.albedo.spi.CharacterEscaper;
import name.ulbricht.albedo.spi.EditingRules;
import name.ulbricht.albedo.spi.FormatOption;
import name.ulbricht.albedo.spi.Formatter;
import name.ulbricht.albedo.spi.Highlighter;
import name.ulbricht.albedo.spi.Language;
import name.ulbricht.albedo.spi.LanguageCommand;
import name.ulbricht.albedo.spi.Outliner;
import name.ulbricht.albedo.spi.Validator;

/// Calls code of a language module that runs while the user works, such as detecting a language or highlighting a
/// line. A module that fails there must not break opening or showing files: its call counts as giving no result, and
/// the failure is written to the log, once for each kind of exception.
public final class PluginCalls {

    private static final Set<String> REPORTED = ConcurrentHashMap.newKeySet();

    private PluginCalls() {
    }

    /// Calls code of a language module.
    ///
    /// @param <T> the type of the result
    /// @param module the object of the module whose code is called, to name it in the report
    /// @param what what is called, to name it in the report
    /// @param call the call
    /// @param fallback the result if the call fails or returns `null`
    /// @return the result of the call, or the fallback
    public static <T> T call(final Object module, final String what, final Supplier<T> call, final T fallback) {
        try {
            final var result = call.get();
            return result == null ? fallback : result;
        } catch (final RuntimeException | LinkageError | StackOverflowError e) {
            final var name = module.getClass().getName() + "." + what;
            // code that fails for every line must not flood the log
            if (REPORTED.add(name + " " + e.getClass().getName())) {
                Log.application().error(name, "Failed and is ignored", e);
            }
            return fallback;
        }
    }

    /// Returns the name of a language as the user sees it.
    ///
    /// @param language the language
    /// @return the name; the identifier if the module fails, and `?` if it fails there too
    public static String displayName(final Language language) {
        return Optional.ofNullable(call(language, "displayName", language::displayName, null))
                .orElseGet(() -> call(language, "id", language::id, "?"));
    }

    /// Returns the extensions of the files of a language.
    ///
    /// @param language the language
    /// @return the extensions, empty if the module fails
    public static Set<String> extensions(final Language language) {
        return call(language, "extensions", language::extensions, Set.of());
    }

    /// Returns the charset of new files of a language.
    ///
    /// @param language the language
    /// @return the charset, UTF-8 if the module fails
    public static Charset defaultCharset(final Language language) {
        return call(language, "defaultCharset", language::defaultCharset, StandardCharsets.UTF_8);
    }

    /// Returns the highlighter of a language.
    ///
    /// @param language the language
    /// @return the highlighter, empty if there is none or the module fails
    public static Optional<Highlighter> highlighter(final Language language) {
        return call(language, "highlighter", language::highlighter, Optional.empty());
    }

    /// Returns the validator of a language.
    ///
    /// @param language the language
    /// @return the validator, empty if there is none or the module fails
    public static Optional<Validator> validator(final Language language) {
        return call(language, "validator", language::validator, Optional.empty());
    }

    /// Returns the outliner of a language.
    ///
    /// @param language the language
    /// @return the outliner, empty if there is none or the module fails
    public static Optional<Outliner> outliner(final Language language) {
        return call(language, "outliner", language::outliner, Optional.empty());
    }

    /// Returns the formatter of a language.
    ///
    /// @param language the language
    /// @return the formatter, empty if there is none or the module fails
    public static Optional<Formatter> formatter(final Language language) {
        return call(language, "formatter", language::formatter, Optional.empty());
    }

    /// Returns the options of the formatter of a language.
    ///
    /// @param language the language
    /// @return the options, empty if there is no formatter or the module fails
    public static List<FormatOption<?>> formatOptions(final Language language) {
        return formatter(language).map(found -> call(language, "options", found::options, List.<FormatOption<?>>of()))
                .orElse(List.of());
    }

    /// Returns what writes the characters in another way that a charset cannot hold.
    ///
    /// @param language the language
    /// @return the escaper, empty if there is none or the module fails
    public static Optional<CharacterEscaper> escaper(final Language language) {
        return call(language, "escaper", language::escaper, Optional.empty());
    }

    /// Returns the commands of a language.
    ///
    /// @param language the language
    /// @return the commands, empty if the module fails
    public static List<LanguageCommand> commands(final Language language) {
        return call(language, "commands", language::commands, List.of());
    }

    /// Returns the rules for typing in a text of a language.
    ///
    /// @param language the language
    /// @return the rules, [EditingRules#NONE] if the module fails
    public static EditingRules editingRules(final Language language) {
        return call(language, "editingRules", language::editingRules, EditingRules.NONE);
    }
}
