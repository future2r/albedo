package name.ulbricht.albedo.theme;

import static name.ulbricht.albedo.FxTesting.onFx;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;

import javafx.scene.Scene;
import javafx.scene.control.DialogPane;
import javafx.stage.Stage;
import javafx.stage.WindowEvent;

import org.junit.jupiter.api.Test;

final class ThemeManagerTest {

    @Test
    void aDialogFollowsTheThemeOnlyWhileItIsShown() throws Exception {
        final var dark = onFx(() -> {
            final var themes = new ThemeManager(Theme.LIGHT);
            final var pane = new DialogPane();
            themes.install(pane);
            // the window is never shown; its events are fired by hand
            final var stage = new Stage();
            stage.setScene(new Scene(pane));
            themes.themeProperty().set(Theme.DARK);
            final var shown = isDark(pane);
            stage.fireEvent(new WindowEvent(stage, WindowEvent.WINDOW_HIDDEN));
            themes.themeProperty().set(Theme.LIGHT);
            final var hidden = isDark(pane);
            stage.fireEvent(new WindowEvent(stage, WindowEvent.WINDOW_SHOWING));
            final var again = isDark(pane);
            return List.of(shown, hidden, again);
        });
        assertEquals(List.of(true, true, false), dark, "dark while shown, unchanged while hidden, light again");
    }

    private static boolean isDark(final DialogPane pane) {
        return pane.getStyleClass().contains(ThemeManager.DARK);
    }
}
