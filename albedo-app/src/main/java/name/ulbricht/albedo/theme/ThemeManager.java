package name.ulbricht.albedo.theme;

import java.util.List;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicReference;

import javafx.application.ColorScheme;
import javafx.application.Platform;
import javafx.beans.binding.Bindings;
import javafx.beans.binding.BooleanBinding;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.DialogPane;
import javafx.scene.layout.Region;
import javafx.stage.WindowEvent;

/// Applies the Albedo stylesheet and switches between the light and the dark colours.
///
/// The stylesheet `albedo.css` builds on Modena; the style class `dark` on the root of a scene (or on
/// a dialog pane) selects the dark colours. With [Theme#SYSTEM] the colour scheme of the operating
/// system decides, also when it changes while Albedo runs.
public final class ThemeManager {

    /// The style class of a root in the dark theme.
    public static final String DARK = "dark";

    /// The style class of the icon that an alert, or a dialog of JavaFX that asks for a choice or a text, gets in
    /// place of the pictures of Modena; the stylesheet draws it in the colour of the kind of the dialog.
    public static final String DIALOG_ICON = "dialog-icon";

    // the style classes of the dialog panes that get an icon
    private static final List<String> WITH_ICON = List.of("alert", "choice-dialog", "text-input-dialog");

    private static final String STYLESHEET = Objects.requireNonNull(
            ThemeManager.class.getResource("/name/ulbricht/albedo/albedo.css"), "albedo.css").toExternalForm();

    private final ObjectProperty<Theme> theme;
    private final BooleanBinding dark;

    /// Creates a theme manager.
    ///
    /// @param initial the theme to start with
    public ThemeManager(final Theme initial) {
        this.theme = new SimpleObjectProperty<>(this, "theme", initial);
        this.dark = Bindings.createBooleanBinding(
                () -> switch (Objects.requireNonNullElse(this.theme.get(), Theme.SYSTEM)) {
                    case LIGHT -> false;
                    case DARK -> true;
                    case SYSTEM -> Platform.getPreferences().getColorScheme() == ColorScheme.DARK;
                },
                this.theme, Platform.getPreferences().colorSchemeProperty());
    }

    /// The chosen theme.
    ///
    /// @return the property of the theme
    public ObjectProperty<Theme> themeProperty() {
        return this.theme;
    }

    /// Whether the dark colours are in effect.
    ///
    /// @return a binding that is `true` while the theme is dark
    public BooleanBinding darkProperty() {
        return this.dark;
    }

    /// Styles a scene: adds the stylesheet and keeps the style class of its root in step with the theme.
    ///
    /// @param scene the scene
    public void install(final Scene scene) {
        scene.getStylesheets().add(STYLESHEET);
        this.dark.subscribe(value -> mark(scene.getRoot(), value));
    }

    /// Styles a dialog pane like a scene; the pane follows the theme while the dialog is open. A hidden dialog no
    /// longer follows it, so the theme does not keep it in memory; shown again, it follows it again. An alert, or a
    /// dialog of JavaFX that asks for a choice or a text, gets the icon [#DIALOG_ICON] unless it has a graphic of its
    /// own.
    ///
    /// @param pane the dialog pane
    public void install(final DialogPane pane) {
        pane.getStylesheets().add(STYLESHEET);
        if (pane.getGraphic() == null && pane.getStyleClass().stream().anyMatch(WITH_ICON::contains)) {
            final var icon = new Region();
            icon.getStyleClass().add(DIALOG_ICON);
            pane.setGraphic(icon);
        }
        final var subscription = new AtomicReference<>(this.dark.subscribe(value -> mark(pane, value)));
        pane.sceneProperty().flatMap(Scene::windowProperty).subscribe(window -> {
            if (window != null) {
                window.addEventHandler(WindowEvent.WINDOW_SHOWING, _ -> {
                    subscription.get().unsubscribe();
                    subscription.set(this.dark.subscribe(value -> mark(pane, value)));
                });
                window.addEventHandler(WindowEvent.WINDOW_HIDDEN, _ -> subscription.get().unsubscribe());
            }
        });
    }

    private static void mark(final Parent node, final boolean dark) {
        node.getStyleClass().remove(DARK);
        if (dark) {
            node.getStyleClass().add(DARK);
        }
    }
}
