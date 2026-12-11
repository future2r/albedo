package name.ulbricht.albedo.status;

import java.util.Optional;

import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;

import name.ulbricht.albedo.core.task.TaskService;
import name.ulbricht.albedo.tabs.EditorTabs;

/// The status bar below the editors: on the left the running tasks, on the right fields that describe the selected
/// document.
public final class StatusBar extends HBox {

    /// Creates the status bar.
    ///
    /// @param tabs the open documents
    /// @param tasks the work that runs in the background
    public StatusBar(final EditorTabs tabs, final TaskService tasks) {
        getStyleClass().add("status-bar");
        final var space = new Region();
        HBox.setHgrow(space, Priority.ALWAYS);
        final var position = new PositionField(tabs.selectedProperty());
        // a click on the position goes to another line
        position.setOnMouseClicked(_ -> Optional.ofNullable(tabs.selectedProperty().get())
                .ifPresent(tabs::goToLine));
        getChildren().addAll(new TaskField(tasks), space, new MarksField(tabs),
                position, new SeparatorField(tabs), new EncodingField(tabs),
                new LanguageField(tabs));
    }

    /// Shows a notice on the left, after the running tasks; a click on it runs an action.
    ///
    /// @param text the notice
    /// @param action what a click does
    public void notice(final String text, final Runnable action) {
        final var notice = new Label(text);
        notice.getStyleClass().add("status-notice");
        notice.setOnMouseClicked(_ -> action.run());
        getChildren().add(1, notice);
    }
}
