package name.ulbricht.albedo.status;

import java.util.List;
import java.util.function.Supplier;

import javafx.beans.value.ObservableValue;
import javafx.fxml.FXML;
import javafx.geometry.Side;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.control.CheckMenuItem;
import javafx.scene.control.ContextMenu;
import javafx.scene.control.Label;
import javafx.scene.control.MenuItem;
import javafx.scene.control.ProgressBar;
import javafx.scene.control.RadioMenuItem;
import javafx.scene.control.SeparatorMenuItem;
import javafx.scene.control.ToggleGroup;
import javafx.scene.control.Tooltip;
import javafx.scene.input.MouseEvent;

/// The controller of `StatusBarView.fxml`: binds the fields to the [StatusBarViewModel] and opens their menus.
final class StatusBarController {

    /// The style class of a language that was detected from the content.
    static final String DETECTED = "detected";

    /// The style class of the marks while the document has errors.
    static final String ERRORS = "has-errors";

    /// The style class of an indentation that comes from an EditorConfig file.
    static final String CONFIGURED = "configured";

    private final StatusBarViewModel model;

    @FXML
    private Parent root;
    @FXML
    private Label taskField;
    @FXML
    private ProgressBar taskProgress;
    @FXML
    private Label notice;
    @FXML
    private Label marksField;
    @FXML
    private Label positionField;
    @FXML
    private Label indentField;
    @FXML
    private Label separatorField;
    @FXML
    private Label encodingField;
    @FXML
    private Label languageField;
    @FXML
    private Tooltip detectedTip;
    @FXML
    private Tooltip configuredTip;

    StatusBarController(final StatusBarViewModel model) {
        this.model = model;
    }

    @FXML
    private void initialize() {
        final var tasks = this.model.tasks();
        show(this.taskField, tasks.shownProperty());
        this.taskField.textProperty().bind(tasks.textProperty());
        this.taskProgress.progressProperty().bind(tasks.progressProperty());

        show(this.notice, this.model.noticeProperty().map(text -> !text.isEmpty()));
        this.notice.textProperty().bind(this.model.noticeProperty());

        show(this.marksField, this.model.marksShownProperty());
        this.marksField.textProperty().bind(this.model.marksProperty());
        this.model.errorsProperty().subscribe(errors -> style(this.marksField, ERRORS, errors));

        this.positionField.textProperty().bind(this.model.positionProperty());

        final var document = this.model.documentProperty();
        show(this.indentField, this.model.indentProperty().map(text -> !text.isEmpty()));
        this.indentField.textProperty().bind(this.model.indentProperty());
        this.model.configuredProperty().subscribe(configured -> {
            style(this.indentField, CONFIGURED, configured);
            this.indentField.setTooltip(configured ? this.configuredTip : null);
        });
        show(this.separatorField, document);
        this.separatorField.textProperty().bind(this.model.separatorProperty());
        show(this.encodingField, document);
        this.encodingField.textProperty().bind(this.model.encodingProperty());
        show(this.languageField, document);
        this.languageField.textProperty().bind(this.model.languageProperty());
        this.model.detectedProperty().subscribe(detected -> {
            style(this.languageField, DETECTED, detected);
            this.languageField.setTooltip(detected ? this.detectedTip : null);
        });
    }

    /// Returns the root of the view.
    ///
    /// @return the status bar
    Parent root() {
        return this.root;
    }

    @FXML
    private void showTaskMenu(final MouseEvent event) {
        menu(event, this.model.tasks()::entries);
    }

    @FXML
    private void noticeClicked() {
        this.model.noticeClicked();
    }

    @FXML
    private void showMarksMenu(final MouseEvent event) {
        menu(event, this.model::markEntries);
    }

    @FXML
    private void goToLine() {
        this.model.goToLine();
    }

    @FXML
    private void showIndentMenu(final MouseEvent event) {
        menu(event, this.model::indentEntries);
    }

    @FXML
    private void showSeparatorMenu(final MouseEvent event) {
        menu(event, this.model::separatorEntries);
    }

    @FXML
    private void showEncodingMenu(final MouseEvent event) {
        menu(event, this.model::encodingEntries);
    }

    @FXML
    private void showLanguageMenu(final MouseEvent event) {
        menu(event, this.model::languageEntries);
    }

    /// Opens the menu of a field above it.
    private static void menu(final MouseEvent event, final Supplier<List<MenuEntry>> entries) {
        final var group = new ToggleGroup();
        final var menu = new ContextMenu();
        menu.getItems().setAll(entries.get().stream().map(entry -> item(entry, group)).toList());
        menu.show((Node) event.getSource(), Side.TOP, 0, 0);
    }

    /// Makes a menu item of an entry; the radio items of one menu share a group.
    static MenuItem item(final MenuEntry entry, final ToggleGroup group) {
        final MenuItem item = switch (entry.kind()) {
            case PLAIN -> new MenuItem(entry.text());
            case CHECK -> {
                final var check = new CheckMenuItem(entry.text());
                check.setSelected(entry.selected());
                yield check;
            }
            case RADIO -> {
                final var radio = new RadioMenuItem(entry.text());
                radio.setToggleGroup(group);
                radio.setSelected(entry.selected());
                yield radio;
            }
            case SEPARATOR -> new SeparatorMenuItem();
        };
        item.setMnemonicParsing(!entry.literal());
        item.setDisable(entry.disabled());
        if (!entry.styleClass().isEmpty()) {
            item.getStyleClass().add(entry.styleClass());
        }
        item.setOnAction(_ -> entry.action().run());
        return item;
    }

    private static void show(final Node node, final ObservableValue<Boolean> shown) {
        node.visibleProperty().bind(shown);
        node.managedProperty().bind(node.visibleProperty());
    }

    private static void style(final Node node, final String styleClass, final boolean on) {
        node.getStyleClass().remove(styleClass);
        if (on) {
            node.getStyleClass().add(styleClass);
        }
    }
}
