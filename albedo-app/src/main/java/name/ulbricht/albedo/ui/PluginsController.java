package name.ulbricht.albedo.ui;

import java.util.Optional;
import java.util.function.Consumer;

import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.collections.transformation.SortedList;
import javafx.fxml.FXML;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ChoiceBox;
import javafx.scene.control.Label;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableRow;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.layout.VBox;
import javafx.util.StringConverter;

import name.ulbricht.albedo.Messages;
import name.ulbricht.albedo.core.language.Plugin;
import name.ulbricht.albedo.ui.PluginsViewModel.Filter;
import name.ulbricht.albedo.ui.PluginsViewModel.Row;

/// The controller of `PluginsDialog.fxml`: binds the search, the filter, the table and the restart note to the
/// [PluginsViewModel] and builds the details of the selected plugin.
final class PluginsController {

    private final PluginsViewModel model;
    private final Optional<Runnable> openFolder;
    private final Consumer<String> clipboard;

    @FXML
    private TextField search;
    @FXML
    private ChoiceBox<Filter> filter;
    @FXML
    private TableView<Row> table;
    @FXML
    private TableColumn<Row, Boolean> enabledColumn;
    @FXML
    private TableColumn<Row, String> nameColumn;
    @FXML
    private TableColumn<Row, String> versionColumn;
    @FXML
    private TableColumn<Row, String> languagesColumn;
    @FXML
    private TableColumn<Row, String> stateColumn;
    @FXML
    private VBox details;
    @FXML
    private Label restartNote;
    @FXML
    private Button openFolderButton;
    @FXML
    private Button copy;

    /// Creates the controller.
    ///
    /// @param model the view model
    /// @param openFolder opens the plugin folder; empty if there is none
    /// @param clipboard puts a text into the clipboard
    PluginsController(final PluginsViewModel model, final Optional<Runnable> openFolder,
            final Consumer<String> clipboard) {
        this.model = model;
        this.openFolder = openFolder;
        this.clipboard = clipboard;
    }

    @FXML
    private void initialize() {
        this.search.textProperty().bindBidirectional(this.model.searchProperty());
        this.filter.getItems().setAll(Filter.values());
        this.filter.setConverter(new StringConverter<>() {
            @Override
            public String toString(final Filter value) {
                return value == null ? "" : value.text();
            }

            @Override
            public Filter fromString(final String text) {
                throw new UnsupportedOperationException();
            }
        });
        this.filter.valueProperty().bindBidirectional(this.model.filterProperty());
        fillTable();
        followSelection();
        show(this.restartNote, false);
        this.model.restartNeededProperty().subscribe(needed -> show(this.restartNote, needed));
        this.openFolderButton.setDisable(this.openFolder.isEmpty());
        this.copy.disableProperty().bind(this.model.selectedProperty().isNull());
    }

    private void fillTable() {
        this.enabledColumn.setCellValueFactory(cell -> cell.getValue().enabled());
        this.enabledColumn.setCellFactory(_ -> new SwitchCell());
        this.nameColumn.setCellValueFactory(cell -> new ReadOnlyStringWrapper(cell.getValue().name()));
        this.versionColumn.setCellValueFactory(cell -> new ReadOnlyStringWrapper(cell.getValue().version()));
        this.languagesColumn.setCellValueFactory(cell -> new ReadOnlyStringWrapper(cell.getValue().languages()));
        this.stateColumn.setCellValueFactory(cell -> new ReadOnlyStringWrapper(cell.getValue().state()));
        this.table.setRowFactory(_ -> new TableRow<>() {
            @Override
            protected void updateItem(final Row row, final boolean empty) {
                super.updateItem(row, empty);
                getStyleClass().remove("plugins-failed");
                if (!empty && row != null && row.plugin().state() instanceof Plugin.Failed) {
                    getStyleClass().add("plugins-failed");
                }
            }
        });
        final var sorted = new SortedList<>(this.model.shown());
        sorted.comparatorProperty().bind(this.table.comparatorProperty());
        this.table.setItems(sorted);
    }

    private void followSelection() {
        this.table.getSelectionModel().select(this.model.selectedProperty().get());
        this.table.getSelectionModel().selectedItemProperty().subscribe(row -> {
            if (row != null) {
                this.model.selectedProperty().set(row);
            }
        });
        this.model.selectedProperty().subscribe(row -> {
            if (row != null && this.table.getSelectionModel().getSelectedItem() != row) {
                this.table.getSelectionModel().select(row);
            }
            showDetails(row);
        });
    }

    @FXML
    private void openFolder() {
        this.openFolder.ifPresent(Runnable::run);
    }

    @FXML
    private void copy() {
        final var row = this.model.selectedProperty().get();
        if (row != null) {
            this.clipboard.accept(PluginsViewModel.text(row.plugin()));
        }
    }

    // the details are made from data, so they are built here
    private void showDetails(final Row row) {
        this.details.getChildren().clear();
        if (row == null) {
            return;
        }
        final var shown = PluginsViewModel.details(row.plugin());
        final var name = new Label(shown.name());
        name.getStyleClass().add("plugins-name");
        name.setWrapText(true);
        final var state = new Label(shown.state());
        state.getStyleClass().add("plugins-muted");
        this.details.getChildren().addAll(name, state);
        for (final var fact : shown.facts()) {
            this.details.getChildren().add(wrapped(fact, "plugins-fact"));
        }
        shown.problem().ifPresent(problem -> this.details.getChildren().add(wrapped(problem, "plugins-problem")));
        if (shown.languages().isEmpty() && row.plugin().state() instanceof Plugin.Loaded) {
            this.details.getChildren().add(wrapped(Messages.get("plugins.noLanguages"), "plugins-muted"));
        }
        for (final var language : shown.languages()) {
            final var title = new Label(language.name());
            title.getStyleClass().add("plugins-language");
            final var box = new VBox(title);
            box.getStyleClass().add("plugins-language-box");
            for (final var fact : language.facts()) {
                box.getChildren().add(wrapped(fact, "plugins-fact"));
            }
            for (final var capability : language.capabilities()) {
                final var label = new Label((capability.present() ? "✓ " : "– ") + capability.text());
                label.getStyleClass().add(capability.present() ? "plugins-capability" : "plugins-capability-missing");
                box.getChildren().add(label);
            }
            this.details.getChildren().add(box);
        }
    }

    private static Label wrapped(final String text, final String styleClass) {
        final var label = new Label(text);
        label.getStyleClass().add(styleClass);
        label.setWrapText(true);
        return label;
    }

    private static void show(final Node node, final boolean shown) {
        node.setVisible(shown);
        node.setManaged(shown);
    }

    /// The switch of a plugin: a check box bound to whether it is loaded at the next start; the built-in languages
    /// have none.
    private static final class SwitchCell extends TableCell<Row, Boolean> {

        private final CheckBox box = new CheckBox();
        private Row bound;

        SwitchCell() {
            getStyleClass().add("plugins-switch");
            this.box.setAccessibleText(Messages.get("plugins.column.enabled"));
        }

        @Override
        protected void updateItem(final Boolean item, final boolean empty) {
            super.updateItem(item, empty);
            if (this.bound != null) {
                this.box.selectedProperty().unbindBidirectional(this.bound.enabled());
                this.bound = null;
            }
            final var row = empty || getTableRow() == null ? null : getTableRow().getItem();
            if (row == null || !row.plugin().switchable()) {
                setGraphic(null);
                return;
            }
            this.bound = row;
            this.box.selectedProperty().bindBidirectional(row.enabled());
            setGraphic(this.box);
        }
    }
}
