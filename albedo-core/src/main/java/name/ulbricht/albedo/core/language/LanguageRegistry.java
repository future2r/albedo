package name.ulbricht.albedo.core.language;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.ServiceLoader;

import name.ulbricht.albedo.spi.Language;

/// The languages Albedo knows, ordered by their identifier.
public final class LanguageRegistry {

    private final List<Language> languages;

    /// Creates a registry of the given languages.
    ///
    /// @param languages the languages
    /// @throws IllegalArgumentException if two languages have the same identifier
    public LanguageRegistry(final Collection<? extends Language> languages) {
        final var ids = new HashSet<String>();
        for (final var language : languages) {
            if (!ids.add(language.id())) {
                throw new IllegalArgumentException("Two languages with the id " + language.id());
            }
        }
        final var sorted = new ArrayList<Language>(languages);
        sorted.sort(Comparator.comparing(Language::id));
        this.languages = List.copyOf(sorted);
    }

    /// Creates a registry of the language modules on the module path.
    ///
    /// @return the registry
    public static LanguageRegistry load() {
        return new LanguageRegistry(ServiceLoader.load(Language.class).stream()
                .map(ServiceLoader.Provider::get)
                .toList());
    }

    /// Returns all languages.
    ///
    /// @return the languages, ordered by identifier
    public List<Language> languages() {
        return this.languages;
    }

    /// Finds a language by its identifier.
    ///
    /// @param id the identifier
    /// @return the language, or empty if none has this identifier
    public Optional<Language> byId(final String id) {
        return this.languages.stream().filter(language -> language.id().equals(id)).findFirst();
    }
}
