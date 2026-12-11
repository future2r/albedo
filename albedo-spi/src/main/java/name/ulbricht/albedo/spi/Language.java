package name.ulbricht.albedo.spi;

import java.util.Set;

/// A text format that Albedo can edit.
///
/// Everything that concerns one format belongs to its implementation of this interface; the rest of
/// the IDE knows a format only through it. Implementations are found with [java.util.ServiceLoader],
/// so they need a public constructor without parameters. Texts are localized for the default locale.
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
}
