package name.ulbricht.albedo.status;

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
        getChildren().addAll(new TaskField(tasks), space, new MarksField(tabs),
                new PositionField(tabs.selectedProperty()), new SeparatorField(tabs), new EncodingField(tabs),
                new LanguageField(tabs));
    }
}
