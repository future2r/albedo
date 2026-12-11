package name.ulbricht.albedo.core.language;

import java.io.IOException;
import java.lang.module.FindException;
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
import java.util.Optional;
import java.util.ServiceConfigurationError;
import java.util.ServiceLoader;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import name.ulbricht.albedo.core.language.PluginProblem.Kind;
import name.ulbricht.albedo.spi.Language;

/// Loads the languages of a plugin folder. Every entry of the folder is one plugin: a modular JAR, an exploded
/// module, or a folder of modules that belong together. Each plugin gets a module layer of its own above the boot
/// layer, so a broken plugin harms no other; plugins cannot use each other.
final class PluginLoader {

    // as the Language interface asks: lower case letters, digits and hyphens
    private static final Pattern IDENTIFIER = Pattern.compile("[a-z0-9-]+");
    // without the dot and in lower case
    private static final Pattern EXTENSION = Pattern.compile("[^\\s./\\\\]+");

    /// The languages that were loaded and the plugins that were not.
    ///
    /// @param languages the languages of the plugins that were loaded
    /// @param problems the plugins that were not loaded
    record Result(List<Language> languages, List<PluginProblem> problems) {
    }

    private PluginLoader() {
    }

    /// Loads the plugins of a folder. A folder that does not exist has no plugins.
    ///
    /// @param folder the plugin folder
    /// @param builtIn the languages of the application, whose identifiers a plugin may not use again
    /// @return the languages and the problems
    static Result load(final Path folder, final Collection<? extends Language> builtIn) {
        final var problems = new ArrayList<PluginProblem>();
        final List<Path> entries;
        try (var list = Files.list(folder)) {
            entries = list.filter(PluginLoader::isPlugin).sorted().toList();
        } catch (final IOException e) {
            if (Files.exists(folder)) {
                problems.add(new PluginProblem(folder, Kind.UNREADABLE, String.valueOf(e.getMessage())));
            }
            return new Result(List.of(), problems);
        }

        // the modules of each plugin
        final var modules = new LinkedHashMap<Path, Set<String>>();
        for (final var entry : entries) {
            try {
                modules.put(entry, ModuleFinder.of(entry).findAll().stream()
                        .map(ModuleReference::descriptor)
                        .map(descriptor -> descriptor.name())
                        .collect(Collectors.toSet()));
            } catch (final FindException e) {
                problems.add(new PluginProblem(entry, Kind.UNREADABLE, String.valueOf(e.getMessage())));
            }
        }
        rejectDuplicateModules(modules, problems);

        // the languages of each plugin, in a layer of its own
        final var languages = new LinkedHashMap<Path, List<Language>>();
        for (final var plugin : modules.entrySet()) {
            languages(plugin.getKey(), plugin.getValue(), problems).ifPresent(found -> {
                if (found.isEmpty()) {
                    problems.add(new PluginProblem(plugin.getKey(), Kind.NO_LANGUAGE, ""));
                } else {
                    languages.put(plugin.getKey(), found);
                }
            });
        }
        rejectDuplicateLanguages(languages, builtIn, problems);
        problems.sort(Comparator.comparing(PluginProblem::path));
        return new Result(languages.values().stream().flatMap(List::stream).toList(), problems);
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
                problems.add(new PluginProblem(plugin.getKey(), Kind.DUPLICATE_MODULE, duplicate.get()));
                iterator.remove();
            }
        }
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
            problems.add(new PluginProblem(plugin, Kind.UNRESOLVED, String.valueOf(e.getMessage())));
            return Optional.empty();
        } catch (final LayerInstantiationException | SecurityException e) {
            problems.add(new PluginProblem(plugin, Kind.FAILED, String.valueOf(e.getMessage())));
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
            problems.add(new PluginProblem(plugin, Kind.FAILED, String.valueOf(e.getMessage())));
            return Optional.empty();
        }
    }

    // what the registry, the resolver and the settings rely on: the identifier names a node of the preferences
    private static void check(final Language language) {
        final var name = language.getClass().getName();
        if (language.id() == null || language.displayName() == null || language.extensions() == null) {
            throw new IllegalStateException(name + " has no identifier, name or extensions");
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
                problems.add(new PluginProblem(plugin.getKey(), Kind.DUPLICATE_LANGUAGE, duplicate.get()));
                iterator.remove();
            }
        }
    }
}
