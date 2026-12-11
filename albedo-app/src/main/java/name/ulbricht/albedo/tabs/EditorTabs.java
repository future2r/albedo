package name.ulbricht.albedo.tabs;

import java.nio.file.AccessDeniedException;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.Executor;

import javafx.application.Platform;
import javafx.beans.property.ReadOnlyObjectProperty;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.collections.ListChangeListener;
import javafx.scene.Node;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.stage.Window;
import javafx.util.Subscription;

import name.ulbricht.albedo.Messages;
import name.ulbricht.albedo.core.document.Document;
import name.ulbricht.albedo.core.io.BinaryFileException;
import name.ulbricht.albedo.core.io.DocumentReader;
import name.ulbricht.albedo.core.io.DocumentWriter;
import name.ulbricht.albedo.core.io.TextFile;
import name.ulbricht.albedo.core.io.UnmappableException;
import name.ulbricht.albedo.core.task.TaskService;
import name.ulbricht.albedo.core.text.Bom;
import name.ulbricht.albedo.core.text.Encoding;
import name.ulbricht.albedo.core.text.LineSeparator;
import name.ulbricht.albedo.dialog.ConfirmDialog;
import name.ulbricht.albedo.dialog.EncodingDialog;
import name.ulbricht.albedo.dialog.ErrorDialog;
import name.ulbricht.albedo.dialog.FileDialogs;
import name.ulbricht.albedo.dialog.UnmappableDialog;
import name.ulbricht.albedo.dialog.UnsavedChangesDialog;
import name.ulbricht.albedo.theme.ThemeManager;

/// The open documents as tabs: new, open, save, save as and close, and the encoding and line separator of a
/// document.
///
/// Files are read and written in the background; every returned future completes on the JavaFX thread.
public final class EditorTabs {

    private static final Executor FX = Platform::runLater;

    private final TabPane pane = new TabPane();
    private final ReadOnlyObjectWrapper<EditorTab> selected = new ReadOnlyObjectWrapper<>(this, "selected");
    private final TaskService tasks;
    private final DocumentReader reader;
    private final FileDialogs dialogs;
    private final ThemeManager themes;

    /// Creates the tabs, without any open document.
    ///
    /// @param tasks runs the reading and writing of files
    /// @param reader reads files
    /// @param dialogs the file dialogs
    /// @param themes the theme manager, for the colours of dialogs
    public EditorTabs(final TaskService tasks, final DocumentReader reader, final FileDialogs dialogs,
            final ThemeManager themes) {
        this.tasks = tasks;
        this.reader = reader;
        this.dialogs = dialogs;
        this.themes = themes;
        this.pane.getStyleClass().add("editor-tabs");
        this.pane.setTabClosingPolicy(TabPane.TabClosingPolicy.ALL_TABS);
        this.pane.getSelectionModel().selectedItemProperty()
                .subscribe(tab -> this.selected.set(tab == null ? null : (EditorTab) tab.getUserData()));
        this.selected.subscribe(tab -> {
            if (tab != null) {
                focus(tab.editor().area());
            }
        });
        this.pane.getTabs().addListener((ListChangeListener<Tab>) change -> {
            while (change.next()) {
                change.getAddedSubList().forEach(tab -> tab.setOnCloseRequest(event -> {
                    event.consume();
                    close((EditorTab) tab.getUserData());
                }));
            }
        });
    }

    /// Returns the control.
    ///
    /// @return the tab pane
    public TabPane pane() {
        return this.pane;
    }

    /// Returns the document whose tab is selected.
    ///
    /// @return the property, `null` while no document is open
    public ReadOnlyObjectProperty<EditorTab> selectedProperty() {
        return this.selected.getReadOnlyProperty();
    }

    /// Returns the open documents in the order of their tabs.
    ///
    /// @return the open documents
    public List<EditorTab> tabs() {
        return this.pane.getTabs().stream().map(tab -> (EditorTab) tab.getUserData()).toList();
    }

    /// Opens a new, empty document and selects it.
    ///
    /// @return the new document
    public EditorTab newFile() {
        final var documents = tabs().stream().map(EditorTab::document).toList();
        final var tab = new EditorTab(Document.untitled(Document.nextUntitled(documents), Encoding.UTF_8,
                LineSeparator.system()));
        add(tab);
        return tab;
    }

    /// Asks for files and opens them.
    public void open() {
        open(this.dialogs.open(window()));
    }

