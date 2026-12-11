package name.ulbricht.albedo.ui;

import java.lang.module.ModuleDescriptor;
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
import name.ulbricht.albedo.spi.Language;
import name.ulbricht.albedo.theme.ThemeManager;

/// The dialog "About Albedo": version, versions of Java and JavaFX, and the language modules found on the
/// module path with their extensions, module name and version.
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
            content.getChildren().add(new Label(describe(language)));
        }
        return content;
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
