package name.ulbricht.albedo.status;

import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;

import name.ulbricht.albedo.tabs.EditorTabs;

/// The status bar below the editors; its fields on the right describe the selected document.
public final class StatusBar extends HBox {

    /// Creates the status bar.
    ///
    /// @param tabs the open documents
    public StatusBar(final EditorTabs tabs) {
        getStyleClass().add("status-bar");
        final var space = new Region();
        HBox.setHgrow(space, Priority.ALWAYS);
        getChildren().addAll(space, new PositionField(tabs.selectedProperty()), new SeparatorField(tabs),
                new EncodingField(tabs));
    }
}
