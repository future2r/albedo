package name.ulbricht.albedo.ui;

import java.lang.module.ModuleDescriptor;
import java.nio.file.Path;
import java.util.Optional;

import javafx.scene.control.ButtonType;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.image.ImageView;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import javafx.stage.Window;

import name.ulbricht.albedo.Messages;
import name.ulbricht.albedo.core.language.LanguageRegistry;
import name.ulbricht.albedo.core.language.PluginProblem;
import name.ulbricht.albedo.spi.Language;
import name.ulbricht.albedo.theme.ThemeManager;

/// The dialog "About Albedo": version, versions of Java and JavaFX, the languages with their extensions, module
/// name, version and plugin, and the plugins that were not loaded.
final class AboutDialog {

    private static final double ICON = 64;

    private AboutDialog() {
    }

    /// Shows the dialog and waits until it is closed.
    ///
    /// @param owner the window that owns the dialog
    /// @param themes the theme manager, for the colours of the dialog
    /// @param languages the languages to list
    static void show(final Window owner, final ThemeManager themes, final LanguageRegistry languages) {
        final var dialog = new Dialog<Void>();
        dialog.initOwner(owner);
        dialog.setTitle(Messages.get("about.title"));
        final var pane = dialog.getDialogPane();
        themes.install(pane);
        pane.getButtonTypes().add(ButtonType.CLOSE);
        pane.setContent(content(languages));
        dialog.showAndWait();
    }

    /// Builds the content of the dialog.
    ///
    /// @param languages the languages to list
    /// @return the content
    static VBox content(final LanguageRegistry languages) {
        final var name = new Label(Messages.get("app.title"));
        name.getStyleClass().add("about-name");
        final var version = Optional.ofNullable(AboutDialog.class.getModule().getDescriptor())
                .flatMap(ModuleDescriptor::rawVersion)
                .map(raw -> Messages.format("about.version", raw))
                .orElse(Messages.get("about.version.unknown"));
        final var runtime = Messages.format("about.runtime", Runtime.version(),
                System.getProperty("javafx.runtime.version", "?"));
        final var head = new VBox(name, new Label(version), new Label(runtime));
        head.getStyleClass().add("about-head");
        final var icon = new ImageView(AppIcons.image(128));
        icon.setFitWidth(ICON);
        icon.setFitHeight(ICON);
        final var top = new HBox(icon, head);
        top.getStyleClass().add("about-top");

        final var caption = new Label(Messages.get("about.languages"));
        caption.getStyleClass().add("about-caption");
        final var content = new VBox(top, caption);
        content.getStyleClass().add("about");
        if (languages.languages().isEmpty()) {
            content.getChildren().add(new Label(Messages.get("about.languages.none")));
        }
        for (final var language : languages.languages()) {
            final var source = new Label(source(language));
            source.getStyleClass().add("about-source");
            content.getChildren().addAll(new Label(describe(language)), source);
        }
        if (!languages.problems().isEmpty()) {
            final var problems = new Label(Messages.get("about.problems"));
            problems.getStyleClass().add("about-caption");
            content.getChildren().add(problems);
            for (final var problem : languages.problems()) {
                final var label = new Label(describe(problem));
                label.getStyleClass().add("about-problem");
                label.setWrapText(true);
                content.getChildren().add(label);
            }
        }
        return content;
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
}
