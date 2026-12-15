package name.ulbricht.albedo.core.language;

import java.nio.file.Path;
import java.util.Locale;
import java.util.Optional;

import name.ulbricht.albedo.spi.Language;
import name.ulbricht.albedo.spi.Match;

/// Decides which language handles a document. The first rule that gives an answer wins:
///
/// 1. the user's choice;
/// 2. the file name: an exact name a language knows, otherwise the last extension, both without case; if two
///    languages claim it, the first by identifier;
/// 3. the content, only without a name a language knows: every language rates the first characters, the best
///    rating of at least [Match#LIKELY] wins, and a tie between languages is no answer;
/// 4. plain text.
///
/// A new name is a deliberate decision, so after Save As the rules start over with the new name; only the user's
/// choice survives a name no language knows.
public final class LanguageResolver {

    /// How many characters of a text are rated.
    public static final int HEAD = 4096;

    private final LanguageRegistry registry;

    /// Creates a resolver.
    ///
    /// @param registry the languages to choose from
    public LanguageResolver(final LanguageRegistry registry) {
        this.registry = registry;
    }

    /// Returns the languages to choose from.
    ///
    /// @return the registry
    public LanguageRegistry registry() {
        return this.registry;
    }

    /// Finds the language that knows a file name.
    ///
    /// @param file the file
    /// @return the language, or empty if none knows the name
    public Optional<Language> byFileName(final Path file) {
        final var name = String.valueOf(file.getFileName()).toLowerCase(Locale.ROOT);
        final var exact = this.registry.languages().stream()
                .filter(language -> PluginCalls.call(language, "fileNames", () -> language.fileNames().stream()
                        .anyMatch(known -> known.equalsIgnoreCase(name)), false))
                .findFirst();
        if (exact.isPresent()) {
            return exact;
        }
        final var dot = name.lastIndexOf('.');
        if (dot < 0 || dot == name.length() - 1) {
            return Optional.empty();
        }
        final var extension = name.substring(dot + 1);
        return this.registry.languages().stream()
                .filter(language -> PluginCalls.call(language, "extensions",
                        () -> language.extensions().contains(extension), false))
                .findFirst();
    }

    /// Detects the language from the start of a text.
    ///
    /// @param text the text; only its first [#HEAD] characters are rated
    /// @return the language with the best rating of at least [Match#LIKELY], or empty if none or a tie
    public Optional<Language> byContent(final CharSequence text) {
        final var head = text.subSequence(0, Math.min(text.length(), HEAD));
        Language best = null;
        var bestMatch = Match.POSSIBLE;
        var tie = false;
        for (final var language : this.registry.languages()) {
            final var match = PluginCalls.call(language, "detect", () -> language.detect(head), Match.NONE);
            if (match.compareTo(bestMatch) > 0) {
                best = language;
                bestMatch = match;
                tie = false;
            } else if (best != null && match == bestMatch) {
                tie = true;
            }
        }
        return tie ? Optional.empty() : Optional.ofNullable(best);
    }

    /// Chooses the language of a document that is opened.
    ///
    /// @param file the file, or empty for a new document
    /// @param text the text, or its start
    /// @return the choice by file name, otherwise by content, otherwise plain text
    public LanguageChoice resolve(final Optional<Path> file, final CharSequence text) {
        final var byName = file.flatMap(this::byFileName);
        if (byName.isPresent()) {
            return new LanguageChoice.ByFileName(byName.get());
        }
        return detect(text);
    }

    /// Chooses the language again after the text changed: only a guess from the content or plain text that nothing
    /// else decided follow the content.
    ///
    /// @param current the current choice
    /// @param text the text, or its start
    /// @return the new choice
    public LanguageChoice changed(final LanguageChoice current, final CharSequence text) {
        return current.followsContent() ? detect(text) : current;
    }

    /// Chooses the language of a document that got a new name.
    ///
    /// @param current the choice before
    /// @param file the new file
    /// @param text the text, or its start
    /// @return the language that knows the new name; otherwise the user's choice, the content or plain text
    public LanguageChoice renamed(final LanguageChoice current, final Path file, final CharSequence text) {
        final var byName = byFileName(file);
        if (byName.isPresent()) {
            return new LanguageChoice.ByFileName(byName.get());
        }
        return current instanceof LanguageChoice.ByUser ? current : detect(text);
    }

    private LanguageChoice detect(final CharSequence text) {
        return byContent(text).<LanguageChoice>map(LanguageChoice.ByContent::new)
                .orElseGet(LanguageChoice.Fallback::new);
    }
}
