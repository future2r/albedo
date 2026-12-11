package name.ulbricht.albedo.core.language;

import java.util.Objects;
import java.util.Optional;

import name.ulbricht.albedo.spi.Language;

/// The language of a document, together with where the choice came from; plain text is no language.
public sealed interface LanguageChoice {

    /// Returns the language.
    ///
    /// @return the language, or empty for plain text
    Optional<Language> language();

    /// Tells whether the choice may change when the content changes: a guess from the content, or plain text that
    /// nothing else decided.
    ///
    /// @return `true` for [ByContent] and [Fallback]
    default boolean followsContent() {
        return this instanceof ByContent || this instanceof Fallback;
    }

    /// The user picked the language, or plain text; it stays until the user changes it or the file gets a name
    /// that a language knows.
    ///
    /// @param language the language, or empty for plain text
    record ByUser(Optional<Language> language) implements LanguageChoice {

        /// Checks the value.
        ///
        /// @param language the language, or empty for plain text
        public ByUser {
            Objects.requireNonNull(language, "language");
        }
    }

    /// The language knows the file name: its extension or the exact name.
    ///
    /// @param byName the language
    record ByFileName(Language byName) implements LanguageChoice {

        /// Checks the value.
        ///
        /// @param byName the language
        public ByFileName {
            Objects.requireNonNull(byName, "byName");
        }

        @Override
        public Optional<Language> language() {
            return Optional.of(this.byName);
        }
    }

    /// The language was detected from the content, for a document without a name or with a name no language
    /// knows.
    ///
    /// @param detected the language
    record ByContent(Language detected) implements LanguageChoice {

        /// Checks the value.
        ///
        /// @param detected the language
        public ByContent {
            Objects.requireNonNull(detected, "detected");
        }

        @Override
        public Optional<Language> language() {
            return Optional.of(this.detected);
        }
    }

    /// Nothing decided a language: the document is plain text.
    record Fallback() implements LanguageChoice {

        @Override
        public Optional<Language> language() {
            return Optional.empty();
        }
    }
}
