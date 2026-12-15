package name.ulbricht.albedo.tabs;

import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.AccessDeniedException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.Set;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.Executor;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.stream.Collectors;

import javafx.animation.PauseTransition;
import javafx.application.Platform;
import javafx.beans.property.ReadOnlyObjectProperty;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.collections.ListChangeListener;
import javafx.scene.Node;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import javafx.stage.Window;
import javafx.util.Duration;
import javafx.util.Subscription;

import name.ulbricht.albedo.Messages;
import name.ulbricht.albedo.compare.CompareView;
import name.ulbricht.albedo.core.document.Document;
import name.ulbricht.albedo.core.edit.Fixes;
import name.ulbricht.albedo.core.edit.LinePosition;
import name.ulbricht.albedo.core.edit.Whitespace;
import name.ulbricht.albedo.core.editorconfig.EditorConfig;
import name.ulbricht.albedo.core.editorconfig.EditorConfigLookup;
import name.ulbricht.albedo.core.io.BinaryFileException;
import name.ulbricht.albedo.core.io.DocumentReader;
import name.ulbricht.albedo.core.io.DocumentWriter;
import name.ulbricht.albedo.core.io.TextFile;
import name.ulbricht.albedo.core.io.UnmappableException;
import name.ulbricht.albedo.core.language.LanguageChoice;
import name.ulbricht.albedo.core.language.LanguageResolver;
import name.ulbricht.albedo.core.language.PluginCalls;
import name.ulbricht.albedo.core.outline.OutlineIndex;
import name.ulbricht.albedo.core.search.FileSearch;
import name.ulbricht.albedo.core.settings.EditorSettings;
import name.ulbricht.albedo.core.settings.ViewSettings;
import name.ulbricht.albedo.core.task.TaskService;
import name.ulbricht.albedo.core.text.Bom;
import name.ulbricht.albedo.core.text.Encoding;
import name.ulbricht.albedo.core.text.LineSeparator;
import name.ulbricht.albedo.core.validation.DiskTexts;
import name.ulbricht.albedo.core.validation.FolderContext;
import name.ulbricht.albedo.core.workspace.DiskWatcher;
import name.ulbricht.albedo.dialog.ConfirmDialog;
import name.ulbricht.albedo.dialog.EncodingDialog;
import name.ulbricht.albedo.dialog.ErrorDialog;
import name.ulbricht.albedo.dialog.FileDialogs;
import name.ulbricht.albedo.dialog.UnmappableDialog;
import name.ulbricht.albedo.dialog.UnsavedChangesDialog;
import name.ulbricht.albedo.editor.EditorView;
import name.ulbricht.albedo.editor.Mark;
import name.ulbricht.albedo.editor.TextEdit;
import name.ulbricht.albedo.spi.CharacterEscaper;
import name.ulbricht.albedo.spi.CommandContext;
import name.ulbricht.albedo.spi.CommandResult;
import name.ulbricht.albedo.spi.Diagnostic;
import name.ulbricht.albedo.spi.EditingRules;
import name.ulbricht.albedo.spi.Fix;
import name.ulbricht.albedo.spi.FormatException;
import name.ulbricht.albedo.spi.FormatSettings;
import name.ulbricht.albedo.spi.IndentRule;
import name.ulbricht.albedo.spi.Language;
import name.ulbricht.albedo.spi.LanguageCommand;
import name.ulbricht.albedo.spi.Outline;
import name.ulbricht.albedo.spi.Severity;
import name.ulbricht.albedo.spi.ValidationContext;
import name.ulbricht.albedo.theme.ThemeManager;

import jfx.incubator.scene.control.richtext.TextPos;
import jfx.incubator.scene.control.richtext.model.CodeTextModel;

/// The open documents as tabs: new, open, save, save as and close, and the encoding and line separator of a
/// document.
///
/// Files are read and written in the background; every returned future completes on the JavaFX thread. The
/// folders of the open files are watched: a file that was changed on the disk is read again, or, if its document
/// has unsaved changes, the user decides.
public final class EditorTabs {

    private static final Executor FX = Platform::runLater;
    // how long typing pauses before the language of a guessed document is detected again
    private static final Duration DETECT_DELAY = Duration.millis(500);
    // the spaces of one level in place of a tab when nothing gives their number
    private static final int SPACES = 4;

    private final TabPane pane = new TabPane();
    // the documents being checked in the background, and those to check again once that is done
    private final Set<EditorTab> validating = new HashSet<>();
    private final Set<EditorTab> validateAgain = new HashSet<>();
    // what waits for the marks of a document to fit its text again, run once its next check is done
    private final Map<EditorTab, List<Runnable>> checked = new HashMap<>();
    // the documents whose structure is being found in the background, and those to look at again once that is done
    private final Set<EditorTab> outlining = new HashSet<>();
    private final Set<EditorTab> outlineAgain = new HashSet<>();
    // the documents whose last check compared them with other files in their folder, with the names of the files read
    private final Map<EditorTab, Set<String>> comparing = new HashMap<>();
    private final ReadOnlyObjectWrapper<EditorTab> selected = new ReadOnlyObjectWrapper<>(this, "selected");
    private final TaskService tasks;
    private final DocumentReader reader;
    private final LanguageResolver resolver;
    private final FileDialogs dialogs;
    private final ThemeManager themes;
    private final DiskWatcher watcher;
    private final EditorConfigLookup editorConfigs = new EditorConfigLookup();
    // the files a validator compares with, read as a document of them would be read
    private final DiskTexts diskTexts;
    // the folder whose EditorConfig files a new document follows
    private Supplier<Optional<Path>> folder = Optional::empty;
    // told about every file the user opened or saved under a new name
    private Consumer<Path> used = _ -> { };
    // asks for a line to go to in a document
    private Consumer<EditorTab> goToLine = _ -> { };
    // receives the texts that commands copy
    private Consumer<String> clipboard = EditorTabs::copyToSystem;
    // shows an error with its header and details
    private BiConsumer<String, String> errors = this::showError;
    // asks what to do with the unsaved changes of a document, by its name
    private Function<String, UnsavedChangesDialog.Choice> unsaved = this::askUnsaved;
    // what the user chose for every editor
    private EditorSettings settings = EditorSettings.DEFAULTS;
    private ViewSettings view = ViewSettings.DEFAULTS;
    private CompletableFuture<Void> watching = CompletableFuture.completedFuture(null);

