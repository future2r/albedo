package name.ulbricht.albedo.core.language;

import java.nio.file.Path;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

import name.ulbricht.albedo.spi.Language;

/// A plugin as Albedo found it: an entry of the plugin folder, or the languages built into the application.
///
/// @param path the file or folder of the plugin in the plugin folder, or empty for the languages built into the
///     application
/// @param modules the modules of the plugin, empty if they cannot be read
/// @param languages the languages the plugin brings; empty unless it was loaded
/// @param state whether the plugin was loaded, switched off or refused
/// @param switchable whether the user can switch the plugin off and on: every entry of the plugin folder can, the
///     built-in languages and a plugin folder that cannot be listed cannot
public record Plugin(Optional<Path> path, List<ModuleVersion> modules, List<Language> languages, State state,
        boolean switchable) {

    /// Checks the plugin and copies the lists.
    ///
    /// @param path the file or folder, or empty for the built-in languages
    /// @param modules the modules
    /// @param languages the languages
    /// @param state the state
    /// @param switchable whether the user can switch the plugin
    /// @throws IllegalArgumentException if a plugin without a path is switchable
    public Plugin {
        Objects.requireNonNull(path);
        Objects.requireNonNull(state);
        if (switchable && path.isEmpty()) {
            throw new IllegalArgumentException("A plugin without a path cannot be switched");
        }
        modules = List.copyOf(modules);
        languages = List.copyOf(languages);
    }

    /// Creates a plugin that can be switched if it has a path.
    ///
    /// @param path the file or folder, or empty for the built-in languages
    /// @param modules the modules
    /// @param languages the languages
    /// @param state the state
    public Plugin(final Optional<Path> path, final List<ModuleVersion> modules, final List<Language> languages,
            final State state) {
        this(path, modules, languages, state, path.isPresent());
    }

    /// Returns the name that identifies the plugin in the plugin folder and in the settings.
    ///
    /// @return the file name of the plugin, or empty for the built-in languages
    public Optional<String> fileName() {
        return this.path.map(file -> file.getFileName().toString());
    }

    /// A module of a plugin.
    ///
    /// @param name the name of the module
    /// @param version the version of the module, if its descriptor has one
    public record ModuleVersion(String name, Optional<String> version) {

        /// Checks the module.
        ///
        /// @param name the name
        /// @param version the version
        public ModuleVersion {
            Objects.requireNonNull(name);
            Objects.requireNonNull(version);
        }
    }

    /// Whether a plugin was loaded.
    public sealed interface State {
    }

    /// The plugin was loaded, and its languages are available.
    public record Loaded() implements State {
    }

    /// The user switched the plugin off: none of its code was run.
    public record Disabled() implements State {
    }

    /// The plugin was not loaded.
    ///
    /// @param problem why
    public record Failed(PluginProblem problem) implements State {

        /// Checks the state.
        ///
        /// @param problem why the plugin was not loaded
        public Failed {
            Objects.requireNonNull(problem);
        }
    }
}
