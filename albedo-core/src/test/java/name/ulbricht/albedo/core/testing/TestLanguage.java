package name.ulbricht.albedo.core.testing;

import java.util.Set;

import name.ulbricht.albedo.spi.Language;

/// A language for tests, so that the tests of core and application never depend on a real language
/// module.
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
}
