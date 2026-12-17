package name.ulbricht.albedo.lang.log;

import java.util.Locale;
import java.util.Optional;
import java.util.Set;

import name.ulbricht.albedo.spi.TokenType;

/// How serious an entry of a log is, with the words that the usual logging libraries write for it, and the German names
/// that `java.util.logging` writes on a German system.
enum Level {

    /// Errors, from `ERR` up to `FATAL`, and `SEVERE` of `java.util.logging`.
    ERROR(TokenType.ERROR, "FATAL", "EMERGENCY", "EMERG", "ALERT", "CRITICAL", "CRIT", "SEVERE", "ERROR", "ERR",
            "SCHWERWIEGEND"),

    /// Warnings.
    WARNING(TokenType.WARNING, "WARNING", "WARN", "WARNUNG"),

    /// Information, and `CONFIG` of `java.util.logging`.
    INFO(TokenType.KEYWORD, "NOTICE", "INFO", "CONFIG", "INFORMATION", "KONFIGURATION"),

    /// Details for debugging.
    DEBUG(TokenType.COMMENT, "DEBUG", "TRACE", "VERBOSE", "FINE", "FINER", "FINEST", "FEIN", "FEINER",
            Level.TWO_WORDS);

    /// The only name of a level that has a space in it: `FINEST` in German.
    static final String TWO_WORDS = "AM FEINSTEN";

    private final TokenType type;

    private final Set<String> words;

    Level(final TokenType type, final String... words) {
        this.type = type;
        this.words = Set.of(words);
    }

    /// Returns the token type its word is coloured with.
    ///
    /// @return the token type
    TokenType type() {
        return this.type;
    }

    /// Tells whether an entry of this level is a warning or an error.
    ///
    /// @return `true` for warnings and errors
    boolean atLeastWarning() {
        return this == ERROR || this == WARNING;
    }

    /// Finds the level of a word in upper case, such as `WARN`.
    ///
    /// @param word the word
    /// @return the level; empty if the word names none
    static Optional<Level> of(final String word) {
        for (final var level : values()) {
            if (level.words.contains(word)) {
                return Optional.of(level);
            }
        }
        return Optional.empty();
    }

    /// Finds the level of a word in any case, such as `warn` in `[warn]`.
    ///
    /// @param word the word
    /// @return the level; empty if the word names none
    static Optional<Level> ofAnyCase(final String word) {
        return of(word.toUpperCase(Locale.ROOT));
    }
}
