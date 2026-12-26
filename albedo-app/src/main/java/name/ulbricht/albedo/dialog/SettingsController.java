package name.ulbricht.albedo.dialog;

import java.util.Arrays;
import java.util.Optional;
import java.util.function.Function;

import javafx.fxml.FXML;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ChoiceBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.Spinner;
import javafx.scene.control.SpinnerValueFactory;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.layout.GridPane;
import javafx.util.StringConverter;

import name.ulbricht.albedo.core.settings.EditorSettings;
import name.ulbricht.albedo.core.settings.IndentChoice;
import name.ulbricht.albedo.core.text.LineSeparator;
import name.ulbricht.albedo.dialog.SettingsDialog.LanguagePage;
import name.ulbricht.albedo.dialog.SettingsViewModel.IndentKind;
import name.ulbricht.albedo.theme.Theme;

/// The controller of `SettingsDialog.fxml`: binds the fields to the [SettingsViewModel] and shows the options of the
/// formatter of the language chosen in the list, built from its options.
final class SettingsController {

    // how much the arrows of the size of the font change it
    private static final double FONT_STEP = 1;

    private final SettingsViewModel model;
    private final Optional<String> page;
    private Optional<FormatOptionsForm> form = Optional.empty();

    @FXML
    private TabPane pages;
    @FXML
    private Tab languagesPage;
    @FXML
    private ComboBox<String> font;
    @FXML
    private Spinner<Double> fontSize;
    @FXML
    private Spinner<Integer> tabWidth;
    @FXML
    private ChoiceBox<IndentKind> indent;
    @FXML
    private Spinner<Integer> indentSize;
    @FXML
    private ChoiceBox<Optional<LineSeparator>> separator;
    @FXML
    private CheckBox autoClose;
    @FXML
    private CheckBox formatOnSave;
    @FXML
    private ChoiceBox<Theme> theme;
    @FXML
    private CheckBox wrap;
    @FXML
    private CheckBox whitespace;
    @FXML
    private ListView<LanguagePage> languages;
    @FXML
    private GridPane formatFields;
    @FXML
    private Label indentNote;
    @FXML
    private Label noLanguages;

    /// Creates the controller.
    ///
    /// @param model the view model
    /// @param page the identifier of a language whose options are shown first; empty for the first page
    SettingsController(final SettingsViewModel model, final Optional<String> page) {
        this.model = model;
        this.page = page;
    }

    @FXML
    private void initialize() {
        this.font.setItems(this.model.fonts());
        this.font.valueProperty().bindBidirectional(this.model.fontFamilyProperty());

        this.fontSize.setValueFactory(new SpinnerValueFactory.DoubleSpinnerValueFactory(EditorSettings.MIN_FONT_SIZE,
                EditorSettings.MAX_FONT_SIZE, this.model.fontSizeProperty().get(), FONT_STEP));
        this.fontSize.getValueFactory().valueProperty().bindBidirectional(this.model.fontSizeProperty());
        this.tabWidth.setValueFactory(new SpinnerValueFactory.IntegerSpinnerValueFactory(EditorSettings.MIN_TAB_WIDTH,
                EditorSettings.MAX_TAB_WIDTH, this.model.tabWidthProperty().get()));
        this.tabWidth.getValueFactory().valueProperty().bindBidirectional(this.model.tabWidthProperty());

        this.indent.getItems().setAll(IndentKind.values());
        this.indent.setConverter(converter(IndentKind::label));
        this.indent.valueProperty().bindBidirectional(this.model.indentProperty());
        this.indentSize.setValueFactory(new SpinnerValueFactory.IntegerSpinnerValueFactory(IndentChoice.MIN_SPACES,
                IndentChoice.MAX_SPACES, this.model.indentSizeProperty().get()));
        this.indentSize.getValueFactory().valueProperty().bindBidirectional(this.model.indentSizeProperty());
        this.indentSize.disableProperty().bind(this.model.spacesProperty().map(spaces -> !spaces));
        FormatOptionsForm.follow(this.fontSize, this.model.typedProperty());
        FormatOptionsForm.follow(this.tabWidth, this.model.typedProperty());
        FormatOptionsForm.follow(this.indentSize, this.model.typedProperty());

        this.separator.getItems().add(Optional.empty());
        Arrays.stream(LineSeparator.values()).map(Optional::of).forEach(this.separator.getItems()::add);
        this.separator.setConverter(converter(SettingsViewModel::label));
        this.separator.valueProperty().bindBidirectional(this.model.separatorProperty());
        this.autoClose.selectedProperty().bindBidirectional(this.model.autoCloseProperty());
        this.formatOnSave.selectedProperty().bindBidirectional(this.model.formatOnSaveProperty());

        this.theme.getItems().setAll(Theme.values());
        this.theme.setConverter(converter(SettingsViewModel::label));
        this.theme.valueProperty().bindBidirectional(this.model.themeProperty());
        this.wrap.selectedProperty().bindBidirectional(this.model.wrapProperty());
        this.whitespace.selectedProperty().bindBidirectional(this.model.whitespaceProperty());

        languages();
    }

    /// The list of the languages and the options of the one selected.
    private void languages() {
        final var none = this.model.languages().isEmpty();
        this.noLanguages.setVisible(none);
        this.noLanguages.managedProperty().bind(this.noLanguages.visibleProperty());
        this.indentNote.managedProperty().bind(this.indentNote.visibleProperty());
        this.languages.getItems().setAll(this.model.languages());
        this.languages.setCellFactory(_ -> new ListCell<>() {
            @Override
            protected void updateItem(final LanguagePage item, final boolean empty) {
                super.updateItem(item, empty);
                setText(empty || item == null ? null : item.name());
            }
        });
        this.languages.getSelectionModel().selectedItemProperty().subscribe(this::showOptions);
        final var first = this.page.flatMap(id -> this.model.languages().stream()
                .filter(language -> language.id().equals(id)).findFirst());
        if (first.isPresent()) {
            this.pages.getSelectionModel().select(this.languagesPage);
            this.languages.getSelectionModel().select(first.get());
        } else if (!none) {
            this.languages.getSelectionModel().selectFirst();
        }
    }

    /// Shows the options of a language, after taking what was typed into the fields of the one before.
    private void showOptions(final LanguagePage language) {
        this.form.ifPresent(FormatOptionsForm::commit);
        this.indentNote.visibleProperty().bind(this.model.indentNotedProperty(language));
        if (language == null) {
            this.formatFields.getChildren().clear();
            this.form = Optional.empty();
        } else {
            this.form = Optional.of(new FormatOptionsForm(this.formatFields,
                    this.model.formatOptions(language.id()), this.model.typedProperty()));
        }
    }

    /// Takes the text typed into the number fields, which a field takes only with Enter or when it loses the focus;
    /// text that is not a number in the range is dropped.
    void commit() {
        FormatOptionsForm.commit(this.fontSize);
        FormatOptionsForm.commit(this.tabWidth);
        FormatOptionsForm.commit(this.indentSize);
        this.form.ifPresent(FormatOptionsForm::commit);
    }

    private static <T> StringConverter<T> converter(final Function<T, String> label) {
        return new StringConverter<>() {
            @Override
            public String toString(final T value) {
                return value == null ? "" : label.apply(value);
            }

            @Override
            public T fromString(final String text) {
                throw new UnsupportedOperationException("Only shown");
            }
        };
    }
}
