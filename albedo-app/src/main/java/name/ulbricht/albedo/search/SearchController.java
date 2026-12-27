package name.ulbricht.albedo.search;

import java.util.IdentityHashMap;
import java.util.Map;
import java.util.stream.IntStream;

import javafx.collections.ListChangeListener;
import javafx.css.PseudoClass;
import javafx.fxml.FXML;
import javafx.scene.Parent;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.Tooltip;
import javafx.scene.control.TreeCell;
import javafx.scene.control.TreeItem;
import javafx.scene.control.TreeView;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.MouseButton;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;

import name.ulbricht.albedo.Messages;
import name.ulbricht.albedo.core.search.FileMatches;
import name.ulbricht.albedo.core.search.LineMatches;
import name.ulbricht.albedo.search.SearchViewModel.Hit;

/// The controller of `SearchView.fxml`: binds the fields to the [SearchViewModel], fills the tree with the matches
/// as they are found and goes to a match on a double click or Enter.
final class SearchController {

    private static final PseudoClass INVALID = PseudoClass.getPseudoClass("invalid");

    private final SearchViewModel model;
    // the item of each file, to select the line of the current match
    private final Map<FileMatches, TreeItem<Row>> items = new IdentityHashMap<>();

    @FXML
    private Parent root;
    @FXML
    private TextField text;
    @FXML
    private ToggleButton matchCase;
    @FXML
    private ToggleButton wholeWord;
    @FXML
    private ToggleButton regex;
    @FXML
    private TextField include;
    @FXML
    private TextField exclude;
    @FXML
    private Label summary;
    @FXML
    private Button cancel;
    @FXML
    private TreeView<Row> results;

    SearchController(final SearchViewModel model) {
        this.model = model;
    }

    @FXML
    private void initialize() {
        this.text.textProperty().bindBidirectional(this.model.textProperty());
        this.matchCase.selectedProperty().bindBidirectional(this.model.matchCaseProperty());
        this.wholeWord.selectedProperty().bindBidirectional(this.model.wholeWordProperty());
        this.regex.selectedProperty().bindBidirectional(this.model.regexProperty());
        this.include.textProperty().bindBidirectional(this.model.includeProperty());
        this.exclude.textProperty().bindBidirectional(this.model.excludeProperty());
        this.model.invalidProperty().subscribe(invalid -> this.text.pseudoClassStateChanged(INVALID, invalid));
        this.summary.textProperty().bind(this.model.summaryProperty());
        final var skipped = new Tooltip();
        skipped.textProperty().bind(this.model.skippedProperty());
        this.model.skippedProperty().subscribe(list -> this.summary.setTooltip(list.isEmpty() ? null : skipped));
        this.cancel.visibleProperty().bind(this.model.runningProperty());
        this.cancel.managedProperty().bind(this.cancel.visibleProperty());

        // the root is not shown, but only an expanded root shows its children
        final var root = new TreeItem<Row>();
        root.setExpanded(true);
        this.results.setRoot(root);
        this.results.setCellFactory(_ -> new RowCell());
        this.model.results().addListener((ListChangeListener<FileMatches>) change -> {
            while (change.next()) {
                if (change.wasRemoved()) {
                    this.results.getRoot().getChildren().clear();
                    this.items.clear();
                }
                change.getAddedSubList().forEach(this::add);
            }
        });
        this.model.currentProperty().subscribe(this::showCurrent);
    }

    /// Selects the line of a match in the tree and shows it.
    private void showCurrent(final Hit hit) {
        final var file = hit == null ? null : this.items.get(hit.file());
        if (file == null) {
            return;
        }
        file.setExpanded(true);
        file.getChildren().stream().filter(item -> item.getValue() instanceof LineRow(_, final var line)
                && line.equals(hit.line())).findFirst().ifPresent(item -> {
                    this.results.getSelectionModel().select(item);
                    final var index = this.results.getRow(item);
                    if (index >= 0) {
                        this.results.scrollTo(Math.max(0, index - 2));
                    }
                });
    }

    /// Returns the root of the view.
    ///
    /// @return the view
    Parent root() {
        return this.root;
    }

    /// Gives the field of the text the focus and selects its text.
    void focus() {
        this.text.requestFocus();
        this.text.selectAll();
    }

    private void add(final FileMatches result) {
        final var file = new TreeItem<Row>(new FileRow(result));
        for (final var line : result.lines()) {
            file.getChildren().add(new TreeItem<>(new LineRow(result, line)));
        }
        file.setExpanded(true);
        this.items.put(result, file);
        this.results.getRoot().getChildren().add(file);
    }

