package name.ulbricht.albedo.tabs;

import java.nio.file.Path;
import java.util.Optional;
import java.util.function.Supplier;

import javafx.beans.binding.Bindings;
import javafx.beans.binding.BooleanBinding;
import javafx.beans.property.ReadOnlyBooleanProperty;
import javafx.beans.property.ReadOnlyBooleanWrapper;
import javafx.beans.property.ReadOnlyObjectProperty;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.beans.property.ReadOnlyStringProperty;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.beans.value.ObservableValue;
import javafx.scene.control.Tab;
import javafx.scene.control.Tooltip;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.BorderPane;

import name.ulbricht.albedo.Messages;
import name.ulbricht.albedo.compare.CompareView;
import name.ulbricht.albedo.core.document.Document;
import name.ulbricht.albedo.core.language.LanguageChoice;
import name.ulbricht.albedo.core.outline.OutlineIndex;
import name.ulbricht.albedo.core.text.Encoding;
import name.ulbricht.albedo.core.text.LineSeparator;
import name.ulbricht.albedo.editor.EditorView;
import name.ulbricht.albedo.spi.EditingRules;

/// One open document: its tab and its editor.
///
/// The tab shows the name of the document and `●` while it has unsaved changes; the tooltip shows the file.
/// The encoding, the line separator and the language of the document are observable for the status bar. When the
/// file was changed on the disk while the document has unsaved changes, a bar above the editor asks what to keep;
/// the document can be compared with its file, next to it in the place of the editor.
public final class EditorTab {

    private final Document document;
    private final EditorView editor = new EditorView();
    private final Tab tab = new Tab();
    private final ReadOnlyObjectWrapper<Encoding> encoding = new ReadOnlyObjectWrapper<>(this, "encoding");
    private final ReadOnlyObjectWrapper<LineSeparator> lineSeparator =
            new ReadOnlyObjectWrapper<>(this, "lineSeparator");
    private final ReadOnlyBooleanWrapper mixedSeparators = new ReadOnlyBooleanWrapper(this, "mixedSeparators");
    private final ReadOnlyStringWrapper displayName = new ReadOnlyStringWrapper(this, "displayName");
    private final ReadOnlyObjectWrapper<LanguageChoice> language = new ReadOnlyObjectWrapper<>(this, "language");
    private final ReadOnlyObjectWrapper<Indent> indent = new ReadOnlyObjectWrapper<>(this, "indent");
    private final ReadOnlyObjectWrapper<OutlineIndex> outline =
            new ReadOnlyObjectWrapper<>(this, "outline", OutlineIndex.EMPTY);
    private final ReadOnlyObjectWrapper<Optional<Path>> path =
            new ReadOnlyObjectWrapper<>(this, "path", Optional.empty());
    private final BorderPane content = new BorderPane();
    private int writing;
    // the rules of the language, before the indentation of the EditorConfig files or the user replaces its unit
    private EditingRules languageRules = EditingRules.NONE;
    private FindBarView findBar;
    private ChangedBarViewModel bar;
    private final BooleanBinding comparable;
    private CompareView comparison;
    // whether the user chose the line separator, which then stays when the settings or EditorConfig files change
    private boolean separatorChosen;

    EditorTab(final Document document) {
        this.document = document;
        this.content.setCenter(this.editor.area());
        this.tab.setContent(this.content);
        this.tab.setUserData(this);
        this.tab.setTooltip(new Tooltip());
        this.editor.modifiedProperty().subscribe(this::update);
        this.comparable = Bindings.createBooleanBinding(() -> this.path.get().isPresent() && this.editor.isModified(),
                this.path, this.editor.modifiedProperty());
        // F7 and Shift+F7 move between the blocks of a comparison
        this.content.addEventFilter(KeyEvent.KEY_PRESSED, event -> {
            if (event.getCode() == KeyCode.F7 && this.comparison != null) {
                nextDifference(!event.isShiftDown());
                event.consume();
            }
        });
    }

    /// Tells whether the document can be compared with its file: it has a file and unsaved changes.
    ///
    /// @return the property
    public ObservableValue<Boolean> comparableProperty() {
        return this.comparable;
    }

