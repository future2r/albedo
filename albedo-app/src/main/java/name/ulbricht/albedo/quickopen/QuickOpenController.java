package name.ulbricht.albedo.quickopen;

import java.util.List;

import javafx.application.Platform;
import javafx.collections.ListChangeListener;
import javafx.fxml.FXML;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.TextField;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.text.Text;
import javafx.scene.text.TextFlow;

import name.ulbricht.albedo.Messages;
import name.ulbricht.albedo.quickopen.QuickOpenViewModel.FileRow;
import name.ulbricht.albedo.quickopen.QuickOpenViewModel.LineRow;
import name.ulbricht.albedo.quickopen.QuickOpenViewModel.Message;
import name.ulbricht.albedo.quickopen.QuickOpenViewModel.Row;
import name.ulbricht.albedo.quickopen.QuickOpenViewModel.Section;
import name.ulbricht.albedo.quickopen.QuickOpenViewModel.SymbolRow;

/// The controller of `QuickOpenView.fxml`: binds the field and the list to the [QuickOpenViewModel], moves through
/// the list with the keys of the field and closes Quick Open when the focus or a click goes elsewhere.
final class QuickOpenController {

    // how wide the box is at least and at most, and which part of the editors it takes between
    private static final double MIN_WIDTH = 420;
    private static final double MAX_WIDTH = 720;
    private static final double PART = 0.5;
    // the height of every row of the list, and how many rows it shows at most
    private static final double ROW = 40;
    private static final int ROWS = 10;

    private final QuickOpenViewModel model;

    @FXML
    private StackPane root;
    @FXML
    private VBox box;
    @FXML
    private TextField field;
    @FXML
    private ListView<Row> list;
    @FXML
    private Label status;

    QuickOpenController(final QuickOpenViewModel model) {
        this.model = model;
    }

    @FXML
    private void initialize() {
        this.root.visibleProperty().bind(this.model.shownProperty());
        this.box.prefWidthProperty().bind(this.root.widthProperty().map(width ->
                Math.clamp(width.doubleValue() * PART, Math.min(MIN_WIDTH, width.doubleValue()), MAX_WIDTH)));
        this.box.maxWidthProperty().bind(this.box.prefWidthProperty());
        this.field.textProperty().bindBidirectional(this.model.queryProperty());
        this.status.textProperty().bind(this.model.statusProperty());

        this.list.setItems(this.model.rows());
        this.list.setFixedCellSize(ROW);
        this.list.setCellFactory(_ -> new RowCell());
        this.model.rows().addListener((ListChangeListener<Row>) _ -> fitList());
        fitList();
        this.model.selectedProperty().subscribe(index -> {
            final var at = index.intValue();
            if (at < 0) {
                this.list.getSelectionModel().clearSelection();
            } else {
                this.list.getSelectionModel().select(at);
                this.list.scrollTo(Math.max(0, at - ROWS + 1));
            }
        });
        // the focus going from the box elsewhere hides Quick Open and stays where the user put it; a closing menu may
        // give the focus back to the editor before the field gets it, which does not count
        this.root.sceneProperty().flatMap(Scene::focusOwnerProperty).subscribe((before, owner) -> {
            if (this.model.shownProperty().get() && before != null && inside(before) && owner != null
                    && !inside(owner)) {
                this.model.hide();
            }
        });
    }

    /// Returns the root of the view.
    ///
    /// @return the layer with the box
    Parent root() {
        return this.root;
    }

    /// Gives the field the focus and selects its text from a position to its end, so that typing replaces it.
    ///
    /// @param from where the selection starts; the length of the text puts the caret after it
    void focus(final int from) {
        this.field.requestFocus();
        this.field.selectRange(Math.min(from, this.field.getLength()), this.field.getLength());
    }

    /// The list is as high as its rows, up to [#ROWS] of them.
    private void fitList() {
        final var rows = Math.clamp(this.model.rows().size(), 1, ROWS);
        this.list.setPrefHeight(rows * ROW + 2);
    }

    private boolean inside(final Node node) {
        for (var current = node; current != null; current = current.getParent()) {
            if (current == this.box) {
                return true;
            }
        }
        return false;
    }

    @FXML
    private void layerPressed(final MouseEvent event) {
        if (event.getTarget() == this.root) {
            this.model.close();
            event.consume();
        }
    }

    @FXML
    private void fieldKeyPressed(final KeyEvent event) {
        switch (event.getCode()) {
            case UP -> this.model.move(-1);
            case DOWN -> this.model.move(1);
            case PAGE_UP -> this.model.page(false);
            case PAGE_DOWN -> this.model.page(true);
            case ENTER -> this.model.accept();
            case ESCAPE -> this.model.close();
            default -> {
                return;
            }
        }
        event.consume();
    }

