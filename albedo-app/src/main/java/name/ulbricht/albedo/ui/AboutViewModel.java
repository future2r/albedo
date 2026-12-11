package name.ulbricht.albedo.ui;

import java.lang.module.ModuleDescriptor;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

import name.ulbricht.albedo.Messages;
import name.ulbricht.albedo.core.language.LanguageRegistry;
import name.ulbricht.albedo.core.language.PluginProblem;
import name.ulbricht.albedo.spi.Language;

/// The view model of the dialog "About Albedo": the version, the versions of Java and JavaFX, the languages with
/// their extensions, module name, version and plugin, and the plugins that were not loaded.
final class AboutViewModel {

    private final LanguageRegistry languages;

    /// Creates the view model.
    ///
    /// @param languages the languages to list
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

    /// Returns the languages.
    ///
    /// @return a description and where it comes from for each language, in the order of the registry
    List<Entry> languages() {
        return this.languages.languages().stream().map(language -> new Entry(describe(language), source(language)))
                .toList();
    }

    /// Returns the plugins that were not loaded.
    ///
    /// @return a description of each problem
    List<String> problems() {
        return this.languages.problems().stream().map(AboutViewModel::describe).toList();
    }

    /// Describes a plugin that was not loaded: its file and the reason.
    ///
    /// @param problem the problem
    /// @return the text
    static String describe(final PluginProblem problem) {
        final var key = switch (problem.kind()) {
            case UNREADABLE -> "plugin.unreadable";
            case UNRESOLVED -> "plugin.unresolved";
            case DUPLICATE_MODULE -> "plugin.duplicateModule";
            case DUPLICATE_LANGUAGE -> "plugin.duplicateLanguage";
            case NO_LANGUAGE -> "plugin.noLanguage";
            case FAILED -> "plugin.failed";
        };
        return Messages.format("about.problem", problem.path().getFileName(), Messages.format(key, problem.detail()));
    }

    // where a language comes from: the file of its plugin, or the application itself
    private static String source(final Language language) {
        final var module = language.getClass().getModule();
        final var layer = module.getLayer();
        if (layer == null || layer == ModuleLayer.boot()) {
            return Messages.get("about.builtIn");
        }
        return layer.configuration().findModule(module.getName())
                .flatMap(resolved -> resolved.reference().location())
                .map(location -> Messages.format("about.plugin", Path.of(location).getFileName()))
                .orElse(Messages.get("about.builtIn"));
    }

    private static String describe(final Language language) {
        final var extensions = language.extensions().stream().sorted().map(extension -> "." + extension).toList();
        final var names = String.join(", ", extensions);
        final var module = language.getClass().getModule();
        if (!module.isNamed()) {
            return Messages.format("about.language.unnamed", language.displayName(), names);
        }
        final var version = Optional.ofNullable(module.getDescriptor())
                .flatMap(ModuleDescriptor::rawVersion)
                .orElse("");
        return Messages.format("about.language", language.displayName(), names, module.getName(), version).strip();
    }

    /// A language as the dialog lists it.
    ///
    /// @param description its name, extensions, module and version
    /// @param source the plugin it comes from, or that it is built in
    record Entry(String description, String source) {
    }
}
