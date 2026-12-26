package name.ulbricht.albedo.dialog;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.OptionalInt;
import java.util.TreeSet;

import javafx.beans.Observable;
import javafx.beans.binding.Bindings;
import javafx.beans.binding.BooleanBinding;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.beans.value.ObservableValue;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;

import name.ulbricht.albedo.Messages;
import name.ulbricht.albedo.core.settings.EditorSettings;
import name.ulbricht.albedo.core.settings.IndentChoice;
import name.ulbricht.albedo.core.text.LineSeparator;
import name.ulbricht.albedo.dialog.SettingsDialog.LanguagePage;
import name.ulbricht.albedo.dialog.SettingsDialog.Values;
import name.ulbricht.albedo.spi.FormatSettings;
import name.ulbricht.albedo.theme.Theme;

/// The view model of the settings dialog: the values of the editor, the appearance and the options of the formatter
/// of every language, and whether they differ from the values applied last.
///
/// A value that equals the default of the editor counts as no choice, so it follows the default.
final class SettingsViewModel {

    // the spaces of one level that are offered first
    private static final int SPACES = 4;
    // how near a size of the font may be to the default and still count as it: the field shows two decimals, so a
    // default with more comes back rounded when it is taken
    private static final double SIZE_PRECISION = 0.005;

    private final String defaultFamily;
    private final double defaultSize;
    private final int defaultTabWidth;
    private final ObjectProperty<String> fontFamily;
    private final ObjectProperty<Double> fontSize;
    private final ObjectProperty<Integer> tabWidth;
    private final ObjectProperty<IndentKind> indent;
    private final ObjectProperty<Integer> indentSize;
    private final ObjectProperty<Optional<LineSeparator>> separator;
    private final BooleanProperty autoClose;
    private final BooleanProperty formatOnSave;
    private final ObjectProperty<Theme> theme;
    private final BooleanProperty wrap;
    private final BooleanProperty whitespace;
    private final ObservableList<String> fonts = FXCollections.observableArrayList();
    private final List<LanguagePage> languages;
    private final Map<String, FormatOptionsViewModel> formats = new LinkedHashMap<>();
    private final ObjectProperty<Values> applied;
    private final BooleanBinding dirty;
    private final BooleanProperty typed = new SimpleBooleanProperty(this, "typed");

    /// Creates the view model.
    ///
    /// @param current the values in use
    /// @param languages the languages whose formatter has options
    /// @param defaultFamily the family of the font of an editor by default
    /// @param defaultSize the size of the font of an editor by default
    /// @param defaultTabWidth the columns of a tab in an editor by default
    SettingsViewModel(final Values current, final List<LanguagePage> languages, final String defaultFamily,
            final double defaultSize, final int defaultTabWidth) {
        this.defaultFamily = defaultFamily;
        this.defaultSize = defaultSize;
        this.defaultTabWidth = defaultTabWidth;
        final var editor = current.editor();
        this.fontFamily = new SimpleObjectProperty<>(this, "fontFamily", editor.fontFamily().orElse(defaultFamily));
        this.fontSize = new SimpleObjectProperty<>(this, "fontSize", editor.fontSize().orElse(defaultSize));
        this.tabWidth = new SimpleObjectProperty<>(this, "tabWidth", editor.tabWidth().orElse(defaultTabWidth));
        this.indent = new SimpleObjectProperty<>(this, "indent", IndentKind.of(editor.indent()));
        this.indentSize = new SimpleObjectProperty<>(this, "indentSize",
                editor.indent() instanceof IndentChoice.Spaces(final var count) ? count : SPACES);
        this.separator = new SimpleObjectProperty<>(this, "separator", editor.newFileSeparator());
        this.autoClose = new SimpleBooleanProperty(this, "autoClose", editor.autoClose());
        this.formatOnSave = new SimpleBooleanProperty(this, "formatOnSave", editor.formatOnSave());
        this.theme = new SimpleObjectProperty<>(this, "theme", current.theme());
        this.wrap = new SimpleBooleanProperty(this, "wrap", current.wrap());
        this.whitespace = new SimpleBooleanProperty(this, "whitespace", current.whitespace());
        this.fonts.add(this.fontFamily.get());
        this.languages = List.copyOf(languages);
        final var observed = new ArrayList<Observable>(List.of(this.fontFamily, this.fontSize, this.tabWidth,
                this.indent, this.indentSize, this.separator, this.autoClose, this.formatOnSave, this.theme, this.wrap,
                this.whitespace));
        for (final var language : this.languages) {
            final var model = new FormatOptionsViewModel(language.options(), language.current());
            this.formats.put(language.id(), model);
            observed.addAll(model.observables());
        }
        this.applied = new SimpleObjectProperty<>(this, "applied", values());
        observed.add(this.applied);
        this.dirty = Bindings.createBooleanBinding(() -> !values().equals(this.applied.get()),
                observed.toArray(Observable[]::new));
    }

