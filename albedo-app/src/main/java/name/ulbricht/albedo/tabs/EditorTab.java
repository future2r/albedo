package name.ulbricht.albedo.tabs;

import java.nio.file.Path;
import java.util.Optional;
import java.util.function.Supplier;

import javafx.beans.property.ReadOnlyBooleanProperty;
import javafx.beans.property.ReadOnlyBooleanWrapper;
import javafx.beans.property.ReadOnlyObjectProperty;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.beans.property.ReadOnlyStringProperty;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.Tab;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;

import name.ulbricht.albedo.Messages;
import name.ulbricht.albedo.core.document.Document;
import name.ulbricht.albedo.core.language.LanguageChoice;
import name.ulbricht.albedo.core.text.Encoding;
import name.ulbricht.albedo.core.text.LineSeparator;
import name.ulbricht.albedo.editor.EditorView;

/// One open document: its tab and its editor.
///
/// The tab shows the name of the document and `●` while it has unsaved changes; the tooltip shows the file.
/// The encoding, the line separator and the language of the document are observable for the status bar. When the
/// file was changed on the disk while the document has unsaved changes, a bar above the editor asks what to keep.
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
    private final ReadOnlyObjectWrapper<Optional<Path>> path =
            new ReadOnlyObjectWrapper<>(this, "path", Optional.empty());
    private final BorderPane content = new BorderPane();
    private int writing;
    private FindBar findBar;

    EditorTab(final Document document) {
        this.document = document;
        this.content.setCenter(this.editor.area());
        this.tab.setContent(this.content);
        this.tab.setUserData(this);
        this.tab.setTooltip(new Tooltip());
        this.editor.modifiedProperty().subscribe(this::update);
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

    /// Shows the bar that tells that the file was changed on the disk.
    ///
    /// @param reload reads the file again and discards the unsaved changes
    /// @param keep keeps the unsaved changes; saving overwrites the file
    void showChanged(final Runnable reload, final Runnable keep) {
        final var text = new Label(Messages.format("changed.text", name()));
        final var space = new Region();
        HBox.setHgrow(space, Priority.ALWAYS);
        final var reloadButton = new Button(Messages.get("changed.reload"));
        reloadButton.setOnAction(_ -> {
            hideChanged();
            reload.run();
        });
        final var keepButton = new Button(Messages.get("changed.keep"));
        keepButton.setOnAction(_ -> {
            hideChanged();
            keep.run();
        });
        final var bar = new HBox(text, space, reloadButton, keepButton);
        bar.getStyleClass().add("changed-bar");
        this.content.setTop(bar);
    }

    /// Shows the find bar below the editor, created on first use.
    ///
    /// @param create creates the bar
    /// @return the bar
    FindBar showFindBar(final Supplier<FindBar> create) {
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
    Optional<FindBar> findBar() {
        return this.content.getBottom() == null ? Optional.empty() : Optional.ofNullable(this.findBar);
    }

    /// Hides the bar that tells that the file was changed on the disk.
    void hideChanged() {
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
