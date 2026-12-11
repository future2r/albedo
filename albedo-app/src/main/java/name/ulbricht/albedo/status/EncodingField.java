package name.ulbricht.albedo.status;

import java.util.List;

import javafx.scene.control.CheckMenuItem;
import javafx.scene.control.MenuItem;
import javafx.scene.control.SeparatorMenuItem;

import name.ulbricht.albedo.Messages;
import name.ulbricht.albedo.core.text.Bom;
import name.ulbricht.albedo.core.text.Encoding;
import name.ulbricht.albedo.tabs.EditorTab;
import name.ulbricht.albedo.tabs.EditorTabs;

/// The charset of the selected document; its menu reopens or saves the document in another charset and
/// switches the byte order mark.
final class EncodingField extends MenuField {

    EncodingField(final EditorTabs tabs) {
        super(() -> items(tabs));
        final var selected = tabs.selectedProperty();
        visibleProperty().bind(selected.isNotNull());
        managedProperty().bind(visibleProperty());
        textProperty().bind(selected.flatMap(EditorTab::encodingProperty).map(EncodingField::text).orElse(""));
    }

    /// Describes an encoding: the name of the charset, and whether the file starts with a byte order mark.
    ///
    /// @param encoding the encoding
    /// @return the text of the field
    static String text(final Encoding encoding) {
        final var name = encoding.charset().name();
        return encoding.bom() ? Messages.format("status.encoding.bom", name) : name;
    }

    private static List<MenuItem> items(final EditorTabs tabs) {
        final var tab = tabs.selectedProperty().get();
        if (tab == null) {
            return List.of();
        }
        final var reopen = new MenuItem(Messages.get("menu.encoding.reopen"));
        reopen.setDisable(tab.document().path().isEmpty());
        reopen.setOnAction(_ -> tabs.reopenWithEncoding(tab));
        final var save = new MenuItem(Messages.get("menu.encoding.save"));
        save.setOnAction(_ -> tabs.saveWithEncoding(tab));
        final var encoding = tab.encodingProperty().get();
        final var bom = new CheckMenuItem(Messages.get("menu.encoding.bom"));
        bom.setSelected(encoding.bom());
        bom.setDisable(!Bom.supports(encoding.charset()));
        bom.setOnAction(_ -> tabs.changeByteOrderMark(tab, bom.isSelected()));
        return List.of(reopen, save, new SeparatorMenuItem(), bom);
    }
}
