package name.ulbricht.albedo.status;

import java.util.List;
import java.util.function.Supplier;

import javafx.geometry.Side;
import javafx.scene.control.ContextMenu;
import javafx.scene.control.Label;
import javafx.scene.control.MenuItem;

/// A field of the status bar that opens a menu when it is clicked.
abstract class MenuField extends Label {

    private final Supplier<List<MenuItem>> items;

    MenuField(final Supplier<List<MenuItem>> items) {
        this.items = items;
        getStyleClass().addAll("status-field", "status-menu-field");
        setOnMouseClicked(_ -> {
            final var menu = new ContextMenu();
            menu.getItems().setAll(this.items.get());
            menu.show(this, Side.TOP, 0, 0);
        });
    }
}
