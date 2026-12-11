package name.ulbricht.albedo.core.language;

import java.nio.file.Path;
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
    private final Optional<Path> pluginFolder;
    private final List<PluginProblem> problems;

    /// Creates a registry of the given languages, without plugins.
    ///
    /// @param languages the languages
    /// @throws IllegalArgumentException if two languages have the same identifier
    public LanguageRegistry(final Collection<? extends Language> languages) {
        this(languages, Optional.empty(), List.of());
    }

    /// Creates a registry of the given languages and the plugins that were not loaded.
    ///
    /// @param languages the languages
    /// @param pluginFolder the folder the plugins come from, if there is one
    /// @param problems the plugins that were not loaded
    /// @throws IllegalArgumentException if two languages have the same identifier
    public LanguageRegistry(final Collection<? extends Language> languages, final Optional<Path> pluginFolder,
            final List<PluginProblem> problems) {
        this.pluginFolder = pluginFolder;
        this.problems = List.copyOf(problems);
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
        return new LanguageRegistry(builtIn());
    }

    /// Creates a registry of the language modules on the module path and of the plugins in a folder. A plugin that
    /// cannot be loaded is left out and kept as a problem. Reads files, so it must not run on the thread of the user
    /// interface.
    ///
    /// @param pluginFolder the plugin folder; it need not exist
    /// @return the registry
    public static LanguageRegistry load(final Path pluginFolder) {
        final var builtIn = builtIn();
        final var plugins = PluginLoader.load(pluginFolder, builtIn);
        final var languages = new ArrayList<Language>(builtIn);
        languages.addAll(plugins.languages());
        return new LanguageRegistry(languages, Optional.of(pluginFolder), plugins.problems());
    }

    private static List<Language> builtIn() {
        return ServiceLoader.load(Language.class).stream()
                .filter(provider -> provider.type().getModule().getLayer() == ModuleLayer.boot()
                        || !provider.type().getModule().isNamed())
                .map(ServiceLoader.Provider::get)
                .toList();
    }

    /// Returns the folder the plugins come from.
    ///
    /// @return the folder, or empty if the languages come only from the module path
    public Optional<Path> pluginFolder() {
        return this.pluginFolder;
    }

    /// Returns the plugins that were not loaded.
    ///
    /// @return the problems, in the order of the plugins
    public List<PluginProblem> problems() {
        return this.problems;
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
