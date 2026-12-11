package name.ulbricht.albedo.status;

import javafx.beans.value.ObservableValue;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;

import name.ulbricht.albedo.tabs.EditorTab;

/// The status bar below the editors; its fields on the right describe the selected document.
public final class StatusBar extends HBox {

    /// Creates the status bar.
    ///
    /// @param selected the selected document, `null` while none is open
    public StatusBar(final ObservableValue<EditorTab> selected) {
        getStyleClass().add("status-bar");
        final var space = new Region();
        HBox.setHgrow(space, Priority.ALWAYS);
        getChildren().addAll(space, new PositionField(selected));
    }
}