    /// Opens files in the background; a file that is already open is selected.
    ///
    /// @param files the files
    public void open(final List<Path> files) {
        for (final var file : files) {
            final var open = find(file);
            if (open.isPresent()) {
                select(open.get());
                continue;
            }
            this.tasks.submit(() -> this.reader.read(file)).whenCompleteAsync((content, error) -> {
                if (error != null) {
                    failed(Messages.format("error.open", file), cause(error));
                } else if (find(file).isPresent()) {
                    select(find(file).get());
                } else {
                    final var tab = new EditorTab(Document.of(file, content));
                    tab.editor().load(content.text());
                    add(tab);
                }
            }, FX);
        }
    }

    /// Saves the selected document.
    public void saveSelected() {
        Optional.ofNullable(this.selected.get()).ifPresent(this::save);
    }

    /// Saves the selected document in a file the user chooses.
    public void saveSelectedAs() {
        Optional.ofNullable(this.selected.get()).ifPresent(this::saveAs);
    }

    /// Closes the selected document, asking first if it has unsaved changes.
    public void closeSelected() {
        Optional.ofNullable(this.selected.get()).ifPresent(this::close);
    }

    /// Saves a document in its file; a new document asks for a file.
    ///
    /// @param tab the document
    /// @return `true` once it is saved, `false` if the user cancelled or saving failed
    public CompletableFuture<Boolean> save(final EditorTab tab) {
        final var file = tab.document().path();
        return file.isPresent() ? write(tab, file.get()) : saveAs(tab);
    }

    /// Saves a document in a file the user chooses.
    ///
    /// @param tab the document
    /// @return `true` once it is saved, `false` if the user cancelled or saving failed
    public CompletableFuture<Boolean> saveAs(final EditorTab tab) {
        return this.dialogs.save(window(), tab.document().path(), tab.name())
                .map(file -> write(tab, file))
                .orElseGet(() -> CompletableFuture.completedFuture(false));
    }

    /// Closes a document; if it has unsaved changes, the user decides whether to save them first.
    ///
    /// @param tab the document
    /// @return `true` once it is closed, `false` if it stays open
    public CompletableFuture<Boolean> close(final EditorTab tab) {
        if (!tab.editor().isModified()) {
            remove(tab);
            return CompletableFuture.completedFuture(true);
        }
        select(tab);
        return switch (UnsavedChangesDialog.ask(window(), this.themes, tab.name())) {
            case SAVE -> save(tab).thenApply(saved -> {
                if (saved) {
                    remove(tab);
                }
                return saved;
            });
            case DISCARD -> {
                remove(tab);
                yield CompletableFuture.completedFuture(true);
            }
            case CANCEL -> CompletableFuture.completedFuture(false);
        };
    }

    /// Closes all documents one after the other, asking for each one with unsaved changes.
    ///
    /// @return `true` once all are closed, `false` if the user kept one open
    public CompletableFuture<Boolean> closeAll() {
        var result = CompletableFuture.completedFuture(true);
        for (final var tab : new ArrayList<>(tabs())) {
            result = result.thenCompose(closed -> closed ? close(tab) : CompletableFuture.completedFuture(false));
        }
        return result;
    }

    /// Changes the line separator a document is saved with; the document counts as modified.
    ///
    /// @param tab the document
    /// @param separator the line separator
    public void changeLineSeparator(final EditorTab tab, final LineSeparator separator) {
        final var document = tab.document();
        if (separator != document.lineSeparator() || document.mixedSeparators()) {
            document.lineSeparator(separator);
            tab.editor().markModified();
            tab.update();
        }
    }

    /// Writes or omits the byte order mark when the document is saved; the document counts as modified.
    ///
    /// @param tab the document
    /// @param bom `true` to start the file with a byte order mark
    public void changeByteOrderMark(final EditorTab tab, final boolean bom) {
        final var document = tab.document();
        if (bom != document.encoding().bom() && (!bom || Bom.supports(document.encoding().charset()))) {
            document.encoding(document.encoding().withBom(bom));
            tab.editor().markModified();
            tab.update();
        }
    }

    /// Asks for a charset and reads the file of a document again in it; unsaved changes are lost after the user
    /// confirmed it.
    ///
    /// @param tab the document, which must have a file
    public void reopenWithEncoding(final EditorTab tab) {
        final var file = tab.document().path();
        if (file.isEmpty()) {
            return;
        }
        final var charset = EncodingDialog.choose(window(), this.themes, Messages.get("encoding.reopen.title"),
                tab.document().encoding().charset());
        if (charset.isEmpty() || tab.editor().isModified() && !ConfirmDialog.ask(window(), this.themes,
                Messages.format("reopen.header", tab.name()), Messages.get("reopen.text"),
                Messages.get("reopen.confirm"))) {
            return;
        }
        this.tasks.submit(() -> this.reader.read(file.get(), charset.get())).whenCompleteAsync((content, error) -> {
            if (error != null) {
                failed(Messages.format("error.open", file.get()), cause(error));
            } else {
                tab.document().reloaded(content);
                tab.editor().load(content.text());
                tab.update();
            }
        }, FX);
    }