    /// Whether a number field holds text that it did not take yet, so the values may change when it does.
    ///
    /// @return the property
    BooleanProperty typedProperty() {
        return this.typed;
    }

    /// The family of the font.
    ///
    /// @return the property
    ObjectProperty<String> fontFamilyProperty() {
        return this.fontFamily;
    }

    /// The size of the font in points.
    ///
    /// @return the property
    ObjectProperty<Double> fontSizeProperty() {
        return this.fontSize;
    }

    /// The columns of a tab.
    ///
    /// @return the property
    ObjectProperty<Integer> tabWidthProperty() {
        return this.tabWidth;
    }

    /// How lines are indented.
    ///
    /// @return the property
    ObjectProperty<IndentKind> indentProperty() {
        return this.indent;
    }

    /// The spaces of one level, when lines are indented with spaces.
    ///
    /// @return the property
    ObjectProperty<Integer> indentSizeProperty() {
        return this.indentSize;
    }

    /// Whether lines are indented with spaces, so their number counts.
    ///
    /// @return `true` for spaces
    ObservableValue<Boolean> spacesProperty() {
        return this.indent.map(kind -> kind == IndentKind.SPACES);
    }

    /// Whether the indentation is chosen here, so it takes the place of an option of a formatter for it.
    ///
    /// @return `true` unless lines are indented as the language does
    ObservableValue<Boolean> indentPrescribedProperty() {
        return this.indent.map(kind -> kind != IndentKind.LANGUAGE);
    }

    /// Whether the options of a language are shown with the note that the indentation takes the place of an option
    /// for it: when it is chosen here, or when the status bar or `.editorconfig` files prescribe it for the selected
    /// document, which has this language.
    ///
    /// @param language the language whose options are shown, or `null` for none
    /// @return `true` to show the note
    ObservableValue<Boolean> indentNotedProperty(final LanguagePage language) {
        final var document = language != null && language.documentIndent();
        return indentPrescribedProperty().map(prescribed -> prescribed || document);
    }

    /// The line separator of new files.
    ///
    /// @return the property; empty for the one of the system
    ObjectProperty<Optional<LineSeparator>> separatorProperty() {
        return this.separator;
    }

    /// The theme.
    ///
    /// @return the property
    ObjectProperty<Theme> themeProperty() {
        return this.theme;
    }

    /// Whether brackets and quotes are closed as they are typed.
    ///
    /// @return the property
    BooleanProperty autoCloseProperty() {
        return this.autoClose;
    }

    /// Whether saving a document formats it first.
    ///
    /// @return the property
    BooleanProperty formatOnSaveProperty() {
        return this.formatOnSave;
    }

    /// Whether long lines wrap.
    ///
    /// @return the property
    BooleanProperty wrapProperty() {
        return this.wrap;
    }

    /// Whether spaces and tabs are drawn.
    ///
    /// @return the property
    BooleanProperty whitespaceProperty() {
        return this.whitespace;
    }

    /// Returns the families of fonts to choose from: the one chosen, and the ones with characters of one width
    /// once they are known.
    ///
    /// @return the families, sorted
    ObservableList<String> fonts() {
        return this.fonts;
    }

    /// Offers families of fonts; the chosen one stays among them.
    ///
    /// @param families the families
    void fonts(final List<String> families) {
        final var chosen = this.fontFamily.get();
        final var sorted = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        sorted.addAll(families);
        sorted.add(chosen);
        this.fonts.setAll(sorted);
        this.fontFamily.set(chosen);
    }

