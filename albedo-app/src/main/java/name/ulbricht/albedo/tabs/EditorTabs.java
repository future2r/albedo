package name.ulbricht.albedo.tabs;

import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.Set;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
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
import javafx.stage.Window;
import javafx.util.Duration;
import javafx.util.Subscription;

import name.ulbricht.albedo.Errors;
import name.ulbricht.albedo.Messages;
import name.ulbricht.albedo.compare.CompareView;
import name.ulbricht.albedo.core.document.Document;
import name.ulbricht.albedo.core.edit.LinePosition;
import name.ulbricht.albedo.core.edit.Whitespace;
import name.ulbricht.albedo.core.editorconfig.EditorConfig;
import name.ulbricht.albedo.core.editorconfig.EditorConfigLookup;
import name.ulbricht.albedo.core.io.DocumentReader;
import name.ulbricht.albedo.core.io.DocumentWriter;
import name.ulbricht.albedo.core.io.TextFile;
import name.ulbricht.albedo.core.io.UnmappableException;
import name.ulbricht.albedo.core.language.LanguageChoice;
import name.ulbricht.albedo.core.language.LanguageResolver;
import name.ulbricht.albedo.core.language.PluginCalls;
import name.ulbricht.albedo.core.search.FileSearch;
import name.ulbricht.albedo.core.settings.EditorSettings;
import name.ulbricht.albedo.core.settings.ViewSettings;
import name.ulbricht.albedo.core.task.TaskService;
import name.ulbricht.albedo.core.text.Bom;
import name.ulbricht.albedo.core.text.Encoding;
import name.ulbricht.albedo.core.text.LineSeparator;
import name.ulbricht.albedo.core.validation.DiskTexts;
import name.ulbricht.albedo.core.workspace.DiskWatcher;
import name.ulbricht.albedo.dialog.ConfirmDialog;
import name.ulbricht.albedo.dialog.EncodingDialog;
import name.ulbricht.albedo.dialog.ErrorDialog;
import name.ulbricht.albedo.dialog.FileDialogs;
import name.ulbricht.albedo.dialog.UnmappableDialog;
import name.ulbricht.albedo.dialog.UnsavedChangesDialog;
import name.ulbricht.albedo.editor.EditorView;
import name.ulbricht.albedo.spi.CharacterEscaper;
import name.ulbricht.albedo.spi.EditingRules;
import name.ulbricht.albedo.spi.Fix;
import name.ulbricht.albedo.spi.FormatSettings;
import name.ulbricht.albedo.spi.Language;
import name.ulbricht.albedo.spi.LanguageCommand;
import name.ulbricht.albedo.theme.ThemeManager;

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

    private final TabPane pane = new TabPane();
    private final ReadOnlyObjectWrapper<EditorTab> selected = new ReadOnlyObjectWrapper<>(this, "selected");
    private final TaskService tasks;
    private final DocumentReader reader;
    private final LanguageResolver resolver;
    private final FileDialogs dialogs;
    private final ThemeManager themes;
    private final DiskWatcher watcher;
    private final EditorConfigLookup editorConfigs = new EditorConfigLookup();
    private final Conventions conventions;
    private final DocumentAnalysis analysis;
    private final TextChanges changes;
    // told about every file the user opened or saved under a new name
    private Consumer<Path> used = _ -> { };
    // asks for a line to go to in a document
    private Consumer<EditorTab> goToLine = _ -> { };
    // shows an error with its header and details
    private BiConsumer<String, String> errors = this::showError;
    // asks what to do with the unsaved changes of a document, by its name
    private Function<String, UnsavedChangesDialog.Choice> unsaved = this::askUnsaved;
    // the values the user chose for the options of the formatter of a language
    private Function<Language, FormatSettings> formatOptions = _ -> FormatSettings.defaults();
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
        this.conventions = new Conventions(tasks, this.editorConfigs, this::tabs, this::editorSettings);
        this.analysis = new DocumentAnalysis(tasks, new DiskTexts(file -> reader.with(this.editorConfigs.lookup(file))
                .read(file, resolver.byFileName(file)).text()), this::tabs);
        this.changes = new TextChanges(tasks, this::failed);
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
        this.conventions.folder(supplier);
    }

    /// Names who is told about every file that the user opened, also when it was open already, and every file a
    /// document was saved in under a new name; the files of the last session that are opened again are not told.
    ///
    /// @param listener receives the file, on the JavaFX thread
    public void onFileUsed(final Consumer<Path> listener) {
        this.used = listener;
    }

    /// Names who knows the values the user chose for the options of the formatter of a language, for documents that are
    /// formatted when they are saved.
    ///
    /// @param options gives the values, on the JavaFX thread
    public void formatOptions(final Function<Language, FormatSettings> options) {
        this.formatOptions = Objects.requireNonNull(options, "options");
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
            this.conventions.applyIndent(tab);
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
        this.conventions.lookUpEditorConfig(tab);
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
        directories.forEach(this.analysis::changedOnDisk);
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
                        failed(Messages.format("error.open", file), error);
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
                        showChanged(tab, time.get());
                        // a comparison that is shown follows the file
                        return tab.comparison().map(view -> readForComparison(tab, file, view).thenAccept(_ -> { }))
                                .orElseGet(() -> CompletableFuture.completedFuture(null));
                    }
                    return reload(tab);
                }, FX);
    }

    /// Asks in a bar above the editor what to do with the unsaved changes of a document whose file was changed.
    ///
    /// @param time the time the file was last modified, which the document takes if the user keeps the changes
    private void showChanged(final EditorTab tab, final FileTime time) {
        tab.showChanged(() -> reload(tab), () -> {
            tab.document().modifiedTime(time);
            // no text of the history is that of the file any longer
            markModified(tab);
        }, () -> compareWithFile(tab));
    }

    /// Lets a document count as modified although its text is the same. The text is analysed again, since what was
    /// found before counts as outdated now.
    private void markModified(final EditorTab tab) {
        tab.editor().markModified();
        tab.update();
        this.analysis.analyse(tab);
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
        final var highlighter = tab.document().language().language().flatMap(PluginCalls::highlighter);
        // a comparison that is shown gives the editor back first, so that the new one can take it
        tab.hideComparison();
        final var view = CompareView.load(tab.editor(), highlighter, this.tasks);
        tab.showComparison(view, () -> reload(tab), () -> compareWithFile(tab));
        return readForComparison(tab, file, view).thenAccept(read -> {
            if (!read && tab.comparison().orElse(null) == view) {
                // there is nothing to compare with
                tab.closeComparison();
            }
        });
    }

    /// Reads a file in the charset of its document and shows it in a comparison, as long as that is shown.
    ///
    /// @return completes on the JavaFX thread with `false` if the file could not be read
    private CompletableFuture<Boolean> readForComparison(final EditorTab tab, final Path file,
            final CompareView view) {
        return readAgain(tab, file, tab.document().encoding().charset()).handleAsync((loaded, error) -> {
            if (error != null) {
                failed(Messages.format("error.open", file), error);
            } else if (tabs().contains(tab) && tab.comparison().orElse(null) == view) {
                view.disk(loaded.model());
            }
            return error == null;
        }, FX);
    }

    /// Reads the file of a document again in the charset of the document; the caret stays in its line. Text typed
    /// while the file is read is not replaced: the user is asked as for a modified document.
    private CompletableFuture<Void> reload(final EditorTab tab) {
        final var file = tab.document().path().orElseThrow();
        final var version = tab.editor().version();
        final var time = tab.document().modifiedTime();
        return readAgain(tab, file, tab.document().encoding().charset()).handleAsync((loaded, error) -> {
            if (error != null) {
                failed(Messages.format("error.open", file), error);
            } else if (tabs().contains(tab)) {
                final var sameFile = !tab.isWriting() && tab.document().modifiedTime().equals(time);
                if (sameFile && tab.editor().version() == version) {
                    replace(tab, loaded, tab.editor()::showFile);
                } else if (sameFile && tab.editor().isModified()) {
                    showChanged(tab, loaded.time());
                } else {
                    // the file was read again or saved meanwhile: what was read here may be older
                    return check(tab, file);
                }
            }
            return CompletableFuture.<Void>completedFuture(null);
        }, FX).thenCompose(done -> done);
    }

    /// Reads the file of a document again in the background, shown as a task.
    private CompletableFuture<Loaded> readAgain(final EditorTab tab, final Path file, final Charset charset) {
        return this.tasks.run(Messages.format("task.reload", tab.name()), () -> read(file, charset)).result();
    }

    /// Replaces the text of a document by its file, which was read again.
    ///
    /// @param show gives the editor the new text
    private void replace(final EditorTab tab, final Loaded loaded, final Consumer<CodeTextModel> show) {
        tab.document().reloaded(loaded.content());
        tab.document().modifiedTime(loaded.time());
        show.accept(loaded.model());
        detectLanguage(tab);
        this.conventions.lookUpEditorConfig(tab);
        this.analysis.validateNeighbours(tab);
        tab.hideChanged();
        tab.update();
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
                this.analysis.validateFolder(file.get().getParent(), Optional.of(tab));
                document.path().ifPresent(moved -> this.analysis.validateFolder(moved.getParent(), Optional.of(tab)));
                if (file.get().equals(source)) {
                    language(tab, this.resolver.renamed(document.language(), target,
                            tab.editor().head(LanguageResolver.HEAD)));
                }
                tab.update();
                this.conventions.lookUpEditorConfig(tab);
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
                change -> this.changes.transform(tab, Messages.format("task.replace", tab.name()), change::apply),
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

    /// Saves a document in its file; a new document asks for a file. If the file was changed on the disk without being
    /// noticed, nothing is saved and the bar above the editor asks what to do; saving while it is shown overwrites the
    /// file.
    ///
    /// @param tab the document
    /// @return `true` once it is saved, `false` if the user cancelled or saving failed
    public CompletableFuture<Boolean> save(final EditorTab tab) {
        final var file = tab.document().path();
        return file.isPresent() ? isChanged(tab, file.get()).thenComposeAsync(changed -> {
            changed.ifPresent(time -> showChanged(tab, time));
            // a file that was renamed meanwhile is not written at its old place
            return changed.isPresent() || !tab.document().path().equals(file)
                    ? CompletableFuture.completedFuture(false) : write(tab, file.get());
        }, FX) : saveAs(tab);
    }

    /// Looks in the background whether the file of a document was changed on the disk and nobody noticed: its folder
    /// may not be watched, as after it was deleted and created again.
    ///
    /// @return completes on the JavaFX thread with the time the file was changed, empty if it is the known one, if the
    ///     bar tells about the change already or if the document itself is being written
    private CompletableFuture<Optional<FileTime>> isChanged(final EditorTab tab, final Path file) {
        final var document = tab.document();
        final var known = document.modifiedTime();
        if (known.isEmpty() || tab.isChangedShown() || tab.isWriting()) {
            return CompletableFuture.completedFuture(Optional.empty());
        }
        return this.tasks.submit(() -> Files.exists(file) ? Optional.of(Files.getLastModifiedTime(file))
                : Optional.<FileTime>empty()).handleAsync((time, error) -> error != null || time.equals(known)
                        || tab.isWriting() || !known.equals(document.modifiedTime()) ? Optional.empty() : time, FX);
    }

    /// Saves a document in a file the user chooses. Another document open in that file is closed once the file is
    /// saved; if it has unsaved changes, the user confirms first to discard them.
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
        final var other = tabs().stream().filter(open -> open != tab && open.document().isFile(file)).findFirst();
        if (other.isPresent() && !mayReplace(other.get(), file)) {
            return CompletableFuture.completedFuture(false);
        }
        final var version = other.map(open -> open.editor().version());
        return write(tab, file).thenApplyAsync(saved -> {
            if (saved) {
                other.ifPresent(open -> {
                    if (open.editor().isModified() && open.editor().version() != version.get()) {
                        // edited while the file was written: the user decides about the changes
                        tab.document().modifiedTime().ifPresent(time -> showChanged(open, time));
                    } else {
                        remove(open);
                    }
                });
                this.used.accept(file);
            }
            return saved;
        }, FX);
    }

    /// Tells whether another document may be saved in the file of an open one, which is closed then; the user
    /// confirms it if that one has unsaved changes.
    private boolean mayReplace(final EditorTab other, final Path file) {
        if (other.isWriting()) {
            this.errors.accept(Messages.format("error.save", file), Messages.get("error.saving"));
            return false;
        }
        return !other.editor().isModified() || ConfirmDialog.ask(window(), this.themes,
                Messages.format("replace.open.header", other.name()), Messages.get("replace.open.text"),
                Messages.get("replace.open.confirm"));
    }

    /// Closes a document; if it has unsaved changes, the user decides whether to save them first.
    ///
    /// @param tab the document
    /// @return `true` once it is closed, `false` if it stays open
    public CompletableFuture<Boolean> close(final EditorTab tab) {
        return close(tab::equals);
    }

    /// Closes all documents, after asking for each one with unsaved changes; they are closed only once none is left to
    /// ask for, so all stay open if the user keeps one.
    ///
    /// @return `true` once all are closed, `false` if the user kept one open or saving failed
    public CompletableFuture<Boolean> closeAll() {
        return close(_ -> true);
    }

    private CompletableFuture<Boolean> close(final Predicate<EditorTab> which) {
        return settle(which, new HashMap<>()).thenApply(settled -> {
            if (settled) {
                tabs().stream().filter(which).forEach(this::remove);
            }
            return settled;
        });
    }

    /// Lets the user decide about every document with unsaved changes among some, one after the other. A document
    /// that was edited while it was saved has unsaved changes still and is asked for again.
    ///
    /// @param which the documents
    /// @param discarded the documents whose changes may get lost, with the version of their text then: one that was
    ///     edited since is asked for again
    /// @return `true` once all may be closed, `false` as soon as one has to stay open
    private CompletableFuture<Boolean> settle(final Predicate<EditorTab> which,
            final Map<EditorTab, Long> discarded) {
        final var next = tabs().stream().filter(which).filter(tab -> tab.editor().isModified()
                && !Objects.equals(discarded.get(tab), tab.editor().version())).findFirst();
        if (next.isEmpty()) {
            return CompletableFuture.completedFuture(true);
        }
        final var tab = next.get();
        select(tab);
        return switch (this.unsaved.apply(tab.name())) {
            case SAVE -> save(tab).thenCompose(saved -> saved ? settle(which, discarded)
                    : CompletableFuture.completedFuture(false));
            case DISCARD -> {
                discarded.put(tab, tab.editor().version());
                yield settle(which, discarded);
            }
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
            markModified(tab);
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
            markModified(tab);
        }
    }

    /// Asks for a charset and reads the file of a document again in it; unsaved changes are lost after the user
    /// confirmed it.
    ///
    /// @param tab the document, which must have a file
    public void reopenWithEncoding(final EditorTab tab) {
        if (tab.document().path().isEmpty()) {
            return;
        }
        final var charset = EncodingDialog.choose(window(), this.themes, Messages.get("encoding.reopen.title"),
                tab.document().encoding().charset(), false);
        if (charset.isEmpty() || tab.editor().isModified() && !askReopen(tab)) {
            return;
        }
        reopen(tab, charset.get());
    }

    /// Reads the file of a document again in a charset; text typed while the file was read is discarded only after the
    /// user confirmed it.
    ///
    /// @return completes on the JavaFX thread when the text is shown or the user kept the one before
    CompletableFuture<Void> reopen(final EditorTab tab, final Charset charset) {
        final var file = tab.document().path().orElseThrow();
        final var version = tab.editor().version();
        final var time = tab.document().modifiedTime();
        return readAgain(tab, file, charset).handleAsync((loaded, error) -> {
            if (error != null) {
                failed(Messages.format("error.open", file), error);
            } else if (tabs().contains(tab)) {
                if (tab.isWriting() || !tab.document().isFile(file) || !tab.document().modifiedTime().equals(time)
                        || tab.editor().version() != version && !tab.editor().isModified()) {
                    // the file was read again, saved or renamed meanwhile: what was read here may be older
                    return reopen(tab, charset);
                }
                if (tab.editor().version() == version || askReopen(tab)) {
                    replace(tab, loaded, tab.editor()::load);
                }
            }
            return CompletableFuture.<Void>completedFuture(null);
        }, FX).thenCompose(done -> done);
    }

    /// Asks whether the changes of a document may get lost when its file is read again.
    private boolean askReopen(final EditorTab tab) {
        return ConfirmDialog.ask(window(), this.themes, Messages.format("reopen.header", tab.name()),
                Messages.get("reopen.text"), Messages.get("reopen.confirm"));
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
    /// the charset in the text, as one edit; it can be undone unless it is a very large one. A
    /// file in UTF-16 or UTF-32 gets a byte order mark; otherwise the mark is kept where the charset allows it. If the
    /// document is not saved, it keeps its encoding, and the adjustment is taken back; if the text was edited since,
    /// the language adjusts it to the encoding the document keeps.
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
                : this.changes.transformAside(tab, title, text -> language.get().declareCharset(text, charset));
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
                    if (declared != unchanged) {
                        final var edited = editor.version() != declared;
                        this.changes.transformAside(tab, title, text -> edited
                                ? language.get().declareCharset(text, previous.charset())
                                : String.join("\n", before));
                    }
                }
                return saved;
            });
        });
    }

    private CompletableFuture<Boolean> write(final EditorTab tab, final Path file) {
        final var document = tab.document();
        final var before = document.path();
        final var changeShown = tab.isChangedShown();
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
        // a new file follows its own EditorConfig files already when it is formatted and cleaned up
        final var config = document.isFile(file) ? CompletableFuture.completedFuture(document.editorConfig())
                : this.tasks.submit(() -> this.editorConfigs.lookup(file));
        return config.thenComposeAsync(found -> formatOnSave(tab, file, found)
                .thenCompose(_ -> cleanUp(tab, found)), FX)
                .thenCompose(_ -> {
                    // someone else changed the file meanwhile: the bar above the editor asks what to keep
                    final var changed = !changeShown && tab.isChangedShown() && document.isFile(file);
                    return document.path().equals(before) && !changed ? write(tab, file, false, false)
                            : CompletableFuture.completedFuture(false);
                });
    }

    /// Formats a document that is about to be saved, if the user chose so, with the formatter of the language it has in
    /// the file; as one edit in the background that can be undone, and only if the text was not edited meanwhile. The
    /// document is saved whether it could be formatted or not.
    private CompletableFuture<Boolean> formatOnSave(final EditorTab tab, final Path file, final EditorConfig config) {
        if (!this.settings.formatOnSave()) {
            return CompletableFuture.completedFuture(true);
        }
        final var document = tab.document();
        final var language = (document.isFile(file) ? document.language() : this.resolver.renamed(document.language(),
                file, tab.editor().head(LanguageResolver.HEAD))).language();
        final var formatter = language.flatMap(PluginCalls::formatter);
        if (formatter.isEmpty()) {
            return CompletableFuture.completedFuture(true);
        }
        final var unit = this.conventions.prescribedUnit(document, config, PluginCalls.editingRules(language.get()));
        return this.changes.formatAside(tab, formatter.get(),
                this.formatOptions.apply(language.get()).withIndent(unit));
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
        return this.changes.transformAside(tab, Messages.format("task.cleanUp", tab.name()), text -> String.join("\n",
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
                    this.conventions.lookUpEditorConfig(tab);
                    previous.map(Path::getParent)
                            .ifPresent(folder -> this.analysis.validateFolder(folder, Optional.of(tab)));
                    this.analysis.validateFolder(file.getParent(), Optional.of(tab));
                }
                this.analysis.validateNeighbours(tab);
                if (written.substitutes() == null) {
                    // a line separator or byte order mark chosen meanwhile is not in the file yet
                    if (document.lineSeparator() == separator && document.encoding().equals(encoding)) {
                        editor.saved(state);
                    }
                } else if (editor.version() == version) {
                    // the file holds substitutes: show them, so the editor shows what was saved; the model is built
                    // in the background, and only if the text was still not edited meanwhile
                    tab.update();
                    return this.tasks.submit(() -> EditorView.model(written.substitutes())).thenApplyAsync(model -> {
                        if (editor.version() == version) {
                            editor.showFile(model);
                            this.analysis.analyse(tab);
                            this.analysis.validateNeighbours(tab);
                            tab.update();
                        }
                        return true;
                    }, FX);
                }
                // otherwise the text was edited while it was saved: it differs from the file and stays modified
                tab.update();
                return CompletableFuture.completedFuture(true);
            }
            if (Errors.cause(error) instanceof final UnmappableException unmappable) {
                final var escaper = escaped ? Optional.<CharacterEscaper>empty()
                        : document.language().language().flatMap(PluginCalls::escaper);
                return switch (UnmappableDialog.ask(window(), this.themes, tab.name(), unmappable,
                        escaper.flatMap(found -> PluginCalls.call(found, "actionName",
                                () -> Optional.of(found.actionName()), Optional.empty())))) {
                    case SUBSTITUTE -> write(tab, file, true, escaped);
                    case ESCAPE -> this.changes.escape(tab, escaper.orElseThrow(), unmappable.charset())
                            .thenCompose(done -> done ? write(tab, file, false, true)
                                    : CompletableFuture.completedFuture(false));
                    case CANCEL -> CompletableFuture.completedFuture(false);
                };
            }
            failed(Messages.format("error.save", file), error);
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
        this.conventions.applyIndent(tab);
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
        final var configFile = this.conventions.editorConfigFile(document);
        this.conventions.language(document, choice);
        // a language module that fails here leaves the document without its features, as plain text
        final var highlighter = choice.language().flatMap(PluginCalls::highlighter);
        tab.editor().highlighter(highlighter);
        tab.comparison().ifPresent(view -> view.highlighter(highlighter));
        tab.languageRules(choice.language().map(PluginCalls::editingRules).orElse(EditingRules.NONE));
        this.conventions.applyIndent(tab);
        tab.update();
        this.analysis.analyse(tab);
        if (document.path().isEmpty() && !this.conventions.editorConfigFile(document).equals(configFile)) {
            // a new document with another extension may match other sections
            this.conventions.lookUpEditorConfig(tab);
        }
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
        return this.conventions.prescribedUnit(tab).isPresent();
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
        tab.document().indentOverride(unit);
        this.conventions.applyIndent(tab);
    }

    /// Detects the language of a document again when typing pauses.
    private void detectWhileTyping(final EditorTab tab) {
        final var pause = new PauseTransition(DETECT_DELAY);
        pause.setOnFinished(_ -> {
            if (!tabs().contains(tab)) {
                // closed while typing paused
                return;
            }
            detectLanguage(tab);
            // what is typed counts for the documents that are compared with this one before it is saved
            this.analysis.validateNeighbours(tab);
        });
        tab.editor().addEditListener(pause::playFromStart);
    }

    /// Analyses the changed text of a document, after its language was detected again if that is only a guess from the
    /// content or plain text that nothing else decided.
    private void detectLanguage(final EditorTab tab) {
        final var current = tab.document().language();
        final var detected = current.followsContent()
                ? this.resolver.changed(current, tab.editor().head(LanguageResolver.HEAD))
                : current;
        if (detected.equals(current)) {
            this.analysis.analyse(tab);
        } else {
            language(tab, detected);
        }
    }

    /// Returns the corrections offered at the caret of a document. If the text was edited since its last check, it
    /// is checked now, and the corrections follow from the new marks; if it is edited again meanwhile, there are
    /// none.
    ///
    /// @param tab the document
    /// @return completes on the JavaFX thread with the corrections, empty if there are none
    public CompletableFuture<List<Fix>> fixesAtCaret(final EditorTab tab) {
        return this.analysis.fixesAtCaret(tab);
    }

    /// Applies a correction to the text of a document, as one edit that can be undone, unless the text was edited
    /// since it was checked; the caret goes behind the first change.
    ///
    /// @param tab the document
    /// @param fix the correction, offered for the text as it is now
    /// @return completes on the JavaFX thread with `true` once the text is corrected, `false` if the correction no
    ///     longer fits the text
    public CompletableFuture<Boolean> applyFix(final EditorTab tab, final Fix fix) {
        return this.changes.applyFix(tab, fix);
    }

    /// Formats the text of a document with the formatter of its language, in the background; the result
    /// replaces the text as one edit, unless the text was edited meanwhile; it can be undone unless it is
    /// a very large one.
    ///
    /// @param tab the document
    /// @param settings the values of the options of the formatter; the indentation the user, the EditorConfig files
    ///     or the editor settings prescribe for the document is added
    /// @return completes with `true` once the text is formatted, `false` if the language has no formatter or
    ///     the text could not be formatted
    public CompletableFuture<Boolean> format(final EditorTab tab, final FormatSettings settings) {
        return this.changes.format(tab, settings.withIndent(this.conventions.prescribedUnit(tab)));
    }

    /// Runs a command of the language of a document, in the background, with the text, the caret and the selection
    /// the document has now. A new text replaces the text as one edit; it can be undone unless it is a very
    /// large one. A text for the clipboard is put there. Neither happens if the text was edited meanwhile. If
    /// the command cannot work on the text, its message is shown and the caret moves to where it failed.
    ///
    /// @param tab the document
    /// @param command the command
    /// @return completes with `true` once the text is changed or the clipboard filled, `false` if the command failed
    ///     or the text was edited meanwhile
    public CompletableFuture<Boolean> run(final EditorTab tab, final LanguageCommand command) {
        return this.changes.run(tab, command);
    }

    /// Puts texts on the clipboard in place of the system clipboard, for tests.
    ///
    /// @param target receives every text a command copies
    void clipboard(final Consumer<String> target) {
        this.changes.clipboard(target);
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
        if (!tabs().contains(tab)) {
            // closed already while it was saved
            return;
        }
        // a comparison stops following the document
        tab.hideChanged();
        this.pane.getTabs().remove(tab.tab());
        watch(tab.document().path(), false);
        this.analysis.closed(tab);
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
        if (!(Errors.cause(error) instanceof CancellationException)) {
            this.errors.accept(header, Errors.details(error));
        }
    }

    private void showError(final String header, final String details) {
        ErrorDialog.show(window(), this.themes, header, details);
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