    /// Shows a file with its folder, a line to go to, a heading or a message; a click opens a file or goes to the
    /// line.
    private final class RowCell extends ListCell<Row> {

        RowCell() {
            // as wide as the list and no wider: a long folder is cut instead of widening the box
            setPrefWidth(0);
            setOnMouseClicked(event -> {
                if (event.getButton() == MouseButton.PRIMARY && getItem() != null && getItem().selectable()) {
                    QuickOpenController.this.model.accept(getIndex());
                }
            });
        }

        @Override
        protected void updateItem(final Row row, final boolean empty) {
            super.updateItem(row, empty);
            setText(null);
            getStyleClass().removeAll("quick-open-section-cell", "quick-open-message-cell");
            if (empty || row == null) {
                setGraphic(null);
                setDisable(false);
                setAccessibleText(null);
                return;
            }
            // only files and lines can be selected
            setDisable(!row.selectable());
            // the graphic has no name of its own for a screen reader
            setAccessibleText(row.accessibleText());
            setGraphic(switch (row) {
                case FileRow file -> file(file);
                case LineRow(_, final var text) -> label(text, "quick-open-line");
                case SymbolRow symbol -> symbol(symbol);
                case Section(final var title) -> {
                    getStyleClass().add("quick-open-section-cell");
                    yield label(title, "quick-open-section");
                }
                case Message(final var text, final var detail) -> {
                    getStyleClass().add("quick-open-message-cell");
                    yield message(text, detail);
                }
            });
        }

        private HBox symbol(final SymbolRow symbol) {
            final var name = hits(symbol.name(), symbol.nameHits(), "quick-open-name");
            final var lines = new VBox(name, hits(symbol.path(), List.of(), "quick-open-folder"));
            lines.getStyleClass().add("quick-open-file-lines");
            lines.setMinWidth(0);
            HBox.setHgrow(lines, Priority.ALWAYS);
            final var box = new HBox(lines);
            box.getStyleClass().add("quick-open-file");
            if (!symbol.detail().isEmpty()) {
                box.getChildren().add(tag(symbol.detail(), "quick-open-tag"));
            }
            box.getChildren().add(tag(Messages.format("quickOpen.line", symbol.position().line()), "quick-open-goto"));
            return box;
        }

        private HBox file(final FileRow file) {
            final var name = hits(file.name(), file.nameHits(), "quick-open-name");
            final var lines = new VBox(name);
            lines.getStyleClass().add("quick-open-file-lines");
            if (!file.folder().isEmpty()) {
                lines.getChildren().add(hits(file.folder(), file.folderHits(), "quick-open-folder"));
            }
            lines.setMinWidth(0);
            HBox.setHgrow(lines, Priority.ALWAYS);
            final var box = new HBox(lines);
            box.getStyleClass().add("quick-open-file");
            file.position().ifPresent(position -> box.getChildren()
                    .add(tag(Messages.format("quickOpen.line", position.line()), "quick-open-goto")));
            if (file.open()) {
                box.getChildren().add(tag(Messages.get("quickOpen.openTag"), "quick-open-tag"));
            }
            return box;
        }

        /// A text with the characters of the query in another style; a text too wide is cut at its end.
        private static TextFlow hits(final String text, final List<Integer> hits, final String style) {
            final var flow = new TextFlow();
            flow.getStyleClass().add(style);
            var start = 0;
            for (var i = 0; i <= text.length(); i++) {
                final var hit = i < text.length() && hits.contains(i);
                if (i == text.length() || hit) {
                    if (i > start) {
                        flow.getChildren().add(piece(text.substring(start, i), false));
                    }
                    if (hit) {
                        flow.getChildren().add(piece(text.substring(i, i + 1), true));
                    }
                    start = i + 1;
                }
            }
            flow.setMinWidth(0);
            flow.setMaxHeight(Region.USE_PREF_SIZE);
            return flow;
        }

        private static Text piece(final String text, final boolean hit) {
            final var piece = new Text(text);
            piece.getStyleClass().add(hit ? "quick-open-hit" : "quick-open-text");
            return piece;
        }

        private static Label tag(final String text, final String style) {
            final var tag = label(text, style);
            tag.setMinWidth(Region.USE_PREF_SIZE);
            return tag;
        }

        private static Label label(final String text, final String style) {
            final var label = new Label(text);
            label.setMnemonicParsing(false);
            label.getStyleClass().add(style);
            return label;
        }

        private static VBox message(final String text, final String detail) {
            final var box = new VBox(label(text, "quick-open-message"));
            if (!detail.isEmpty()) {
                box.getChildren().add(label(detail, "quick-open-detail"));
            }
            return box;
        }
    }

    /// Lets the view give the field the focus once Quick Open is shown.
    ///
    /// @param from where the selection of the text starts, as for [#focus(int)]
    void focusLater(final int from) {
        Platform.runLater(() -> focus(from));
    }
}
