package name.ulbricht.albedo.status;

import java.util.ArrayList;
import java.util.List;

import javafx.scene.control.MenuItem;

import name.ulbricht.albedo.Messages;
import name.ulbricht.albedo.editor.Mark;
import name.ulbricht.albedo.spi.Severity;
import name.ulbricht.albedo.tabs.EditorTabs;

/// The number of problems marked in the selected document, shown only if there are any; its menu lists them and
/// moves the caret to one.
final class MarksField extends MenuField {

    /// The style class of the field while the document has errors.
    static final String ERRORS = "has-errors";

    /// How many problems the menu lists.
    static final int LISTED = 20;

    MarksField(final EditorTabs tabs) {
        super(() -> items(tabs));
        getStyleClass().add("marks-field");
        final var marks = tabs.selectedProperty().flatMap(tab -> tab.editor().marksProperty()).orElse(List.of());
        visibleProperty().bind(marks.map(list -> !list.isEmpty()));
        managedProperty().bind(visibleProperty());
        textProperty().bind(marks.map(MarksField::text));
        marks.subscribe(list -> {
            final var errors = count(list, Severity.ERROR) > 0;
            if (errors && !getStyleClass().contains(ERRORS)) {
                getStyleClass().add(ERRORS);
            } else if (!errors) {
                getStyleClass().remove(ERRORS);
            }
        });
    }

    /// Returns the text of the field.
    ///
    /// @param marks the marks of the document
    /// @return the numbers of errors and warnings
    static String text(final List<Mark> marks) {
        return Messages.format("status.marks", count(marks, Severity.ERROR), count(marks, Severity.WARNING));
    }

    /// Returns the menu: the first problems, each moving the caret to it.
    ///
    /// @param tabs the open documents
    /// @return the items
    static List<MenuItem> items(final EditorTabs tabs) {
        final var tab = tabs.selectedProperty().get();
        if (tab == null) {
            return List.of();
        }
        final var marks = tab.editor().marksProperty().get();
        final var items = new ArrayList<MenuItem>();
        for (final var mark : marks.subList(0, Math.min(LISTED, marks.size()))) {
            final var item = new MenuItem(Messages.format("status.mark", String.valueOf(mark.line() + 1),
                    mark.message()));
            item.getStyleClass().add(mark.styleClass());
            item.setMnemonicParsing(false);
            item.setOnAction(_ -> tab.editor().moveTo(mark.line(), mark.start()));
            items.add(item);
        }
        if (marks.size() > LISTED) {
            final var more = new MenuItem(Messages.format("status.marks.more", marks.size() - LISTED));
            more.setDisable(true);
            items.add(more);
        }
        return items;
    }

    private static long count(final List<Mark> marks, final Severity severity) {
        return marks.stream().filter(mark -> mark.severity() == severity).count();
    }
}
