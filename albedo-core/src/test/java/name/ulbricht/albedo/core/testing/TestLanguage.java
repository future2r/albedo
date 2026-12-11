package name.ulbricht.albedo.core.testing;

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.Set;

import name.ulbricht.albedo.spi.Highlighter;
import name.ulbricht.albedo.spi.Language;
import name.ulbricht.albedo.spi.Match;

/// A language for tests, so that the tests of core and application never depend on a real language
/// module.
///
/// A text that starts with a line `!<id>` is detected as this language; it is highlighted by
/// [TestHighlighter].
///
/// @param id the identifier
/// @param displayName the display name
/// @param extensions the extensions
public record TestLanguage(String id, String displayName, Set<String> extensions) implements Language {

    /// Creates a language whose display name and only extension are derived from the identifier.
    ///
    /// @param id the identifier
    /// @return the language
    public static TestLanguage of(final String id) {
        return new TestLanguage(id, "Test " + id, Set.of(id));
    }

    /// Returns the first line that makes a text this language.
    ///
    /// @return `!` and the identifier
    public String marker() {
        return "!" + this.id;
    }

    @Override
    public Match detect(final CharSequence head) {
        final var text = head.toString();
        return text.equals(marker()) || text.startsWith(marker() + "\n") ? Match.LIKELY : Match.NONE;
    }

    /// Returns the charset of new files, which differs from UTF-8 so that tests see the language decide it.
    ///
    /// @return ISO-8859-1
    @Override
    public Charset defaultCharset() {
        return StandardCharsets.ISO_8859_1;
    }

    @Override
    public Optional<Highlighter> highlighter() {
        return Optional.of(new TestHighlighter());
    }
}