    /// Creates the tabs, without any open document.
    ///
    /// @param tasks runs the reading and writing of files
    /// @param reader reads files
    /// @param resolver decides the language of a document
    /// @param dialogs the file dialogs
    /// @param themes the theme manager, for the colours of dialogs
    /// @param watcher watches the folders of the open files; its changes are passed to [#changedOnDisk(Set)]
    public EditorTabs(final TaskService tasks, final DocumentReader reader, final LanguageResolver resolver,
            final FileDialogs dialogs, final ThemeManager themes, final DiskWatcher watcher) {
        this.tasks = tasks;
        this.reader = reader;
        this.resolver = resolver;
        this.dialogs = dialogs;
        this.themes = themes;
        this.watcher = watcher;
        this.diskTexts = new DiskTexts(file -> reader.with(this.editorConfigs.lookup(file))
                .read(file, resolver.byFileName(file)).text());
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

    /// Names the folder whose EditorConfig files a new document follows until it is saved: usually the opened
    /// folder.
    ///
    /// @param supplier tells the folder, empty while none is open
    public void editorConfigFolder(final Supplier<Optional<Path>> supplier) {
        this.folder = supplier;
    }

    /// Names who is told about every file that the user opened, also when it was open already, and every file a
    /// document was saved in under a new name; the files of the last session that are opened again are not told.
    ///
    /// @param listener receives the file, on the JavaFX thread
    public void onFileUsed(final Consumer<Path> listener) {
        this.used = listener;
    }

    /// Returns what the user chose for every editor.
    ///
    /// @return the settings in use
    public EditorSettings editorSettings() {
        return this.settings;
    }

    /// Uses what the user chose for every editor: open documents take the indentation, the width of a tab, the
    /// font and whether brackets are closed at once, and a new document that still has the line separator of the
    /// settings before takes the new one.
    ///
    /// @param changed the settings
    public void editorSettings(final EditorSettings changed) {
        final var before = this.settings;
        if (changed.equals(before)) {
            return;
        }
        this.settings = changed;
        for (final var tab : tabs()) {
            final var document = tab.document();
            if (document.path().isEmpty() && !tab.separatorChosen() && document.editorConfig().endOfLine().isEmpty()
                    && document.lineSeparator() == before.separatorOfNewFiles()) {
                document.lineSeparator(changed.separatorOfNewFiles());
            }
            applyIndent(tab);
            applyFont(tab);
            tab.editor().autoClose(changed.autoClose());
            tab.update();
        }
    }

    /// Returns how the editors show their text.
    ///
    /// @return the settings in use
    public ViewSettings viewSettings() {
        return this.view;
    }

    /// Shows the text of every editor as the View menu says: open documents wrap their lines, draw white space and
    /// take the zoom at once.
    ///
    /// @param changed the settings
    public void viewSettings(final ViewSettings changed) {
        if (changed.equals(this.view)) {
            return;
        }
        this.view = changed;
        for (final var tab : tabs()) {
            applyView(tab);
            applyFont(tab);
        }
    }

    /// Opens a new, empty document and selects it. It follows the EditorConfig files of the opened folder, which are
    /// read in the background.
    ///
    /// @return the new document
    public EditorTab newFile() {
        final var documents = tabs().stream().map(EditorTab::document).toList();
        final var tab = new EditorTab(Document.untitled(Document.nextUntitled(documents), Encoding.UTF_8,
                this.settings.separatorOfNewFiles()));
        add(tab);
        lookUpEditorConfig(tab);
        return tab;
    }

    /// Asks for files and opens them.
    public void open() {
        this.dialogs.open(window()).thenAccept(this::open);
    }

    /// Opens files in the background; a file that is already open is selected.
    ///
    /// @param files the files
    /// @return completes when every file is open or its error was shown
    public CompletableFuture<Void> open(final List<Path> files) {
        return open(files, false);
    }

    /// Opens the files of the last session in the order of their tabs and selects one of them; files that
    /// cannot be read any more are left out without a message.
    ///
    /// @param files the files
    /// @param selected the file to select
    /// @param languages the languages the user chose for files, by identifier; empty for plain text
    /// @return completes when the files are open
    public CompletableFuture<Void> restore(final List<Path> files, final Optional<Path> selected,
            final Map<Path, String> languages) {
        return open(files, true).thenRun(() -> {
            languages.forEach((file, id) -> find(file).ifPresent(tab -> {
                final var language = this.resolver.registry().byId(id);
                if (id.isEmpty() || language.isPresent()) {
                    language(tab, new LanguageChoice.ByUser(language));
                }
            }));
            selected.flatMap(this::find).ifPresent(this::select);
        });
    }

    /// Passes changes on the disk to the open files: a file that someone else changed is read again; if its
    /// document has unsaved changes, a bar above the editor asks whether to read it again. Documents that were
    /// compared with the files of a folder are checked again.
    ///
    /// @param directories the folders whose content changed
    /// @return completes when every file in the folders was checked and, if needed, read again or asked about
    public CompletableFuture<Void> changedOnDisk(final Set<Path> directories) {
        directories.forEach(directory -> {
            // a file may have changed without a new time or size
            this.diskTexts.forget(directory);
            validateFolder(directory, Optional.empty());
        });
        return CompletableFuture.allOf(tabs().stream()
                .flatMap(tab -> tab.document().path()
                        .filter(file -> directories.contains(file.getParent()))
                        .map(file -> check(tab, file))
                        .stream())
                .toArray(CompletableFuture[]::new));
    }

    private CompletableFuture<Void> open(final List<Path> files, final boolean quiet) {
        // the files are read at the same time, their tabs are added in the given order
        var done = CompletableFuture.<Void>completedFuture(null);
        for (final var file : files) {
            final var read = find(file).isPresent()
                    ? CompletableFuture.<Loaded>completedFuture(null)
                    : this.tasks.run(Messages.format("task.open", file.getFileName()), () -> read(file, null))
                            .result();
            // one file that fails does not stop the others
            done = done.exceptionally(_ -> null).thenCompose(_ -> read.handleAsync((loaded, error) -> {
                if (find(file).isPresent()) {
                    select(find(file).get());
                    if (!quiet) {
                        this.used.accept(file);
                    }
                } else if (error == null && loaded == null) {
                    // the file was open when it was asked for, and its tab was closed since
                    return open(List.of(file), quiet);
                } else if (error != null) {
                    if (!quiet) {
                        failed(Messages.format("error.open", file), cause(error));
                    }
                } else {
                    final var tab = new EditorTab(Document.of(file, loaded.content()));
                    tab.document().modifiedTime(loaded.time());
                    tab.document().editorConfig(loaded.editorConfig());
                    tab.editor().load(loaded.model());
                    language(tab, loaded.language());
                    add(tab);
                    if (!quiet) {
                        this.used.accept(file);
                    }
                }
                return CompletableFuture.<Void>completedFuture(null);
            }, FX).thenCompose(opened -> opened));
        }
        return done.exceptionally(_ -> null);
    }

    /// Reads a file and the time it was last modified, finds its language and puts its text into a model for the
    /// editor; the time is taken first, so a later change is noticed. The language known from the file name takes
    /// part in finding the charset, and so do the EditorConfig files of the file.
    private Loaded read(final Path file, final Charset charset) throws IOException {
        final var time = Files.getLastModifiedTime(file);
        final var byName = this.resolver.byFileName(file);
        final var config = this.editorConfigs.lookup(file);
        final var reader = this.reader.with(config);
        final var content = charset == null ? reader.read(file, byName) : reader.read(file, charset);
        final var language = this.resolver.resolve(Optional.of(file), content.text());
        return new Loaded(content, time, EditorView.model(content.text()), language, config);
    }

    /// Compares the time a file was last modified with the time its document knows.
    private CompletableFuture<Void> check(final EditorTab tab, final Path file) {
        if (tab.isWriting()) {
            return CompletableFuture.completedFuture(null);
        }
        return this.tasks.submit(() -> Files.exists(file) ? Optional.of(Files.getLastModifiedTime(file))
                : Optional.<FileTime>empty()).thenComposeAsync(time -> {
                    if (time.isEmpty() || tab.isWriting() || !tabs().contains(tab) || !tab.document().isFile(file)
                            || time.equals(tab.document().modifiedTime())) {
                        return CompletableFuture.<Void>completedFuture(null);
                    }
                    if (tab.editor().isModified()) {
                        tab.showChanged(() -> reload(tab, file), () -> tab.document().modifiedTime(time.get()),
                                () -> compare(tab, file));
                        // a comparison that is shown follows the file
                        return tab.comparison().map(view -> readForComparison(tab, file, view))
                                .orElseGet(() -> CompletableFuture.completedFuture(null));
                    }
                    return reload(tab, file);
                }, FX);
    }

    /// Shows a document next to its file on the disk, in the place of its editor; the document stays editable, and
    /// blocks of the file can be taken over into it. A document without a file is not compared.
    ///
    /// @param tab the document
    /// @return completes when the file is read and shown; the texts are compared in the background after that
    public CompletableFuture<Void> compareWithFile(final EditorTab tab) {
        return tab.document().path().map(file -> compare(tab, file))
                .orElseGet(() -> CompletableFuture.completedFuture(null));
    }

    private CompletableFuture<Void> compare(final EditorTab tab, final Path file) {
        // the text on the disk is coloured like the document
        final var highlighter = tab.document().language().language().flatMap(language -> PluginCalls.call(language,
                "highlighter", language::highlighter, Optional.empty()));
        // a comparison that is shown gives the editor back first, so that the new one can take it
        tab.hideComparison();
        final var view = CompareView.load(tab.editor(), highlighter, this.tasks);
        tab.showComparison(view, () -> reload(tab, file), () -> compare(tab, file));
        return readForComparison(tab, file, view);
    }

    /// Reads a file in the charset of its document and shows it in a comparison, as long as that is shown.
    private CompletableFuture<Void> readForComparison(final EditorTab tab, final Path file, final CompareView view) {
        final var charset = tab.document().encoding().charset();
        final var reading = this.tasks.run(Messages.format("task.reload", tab.name()), () -> read(file, charset));
        return reading.result().handleAsync((loaded, error) -> {
            if (error != null) {
                failed(Messages.format("error.open", file), cause(error));
            } else if (tabs().contains(tab) && tab.comparison().orElse(null) == view) {
                view.disk(loaded.model());
            }
            return null;
        }, FX);
    }

    /// Reads a file again in the charset of its document; the caret stays in its line. Text typed while the file
    /// is read is not replaced: the user is asked as for a modified document.
    private CompletableFuture<Void> reload(final EditorTab tab, final Path file) {
        final var charset = tab.document().encoding().charset();
        final var version = tab.editor().version();
        final var reading = this.tasks.run(Messages.format("task.reload", tab.name()), () -> read(file, charset));
        return reading.result().handleAsync((loaded, error) -> {
            if (error != null) {
                failed(Messages.format("error.open", file), cause(error));
            } else if (tabs().contains(tab) && tab.editor().version() != version) {
                tab.showChanged(() -> reload(tab, file), () -> tab.document().modifiedTime(loaded.time()),
                        () -> compare(tab, file));
            } else if (tabs().contains(tab)) {
                tab.document().reloaded(loaded.content());
                tab.document().modifiedTime(loaded.time());
                tab.editor().showFile(loaded.model());
                analyse(tab);
                validateNeighbours(tab);
                tab.hideChanged();
                tab.update();
            }
            return null;
        }, FX);
    }

    /// Follows a file or folder that was renamed or moved: the documents in it keep their text and point to the
    /// new place. A document whose own name changed finds its language again.
    ///
    /// @param from the file or folder before
    /// @param to the file or folder now
    public void moved(final Path from, final Path to) {
        final var source = from.toAbsolutePath().normalize();
        final var target = to.toAbsolutePath().normalize();
        for (final var tab : tabs()) {
            final var file = tab.document().path().filter(path -> path.startsWith(source));
            if (file.isPresent()) {
                final var document = tab.document();
                watch(file, false);
                document.moved(target.resolve(source.relativize(file.get())));
                watch(document.path(), true);
                validateFolder(file.get().getParent(), Optional.of(tab));
                document.path().ifPresent(moved -> validateFolder(moved.getParent(), Optional.of(tab)));
                if (file.get().equals(source)) {
                    language(tab, this.resolver.renamed(document.language(), target,
                            tab.editor().head(LanguageResolver.HEAD)));
                }
                tab.update();
                lookUpEditorConfig(tab);
            }
        }
    }

    /// Tells whether a document in a file or folder is being saved, so the file must not be renamed or deleted now.
    ///
    /// @param path the file or folder
    /// @return `true` while a document in it is written
    public boolean isSaving(final Path path) {
        final var target = path.toAbsolutePath().normalize();
        return tabs().stream().anyMatch(tab -> tab.isWriting()
                && tab.document().path().filter(file -> file.startsWith(target)).isPresent());
    }

    /// Closes the documents of a deleted file or folder that have no unsaved changes. The others stay open; saving
    /// one writes its file again if its folder still exists; otherwise it needs Save As.
    ///
    /// @param path the file or folder that was deleted
    public void deleted(final Path path) {
        final var gone = path.toAbsolutePath().normalize();
        tabs().stream()
                .filter(tab -> !tab.editor().isModified()
                        && tab.document().path().filter(file -> file.startsWith(gone)).isPresent())
                .forEach(this::remove);
    }

    /// Closes the documents without unsaved changes whose files are gone after a folder was deleted only in part;
    /// the files are looked for in the background.
    ///
    /// @param path the file or folder that was deleted in part
    /// @return completes when the documents are closed
    public CompletableFuture<Void> deletedInPart(final Path path) {
        final var target = path.toAbsolutePath().normalize();
        final var files = tabs().stream()
                .flatMap(tab -> tab.document().path().filter(file -> file.startsWith(target)).stream())
                .toList();
        return this.tasks.submit(() -> files.stream().filter(Files::notExists).collect(Collectors.toSet()))
                .thenAcceptAsync(gone -> tabs().stream()
                        .filter(tab -> !tab.editor().isModified()
                                && tab.document().path().filter(gone::contains).isPresent())
                        .forEach(this::remove), FX);
    }

    /// Shows the find bar below a document.
    ///
    /// @param tab the document
    /// @param replace `true` to show the replacement too
    public void find(final EditorTab tab, final boolean replace) {
        findBar(tab).open(replace);
    }

    /// Selects the next or the previous match of the find bar; without the bar it shows the bar.
    ///
    /// @param tab the document
    /// @param forward `true` for the next match
    /// @return completes when the match is selected
    public CompletableFuture<Void> findNext(final EditorTab tab, final boolean forward) {
        if (tab.findBar().isEmpty()) {
            find(tab, false);
            return CompletableFuture.completedFuture(null);
        }
        return tab.findBar().get().next(forward);
    }

    private FindBarView findBar(final EditorTab tab) {
        return tab.showFindBar(() -> FindBarView.load(tab.editor(), this.tasks,
                change -> transform(tab, Messages.format("task.replace", tab.name()), change::apply),
                tab::hideFindBar));
    }

    /// Names who asks for a line to go to in a document, as [#goToLine(EditorTab)] does.
    ///
    /// @param handler asks for the line and goes there
    public void onGoToLine(final Consumer<EditorTab> handler) {
        this.goToLine = Objects.requireNonNull(handler, "handler");
    }

    /// Asks for a line of a document and moves the caret there, with what [#onGoToLine(Consumer)] named.
    ///
    /// @param tab the document
    public void goToLine(final EditorTab tab) {
        this.goToLine.accept(tab);
    }

    /// Selects a document, moves the caret to a position if one is given, and gives the editor the focus.
    ///
    /// @param tab the document
    /// @param position the line and column; a line or column beyond the text goes to its end
    public void show(final EditorTab tab, final Optional<LinePosition> position) {
        select(tab);
        final var editor = tab.editor();
        position.ifPresent(at -> editor.moveTo(at.line() - 1, at.column() - 1));
        focus(editor.area());
    }

    /// Opens a file, or selects its tab, moves the caret to a position if one is given, and gives the editor the
    /// focus.
    ///
    /// @param file the file
    /// @param position the line and column; a line or column beyond the text goes to its end
    /// @return completes when the file is shown, or could not be opened
    public CompletableFuture<Void> show(final Path file, final Optional<LinePosition> position) {
        return open(List.of(file)).thenRunAsync(() -> find(file).ifPresent(tab -> show(tab, position)), FX);
    }

    /// Opens a file, or selects its tab, selects a part of one of its lines and gives the editor the focus. If the
    /// line is shorter by now, the caret goes to its start.
    ///
    /// @param file the file
    /// @param line the index of the line
    /// @param start the column of the first character to select
    /// @param end the column after the last character to select
    /// @return completes when the part is selected, or the file could not be opened
    public CompletableFuture<Void> openAt(final Path file, final int line, final int start, final int end) {
        return open(List.of(file)).thenRunAsync(() -> find(file).ifPresent(tab -> {
            final var editor = tab.editor();
            final var area = editor.area();
            if (line < area.getParagraphCount() && end <= area.getPlainText(line).length()) {
                editor.select(line, start, end);
            } else {
                editor.moveTo(line, 0);
            }
            focus(area);
        }), FX);
    }

    /// Returns the texts of the open documents with a file in a folder, for a search in that folder.
    ///
    /// @param folder the folder, absolute and normalized
    /// @return the lines of each document and whether it has unsaved changes, by its file
    public Map<Path, FileSearch.OpenText> openTexts(final Path folder) {
        final var texts = new HashMap<Path, FileSearch.OpenText>();
        for (final var tab : tabs()) {
            tab.document().path().map(path -> path.toAbsolutePath().normalize())
                    .filter(path -> path.startsWith(folder))
                    .ifPresent(path -> texts.put(path,
                            new FileSearch.OpenText(tab.editor().lines(), tab.editor().isModified())));
        }
        return Map.copyOf(texts);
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

    /// Saves a document in a file the user chooses. Another document open in that file is closed first; if it has
    /// unsaved changes, only after the user confirmed to discard them.
    ///
    /// @param tab the document
    /// @return `true` once it is saved, `false` if the user cancelled or saving failed
    public CompletableFuture<Boolean> saveAs(final EditorTab tab) {
        return this.dialogs.save(window(), tab.document().path(), tab.name())
                .thenCompose(chosen -> chosen.map(file -> saveAs(tab, file))
                        .orElseGet(() -> CompletableFuture.completedFuture(false)));
    }

    /// Saves a document in a chosen file; the method behind [#saveAs(EditorTab)] after its dialog.
    CompletableFuture<Boolean> saveAs(final EditorTab tab, final Path file) {
        if (!closeOther(tab, file)) {
            return CompletableFuture.completedFuture(false);
        }
        return write(tab, file).thenApplyAsync(saved -> {
            if (saved) {
                this.used.accept(file);
            }
            return saved;
        }, FX);
    }

    /// Closes the other document open in a file, so a document can be saved in it.
    ///
    /// @return `true` if no other document is open in the file any longer
    private boolean closeOther(final EditorTab tab, final Path file) {
        final var other = tabs().stream().filter(open -> open != tab && open.document().isFile(file)).findFirst();
        if (other.isEmpty()) {
            return true;
        }
        if (other.get().isWriting()) {
            this.errors.accept(Messages.format("error.save", file), Messages.get("error.saving"));
            return false;
        }
        if (other.get().editor().isModified() && !ConfirmDialog.ask(window(), this.themes,
                Messages.format("replace.open.header", other.get().name()), Messages.get("replace.open.text"),
                Messages.get("replace.open.confirm"))) {
            return false;
        }
        remove(other.get());
        return true;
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
        return settle(tab).thenApply(settled -> {
            if (settled) {
                remove(tab);
            }
            return settled;
        });
    }

    /// Closes all documents, after asking for each one with unsaved changes; they are closed only once none is left to
    /// ask for, so all stay open if the user keeps one.
    ///
    /// @return `true` once all are closed, `false` if the user kept one open or saving failed
    public CompletableFuture<Boolean> closeAll() {
        return settleAll(new HashMap<>()).thenApply(settled -> {
            if (settled) {
                tabs().forEach(this::remove);
            }
            return settled;
        });
    }

    /// Lets the user decide about every document with unsaved changes, one after the other.
    ///
    /// @param settled the documents decided about, with the version of their text then: one that was edited since is
    ///     asked for again
    /// @return `true` once all may be closed, `false` as soon as one has to stay open
    private CompletableFuture<Boolean> settleAll(final Map<EditorTab, Long> settled) {
        final var next = tabs().stream().filter(tab -> tab.editor().isModified()
                && !Objects.equals(settled.get(tab), tab.editor().version())).findFirst();
        if (next.isEmpty()) {
            return CompletableFuture.completedFuture(true);
        }
        final var tab = next.get();
        return settle(tab).thenCompose(done -> {
            if (!done) {
                return CompletableFuture.completedFuture(false);
            }
            settled.put(tab, tab.editor().version());
            return settleAll(settled);
        });
    }

    /// Asks what to do with the unsaved changes of a document and saves them if the user wants to.
    ///
    /// @return `true` once the document may be closed, `false` if it has to stay open
    private CompletableFuture<Boolean> settle(final EditorTab tab) {
        select(tab);
        return switch (this.unsaved.apply(tab.name())) {
            case SAVE -> save(tab);
            case DISCARD -> CompletableFuture.completedFuture(true);
            case CANCEL -> CompletableFuture.completedFuture(false);
        };
    }

    /// Makes a language the user's choice for a document; it stays until the user changes it or the file gets a
    /// name that a language knows.
    ///
    /// @param tab the document
    /// @param language the language, or empty for plain text
    public void chooseLanguage(final EditorTab tab, final Optional<Language> language) {
        language(tab, new LanguageChoice.ByUser(language));
    }

    /// Returns the languages a document can have.
    ///
    /// @return the languages, ordered by identifier
    public List<Language> languages() {
        return this.resolver.registry().languages();
    }

    /// Changes the line separator a document is saved with; the document counts as modified.
    ///
    /// @param tab the document
    /// @param separator the line separator
    public void changeLineSeparator(final EditorTab tab, final LineSeparator separator) {
        final var document = tab.document();
        tab.chooseSeparator();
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
                tab.document().encoding().charset(), false);
        if (charset.isEmpty() || tab.editor().isModified() && !ConfirmDialog.ask(window(), this.themes,
                Messages.format("reopen.header", tab.name()), Messages.get("reopen.text"),
                Messages.get("reopen.confirm"))) {
            return;
        }
        final var version = tab.editor().version();
        final var reading = this.tasks.run(Messages.format("task.reload", tab.name()),
                () -> read(file.get(), charset.get()));
        reading.result().whenCompleteAsync((loaded, error) -> {
            if (error != null) {
                failed(Messages.format("error.open", file.get()), cause(error));
            } else if (tabs().contains(tab) && (tab.editor().version() == version
                    || ConfirmDialog.ask(window(), this.themes, Messages.format("reopen.header", tab.name()),
                            Messages.get("reopen.text"), Messages.get("reopen.confirm")))) {
                // text typed while the file was read is discarded only after the user confirmed it
                tab.document().reloaded(loaded.content());
                tab.document().modifiedTime(loaded.time());
                tab.editor().load(loaded.model());
                analyse(tab);
                validateNeighbours(tab);
                tab.hideChanged();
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
                previous.charset(), true);
        if (charset.isEmpty()) {
            return CompletableFuture.completedFuture(false);
        }
        return saveWithEncoding(tab, charset.get());
    }

    /// Saves a document in a charset. Its language first adjusts the text to the charset, such as a declaration of
    /// the charset in the text, as one edit; it can be undone unless it changes more than a million characters. A
    /// file in UTF-16 or UTF-32 gets a byte order mark; otherwise the mark is kept where the charset allows it. If the
    /// document is not saved, it keeps its encoding, and the adjustment is taken back unless the text was edited
    /// since.
    ///
    /// @param tab the tab of the document
    /// @param charset the charset
    /// @return a future that tells whether the document was saved
    public CompletableFuture<Boolean> saveWithEncoding(final EditorTab tab, final Charset charset) {
        final var document = tab.document();
        final var editor = tab.editor();
        final var previous = document.encoding();
        final var language = document.language().language();
        final var title = Messages.format("task.declare", tab.name());
        final var before = editor.lines();
        final var unchanged = editor.version();
        final var adjusted = language.isEmpty() ? CompletableFuture.completedFuture(true)
                : transform(tab, title, text -> language.get().declareCharset(text, charset));
        return adjusted.thenCompose(ready -> {
            if (!ready) {
                return CompletableFuture.completedFuture(false);
            }
            final var declared = editor.version();
            document.encoding(Encoding.converted(charset, previous.bom()));
            tab.update();
            return save(tab).thenApply(saved -> {
                if (!saved) {
                    document.encoding(previous);
                    tab.update();
                    // the text does not claim a charset it is not saved in
                    if (declared != unchanged && editor.version() == declared) {
                        transform(tab, title, _ -> String.join("\n", before));
                    }
                }
                return saved;
            });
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
        // a new file follows its own EditorConfig files already when it is cleaned up
        final var config = document.isFile(file) ? CompletableFuture.completedFuture(document.editorConfig())
                : this.tasks.submit(() -> this.editorConfigs.lookup(file));
        return config.thenComposeAsync(found -> cleanUp(tab, found), FX)
                .thenCompose(_ -> write(tab, file, false, false));
    }

    /// Removes white space at the end of lines and ends the text with a line separator or without one, as the
    /// EditorConfig files say; as one edit in the background that can be undone, and only if the text was not edited
    /// meanwhile.
    private CompletableFuture<Boolean> cleanUp(final EditorTab tab, final EditorConfig config) {
        final var trim = config.trimTrailingWhitespace().orElse(false);
        final var finalNewline = config.insertFinalNewline();
        if (!trim && finalNewline.isEmpty()) {
            return CompletableFuture.completedFuture(true);
        }
        return transform(tab, Messages.format("task.cleanUp", tab.name()), text -> String.join("\n",
                Whitespace.cleanUp(List.of(text.split("\n", -1)), trim, finalNewline)));
    }

    // replace: write substitutes for what the charset cannot hold; escaped: the language escaped the text already, so
    // what is left cannot be escaped and only substitutes are offered
    private CompletableFuture<Boolean> write(final EditorTab tab, final Path file, final boolean replace,
            final boolean escaped) {
        final var document = tab.document();
        final var editor = tab.editor();
        final var version = editor.version();
        final var state = editor.state();
        // only the lines are collected here; joining them takes long for a large text and is left to the task
        final var lines = editor.lines();
        final var encoding = document.encoding();
        final var before = document.path();
        final var separator = document.lineSeparator();
        tab.writing(true);
        return this.tasks.run(Messages.format("task.save", tab.name()), () -> {
            final var text = String.join("\n", lines);
            final var saved = DocumentWriter.write(file, new TextFile(text, encoding, separator), replace);
            return new Written(saved.equals(text) ? null : saved, Files.getLastModifiedTime(file));
        }).result().handleAsync((written, error) -> {
            tab.writing(false);
            if (error == null) {
                if (!document.path().equals(before)) {
                    // the file was renamed meanwhile: the document stays where it is now, with its changes
                    tab.update();
                    return CompletableFuture.completedFuture(false);
                }
                final var previous = document.path();
                document.savedAs(file);
                document.modifiedTime(written.time());
                // the file holds this document now: a change on the disk noticed before is overwritten
                tab.hideChanged();
                if (!previous.equals(document.path())) {
                    watch(previous, false);
                    watch(document.path(), true);
                    language(tab, this.resolver.renamed(document.language(), file,
                            editor.head(LanguageResolver.HEAD)));
                    lookUpEditorConfig(tab);
                    previous.map(Path::getParent).ifPresent(folder -> validateFolder(folder, Optional.of(tab)));
                    validateFolder(file.getParent(), Optional.of(tab));
                }
                validateNeighbours(tab);
                if (written.substitutes() == null) {
                    // a line separator or byte order mark chosen meanwhile is not in the file yet
                    if (document.lineSeparator() == separator && document.encoding().equals(encoding)) {
                        editor.saved(state);
                    }
                } else if (editor.version() == version) {
                    // the file holds substitutes: show them, so the editor shows what was saved; the model is built
                    // in the background, and only if the text was still not edited meanwhile
                    this.tasks.submit(() -> EditorView.model(written.substitutes())).thenAcceptAsync(model -> {
                        if (editor.version() == version) {
                            editor.showFile(model);
                            analyse(tab);
                            validateNeighbours(tab);
                            tab.update();
                        }
                    }, FX);
                }
                // otherwise the text was edited while it was saved: it differs from the file and stays modified
                tab.update();
                return CompletableFuture.completedFuture(true);
            }
            if (cause(error) instanceof final UnmappableException unmappable) {
                final var escaper = escaped ? Optional.<CharacterEscaper>empty()
                        : document.language().language().flatMap(language -> PluginCalls.call(language, "escaper",
                                language::escaper, Optional.empty()));
                return switch (UnmappableDialog.ask(window(), this.themes, tab.name(), unmappable,
                        escaper.flatMap(found -> PluginCalls.call(found, "actionName",
                                () -> Optional.of(found.actionName()), Optional.empty())))) {
                    case SUBSTITUTE -> write(tab, file, true, escaped);
                    case ESCAPE -> escape(tab, escaper.orElseThrow(), unmappable.charset())
                            .thenCompose(done -> done ? write(tab, file, false, true)
                                    : CompletableFuture.completedFuture(false));
                    case CANCEL -> CompletableFuture.completedFuture(false);
                };
            }
            failed(Messages.format("error.save", file), cause(error));
            return CompletableFuture.completedFuture(false);
        }, FX).thenCompose(result -> result);
    }

    private Optional<EditorTab> find(final Path file) {
        return tabs().stream().filter(tab -> tab.document().isFile(file)).findFirst();
    }

    private void add(final EditorTab tab) {
        watch(tab.document().path(), true);
        detectWhileTyping(tab);
        tab.editor().onFix(fix -> applyFix(tab, fix));
        applyIndent(tab);
        applyFont(tab);
        applyView(tab);
        tab.editor().autoClose(this.settings.autoClose());
        tab.update();
        this.pane.getTabs().add(tab.tab());
        select(tab);
    }

    /// Changes the language of a document and colours its text accordingly.
    private void language(final EditorTab tab, final LanguageChoice choice) {
        final var document = tab.document();
        final var configFile = editorConfigFile(document);
        // a document that was never saved takes the charset of its EditorConfig files or of its language, unless the
        // user chose another one
        if (document.path().isEmpty()
                && document.encoding().equals(newEncoding(document.editorConfig(), document.language()))) {
            document.encoding(newEncoding(document.editorConfig(), choice));
        }
        document.language(choice);
        // a language module that fails here leaves the document without its features, as plain text
        tab.editor().highlighter(choice.language().flatMap(language -> PluginCalls.call(language, "highlighter",
                language::highlighter, Optional.empty())));
        tab.languageRules(choice.language().map(language -> PluginCalls.call(language, "editingRules",
                language::editingRules, EditingRules.NONE)).orElse(EditingRules.NONE));
        applyIndent(tab);
        tab.update();
        analyse(tab);
        if (document.path().isEmpty() && !editorConfigFile(document).equals(configFile)) {
            // a new document with another extension may match other sections
            lookUpEditorConfig(tab);
        }
    }

    private static Encoding newEncoding(final EditorConfig config, final LanguageChoice choice) {
        return config.charset().orElseGet(() -> new Encoding(choice.language().map(language -> PluginCalls.call(
                language, "defaultCharset", language::defaultCharset, StandardCharsets.UTF_8))
                .orElse(StandardCharsets.UTF_8), false));
    }

    /// Returns the file whose EditorConfig properties a document follows: its own file, or for a new document a
    /// file in the opened folder with the first extension of its language.
    private Optional<Path> editorConfigFile(final Document document) {
        if (document.path().isPresent()) {
            return document.path();
        }
        final var extension = document.language().language()
                .flatMap(language -> PluginCalls.call(language, "extensions", language::extensions, Set.<String>of())
                        .stream().sorted().findFirst())
                .map(name -> "." + name).orElse("");
        return this.folder.get().map(folder -> folder.toAbsolutePath().normalize().resolve("Untitled" + extension));
    }

    /// Finds the EditorConfig properties of a document in the background and applies them, unless the document got
    /// another file meanwhile.
    ///
    /// @return completes on the JavaFX thread when they are applied
    CompletableFuture<Void> lookUpEditorConfig(final EditorTab tab) {
        final var file = editorConfigFile(tab.document());
        if (file.isEmpty()) {
            editorConfig(tab, EditorConfig.NONE);
            return CompletableFuture.completedFuture(null);
        }
        return this.tasks.submit(() -> this.editorConfigs.lookup(file.get())).thenAcceptAsync(config -> {
            if (tabs().contains(tab) && editorConfigFile(tab.document()).equals(file)) {
                editorConfig(tab, config);
            }
        }, FX);
    }

    /// Gives a document new EditorConfig properties. A new document takes their charset and line separator, as
    /// long as it still has the ones the properties before gave it.
    private void editorConfig(final EditorTab tab, final EditorConfig config) {
        final var document = tab.document();
        final var before = document.editorConfig();
        if (config.equals(before)) {
            return;
        }
        if (document.path().isEmpty()) {
            if (document.encoding().equals(newEncoding(before, document.language()))) {
                document.encoding(newEncoding(config, document.language()));
            }
            if (!tab.separatorChosen()
                    && document.lineSeparator() == before.endOfLine().orElseGet(this.settings::separatorOfNewFiles)) {
                document.lineSeparator(config.endOfLine().orElseGet(this.settings::separatorOfNewFiles));
            }
        }
        document.editorConfig(config);
        applyIndent(tab);
        tab.update();
    }

    /// Returns the unit of indentation that comes before the one of the language of a document when nothing else
    /// prescribes one: the one of the settings, or the one of the language.
    private String baseIndent(final EditorTab tab) {
        return this.settings.indent().unit().orElse(tab.languageRules().indent().unit());
    }

    /// Returns the indentation the EditorConfig files of a document prescribe; when they name spaces but no number,
    /// the unit of the settings or of the language stays, and a tab of it becomes as many spaces as the tab width of
    /// the settings, otherwise four.
    private Optional<String> editorConfigIndent(final EditorTab tab) {
        return tab.document().editorConfig().indentUnit(baseIndent(tab), this.settings.tabWidth().orElse(SPACES));
    }

    /// Returns the indentation the user, the EditorConfig files or the settings prescribe for a document, before the
    /// one of its language. EditorConfig files that name spaces but no number keep the unit of the settings or of
    /// the language. A language whose unit is fixed has none prescribed.
    private Optional<String> prescribedIndent(final EditorTab tab) {
        if (tab.languageRules().indent().fixed()) {
            return Optional.empty();
        }
        final var document = tab.document();
        return document.indentChoice()
                .or(() -> editorConfigIndent(tab))
                .or(() -> this.settings.indent().unit());
    }

    /// Gives the editor of a document the indentation of the user, of its EditorConfig files, of the settings or of
    /// its language, and the tab width of its EditorConfig files or of the settings.
    private void applyIndent(final EditorTab tab) {
        final var document = tab.document();
        final var rules = tab.languageRules();
        final var language = rules.indent().unit();
        final var unit = prescribedIndent(tab).orElse(language);
        tab.editor().editingRules(unit.equals(language) ? rules
                : rules.withIndent(new IndentRule(unit, rules.indent().opens(), rules.indent().fixed(),
                        rules.indent().next())));
        final var width = document.editorConfig().tabWidth();
        tab.editor().tabSize(width.isPresent() ? width : this.settings.tabWidth());
        final Indent.Source source;
        if (rules.indent().fixed()) {
            source = Indent.Source.LANGUAGE;
        } else if (document.indentChoice().isPresent()) {
            source = Indent.Source.USER;
        } else if (editorConfigIndent(tab).isPresent()) {
            source = Indent.Source.EDITOR_CONFIG;
        } else if (this.settings.indent().unit().isPresent()) {
            source = Indent.Source.SETTINGS;
        } else {
            source = Indent.Source.LANGUAGE;
        }
        tab.indent(new Indent(unit, tab.editor().tabSize(), source));
    }

    /// Gives the editor of a document the font of the settings, zoomed as the View menu says.
    private void applyFont(final EditorTab tab) {
        final var size = this.settings.fontSize().orElse(EditorView.defaultFont().getSize());
        tab.editor().font(this.settings.fontFamily(), OptionalDouble.of(this.view.zoomed(size)));
    }

    /// Lets the editor of a document wrap its lines and draw white space as the View menu says.
    private void applyView(final EditorTab tab) {
        tab.editor().wrap(this.view.wrap());
        tab.editor().showWhitespace(this.view.whitespace());
    }

    /// Tells whether the user, the EditorConfig files or the settings prescribe the indentation of a document;
    /// formatting uses it instead of an option of the formatter.
    ///
    /// @param tab the document
    /// @return `true` if the indentation is prescribed
    public boolean indentPrescribed(final EditorTab tab) {
        return prescribedIndent(tab).isPresent();
    }

    /// Tells whether the language of a document fixes its indentation, so nothing the user chooses changes it.
    ///
    /// @param tab the document
    /// @return `true` if the indentation is fixed
    public boolean indentFixed(final EditorTab tab) {
        return tab.languageRules().indent().fixed();
    }

    /// Makes an indentation the user's choice for a document: Tab, Enter and formatting use it, unless the language
    /// fixes it ([#indentFixed(EditorTab)]).
    ///
    /// @param tab the document
    /// @param unit the text of one level, such as a tab or four spaces; empty to follow the EditorConfig files and
    ///     the language again
    public void chooseIndent(final EditorTab tab, final Optional<String> unit) {
        tab.document().indentChoice(unit);
        applyIndent(tab);
    }

    /// Detects the language of a document again when typing pauses, as long as the language is only a guess from
    /// the content or plain text that nothing else decided.
    private void detectWhileTyping(final EditorTab tab) {
        final var pause = new PauseTransition(DETECT_DELAY);
        pause.setOnFinished(_ -> {
            if (!tabs().contains(tab)) {
                // closed while typing paused
                return;
            }
            final var current = tab.document().language();
            final var detected = current.followsContent()
                    ? this.resolver.changed(current, tab.editor().head(LanguageResolver.HEAD))
                    : current;
            if (detected.equals(current)) {
                analyse(tab);
            } else {
                language(tab, detected);
            }
            // what is typed counts for the documents that are compared with this one before it is saved
            validateNeighbours(tab);
        });
        tab.editor().addEditListener(pause::playFromStart);
    }

    /// Checks the text of a document and finds its structure, both in the background.
    private void analyse(final EditorTab tab) {
        // both read the same lines, which are copied on the JavaFX thread: once is enough
        final var lines = new Lines(tab.editor());
        validate(tab, lines);
        outline(tab, lines);
    }

    /// The lines of a document as they are now, copied the first time they are needed.
    private static final class Lines {

        private final EditorView editor;
        private List<String> lines;

        Lines(final EditorView editor) {
            this.editor = editor;
        }

        List<String> get() {
            if (this.lines == null) {
                this.lines = this.editor.lines();
            }
            return this.lines;
        }
    }

    /// Finds the structure of the text of a document in the background with the outliner of its language, unless
    /// the text was edited meanwhile. An outliner that fails leaves the structure empty and not complete.
    private void outline(final EditorTab tab, final Lines text) {
        final var editor = tab.editor();
        final var choice = tab.document().language();
        final var language = choice.language();
        final var outliner = language.flatMap(module -> PluginCalls.call(module, "outliner", module::outliner,
                Optional.empty()));
        if (outliner.isEmpty()) {
            tab.outline(OutlineIndex.EMPTY);
            return;
        }
        if (!tab.outlineProperty().get().available()) {
            // the language has just got an outliner: its structure is on its way
            tab.outline(OutlineIndex.PENDING);
        }
        if (!this.outlining.add(tab)) {
            // one look at a document at a time: the next one starts when the running one is done
            this.outlineAgain.add(tab);
            return;
        }
        final var version = editor.version();
        final var lines = text.get();
        final var module = language.get();
        this.tasks.submit(() -> PluginCalls.call(module, "outline",
                () -> OutlineIndex.of(outliner.get().outline(String.join("\n", lines)), outliner.get(), lines),
                OutlineIndex.of(new Outline(List.of(), false), _ -> Outline.EMPTY, lines)))
                .whenCompleteAsync((index, _) -> {
                    this.outlining.remove(tab);
                    if (index != null && editor.version() == version && choice.equals(tab.document().language())
                            && tabs().contains(tab)) {
                        tab.outline(index);
                    }
                    if (this.outlineAgain.remove(tab) && tabs().contains(tab)) {
                        outline(tab, new Lines(editor));
                    }
                }, FX);
    }

    /// Checks the text of a document in the background with the validator of its language and marks the
    /// problems, unless the text was edited meanwhile. A validator that fails finds none.
    private void validate(final EditorTab tab) {
        validate(tab, new Lines(tab.editor()));
    }

    /// Checks the text of a document as [#validate(EditorTab)] does, with its lines taken once for more work.
    private void validate(final EditorTab tab, final Lines text) {
        final var editor = tab.editor();
        final var language = tab.document().language();
        final var validator = language.language().flatMap(module -> PluginCalls.call(module, "validator",
                module::validator, Optional.empty()));
        if (validator.isEmpty()) {
            editor.marks(List.of());
            runChecked(tab);
            return;
        }
        if (!this.validating.add(tab)) {
            // one check of a document at a time: the next one starts when the running one is done
            this.validateAgain.add(tab);
            return;
        }
        final var version = editor.version();
        final var lines = text.get();
        final var context = tab.document().path().map(this::folderContext);
        this.tasks.submit(() -> PluginCalls.call(validator.get(), "validate",
                () -> Mark.of(validator.get().validate(String.join("\n", lines),
                        context.map(ValidationContext.class::cast).orElse(ValidationContext.NONE)), lines),
                List.<Mark>of()))
                .whenCompleteAsync((marks, error) -> {
                    this.validating.remove(tab);
                    if (marks != null && editor.version() == version && language.equals(tab.document().language())
                            && tabs().contains(tab)) {
                        editor.marks(marks);
                        if (context.filter(FolderContext::used).isPresent()) {
                            this.comparing.put(tab, context.get().readNames());
                        } else {
                            this.comparing.remove(tab);
                        }
                    }
                    if (this.validateAgain.remove(tab) && tabs().contains(tab)) {
                        validate(tab);
                    }
                    if (!this.validating.contains(tab)) {
                        // no other check follows: what waits for this one learns whether the marks fit now
                        runChecked(tab);
                    }
                }, FX);
    }

    /// Runs what waits for the next check of a document.
    private void runChecked(final EditorTab tab) {
        final var waiting = this.checked.remove(tab);
        if (waiting != null) {
            waiting.forEach(Runnable::run);
        }
    }

    /// Returns the corrections offered at the caret of a document. If the text was edited since its last check, it
    /// is checked now, and the corrections follow from the new marks; if it is edited again meanwhile, there are
    /// none.
    ///
    /// @param tab the document
    /// @return completes on the JavaFX thread with the corrections, empty if there are none
    public CompletableFuture<List<Fix>> fixesAtCaret(final EditorTab tab) {
        final var editor = tab.editor();
        if (editor.marksCurrent()) {
            return CompletableFuture.completedFuture(editor.fixesAtCaret());
        }
        final var result = new CompletableFuture<List<Fix>>();
        this.checked.computeIfAbsent(tab, _ -> new ArrayList<>())
                .add(() -> result.complete(editor.marksCurrent() ? editor.fixesAtCaret() : List.of()));
        validate(tab);
        return result;
    }

    /// Applies a correction to the text of a document, as one edit that can be undone, unless the text was edited
    /// since it was checked; the caret goes behind the first change.
    ///
    /// @param tab the document
    /// @param fix the correction, offered for the text as it is now
    /// @return completes on the JavaFX thread with `true` once the text is corrected, `false` if the correction no
    ///     longer fits the text
    public CompletableFuture<Boolean> applyFix(final EditorTab tab, final Fix fix) {
        final var editor = tab.editor();
        if (!editor.marksCurrent()) {
            return CompletableFuture.completedFuture(false);
        }
        final var version = editor.version();
        final var lines = editor.lines();
        return this.tasks.run(Messages.format("task.fix", tab.name()), () -> {
            final var fixed = Fixes.apply(String.join("\n", lines), fix);
            final var caret = Fixes.caretAfter(fix);
            final var before = fixed.substring(0, Math.min(caret, fixed.length()));
            final var line = (int) before.chars().filter(c -> c == '\n').count();
            return new Fixed(TextEdit.of(lines, fixed), line, before.length() - before.lastIndexOf('\n') - 1);
        }).result().handleAsync((fixed, error) -> {
            if (error != null) {
                failed(Messages.format("error.transform", tab.name()), cause(error));
                return false;
            }
            if (editor.version() != version) {
                return false;
            }
            fixed.edit().ifPresent(editor::apply);
            editor.moveTo(fixed.line(), fixed.column());
            return true;
        }, FX);
    }

    /// A correction to apply on the thread of the user interface, and where the caret goes then.
    private record Fixed(Optional<TextEdit> edit, int line, int column) {
    }

    /// Returns what a validator may know about the folder of a file: the other files there, and the lines of the
    /// documents open there at this moment, which count instead of their files.
    private FolderContext folderContext(final Path file) {
        final var own = file.toAbsolutePath().normalize();
        final var open = new HashMap<String, List<String>>();
        for (final var other : tabs()) {
            other.document().path().map(path -> path.toAbsolutePath().normalize())
                    .filter(path -> !path.equals(own) && path.getParent().equals(own.getParent()))
                    .ifPresent(path -> open.put(path.getFileName().toString(), other.editor().lines()));
        }
        return new FolderContext(own, open, this.diskTexts);
    }

    /// Checks again the documents in the folder of a document whose last check read its file, since its text changed:
    /// it was edited, read again or saved.
    private void validateNeighbours(final EditorTab tab) {
        tab.document().path().ifPresent(file -> {
            final var name = String.valueOf(file.getFileName());
            validateNeighbours(file.getParent(), Optional.of(tab), read -> read.contains(name));
        });
    }

    /// Checks again every document that was compared with the files of a folder, since files there may have
    /// appeared, gone, been renamed or changed on the disk.
    ///
    /// @param folder the folder
    /// @param changed the document that caused it and need not be checked again, if it is one
    private void validateFolder(final Path folder, final Optional<EditorTab> changed) {
        validateNeighbours(folder, changed, _ -> true);
    }

    private void validateNeighbours(final Path folder, final Optional<EditorTab> changed,
            final Predicate<Set<String>> affected) {
        final var target = folder.toAbsolutePath().normalize();
        List.copyOf(this.comparing.entrySet()).stream()
                .filter(entry -> affected.test(entry.getValue()))
                .map(Map.Entry::getKey)
                .filter(tab -> changed.filter(tab::equals).isEmpty() && tabs().contains(tab))
                .filter(tab -> tab.document().path()
                        .filter(file -> target.equals(file.toAbsolutePath().normalize().getParent())).isPresent())
                .forEach(this::validate);
    }

    /// Formats the text of a document with the formatter of its language, in the background; the result
    /// replaces the text as one edit, unless the text was edited meanwhile; it can be undone unless it changes more
    /// than a million characters.
    ///
    /// @param tab the document
    /// @param settings the values of the options of the formatter; the indentation the user, the EditorConfig files
    ///     or the editor settings prescribe for the document is added
    /// @return completes with `true` once the text is formatted, `false` if the language has no formatter or
    ///     the text could not be formatted
    public CompletableFuture<Boolean> format(final EditorTab tab, final FormatSettings settings) {
        final var formatter = tab.document().language().language().flatMap(language -> PluginCalls.call(language,
                "formatter", language::formatter, Optional.empty()));
        if (formatter.isEmpty()) {
            return CompletableFuture.completedFuture(false);
        }
        final var prescribed = settings.withIndent(prescribedIndent(tab));
        return transform(tab, Messages.format("task.format", tab.name()),
                text -> formatter.get().format(text, prescribed));
    }

    /// Runs a command of the language of a document, in the background, with the text, the caret and the selection
    /// the document has now. A new text replaces the text as one edit; it can be undone unless it changes more than a
    /// million characters. A text for the clipboard is put there. Neither happens if the text was edited meanwhile. If
    /// the command cannot work on the text, its message is shown and the caret moves to where it failed.
    ///
    /// @param tab the document
    /// @param command the command
    /// @return completes with `true` once the text is changed or the clipboard filled, `false` if the command failed
    ///     or the text was edited meanwhile
    public CompletableFuture<Boolean> run(final EditorTab tab, final LanguageCommand command) {
        final var editor = tab.editor();
        final var version = editor.version();
        final var lines = editor.lines();
        final var area = editor.area();
        final var selection = area.getSelection();
        final var caret = offset(lines, area.getCaretPosition());
        final var start = selection == null ? caret : offset(lines, selection.getMin());
        final var end = selection == null ? caret : offset(lines, selection.getMax());
        final var header = Messages.format("error.command", command.displayName(), tab.name());
        return this.tasks.run(command.displayName(), () -> {
            final var text = String.join("\n", lines);
            final var result = Objects.requireNonNull(
                    command.action().run(new CommandContext(text, caret, start, end)), "result");
            return switch (result) {
                case CommandResult.Replace(final var replaced) -> new Outcome(TextEdit.of(lines, replaced), null);
                case CommandResult.Copy(final var copied) -> new Outcome(Optional.empty(), copied);
            };
        }).result().handleAsync((outcome, error) -> {
            if (error != null) {
                if (cause(error) instanceof final FormatException problem) {
                    showProblem(tab, lines, problem, header);
                } else {
                    failed(header, cause(error));
                }
                return false;
            }
            if (editor.version() != version) {
                // the result belongs to a text that is gone, the copy as much as the edit
                return false;
            }
            if (outcome.copied() != null) {
                this.clipboard.accept(outcome.copied());
            } else {
                outcome.edit().ifPresent(editor::apply);
            }
            return true;
        }, FX);
    }

    /// What a command leaves to do on the thread of the user interface: an edit of the text or a text for the
    /// clipboard.
    private record Outcome(Optional<TextEdit> edit, String copied) {
    }

    /// Returns the index of a position in the text that the lines make, joined with `\n`; the start without a
    /// position.
    private static int offset(final List<String> lines, final TextPos position) {
        if (position == null) {
            return 0;
        }
        var offset = 0;
        final var line = Math.min(position.index(), lines.size() - 1);
        for (var i = 0; i < line; i++) {
            offset += lines.get(i).length() + 1;
        }
        return offset + Math.min(position.offset(), lines.isEmpty() ? 0 : lines.get(line).length());
    }

    /// Puts texts on the clipboard in place of the system clipboard, for tests.
    ///
    /// @param target receives every text a command copies
    void clipboard(final Consumer<String> target) {
        this.clipboard = target;
    }

    /// Answers for unsaved changes in place of a dialog, for tests.
    ///
    /// @param answers gives the answer for the name of a document
    void unsaved(final Function<String, UnsavedChangesDialog.Choice> answers) {
        this.unsaved = answers;
    }

    /// Shows errors in place of a dialog, for tests.
    ///
    /// @param target receives the header and the details of every error
    void errors(final BiConsumer<String, String> target) {
        this.errors = target;
    }

    private CompletableFuture<Boolean> transform(final EditorTab tab, final String title,
            final Change change) {
        final var editor = tab.editor();
        final var version = editor.version();
        final var lines = editor.lines();
        // the lines are compared in the background, so only the lines that differ reach the editor
        return this.tasks.run(title, () -> TextEdit.of(lines, change.apply(String.join("\n", lines)))).result()
                .handleAsync((edit, error) -> {
                    if (error != null) {
                        if (cause(error) instanceof final FormatException problem) {
                            showProblem(tab, lines, problem, Messages.format("error.format", tab.name()));
                        } else {
                            failed(Messages.format("error.transform", tab.name()), cause(error));
                        }
                        return false;
                    }
                    if (editor.version() != version) {
                        return false;
                    }
                    edit.ifPresent(editor::apply);
                    return true;
                }, FX);
    }

    /// Escapes the characters a charset cannot hold, as one edit; it can be undone unless it changes more than a
    /// million characters.
    private CompletableFuture<Boolean> escape(final EditorTab tab, final CharacterEscaper escaper,
            final Charset charset) {
        return transform(tab, Messages.format("task.escape", tab.name()),
                text -> escaper.escape(text, charset.newEncoder()));
    }

    /// A change of a whole text that may fail.
    @FunctionalInterface
    private interface Change {

        String apply(String text) throws Exception;
    }

    /// Tells why a text could not be formatted or changed and moves the caret to where it failed.
    private void showProblem(final EditorTab tab, final List<String> lines, final FormatException problem,
            final String header) {
        if (problem.offset() >= 0) {
            Mark.of(List.of(new Diagnostic(problem.offset(), 0, Severity.ERROR, problem.getMessage())), lines)
                    .stream().findFirst()
                    .ifPresent(mark -> tab.editor().moveTo(mark.line(), mark.start()));
        }
        this.errors.accept(header, String.valueOf(problem.getLocalizedMessage()));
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
        // a comparison stops following the document
        tab.hideChanged();
        this.pane.getTabs().remove(tab.tab());
        watch(tab.document().path(), false);
        this.comparing.remove(tab);
        // what waits for a check of the document learns that its marks no longer count
        runChecked(tab);
        tab.document().path().map(Path::getParent).ifPresent(folder -> {
            // the file counts again instead of the text that was not saved, if it is still there
            validateFolder(folder, Optional.empty());
            final var target = folder.toAbsolutePath().normalize();
            if (tabs().stream().noneMatch(other -> other.document().path()
                    .filter(file -> target.equals(file.toAbsolutePath().normalize().getParent())).isPresent())) {
                this.diskTexts.forget(folder);
            }
        });
    }

    /// Starts or stops watching the folder of a file, in the background and in the order of the calls.
    private void watch(final Optional<Path> file, final boolean start) {
        final var directory = file.map(Path::getParent);
        if (directory.isEmpty()) {
            return;
        }
        // a call that failed must not stop the later ones
        this.watching = this.watching.exceptionally(_ -> null).thenCompose(_ -> this.tasks.submit(() -> {
            if (start) {
                this.watcher.watch(directory.get());
            } else {
                this.watcher.unwatch(directory.get());
            }
            return null;
        }));
    }

    /// Shows an error; a task the user cancelled is no error.
    private void failed(final String header, final Throwable error) {
        if (error instanceof CancellationException) {
            return;
        }
        final var details = switch (error) {
            case BinaryFileException _ -> Messages.get("error.binary");
            case NoSuchFileException _ -> Messages.get("error.missing");
            case AccessDeniedException _ -> Messages.get("error.denied");
            default -> String.valueOf(error.getLocalizedMessage());
        };
        this.errors.accept(header, details);
    }

    private void showError(final String header, final String details) {
        ErrorDialog.show(window(), this.themes, header, details);
    }

    private static void copyToSystem(final String text) {
        final var content = new ClipboardContent();
        content.putString(text);
        Clipboard.getSystemClipboard().setContent(content);
    }

    private static Throwable cause(final Throwable error) {
        return error instanceof CompletionException && error.getCause() != null ? error.getCause() : error;
    }

    private UnsavedChangesDialog.Choice askUnsaved(final String name) {
        return UnsavedChangesDialog.ask(window(), this.themes, name);
    }

    private Window window() {
        final var scene = this.pane.getScene();
        return scene == null ? null : scene.getWindow();
    }

    /// A file that was read, with the time it was last modified.
    ///
    /// @param content what was read
    /// @param time the time of the last modification, taken before reading
    /// @param model the text as the model of the editor
    /// @param language the language of the file
    /// @param editorConfig the EditorConfig properties of the file
    private record Loaded(TextFile content, FileTime time, CodeTextModel model, LanguageChoice language,
            EditorConfig editorConfig) {
    }

    /// A file that was written, with the time it was last modified.
    ///
    /// @param substitutes the text as the file holds it now, if it differs from the text of the editor because
    /// characters were replaced; otherwise `null`
    /// @param time the time of the last modification, taken after writing
    private record Written(String substitutes, FileTime time) {
    }
}
