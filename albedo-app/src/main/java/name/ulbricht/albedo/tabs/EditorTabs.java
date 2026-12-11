package name.ulbricht.albedo.tabs;

import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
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
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.stage.Window;

import name.ulbricht.albedo.Messages;
import name.ulbricht.albedo.core.document.Document;
import name.ulbricht.albedo.core.io.BinaryFileException;
import name.ulbricht.albedo.core.io.DocumentReader;
import name.ulbricht.albedo.core.io.DocumentWriter;
import name.ulbricht.albedo.core.io.TextFile;
import name.ulbricht.albedo.core.task.TaskService;
import name.ulbricht.albedo.core.text.LineSeparator;
import name.ulbricht.albedo.dialog.ErrorDialog;
import name.ulbricht.albedo.dialog.FileDialogs;
import name.ulbricht.albedo.dialog.UnsavedChangesDialog;
import name.ulbricht.albedo.theme.ThemeManager;

/// The open documents as tabs: new, open, save, save as and close.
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
        final var tab = new EditorTab(Document.untitled(Document.nextUntitled(documents), StandardCharsets.UTF_8,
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
                    final var tab = new EditorTab(Document.of(file, content.charset(), content.lineSeparator()));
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

    private CompletableFuture<Boolean> write(final EditorTab tab, final Path file) {
        final var document = tab.document();
        final var editor = tab.editor();
        final var version = editor.version();
        final var content = new TextFile(editor.text(), document.charset(), document.lineSeparator());
        return this.tasks.submit(() -> {
            DocumentWriter.write(file, content);
            return file;
        }).handleAsync((_, error) -> {
            if (error != null) {
                failed(Messages.format("error.save", file), cause(error));
                return false;
            }
            document.savedAs(file);
            editor.saved(version);
            tab.updateTitle();
            return true;
        }, FX);
    }

    private Optional<EditorTab> find(final Path file) {
        return tabs().stream().filter(tab -> tab.document().isFile(file)).findFirst();
    }

    private void add(final EditorTab tab) {
        tab.updateTitle();
        this.pane.getTabs().add(tab.tab());
        select(tab);
    }

    private void select(final EditorTab tab) {
        this.pane.getSelectionModel().select(tab.tab());
        tab.editor().area().requestFocus();
    }

    private void remove(final EditorTab tab) {
        this.pane.getTabs().remove(tab.tab());
    }

    private void failed(final String header, final Throwable error) {
        final var details = switch (error) {
            case BinaryFileException _ -> Messages.get("error.binary");
            case CharacterCodingException _ -> Messages.get("error.unmappable");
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