    @FXML
    private void search() {
        this.model.search();
    }

    @FXML
    private void cancel() {
        this.model.cancel();
    }

    @FXML
    private void collapse() {
        this.results.getRoot().getChildren().forEach(item -> item.setExpanded(false));
    }

    @FXML
    private void keyPressed(final KeyEvent event) {
        if (event.getCode() == KeyCode.ESCAPE) {
            this.model.backToEditor();
            event.consume();
        }
    }

    @FXML
    private void resultsKeyPressed(final KeyEvent event) {
        if (event.getCode() == KeyCode.ENTER) {
            final var item = this.results.getSelectionModel().getSelectedItem();
            if (item != null) {
                go(item.getValue());
                event.consume();
            }
        }
    }

    private void go(final Row row) {
        switch (row) {
            case FileRow(final var file) -> this.model.go(file, file.lines().getFirst());
            case LineRow(final var file, final var line) -> this.model.go(file, line);
        }
    }

    /// A row of the tree: a file or one of its lines.
    sealed interface Row permits FileRow, LineRow {
    }

    /// The row of a file.
    ///
    /// @param file the matches of the file
    record FileRow(FileMatches file) implements Row {
    }

    /// The row of a line.
    ///
    /// @param file the matches of its file
    /// @param line the matches of the line
    record LineRow(FileMatches file, LineMatches line) implements Row {
    }

    /// Shows a file with its folder and the number of its matches, or a line with its number and its matches.
    private final class RowCell extends TreeCell<Row> {

        RowCell() {
            // as wide as the view and no wider: a long line is cut instead of moving the counts out of sight
            setPrefWidth(0);
            setOnMouseClicked(event -> {
                if (event.getButton() == MouseButton.PRIMARY && event.getClickCount() == 2 && getItem() != null) {
                    go(getItem());
                }
            });
        }

        @Override
        protected void updateItem(final Row row, final boolean empty) {
            super.updateItem(row, empty);
            setText(null);
            setTooltip(null);
            if (empty || row == null) {
                setGraphic(null);
                setAccessibleText(null);
                return;
            }
            // the labels are its graphic, which a screen reader does not read
            setAccessibleText(switch (row) {
                case FileRow(final var file) -> SearchController.this.model.accessibleText(file);
                case LineRow(_, final var line) -> SearchViewModel.accessibleText(line);
            });
            setGraphic(switch (row) {
                case FileRow(final var file) -> file(file);
                case LineRow(_, final var line) -> line(line);
            });
        }

        private HBox file(final FileMatches file) {
            final var name = new Label((file.unsaved() ? "● " : "") + file.file().getFileName());
            name.setMnemonicParsing(false);
            final var folder = new Label(SearchController.this.model.folderOf(file));
            folder.setMnemonicParsing(false);
            folder.getStyleClass().add("search-folder");
            folder.setMinWidth(0);
            final var grow = new Region();
            HBox.setHgrow(grow, Priority.ALWAYS);
            final var count = new Label(String.valueOf(file.count()));
            count.getStyleClass().add("search-count");
            count.setMinWidth(Region.USE_PREF_SIZE);
            setTooltip(new Tooltip(file.unsaved() ? Messages.format("search.unsaved", file.file())
                    : file.file().toString()));
            final var box = new HBox(name, folder, grow, count);
            box.getStyleClass().add("search-file");
            return box;
        }

        private HBox line(final LineMatches line) {
            final var number = new Label(String.valueOf(line.line() + 1));
            number.getStyleClass().add("search-line-number");
            number.setMinWidth(Region.USE_PREF_SIZE);
            final var box = new HBox(number);
            box.getStyleClass().add("search-line");
            // the excerpt starts shortly before the first match, which stays whole; what follows is cut if need be;
            // without a piece of a match, as for an empty match, all of it may be cut
            final var pieces = Excerpt.of(line.text(), line.matches());
            final var whole = IntStream.range(0, pieces.size()).filter(i -> pieces.get(i).match()).findFirst()
                    .orElse(-1);
            for (var i = 0; i < pieces.size(); i++) {
                final var piece = pieces.get(i);
                final var label = new Label(piece.text());
                label.setMnemonicParsing(false);
                label.setMinWidth(i <= whole ? Region.USE_PREF_SIZE : 0);
                label.getStyleClass().add(piece.match() ? "search-hit" : "search-text");
                box.getChildren().add(label);
            }
            setTooltip(new Tooltip(Excerpt.start(line.text())));
            return box;
        }
    }
}