    /// Asks for a charset and saves a document in it; the byte order mark is kept where the charset allows it.
    ///
    /// @param tab the document
    /// @return `true` once it is saved, `false` if the user cancelled or saving failed; then the document keeps
    ///     its encoding
    public CompletableFuture<Boolean> saveWithEncoding(final EditorTab tab) {
        final var document = tab.document();
        final var previous = document.encoding();
        final var charset = EncodingDialog.choose(window(), this.themes, Messages.get("encoding.save.title"),
                previous.charset());
        if (charset.isEmpty()) {
            return CompletableFuture.completedFuture(false);
        }
        document.encoding(new Encoding(charset.get(), previous.bom() && Bom.supports(charset.get())));
        tab.update();
        return save(tab).thenApply(saved -> {
            if (!saved) {
                document.encoding(previous);
                tab.update();
            }
            return saved;
        });
    }

    private CompletableFuture<Boolean> write(final EditorTab tab, final Path file) {
        final var document = tab.document();
        if (document.replacedBytes() && !ConfirmDialog.ask(window(), this.themes,
                Messages.format("replaced.header", tab.name()),
                Messages.format("replaced.text", document.encoding().charset().name()),
                Messages.get("replaced.confirm"))) {
            return CompletableFuture.completedFuture(false);
        }
        if (document.mixedSeparators() && !ConfirmDialog.ask(window(), this.themes,
                Messages.format("mixed.header", tab.name()),
                Messages.format("mixed.text", document.lineSeparator().name()), Messages.get("mixed.confirm"))) {
            return CompletableFuture.completedFuture(false);
        }
        return write(tab, file, false);
    }

    private CompletableFuture<Boolean> write(final EditorTab tab, final Path file, final boolean replace) {
        final var document = tab.document();
        final var editor = tab.editor();
        final var version = editor.version();
        final var content = new TextFile(editor.text(), document.encoding(), document.lineSeparator());
        return this.tasks.submit(() -> DocumentWriter.write(file, content, replace)).handleAsync((written, error) -> {
            if (error == null) {
                document.savedAs(file);
                if (written.equals(content.text())) {
                    editor.saved(version);
                } else if (editor.version() == version) {
                    // the file holds substitutes: show them, so the editor shows what was saved
                    editor.showSaved(written);
                }
                // otherwise the text was edited while it was saved: it differs from the file and stays modified
                tab.update();
                return CompletableFuture.completedFuture(true);
            }
            if (cause(error) instanceof final UnmappableException unmappable) {
                return UnmappableDialog.ask(window(), this.themes, tab.name(), unmappable)
                        ? write(tab, file, true)
                        : CompletableFuture.completedFuture(false);
            }
            failed(Messages.format("error.save", file), cause(error));
            return CompletableFuture.completedFuture(false);
        }, FX).thenCompose(result -> result);
    }

    private Optional<EditorTab> find(final Path file) {
        return tabs().stream().filter(tab -> tab.document().isFile(file)).findFirst();
    }

    private void add(final EditorTab tab) {
        tab.update();
        this.pane.getTabs().add(tab.tab());
        select(tab);
    }

    private void select(final EditorTab tab) {
        this.pane.getSelectionModel().select(tab.tab());
    }

    /// Moves the focus into an editor once it is in the scene, after the current event: a closing menu gives the
    /// focus back to the node that had it before.
    private static void focus(final Node area) {
        if (area.getScene() != null) {
            Platform.runLater(area::requestFocus);
            return;
        }
        final var added = new Subscription[1];
        added[0] = area.sceneProperty().subscribe((_, scene) -> {
            if (scene != null) {
                added[0].unsubscribe();
                Platform.runLater(area::requestFocus);
            }
        });
    }

    private void remove(final EditorTab tab) {
        this.pane.getTabs().remove(tab.tab());
    }

    private void failed(final String header, final Throwable error) {
        final var details = switch (error) {
            case BinaryFileException _ -> Messages.get("error.binary");
            case NoSuchFileException _ -> Messages.get("error.missing");
            case AccessDeniedException _ -> Messages.get("error.denied");
            default -> String.valueOf(error.getLocalizedMessage());
        };
        ErrorDialog.show(window(), this.themes, header, details);
    }

    private static Throwable cause(final Throwable error) {
        return error instanceof CompletionException && error.getCause() != null ? error.getCause() : error;
    }

    private Window window() {
        final var scene = this.pane.getScene();
        return scene == null ? null : scene.getWindow();
    }
}
