package name.ulbricht.albedo.status;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;

import javafx.scene.control.MenuItem;
import javafx.scene.control.RadioMenuItem;
import javafx.scene.control.ToggleGroup;

import name.ulbricht.albedo.Messages;
import name.ulbricht.albedo.core.text.LineSeparator;
import name.ulbricht.albedo.tabs.EditorTab;
import name.ulbricht.albedo.tabs.EditorTabs;

/// The line separator of the selected document; its menu chooses another one.
final class SeparatorField extends MenuField {

    SeparatorField(final EditorTabs tabs) {
        super(() -> items(tabs));
        final var selected = tabs.selectedProperty();
        visibleProperty().bind(selected.isNotNull());
        managedProperty().bind(visibleProperty());
        selected.subscribe(this::show);
        selected.flatMap(EditorTab::lineSeparatorProperty).subscribe(_ -> show(selected.get()));
        selected.flatMap(EditorTab::mixedSeparatorsProperty).subscribe(_ -> show(selected.get()));
    }

    private void show(final EditorTab tab) {
        setText(tab == null ? "" : text(tab.lineSeparatorProperty().get(), tab.mixedSeparatorsProperty().get()));
    }

    /// Describes the line separator of a document.
    ///
    /// @param separator the line separator
    /// @param mixed whether the file has more than one kind of separator
    /// @return the text of the field
    static String text(final LineSeparator separator, final boolean mixed) {
        return mixed ? Messages.format("status.separator.mixed", separator.name()) : separator.name();
    }

    private static List<MenuItem> items(final EditorTabs tabs) {
        final var tab = tabs.selectedProperty().get();
        if (tab == null) {
            return List.of();
        }
        final var group = new ToggleGroup();
        return Arrays.stream(LineSeparator.values()).<MenuItem>map(separator -> {
            final var item = new RadioMenuItem(Messages.get("separator." + separator.name().toLowerCase(Locale.ROOT)));
            item.setToggleGroup(group);
            item.setSelected(separator == tab.lineSeparatorProperty().get() && !tab.mixedSeparatorsProperty().get());
            item.setOnAction(_ -> tabs.changeLineSeparator(tab, separator));
            return item;
        }).toList();
    }
}
