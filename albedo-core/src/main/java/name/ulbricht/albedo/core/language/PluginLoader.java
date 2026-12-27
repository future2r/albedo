package name.ulbricht.albedo.core.language;

import java.io.IOException;
import java.lang.module.FindException;
import java.lang.module.ModuleDescriptor;
import java.lang.module.ModuleFinder;
import java.lang.module.ModuleReference;
import java.lang.module.ResolutionException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.ServiceConfigurationError;
import java.util.ServiceLoader;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import name.ulbricht.albedo.core.language.PluginProblem.Kind;
import name.ulbricht.albedo.core.log.Log;
import name.ulbricht.albedo.core.workspace.Folders;
import name.ulbricht.albedo.spi.Language;

/// Loads the languages of a plugin folder. Every entry of the folder is one plugin: a modular JAR, an exploded
/// module, or a folder of modules that belong together. Each plugin gets a module layer of its own above the boot
/// layer, so a broken plugin harms no other; plugins cannot use each other.
final class PluginLoader {

    // as the Language interface asks: lower case letters, digits and hyphens
    private static final Pattern IDENTIFIER = Pattern.compile("[a-z0-9-]+");
    // without the dot and in lower case
    private static final Pattern EXTENSION = Pattern.compile("[^\\s./\\\\]+");

    /// The plugins of the folder, in the order of their paths.
    ///
    /// @param plugins the plugins, loaded, switched off or refused
    record Result(List<Plugin> plugins) {

        /// Returns the languages of the plugins that were loaded.
        ///
        /// @return the languages, in the order of the plugins
        List<Language> languages() {
            return this.plugins.stream().flatMap(plugin -> plugin.languages().stream()).toList();
        }

        /// Returns the plugins that were not loaded.
        ///
        /// @return the problems, in the order of the plugins
        List<PluginProblem> problems() {
            return LanguageRegistry.problems(this.plugins);
        }
    }

    private PluginLoader() {
    }

    /// Loads the plugins of a folder. A folder that does not exist has no plugins. A plugin that is switched off is
    /// neither resolved nor instantiated, so none of its code runs; only its module descriptors are read, and it
    /// takes no part in the checks for modules and languages that come twice.
    ///
    /// @param folder the plugin folder
    /// @param builtIn the languages of the application, whose identifiers a plugin may not use again
    /// @param disabled the file names of the plugins that are switched off
    /// @return the plugins
    static Result load(final Path folder, final Collection<? extends Language> builtIn,
            final Set<String> disabled) {
        final List<Path> entries;
        try {
            entries = Folders.children(folder).stream().filter(PluginLoader::isPlugin).sorted().toList();
        } catch (final IOException e) {
            if (!Files.exists(folder)) {
                return new Result(List.of());
            }
            final var problem = failed(folder, Kind.UNREADABLE, e);
            // the folder is no plugin of its own, so it cannot be switched off
            return new Result(List.of(new Plugin(Optional.of(folder), List.of(), List.of(),
                    new Plugin.Failed(problem), false)));
        }

        // the modules of each plugin; those of a plugin that is switched off are only listed
        final var problems = new ArrayList<PluginProblem>();
        final var descriptors = new HashMap<Path, List<ModuleDescriptor>>();
        final var modules = new LinkedHashMap<Path, Set<String>>();
        for (final var entry : entries) {
            final var off = isOff(entry, disabled);
            try {
                final var found = descriptors(entry);
                descriptors.put(entry, found);
                if (!off) {
                    modules.put(entry, found.stream().map(ModuleDescriptor::name).collect(Collectors.toSet()));
                }
            } catch (final FindException e) {
                if (!off) {
                    problems.add(failed(entry, Kind.UNREADABLE, e));
                }
            }
        }
        rejectDuplicateModules(modules, problems);

        final var languages = languages(modules, problems);
        rejectDuplicateLanguages(languages, builtIn, problems);

        // each plugin has at most one problem: the first check it fails leaves it out of the others
        final var failed = new HashMap<Path, PluginProblem>();
        problems.forEach(problem -> failed.putIfAbsent(problem.path(), problem));
        return new Result(entries.stream().map(entry -> {
            final var versions = descriptors.getOrDefault(entry, List.of()).stream()
                    .map(descriptor -> new Plugin.ModuleVersion(descriptor.name(), descriptor.rawVersion()))
                    .toList();
            if (isOff(entry, disabled)) {
                return new Plugin(Optional.of(entry), versions, List.of(), new Plugin.Disabled());
            }
            if (failed.containsKey(entry)) {
                return new Plugin(Optional.of(entry), versions, List.of(), new Plugin.Failed(failed.get(entry)));
            }
            return new Plugin(Optional.of(entry), versions, languages.getOrDefault(entry, List.of()),
                    new Plugin.Loaded());
        }).toList());
    }

    private static boolean isOff(final Path plugin, final Set<String> disabled) {
        return disabled.contains(plugin.getFileName().toString());
    }

    // the modules of a plugin, by their names
    private static List<ModuleDescriptor> descriptors(final Path plugin) {
        final var found = ModuleFinder.of(plugin).findAll().stream()
                .map(ModuleReference::descriptor)
                .sorted(Comparator.comparing(ModuleDescriptor::name))
                .toList();
        final var automatic = found.stream().filter(ModuleDescriptor::isAutomatic).findFirst();
        if (automatic.isPresent()) {
            // a plain JAR, of which Java would make a module by its file name and its services
            throw new FindException("No module-info.class for " + automatic.get().name());
        }
        return found;
    }