    /// Returns the languages whose formatter has options.
    ///
    /// @return the languages
    List<LanguagePage> languages() {
        return this.languages;
    }

    /// Returns the values of the options of the formatter of a language.
    ///
    /// @param language the identifier of the language
    /// @return the values
    /// @throws IllegalArgumentException if the language is not one of [#languages()]
    FormatOptionsViewModel formatOptions(final String language) {
        final var model = this.formats.get(language);
        if (model == null) {
            throw new IllegalArgumentException("Unknown language: " + language);
        }
        return model;
    }

    /// Whether the values differ from the ones applied last.
    ///
    /// @return `true` while there is something to apply
    BooleanBinding dirtyProperty() {
        return this.dirty;
    }

    /// Returns the values as they are now.
    ///
    /// @return the values
    Values values() {
        final var family = Optional.ofNullable(this.fontFamily.get())
                .filter(name -> !name.isBlank() && !name.equals(this.defaultFamily));
        final var size = Optional.ofNullable(this.fontSize.get())
                .filter(value -> Math.abs(value - this.defaultSize) >= SIZE_PRECISION
                        && EditorSettings.validFontSize(value))
                .map(OptionalDouble::of).orElse(OptionalDouble.empty());
        final var width = Optional.ofNullable(this.tabWidth.get())
                .filter(value -> value != this.defaultTabWidth && EditorSettings.validTabWidth(value))
                .map(OptionalInt::of).orElse(OptionalInt.empty());
        final var editor = new EditorSettings(this.separator.get(), width, indentChoice(), family, size,
                this.autoClose.get(), this.formatOnSave.get());
        final var chosen = new LinkedHashMap<String, FormatSettings>();
        for (final var language : this.languages) {
            chosen.put(language.id(), this.formats.get(language.id()).apply(language.current()));
        }
        return new Values(editor, this.theme.get(), this.wrap.get(), this.whitespace.get(), chosen);
    }

    /// Takes the values as they are now as the ones applied.
    ///
    /// @return the values
    Values apply() {
        final var values = values();
        this.applied.set(values);
        return values;
    }

    private IndentChoice indentChoice() {
        return switch (this.indent.get()) {
            case LANGUAGE -> IndentChoice.LANGUAGE;
            case TABS -> IndentChoice.TABS;
            case SPACES -> {
                final var count = this.indentSize.get();
                yield count != null && count >= IndentChoice.MIN_SPACES && count <= IndentChoice.MAX_SPACES
                        ? IndentChoice.spaces(count) : IndentChoice.spaces(SPACES);
            }
        };
    }

    /// Returns the name of a theme without its mnemonic.
    ///
    /// @param theme the theme
    /// @return the name
    static String label(final Theme theme) {
        return theme.displayName().replace("_", "");
    }

    /// Returns the name of a line separator of new files.
    ///
    /// @param separator the separator, or empty for the one of the system
    /// @return the name
    static String label(final Optional<LineSeparator> separator) {
        return separator.map(SettingsViewModel::label)
                .orElseGet(() -> Messages.format("settings.separator.system", LineSeparator.system().name()));
    }

    private static String label(final LineSeparator separator) {
        return Messages.get("separator." + separator.name().toLowerCase(Locale.ROOT));
    }

    /// How lines are indented, as the dialog offers it.
    enum IndentKind {

        /// As the language does.
        LANGUAGE,

        /// With tabs.
        TABS,

        /// With a number of spaces.
        SPACES;

        /// Returns the kind of an indentation.
        ///
        /// @param choice the indentation
        /// @return its kind
        static IndentKind of(final IndentChoice choice) {
            return switch (choice) {
                case IndentChoice.FollowLanguage _ -> LANGUAGE;
                case IndentChoice.Tabs _ -> TABS;
                case IndentChoice.Spaces _ -> SPACES;
            };
        }

        /// Returns the name shown in the dialog.
        ///
        /// @return the name
        String label() {
            return Messages.get("settings.indent." + name().toLowerCase(Locale.ROOT));
        }
    }
}
