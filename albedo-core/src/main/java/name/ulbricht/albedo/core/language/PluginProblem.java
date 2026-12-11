package name.ulbricht.albedo.core.language;

import java.nio.file.Path;
import java.util.Objects;

/// A plugin that was not loaded, and why.
///
/// @param path the file or folder of the plugin in the plugin folder
/// @param kind what went wrong
/// @param detail the module or language the problem is about, or the message of the error
public record PluginProblem(Path path, Kind kind, String detail) {

    /// Checks the problem.
    ///
    /// @param path the file or folder of the plugin
    /// @param kind what went wrong
    /// @param detail the module, the language or the message
    public PluginProblem {
        Objects.requireNonNull(path);
        Objects.requireNonNull(kind);
        Objects.requireNonNull(detail);
    }

    /// What went wrong with a plugin.
    public enum Kind {

        /// The plugin is not a module or a folder of modules, or it cannot be read.
        UNREADABLE,

        /// A module the plugin needs is missing, such as a module of the JDK the application does not contain.
        UNRESOLVED,

        /// Another plugin, or the application, has a module of the same name; the detail is the name.
        DUPLICATE_MODULE,

        /// Another plugin, or the application, has a language of the same identifier; the detail is the identifier.
        DUPLICATE_LANGUAGE,

        /// The plugin brings no language.
        NO_LANGUAGE,

        /// The modules or the languages of the plugin could not be created.
        FAILED
    }
}