    /// Returns the document.
    ///
    /// @return the document
    public Document document() {
        return this.document;
    }

    /// Returns the editor.
    ///
    /// @return the editor
    public EditorView editor() {
        return this.editor;
    }

    Tab tab() {
        return this.tab;
    }

    /// Returns the encoding the document is saved with.
    ///
    /// @return the property
    public ReadOnlyObjectProperty<Encoding> encodingProperty() {
        return this.encoding.getReadOnlyProperty();
    }

    /// Returns the line separator the document is saved with.
    ///
    /// @return the property
    public ReadOnlyObjectProperty<LineSeparator> lineSeparatorProperty() {
        return this.lineSeparator.getReadOnlyProperty();
    }

    /// Returns the language of the document and where the choice came from.
    ///
    /// @return the property
    public ReadOnlyObjectProperty<LanguageChoice> languageProperty() {
        return this.language.getReadOnlyProperty();
    }

    /// Returns how the lines of the document are indented.
    ///
    /// @return the property, `null` until the language of the document is known
    public ReadOnlyObjectProperty<Indent> indentProperty() {
        return this.indent.getReadOnlyProperty();
    }

    /// Returns the editing rules of the language of the document, with the unit of indentation of the language.
    ///
    /// @return the rules
    EditingRules languageRules() {
        return this.languageRules;
    }

    /// Changes the editing rules of the language of the document.
    ///
    /// @param rules the rules
    void languageRules(final EditingRules rules) {
        this.languageRules = rules;
    }

    /// Shows how the lines of the document are indented.
    ///
    /// @param value the indentation
    void indent(final Indent value) {
        this.indent.set(value);
    }

    /// Returns the structure of the document, as the outliner of its language found it when typing paused last.
    ///
    /// @return the property; [OutlineIndex#EMPTY] while the language has no outliner
    public ReadOnlyObjectProperty<OutlineIndex> outlineProperty() {
        return this.outline.getReadOnlyProperty();
    }

    /// Shows the structure of the document.
    ///
    /// @param value the structure
    void outline(final OutlineIndex value) {
        this.outline.set(value);
    }

    /// The file of the document, which changes when it is saved under another name.
    ///
    /// @return the property; empty while the document was never saved
    public ReadOnlyObjectProperty<Optional<Path>> pathProperty() {
        return this.path.getReadOnlyProperty();
    }

    /// Tells whether the file of the document has more than one kind of line separator.
    ///
    /// @return the property
    public ReadOnlyBooleanProperty mixedSeparatorsProperty() {
        return this.mixedSeparators.getReadOnlyProperty();
    }

    /// Returns the name of the document: the file name, or "Untitled-<n>" for a new document.
    ///
    /// @return the name
    public String name() {
        return this.document.path()
                .map(path -> String.valueOf(path.getFileName()))
                .orElseGet(() -> Messages.format("document.untitled", this.document.untitledNumber()));
    }

    /// Returns the name of the document, which changes when it is saved under another name.
    ///
    /// @return the property
    public ReadOnlyStringProperty nameProperty() {
        return this.displayName.getReadOnlyProperty();
    }

    /// Shows the bar that tells that the file was changed on the disk; while the document is compared with its file,
    /// the comparison stays.
    ///
    /// @param reload reads the file again and discards the unsaved changes
    /// @param keep keeps the unsaved changes; saving overwrites the file
    /// @param compare shows the document next to its file
    void showChanged(final Runnable reload, final Runnable keep, final Runnable compare) {
        final var actions = actions(reload, keep, compare, true);
        final var message = Messages.format("changed.text", name());
        if (this.bar == null) {
            showBar(new ChangedBarViewModel(message, true, actions));
        } else {
            this.bar.changedOnDisk(message, actions);
        }
    }

    /// Shows the document next to its file, in the place of its editor, with a bar above them.
    ///
    /// @param view the comparison
    /// @param reload reads the file again and discards the unsaved changes
    /// @param compare shows the document next to its file again after the comparison was closed
    void showComparison(final CompareView view, final Runnable reload, final Runnable compare) {
        hideComparison();
        if (this.bar == null) {
            showBar(new ChangedBarViewModel(Messages.format("compare.text", name()), false,
                    actions(reload, () -> { }, compare, false)));
        }
        this.comparison = view;
        this.bar.comparison(Optional.of(view));
        this.content.setCenter(view.node());
    }

