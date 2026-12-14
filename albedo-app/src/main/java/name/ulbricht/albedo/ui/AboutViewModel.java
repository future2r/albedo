package name.ulbricht.albedo.ui;

import java.lang.module.ModuleDescriptor;
import java.util.Optional;

import name.ulbricht.albedo.Messages;
import name.ulbricht.albedo.core.language.LanguageRegistry;
import name.ulbricht.albedo.core.language.Plugin;

/// The view model of the dialog "About Albedo": the version, the versions of Java and JavaFX, and how many languages
/// and plugins there are; the plugins themselves are listed by the dialog "Plugins".
final class AboutViewModel {

    private final LanguageRegistry languages;

    /// Creates the view model.
    ///
    /// @param languages the languages and plugins to count
    AboutViewModel(final LanguageRegistry languages) {
        this.languages = languages;
    }

    /// Returns the version of Albedo.
    ///
    /// @return the text
    String version() {
        return Optional.ofNullable(AboutViewModel.class.getModule().getDescriptor())
                .flatMap(ModuleDescriptor::rawVersion)
                .map(raw -> Messages.format("about.version", raw))
                .orElse(Messages.get("about.version.unknown"));
    }

    /// Returns the versions of Java and JavaFX.
    ///
    /// @return the text
    String runtime() {
        return Messages.format("about.runtime", Runtime.version(), System.getProperty("javafx.runtime.version", "?"));
    }

    /// Returns how many languages there are, from how many plugins, and how many plugins were not loaded. Without a
    /// plugin folder the languages are built into the application, and the text says so instead of counting plugins.
    ///
    /// @return the text
    String summary() {
        final var languages = this.languages.languages().size();
        if (this.languages.pluginFolder().isEmpty()) {
            return Messages.format("about.summary.builtIn", languages);
        }
        // only the entries of the plugin folder count as plugins
        final var plugins = this.languages.plugins().stream()
                .filter(plugin -> plugin.path().isPresent() && plugin.state() instanceof Plugin.Loaded)
                .count();
        final var summary = Messages.format("about.summary", languages, plugins);
        final var problems = this.languages.problems().size();
        return problems == 0 ? summary : Messages.format("about.summary.problems", summary, problems);
    }

    /// Returns whether a plugin was not loaded because of a problem.
    ///
    /// @return whether there are problems
    boolean problems() {
        return !this.languages.problems().isEmpty();
    }
}
