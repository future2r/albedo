package name.ulbricht.albedo.problems;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import javafx.fxml.FXML;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.control.Label;
import javafx.scene.control.Tooltip;
import javafx.scene.control.TreeCell;
import javafx.scene.control.TreeItem;
import javafx.scene.control.TreeView;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.MouseButton;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;

import name.ulbricht.albedo.Messages;
import name.ulbricht.albedo.editor.Mark;
import name.ulbricht.albedo.spi.Severity;
import name.ulbricht.albedo.tabs.EditorTab;

/// The controller of `ProblemsView.fxml`: fills the tree with the documents and their problems from the
/// [ProblemsViewModel], keeps what is selected and folded when they change, and goes to a problem on a click or
/// Enter.
final class ProblemsController {

    private static final double TIP_WIDTH = 480;

    private final ProblemsViewModel model;
    private final Map<EditorTab, TreeItem<Row>> items = new HashMap<>();

    @FXML
    private Parent root;
    @FXML
    private Label summary;
    @FXML
    private TreeView<Row> tree;
    @FXML
    private Label placeholder;

    ProblemsController(final ProblemsViewModel model) {
        this.model = model;
    }

    @FXML
    private void initialize() {
        this.summary.textProperty().bind(this.model.summaryProperty());
        this.summary.visibleProperty().bind(this.model.summaryProperty().isNotEmpty());
        this.summary.managedProperty().bind(this.summary.visibleProperty());
        this.placeholder.textProperty().bind(this.model.placeholderProperty());
        this.placeholder.visibleProperty().bind(this.model.placeholderProperty().isNotEmpty());
        // the root is not shown, but only an expanded root shows its children
        final var top = new TreeItem<Row>();
        top.setExpanded(true);
        this.tree.setRoot(top);
        this.tree.setCellFactory(_ -> new RowCell());
        this.model.filesProperty().subscribe(this::fill);
    }

    /// Returns the root of the view.
    ///
    /// @return the view
    Parent root() {
        return this.root;
    }

    /// Gives the tree the focus; without a selection the first problem is selected.
    void focus() {
        this.tree.requestFocus();
        if (this.tree.getSelectionModel().isEmpty() && this.tree.getExpandedItemCount() > 0) {
            this.tree.getSelectionModel().select(Math.min(1, this.tree.getExpandedItemCount() - 1));
        }
    }

    /// Shows the documents; only the items of documents whose problems changed are made anew, so the tree does not
    /// jump while the user types.
    private void fill(final List<FileProblems> files) {
        final var selected = this.tree.getSelectionModel().getSelectedItem();
        final var before = selected == null ? null : selected.getValue();
        this.items.keySet().retainAll(files.stream().map(FileProblems::tab).toList());
        final var shown = files.stream().map(this::item).toList();
        final var top = this.tree.getRoot().getChildren();
        if (!top.equals(shown)) {
            top.setAll(shown);
        }
        if (before == null) {
            return;
        }
        // the tree selects another row for one that is gone, or keeps the one that is gone when it gets empty
        final var selection = this.tree.getSelectionModel();
        final var same = shown.stream().flatMap(item -> Stream.concat(Stream.of(item), item.getChildren().stream()))
                .filter(item -> same(item.getValue(), before)).findFirst();
        if (same.isEmpty()) {
            selection.clearSelection();
        } else if (selection.getSelectedItem() != same.get()) {
            selection.clearSelection();
            selection.select(same.get());
        }
    }

    private TreeItem<Row> item(final FileProblems file) {
        final var item = this.items.computeIfAbsent(file.tab(), tab -> {
            final var created = new TreeItem<Row>();
            created.setExpanded(this.model.expanded(tab));
            created.expandedProperty().subscribe((_, open) -> this.model.expanded(tab, open));
            return created;
        });
        final var old = item.getValue();
        if (old == null || !old.file().equals(file)) {
            item.setValue(new FileRow(file));
            item.getChildren().setAll(file.marks().stream()
                    .map(mark -> new TreeItem<Row>(new MarkRow(file, mark))).toList());
        }
        return item;
    }