    // the problem of a plugin that failed with an exception, which only the log keeps
    private static PluginProblem failed(final Path plugin, final Kind kind, final Throwable cause) {
        Log.application().error(plugin.toString(), "Plugin not loaded (" + kind + ")", cause);
        return new PluginProblem(plugin, kind, String.valueOf(cause.getMessage()));
    }

    // the problem of a plugin that is not loaded for what it contains
    private static PluginProblem refused(final Path plugin, final Kind kind, final String detail) {
        Log.application().error(plugin.toString(), "Plugin not loaded (" + kind + ")"
                + (detail.isEmpty() ? "" : ": " + detail));
        return new PluginProblem(plugin, kind, detail);
    }

    // a JAR or a folder; other files, such as a readme, are no plugins
    private static boolean isPlugin(final Path entry) {
        final var name = entry.getFileName().toString();
        return !name.startsWith(".")
                && (Files.isDirectory(entry) || name.toLowerCase(Locale.ROOT).endsWith(".jar"));
    }

    // a module name may appear only once: in one plugin and not in the application
    private static void rejectDuplicateModules(final Map<Path, Set<String>> modules,
            final List<PluginProblem> problems) {
        final var plugins = new HashMap<String, Integer>();
        modules.values().forEach(names -> names.forEach(name -> plugins.merge(name, 1, Integer::sum)));
        final var iterator = modules.entrySet().iterator();
        while (iterator.hasNext()) {
            final var plugin = iterator.next();
            final var duplicate = plugin.getValue().stream()
                    .filter(name -> plugins.get(name) > 1 || ModuleLayer.boot().findModule(name).isPresent())
                    .sorted()
                    .findFirst();
            if (duplicate.isPresent()) {
                problems.add(refused(plugin.getKey(), Kind.DUPLICATE_MODULE, duplicate.get()));
                iterator.remove();
            }
        }
    }

    // the languages of each plugin, in a layer of its own
    private static Map<Path, List<Language>> languages(final Map<Path, Set<String>> modules,
            final List<PluginProblem> problems) {
        final var languages = new HashMap<Path, List<Language>>();
        modules.forEach((plugin, names) -> languages(plugin, names, problems).ifPresent(found -> {
            if (found.isEmpty()) {
                problems.add(refused(plugin, Kind.NO_LANGUAGE, ""));
            } else {
                languages.put(plugin, found);
            }
        }));
        return languages;
    }

    // the languages a plugin brings, or empty if its modules cannot be loaded
    private static Optional<List<Language>> languages(final Path plugin, final Set<String> names,
            final List<PluginProblem> problems) {
        final var boot = ModuleLayer.boot();
        final ModuleLayer layer;
        try {
            final var configuration = boot.configuration().resolveAndBind(ModuleFinder.of(plugin),
                    ModuleFinder.of(), names);
            layer = boot.defineModulesWithOneLoader(configuration, ClassLoader.getSystemClassLoader());
        } catch (final FindException | ResolutionException e) {
            problems.add(failed(plugin, Kind.UNRESOLVED, e));
            return Optional.empty();
        } catch (final LayerInstantiationException | SecurityException e) {
            problems.add(failed(plugin, Kind.FAILED, e));
            return Optional.empty();
        }
        try {
            // the service loader also finds the languages of the layers above; only this layer's count
            final var found = ServiceLoader.load(layer, Language.class).stream()
                    .filter(provider -> provider.type().getModule().getLayer() == layer)
                    .map(ServiceLoader.Provider::get)
                    .toList();
            found.forEach(PluginLoader::check);
            return Optional.of(found);
        } catch (final ServiceConfigurationError | RuntimeException | LinkageError e) {
            // the code of a plugin may fail in any way; it must not keep Albedo from starting
            problems.add(failed(plugin, Kind.FAILED, e));
            return Optional.empty();
        }
    }

    // what the registry, the resolver and the settings rely on: the identifier names a node of the preferences
    private static void check(final Language language) {
        final var name = language.getClass().getName();
        if (language.id() == null || language.displayName() == null || language.extensions() == null) {
            throw new IllegalStateException(name + " has no identifier, name or extensions");
        }
        if (language.fileNames() == null || language.fileNames().stream().anyMatch(Objects::isNull)) {
            throw new IllegalStateException(name + " has no file names");
        }
        if (!IDENTIFIER.matcher(language.id()).matches()) {
            throw new IllegalStateException(name + " has an invalid identifier: " + language.id());
        }
        for (final var extension : language.extensions()) {
            // file names are compared in lower case
            if (!EXTENSION.matcher(extension).matches() || !extension.equals(extension.toLowerCase(Locale.ROOT))) {
                throw new IllegalStateException(name + " has an invalid extension: " + extension);
            }
        }
    }

    // a language identifier may appear only once: in one plugin and not in the application
    private static void rejectDuplicateLanguages(final Map<Path, List<Language>> languages,
            final Collection<? extends Language> builtIn, final List<PluginProblem> problems) {
        final var taken = builtIn.stream().map(Language::id).collect(Collectors.toSet());
        final var plugins = new HashMap<String, Integer>();
        languages.values().forEach(found -> found.stream().map(Language::id).collect(Collectors.toSet())
                .forEach(id -> plugins.merge(id, 1, Integer::sum)));
        final var iterator = languages.entrySet().iterator();
        while (iterator.hasNext()) {
            final var plugin = iterator.next();
            final var seen = new HashSet<String>();
            final var duplicate = plugin.getValue().stream()
                    .map(Language::id)
                    .filter(id -> !seen.add(id) || plugins.get(id) > 1 || taken.contains(id))
                    .sorted()
                    .findFirst();
            if (duplicate.isPresent()) {
                problems.add(refused(plugin.getKey(), Kind.DUPLICATE_LANGUAGE, duplicate.get()));
                iterator.remove();
            }
        }
    }
}
