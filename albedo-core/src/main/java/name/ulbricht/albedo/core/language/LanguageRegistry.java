package name.ulbricht.albedo.core.language;

import java.lang.module.ModuleDescriptor;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.ServiceLoader;
import java.util.Set;

import name.ulbricht.albedo.spi.Language;

/// The languages Albedo knows, ordered by their identifier, and the plugins they come from.
public final class LanguageRegistry {

    private final List<Plugin> plugins;
    private final List<Language> languages;
    private final Optional<Path> pluginFolder;

    /// Creates a registry of the given languages, without plugins: they count as built into the application.
    ///
    /// @param languages the languages
    /// @throws IllegalArgumentException if two languages have the same identifier
    public LanguageRegistry(final Collection<? extends Language> languages) {
        this(builtInPlugin(languages).stream().toList(), Optional.empty());
    }

    /// Creates a registry of plugins; the languages are those of the plugins that were loaded.
    ///
    /// @param plugins the plugins, the languages built into the application among them
    /// @param pluginFolder the folder the plugins come from, if there is one
    /// @throws IllegalArgumentException if two languages have the same identifier
    public LanguageRegistry(final List<Plugin> plugins, final Optional<Path> pluginFolder) {
        this.plugins = List.copyOf(plugins);
        this.pluginFolder = pluginFolder;
        final var sorted = new ArrayList<Language>();
        this.plugins.forEach(plugin -> sorted.addAll(plugin.languages()));
        final var ids = new HashSet<String>();
        for (final var language : sorted) {
            if (!ids.add(language.id())) {
                throw new IllegalArgumentException("Two languages with the id " + language.id());
            }
        }
        sorted.sort(Comparator.comparing(Language::id));
        this.languages = List.copyOf(sorted);
    }

    /// Creates a registry of the language modules on the module path.
    ///
    /// @return the registry
    public static LanguageRegistry load() {
        return new LanguageRegistry(builtIn());
    }

    /// Creates a registry of the language modules on the module path and of the plugins in a folder, none of them
    /// switched off. Reads files, so it must not run on the thread of the user interface.
    ///
    /// @param pluginFolder the plugin folder; it need not exist
    /// @return the registry
    public static LanguageRegistry load(final Path pluginFolder) {
        return load(pluginFolder, Set.of());
    }

    /// Creates a registry of the language modules on the module path and of the plugins in a folder. A plugin that
    /// cannot be loaded is left out and kept with its problem; a plugin that is switched off is not loaded at all.
    /// Reads files, so it must not run on the thread of the user interface.
    ///
    /// @param pluginFolder the plugin folder; it need not exist
    /// @param disabled the file names of the plugins that are switched off
    /// @return the registry
    public static LanguageRegistry load(final Path pluginFolder, final Set<String> disabled) {
        final var builtIn = builtIn();
        final var plugins = new ArrayList<Plugin>();
        builtInPlugin(builtIn).ifPresent(plugins::add);
        plugins.addAll(PluginLoader.load(pluginFolder, builtIn, disabled).plugins());
        return new LanguageRegistry(plugins, Optional.of(pluginFolder));
    }

    private static List<Language> builtIn() {
        return ServiceLoader.load(Language.class).stream()
                .filter(provider -> provider.type().getModule().getLayer() == ModuleLayer.boot()
                        || !provider.type().getModule().isNamed())
                .map(ServiceLoader.Provider::get)
                .toList();
    }

    // the languages of the application as one plugin without a path, or none if there are no such languages
    private static Optional<Plugin> builtInPlugin(final Collection<? extends Language> languages) {
        if (languages.isEmpty()) {
            return Optional.empty();
        }
        final var modules = languages.stream()
                .map(language -> language.getClass().getModule())
                .filter(Module::isNamed)
                .distinct()
                .map(module -> new Plugin.ModuleVersion(module.getName(),
                        Optional.ofNullable(module.getDescriptor()).flatMap(ModuleDescriptor::rawVersion)))
                .sorted(Comparator.comparing(Plugin.ModuleVersion::name))
                .toList();
        return Optional.of(new Plugin(Optional.empty(), modules, List.copyOf(languages), new Plugin.Loaded()));
    }

    // the problems of the plugins that were not loaded, in their order
    static List<PluginProblem> problems(final List<Plugin> plugins) {
        return plugins.stream()
                .<PluginProblem>mapMulti((plugin, problems) -> {
                    if (plugin.state() instanceof Plugin.Failed(final var problem)) {
                        problems.accept(problem);
                    }
                })
                .toList();
    }

    /// Returns the folder the plugins come from.
    ///
    /// @return the folder, or empty if the languages come only from the module path
    public Optional<Path> pluginFolder() {
        return this.pluginFolder;
    }

    /// Returns the plugins: first the languages built into the application, if there are any, then the entries of
    /// the plugin folder in the order of their paths.
    ///
    /// @return the plugins, loaded, switched off or refused
    public List<Plugin> plugins() {
        return this.plugins;
    }

    /// Returns the plugins that were not loaded.
    ///
    /// @return the problems, in the order of the plugins
    public List<PluginProblem> problems() {
        return problems(this.plugins);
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