    /// Tells whether the user chose the line separator of the document.
    ///
    /// @return `true` once the user chose it
    boolean separatorChosen() {
        return this.separatorChosen;
    }

    /// Notes that the user chose the line separator of the document.
    void chooseSeparator() {
        this.separatorChosen = true;
    }

    /// Returns the comparison of the document with its file while it is shown.
    ///
    /// @return the comparison, empty if none is shown
    public Optional<CompareView> comparison() {
        return Optional.ofNullable(this.comparison);
    }

    /// Moves to the next or the previous block of the comparison, if one is shown.
    ///
    /// @param forward `true` for the next block
    void nextDifference(final boolean forward) {
        comparison().ifPresent(view -> view.next(forward));
    }

    private void showBar(final ChangedBarViewModel model) {
        this.bar = model;
        this.content.setTop(ChangedBarView.load(model));
    }

    // what the buttons of the bar do; the bar of a change on the disk stays when only the comparison is closed
    private ChangedBarViewModel.Actions actions(final Runnable reload, final Runnable keep, final Runnable compare,
            final boolean changedOnDisk) {
        return new ChangedBarViewModel.Actions(() -> {
            hideChanged();
            reload.run();
        }, () -> {
            hideChanged();
            keep.run();
        }, compare, () -> {
            if (changedOnDisk) {
                hideComparison();
            } else {
                hideChanged();
            }
        });
    }

    /// Ends the comparison, if one is shown, and gives the editor its place again.
    void hideComparison() {
        if (this.comparison == null) {
            return;
        }
        this.comparison.close();
        this.comparison = null;
        if (this.bar != null) {
            this.bar.comparison(Optional.empty());
        }
        this.content.setCenter(this.editor.area());
        this.editor.area().requestFocus();
    }

    /// Shows the find bar below the editor, created on first use.
    ///
    /// @param create creates the bar
    /// @return the bar
    FindBarView showFindBar(final Supplier<FindBarView> create) {
        if (this.findBar == null) {
            this.findBar = create.get();
        }
        this.content.setBottom(this.findBar.node());
        return this.findBar;
    }

    /// Hides the find bar and gives the editor the focus again.
    void hideFindBar() {
        if (this.findBar != null && this.content.getBottom() != null) {
            this.findBar.closed();
            this.content.setBottom(null);
            this.editor.area().requestFocus();
        }
    }

    /// Returns the find bar while it is shown.
    ///
    /// @return the bar, empty while it is hidden
    Optional<FindBarView> findBar() {
        return this.content.getBottom() == null ? Optional.empty() : Optional.ofNullable(this.findBar);
    }

    /// Hides the bar that tells that the file was changed on the disk, and ends the comparison with the file.
    void hideChanged() {
        hideComparison();
        this.bar = null;
        this.content.setTop(null);
    }

    /// Tells whether the bar that tells that the file was changed on the disk is shown.
    ///
    /// @return `true` while the bar is shown
    boolean isChangedShown() {
        return this.content.getTop() != null;
    }

    /// Counts a write of the file that starts or ends; changes on the disk during a write are its own.
    ///
    /// @param started `true` when a write starts, `false` when it ends
    void writing(final boolean started) {
        this.writing += started ? 1 : -1;
    }

    /// Tells whether the file is being written.
    ///
    /// @return `true` while a write runs
    boolean isWriting() {
        return this.writing > 0;
    }

    /// Shows the current state of the document; to be called after the document changed.
    void update() {
        this.displayName.set(name());
        this.path.set(this.document.path());
        this.tab.setText(this.editor.isModified() ? name() + " ●" : name());
        this.tab.getTooltip().setText(this.document.path().map(String::valueOf).orElse(name()));
        this.encoding.set(this.document.encoding());
        this.lineSeparator.set(this.document.lineSeparator());
        this.mixedSeparators.set(this.document.mixedSeparators());
        this.language.set(this.document.language());
    }
}
