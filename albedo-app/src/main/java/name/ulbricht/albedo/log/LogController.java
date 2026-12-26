package name.ulbricht.albedo.log;

import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

import javafx.beans.binding.Bindings;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableRow;
import javafx.scene.control.TableView;
import javafx.scene.control.TextArea;

import name.ulbricht.albedo.core.log.LogEntry;

/// The controller of `LogView.fxml`: fills the table from the [LogViewModel] and shows the details of the selected
/// entry.
final class LogController {

    private final LogViewModel model;
    private final Consumer<String> clipboard;

    @FXML
    private TableView<LogEntry> table;
    @FXML
    private TableColumn<LogEntry, String> timeColumn;
    @FXML
    private TableColumn<LogEntry, String> levelColumn;
    @FXML
    private TableColumn<LogEntry, String> sourceColumn;
    @FXML
    private TableColumn<LogEntry, String> messageColumn;
    @FXML
    private TextArea details;
    @FXML
    private Button copy;
    @FXML
    private Button clear;

    /// Creates the controller.
    ///
    /// @param model the view model
    /// @param clipboard puts a text into the clipboard
    LogController(final LogViewModel model, final Consumer<String> clipboard) {
        this.model = model;
        this.clipboard = clipboard;
    }

    @FXML
    private void initialize() {
        this.timeColumn.setCellValueFactory(cell -> new ReadOnlyStringWrapper(LogViewModel.time(cell.getValue())));
        this.levelColumn.setCellValueFactory(cell -> new ReadOnlyStringWrapper(LogViewModel.level(cell.getValue())));
        this.sourceColumn.setCellValueFactory(cell -> new ReadOnlyStringWrapper(cell.getValue().source()));
        this.messageColumn.setCellValueFactory(cell -> new ReadOnlyStringWrapper(cell.getValue().message()));
        this.table.setRowFactory(_ -> new TableRow<>() {

            @Override
            protected void updateItem(final LogEntry entry, final boolean empty) {
                super.updateItem(entry, empty);
                getStyleClass().removeIf(name -> name.startsWith("log-level-"));
                if (!empty && entry != null) {
                    getStyleClass().add("log-level-" + entry.level().name().toLowerCase(Locale.ROOT));
                }
            }
        });
        this.table.setItems(this.model.entries());
        final var selected = this.table.getSelectionModel().selectedItemProperty();
        this.details.textProperty().bind(selected.map(LogViewModel::details).orElse(""));
        final var none = Bindings.isEmpty(this.model.entries());
        this.copy.disableProperty().bind(none);
        this.clear.disableProperty().bind(none);
    }

    /// Selects the newest entry and gives the table the focus.
    void focus() {
        if (!this.model.entries().isEmpty()) {
            this.table.getSelectionModel().select(0);
            this.table.scrollTo(0);
        }
        this.table.requestFocus();
    }

    @FXML
    private void copy() {
        this.clipboard.accept(LogViewModel.text(List.copyOf(this.model.entries())));
    }

    @FXML
    private void clear() {
        this.model.clear();
    }

    @FXML
    private void close() {
        this.model.shownProperty().set(false);
    }
}