    /// Tells whether two rows show the same document or the same problem.
    private static boolean same(final Row one, final Row other) {
        return one.file().tab() == other.file().tab() && switch (one) {
            case FileRow _ -> other instanceof FileRow;
            case MarkRow(_, final var mark) -> other instanceof MarkRow(_, final var second) && mark.equals(second);
        };
    }

    @FXML
    private void treeKeyPressed(final KeyEvent event) {
        if (event.getCode() == KeyCode.ENTER) {
            final var item = this.tree.getSelectionModel().getSelectedItem();
            if (item != null) {
                go(item.getValue());
                event.consume();
            }
        }
    }

    private void go(final Row row) {
        switch (row) {
            case FileRow(final var file) -> this.model.go(file);
            case MarkRow(final var file, final var mark) -> this.model.go(file, mark);
        }
    }

    /// A row of the tree: a document or one of its problems.
    sealed interface Row permits FileRow, MarkRow {

        /// Returns the document of the row.
        ///
        /// @return the document
        FileProblems file();
    }

    /// The row of a document.
    ///
    /// @param file the document
    record FileRow(FileProblems file) implements Row {
    }

    /// The row of a problem.
    ///
    /// @param file its document
    /// @param mark the problem
    record MarkRow(FileProblems file, Mark mark) implements Row {
    }

    /// Shows a document with its folder and the number of its problems, or a problem with its severity, its line and
    /// its description.
    private final class RowCell extends TreeCell<Row> {

        RowCell() {
            // as wide as the view and no wider: a long description is cut
            setPrefWidth(0);
        }

        @Override
        protected void updateItem(final Row row, final boolean empty) {
            super.updateItem(row, empty);
            setText(null);
            if (empty || row == null) {
                setGraphic(null);
                setTooltip(null);
                setAccessibleText(null);
                return;
            }
            final var box = switch (row) {
                case FileRow(final var file) -> file(file);
                case MarkRow(_, final var mark) -> mark(mark);
            };
            // a click on the row, not on the arrow that opens it, goes there
            box.setOnMouseClicked(event -> {
                if (event.getButton() == MouseButton.PRIMARY) {
                    go(row);
                }
            });
            setGraphic(box);
        }

        private HBox file(final FileProblems file) {
            final var name = label(file.name(), "problems-name");
            final var folder = label(file.folder(), "problems-detail");
            folder.setMinWidth(0);
            final var count = label(String.valueOf(file.marks().size()), "problems-detail");
            count.setMinWidth(Region.USE_PREF_SIZE);
            tip(file.path().map(String::valueOf).orElse(file.name()));
            setAccessibleText(file.name() + ", " + count.getText());
            return row(name, folder, count);
        }

        private HBox mark(final Mark mark) {
            final var icon = new Region();
            icon.getStyleClass().addAll("problems-icon", "problems-" + (mark.severity() == Severity.ERROR ? "error"
                    : "warning"));
            final var line = label(String.valueOf(mark.line() + 1), "problems-detail");
            line.setMinWidth(Region.USE_PREF_SIZE);
            final var message = label(mark.message().replaceAll("\\R", " "), "problems-message");
            message.setMinWidth(0);
            tip(mark.message());
            // the labels are its graphic, which a screen reader does not read
            setAccessibleText(Messages.format("problems.row", Messages.get(mark.severity() == Severity.ERROR
                    ? "problems.error" : "problems.warning"), String.valueOf(mark.line() + 1), mark.message()));
            return row(icon, line, message);
        }

        private void tip(final String text) {
            final var tip = new Tooltip(text);
            tip.setWrapText(true);
            tip.setMaxWidth(TIP_WIDTH);
            setTooltip(tip);
        }

        private static HBox row(final Node... nodes) {
            final var box = new HBox(nodes);
            box.getStyleClass().add("problems-row");
            return box;
        }

        private static Label label(final String text, final String styleClass) {
            final var label = new Label(text);
            label.setMnemonicParsing(false);
            label.getStyleClass().add(styleClass);
            return label;
        }
    }
}
