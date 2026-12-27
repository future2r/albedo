package name.ulbricht.albedo.ui;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.IntConsumer;
import java.util.stream.Collectors;

import javafx.application.Platform;
import javafx.beans.binding.Bindings;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.ReadOnlyBooleanWrapper;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.beans.value.ObservableValue;

import name.ulbricht.albedo.Messages;
import name.ulbricht.albedo.core.edit.LinePosition;
import name.ulbricht.albedo.core.edit.Search.Match;
import name.ulbricht.albedo.core.editorconfig.EditorConfigLookup;
import name.ulbricht.albedo.core.io.DocumentReader;
import name.ulbricht.albedo.core.language.LanguageChoice;
import name.ulbricht.albedo.core.language.LanguageRegistry;
import name.ulbricht.albedo.core.language.LanguageResolver;
import name.ulbricht.albedo.core.language.PluginCalls;
import name.ulbricht.albedo.core.log.Log;
import name.ulbricht.albedo.core.outline.OutlineIndex;
import name.ulbricht.albedo.core.search.FileFilter;
import name.ulbricht.albedo.core.search.FileIndex;
import name.ulbricht.albedo.core.search.FileSearch;
import name.ulbricht.albedo.core.settings.Session;
import name.ulbricht.albedo.core.settings.SettingsStore;
import name.ulbricht.albedo.core.settings.ViewSettings;
import name.ulbricht.albedo.core.settings.WindowBounds;
import name.ulbricht.albedo.core.task.TaskService;
import name.ulbricht.albedo.core.workspace.DiskWatcher;
import name.ulbricht.albedo.core.workspace.Workspace;
import name.ulbricht.albedo.dialog.FileDialogs;
import name.ulbricht.albedo.dialog.SettingsDialog;
import name.ulbricht.albedo.editor.EditorView;
import name.ulbricht.albedo.log.LogViewModel;
import name.ulbricht.albedo.outline.OutlineViewModel;
import name.ulbricht.albedo.problems.ProblemsViewModel;
import name.ulbricht.albedo.quickopen.QuickOpenViewModel;
import name.ulbricht.albedo.search.SearchViewModel;
import name.ulbricht.albedo.spi.FormatSettings;
import name.ulbricht.albedo.spi.Language;
import name.ulbricht.albedo.spi.LanguageCommand;
import name.ulbricht.albedo.tabs.EditorTab;
import name.ulbricht.albedo.tabs.EditorTabs;
import name.ulbricht.albedo.tabs.Indent;
import name.ulbricht.albedo.theme.Theme;
import name.ulbricht.albedo.theme.ThemeManager;
import name.ulbricht.albedo.tree.FileManager;
import name.ulbricht.albedo.tree.PathChanges;
import name.ulbricht.albedo.tree.TreeActions;
import name.ulbricht.albedo.tree.WorkspaceTree;

/// The view model of the main window: the open documents, the opened folder, the theme, the session that is
/// restored on the next start, and what the menus act on.
///
/// The tree follows the selected document.
final class MainViewModel {

    private static final String THEME = "theme";
    private static final Executor FX = Platform::runLater;
    // what the side shows without a folder: never the search
    private static final ObservableValue<Boolean> NO_SEARCH = new ReadOnlyBooleanWrapper(false).getReadOnlyProperty();

    private final SettingsStore settings;
    private final LanguageRegistry languages;
    // languages the user chose for files in the last session that no plugin brings now; kept for the next session
    private final Map<Path, String> unknownLanguages = new HashMap<>();
    private final TaskService tasks;
    private final FileDialogs dialogs;
    private final ThemeManager themes;
    private final EditorTabs tabs;
    private final WorkspaceTree tree;
    private final RecentViewModel recent;
    // how the editors show their text, switched in the View menu
    private final ObjectProperty<ViewSettings> view;
    private final BooleanProperty sideHidden;
    private final ObservableValue<Boolean> sideSearch;
    // what the side shows of the open documents instead of the folder or the search, null for nothing
    private final ObjectProperty<Side> sideDocuments = new SimpleObjectProperty<>(this, "sideDocuments");
    private final ObservableValue<Side> side;
    private final SearchViewModel search;
    private final OutlineViewModel outline;
    private final ProblemsViewModel problems;
    private final LogViewModel log = new LogViewModel(Log.application());
    // kept, so that it goes on telling Quick Open about the structure of the selected document
    private final ObservableValue<OutlineIndex> selectedOutline;
    // the files of the opened folder, for Quick Open
    private final FileIndex index = new FileIndex();
    private final QuickOpenViewModel quickOpen;
    // shows Quick Open with ":" and the line of the caret, set by the window
    private IntConsumer goToLine = _ -> { };

    /// Creates the view model.
    ///
    /// @param settings the settings to read and write
    /// @param languages the languages Albedo knows
    /// @param tasks runs slow work in the background
    /// @param watcher watches the folders of the tree and of the open files
    MainViewModel(final SettingsStore settings, final LanguageRegistry languages, final TaskService tasks,
            final DiskWatcher watcher) {
        this.settings = settings;
        this.languages = languages;
        this.tasks = tasks;
        this.dialogs = new FileDialogs(settings.lastDirectories(), tasks);
        this.themes = new ThemeManager(settings.get(THEME, Theme.SYSTEM));
        this.themes.themeProperty().subscribe((_, theme) -> settings.put(THEME, theme));
        final var resolver = new LanguageResolver(languages);
        this.tabs = new EditorTabs(tasks, DocumentReader.system(), resolver, this.dialogs, this.themes, watcher);
        this.tabs.editorSettings(settings.editorSettings());
        this.tabs.formatOptions(this::formatOptions);
        this.view = new SimpleObjectProperty<>(settings.viewSettings());
        this.tabs.viewSettings(this.view.get());
        this.view.subscribe((_, changed) -> {
            this.tabs.viewSettings(changed);
            settings.viewSettings(changed);
        });
        this.sideHidden = new SimpleBooleanProperty(this, "sideHidden", settings.sideHidden());
        this.sideHidden.subscribe((_, hidden) -> settings.sideHidden(hidden));
        this.tree = new WorkspaceTree(tasks, watcher, file -> this.tabs.open(List.of(file)));
        this.tabs.editorConfigFolder(
                () -> Optional.ofNullable(this.tree.workspaceProperty().get()).map(Workspace::root));
        this.recent = new RecentViewModel(settings, tasks);
        this.tabs.onFileUsed(this.recent.files()::add);
        // the tree shows the selected document, also after it was saved under another name; two tabs may have the
        // same name, so a new selection counts on its own
        this.tabs.selectedProperty().subscribe(_ -> revealSelected());
        this.tabs.selectedProperty().flatMap(EditorTab::pathProperty).subscribe((_, _) -> revealSelected());
        this.search = new SearchViewModel(tasks,
                new FileSearch(DocumentReader.system(), resolver::byFileName, new EditorConfigLookup()), settings,
                new SearchContext());
        this.sideSearch = this.tree.workspaceProperty().map(_ -> true).orElse(false)
                .flatMap(folder -> folder ? this.search.shownProperty() : NO_SEARCH);
        // the search, shown by Find in Files, takes the place of the structure and the problems
        this.search.shownProperty().subscribe(shown -> {
            if (shown) {
                this.sideDocuments.set(null);
            }
        });
        this.side = Bindings.createObjectBinding(this::shownSide, this.sideDocuments, this.sideSearch);
        this.outline = new OutlineViewModel(this.tabs.selectedProperty());
        this.problems = new ProblemsViewModel(this.tabs);
        // the matches belong to the folder they were found in
        this.tree.workspaceProperty().subscribe((_, _) -> this.search.reset());
        this.quickOpen = new QuickOpenViewModel(tasks, new QuickOpenContext());
        // the parts of a structure found after Quick Open was shown with `@`
        this.selectedOutline = this.tabs.selectedProperty().flatMap(EditorTab::outlineProperty);
        this.selectedOutline.subscribe((_, _) -> this.quickOpen.indexChanged());
        this.tabs.onGoToLine(this::goToLine);
        // the index of the files follows the folder, what changes in it, and what is renamed or deleted in the tree
        this.tree.workspaceProperty().subscribe(_ -> indexFolder());
        TreeActions.install(this.tree, this.tabs, tasks, this.themes, FileManager.system()).follow(new Follower());
    }

    private Side shownSide() {
        final var documents = this.sideDocuments.get();
        if (documents != null) {
            return documents;
        }
        return this.sideSearch.getValue() ? Side.SEARCH : Side.FOLDER;
    }

    /// Shows Quick Open with the line of the caret of a document. It goes to a line of the selected document, so the
    /// document asked for is selected first.
    private void goToLine(final EditorTab tab) {
        if (tab != this.tabs.selectedProperty().get()) {
            this.tabs.show(tab, Optional.empty());
        }
        final var caret = tab.editor().area().getCaretPosition();
        this.goToLine.accept(caret == null ? 1 : caret.index() + 1);
    }

    /// Follows what is renamed, moved or deleted in the tree.
    private final class Follower implements PathChanges {

        @Override
        public void moved(final Path from, final Path to) {
            MainViewModel.this.moved(from, to);
        }

        @Override
        public void deleted(final Path path) {
            MainViewModel.this.recent.deleted(path);
            MainViewModel.this.index.deleted(normalize(path));
            MainViewModel.this.quickOpen.indexChanged();
        }
    }

    /// Returns Quick Open, which finds a file of the folder or a line or a symbol of the selected document.
    ///
    /// @return the view model of Quick Open
    QuickOpenViewModel quickOpen() {
        return this.quickOpen;
    }

    /// Names what [EditorTabs#goToLine(EditorTab)] and the Go to Line command do: show Quick Open with `:` and the
    /// line of the caret.
    ///
    /// @param action shows Quick Open; receives the line of the caret, from 1
    void onGoToLine(final IntConsumer action) {
        this.goToLine = action;
    }

    /// Indexes the files of the opened folder anew in the background, with the globs the search excludes; without a
    /// folder the index is emptied.
    private void indexFolder() {
        final var folder = Optional.ofNullable(this.tree.workspaceProperty().get()).map(Workspace::root)
                .map(MainViewModel::normalize);
        if (folder.isEmpty()) {
            this.index.clear();
            this.quickOpen.indexChanged();
            return;
        }
        final var filter = FileFilter.of("", this.search.excludeProperty().get());
        this.tasks.submit(() -> {
            this.index.rebuild(folder.get(), filter, _ -> Platform.runLater(this.quickOpen::indexChanged));
            return null;
        }).whenCompleteAsync((_, _) -> this.quickOpen.indexChanged(), FX);
    }

    private static Path normalize(final Path path) {
        return path.toAbsolutePath().normalize();
    }

    /// Returns the search in the files of the opened folder.
    ///
    /// @return the view model of the search
    SearchViewModel search() {
        return this.search;
    }

    /// Returns the theme manager.
    ///
    /// @return the theme manager
    ThemeManager themes() {
        return this.themes;
    }

    /// Whether the side with the folder or the search is hidden; kept for the next start.
    ///
    /// @return the property
    BooleanProperty sideHiddenProperty() {
        return this.sideHidden;
    }

    /// Returns the structure of the selected document.
    ///
    /// @return the view model of the structure view
    OutlineViewModel outline() {
        return this.outline;
    }

    /// Returns the problems of the open documents.
    ///
    /// @return the view model of the problem list
    ProblemsViewModel problems() {
        return this.problems;
    }

    /// Returns the log of the application.
    ///
    /// @return the view model of the log
    LogViewModel log() {
        return this.log;
    }

    /// Tells what the side shows: the search only with a folder, and only if the user chose it; the structure and
    /// the problems if the user chose them.
    ///
    /// @return the property; [Side#FOLDER] also for the offer to open a folder
    ObservableValue<Side> sideProperty() {
        return this.side;
    }

    /// Answers a click on a button of the bar on the left: shows what it stands for on the side; if the side shows
    /// that already, it hides the side.
    ///
    /// @param which what to show
    void side(final Side which) {
        if (!this.sideHidden.get() && this.side.getValue() == which) {
            this.sideHidden.set(true);
        } else {
            showSide(which);
        }
    }

    /// Shows the side, whatever it showed before.
    ///
    /// @param which what to show
    void showSide(final Side which) {
        this.search.shownProperty().set(which == Side.SEARCH);
        this.sideDocuments.set(which == Side.STRUCTURE || which == Side.PROBLEMS ? which : null);
        this.sideHidden.set(false);
    }

    /// Returns how the editors show their text; changes are used at once and kept for the next start.
    ///
    /// @return the property
    ObjectProperty<ViewSettings> viewProperty() {
        return this.view;
    }

    /// Lets long lines wrap or not.
    ///
    /// @param wrapped `true` to wrap them
    void wrap(final boolean wrapped) {
        this.view.set(this.view.get().withWrap(wrapped));
    }

    /// Draws spaces and tabs or not.
    ///
    /// @param shown `true` to draw them
    void showWhitespace(final boolean shown) {
        this.view.set(this.view.get().withWhitespace(shown));
    }

    /// Makes the text of every editor larger, up to the largest zoom.
    void zoomIn() {
        this.view.set(this.view.get().zoomIn());
    }

    /// Makes the text of every editor smaller, down to the smallest zoom.
    void zoomOut() {
        this.view.set(this.view.get().zoomOut());
    }

    /// Shows the text of every editor in the size of its font again.
    void resetZoom() {
        this.view.set(this.view.get().withZoom(ViewSettings.DEFAULT_ZOOM));
    }

    /// Returns the open documents.
    ///
    /// @return the tabs of the documents
    EditorTabs tabs() {
        return this.tabs;
    }

    /// Returns the tree of the opened folder.
    ///
    /// @return the tree
    WorkspaceTree tree() {
        return this.tree;
    }

    /// Returns the work that runs in the background.
    ///
    /// @return the task service
    TaskService tasks() {
        return this.tasks;
    }

    /// Returns the dialogs that choose files and folders.
    ///
    /// @return the dialogs
    FileDialogs dialogs() {
        return this.dialogs;
    }

    /// Returns the languages Albedo knows.
    ///
    /// @return the registry of the languages
    LanguageRegistry languages() {
        return this.languages;
    }

    /// Returns the notice of the status bar about plugins that were not loaded.
    ///
    /// @return the notice, empty if every plugin was loaded
    Optional<String> pluginNotice() {
        final var problems = this.languages.problems();
        return problems.isEmpty() ? Optional.empty()
                : Optional.of(Messages.format("status.plugins", problems.size()));
    }

    /// The title of the window: the name of the selected document, which changes when it is saved under another
    /// name.
    ///
    /// @return the title
    ObservableValue<String> titleProperty() {
        return this.tabs.selectedProperty()
                .flatMap(EditorTab::nameProperty)
                .map(name -> Messages.format("app.title.document", name))
                .orElse(Messages.get("app.title"));
    }

    /// Whether no document is selected.
    ///
    /// @return `true` while there is none
    ObservableValue<Boolean> noDocumentProperty() {
        return this.tabs.selectedProperty().map(_ -> false).orElse(true);
    }

    /// Whether no folder is open.
    ///
    /// @return `true` while there is none
    ObservableValue<Boolean> noFolderProperty() {
        return this.tree.workspaceProperty().map(_ -> false).orElse(true);
    }

    /// Whether the language of the selected document cannot format it; bound, so the shortcut works whether the
    /// menu was opened or not.
    ///
    /// @return `true` while the selected document has no formatter
    ObservableValue<Boolean> formatDisabledProperty() {
        return this.tabs.selectedProperty().flatMap(EditorTab::languageProperty)
                .map(choice -> choice.language().flatMap(PluginCalls::formatter).isEmpty()).orElse(true);
    }

    /// Whether the selected document has no edit to undo.
    ///
    /// @return `true` while there is none
    ObservableValue<Boolean> undoDisabledProperty() {
        return disabled(EditorView::undoableProperty);
    }

    /// Whether the selected document has no undone edit to redo.
    ///
    /// @return `true` while there is none
    ObservableValue<Boolean> redoDisabledProperty() {
        return disabled(EditorView::redoableProperty);
    }

    /// Whether nothing can be cut from the selected document.
    ///
    /// @return `true` while nothing is selected or the text cannot be edited
    ObservableValue<Boolean> cutDisabledProperty() {
        return disabled(EditorView::cuttableProperty);
    }

    /// Whether nothing can be copied from the selected document.
    ///
    /// @return `true` while nothing is selected
    ObservableValue<Boolean> copyDisabledProperty() {
        return disabled(EditorView::copyableProperty);
    }

    /// Whether nothing can be pasted into the selected document.
    ///
    /// @return `true` while the text cannot be edited
    ObservableValue<Boolean> pasteDisabledProperty() {
        return disabled(EditorView::pasteableProperty);
    }

    /// Returns the opposite of what the editor of the selected document can do; without a document it can do nothing.
    private ObservableValue<Boolean> disabled(final Function<EditorView, ObservableValue<Boolean>> possible) {
        return this.tabs.selectedProperty().flatMap(tab -> possible.apply(tab.editor())).map(can -> !can)
                .orElse(true);
    }

    /// Whether the selected document cannot be compared with its file: it has none, or no unsaved changes.
    ///
    /// @return `true` while there is nothing to compare
    ObservableValue<Boolean> compareDisabledProperty() {
        return this.tabs.selectedProperty().flatMap(EditorTab::comparableProperty).map(comparable -> !comparable)
                .orElse(true);
    }

    /// Whether the formatter of the selected document has no options.
    ///
    /// @return `true` while there are none to choose
    ObservableValue<Boolean> formatOptionsDisabledProperty() {
        return this.tabs.selectedProperty().flatMap(EditorTab::languageProperty)
                .map(choice -> choice.language().map(PluginCalls::formatOptions).orElse(List.of()).isEmpty())
                .orElse(true);
    }

    /// Runs an action on the selected document, if there is one.
    ///
    /// @param action the action
    void withSelected(final Consumer<EditorTab> action) {
        Optional.ofNullable(this.tabs.selectedProperty().get()).ifPresent(action);
    }

    /// Returns the language of the selected document.
    ///
    /// @return the language, empty for plain text or without a document
    Optional<Language> selectedLanguage() {
        return Optional.ofNullable(this.tabs.selectedProperty().get())
                .flatMap(tab -> tab.document().language().language());
    }

    /// Returns the commands of the language of the selected document, for the Code menu.
    ///
    /// @return the commands
    List<LanguageCommand> commands() {
        return selectedLanguage().map(PluginCalls::commands).orElse(List.of());
    }

    /// Runs a command of a language on the selected document.
    ///
    /// @param command the command
    void run(final LanguageCommand command) {
        withSelected(tab -> this.tabs.run(tab, command));
    }

    /// Whether the language of the selected document cannot check it, so there is nothing to correct.
    ///
    /// @return `true` while the selected document has no validator
    ObservableValue<Boolean> quickFixDisabledProperty() {
        return this.tabs.selectedProperty().flatMap(EditorTab::languageProperty)
                .map(choice -> choice.language().flatMap(PluginCalls::validator).isEmpty()).orElse(true);
    }

    /// Shows the corrections offered at the caret of the selected document in a menu there; if its text was
    /// edited since its last check, it is checked first.
    void quickFix() {
        withSelected(tab -> this.tabs.fixesAtCaret(tab).thenAccept(fixes -> {
            // the menu belongs to the document that is still in front
            if (tab.equals(this.tabs.selectedProperty().get())) {
                tab.editor().showFixes(fixes);
            }
        }));
    }

    /// Formats the selected document with the options the user chose for its language.
    void formatSelected() {
        final var tab = this.tabs.selectedProperty().get();
        final var language = selectedLanguage();
        if (tab != null && language.flatMap(PluginCalls::formatter).isPresent()) {
            this.tabs.format(tab, formatOptions(language.get()));
        }
    }

    /// Returns the values the user chose for the options of the formatter of a language.
    private FormatSettings formatOptions(final Language language) {
        return this.settings.formatSettings(language.id(), PluginCalls.formatOptions(language));
    }

    /// Returns the languages whose formatter has options, with the values the user chose for them, for the settings
    /// dialog.
    ///
    /// @return the languages in the order of the registry
    List<SettingsDialog.LanguagePage> formatLanguages() {
        final var pages = new ArrayList<SettingsDialog.LanguagePage>();
        final var selected = Optional.ofNullable(this.tabs.selectedProperty().get());
        for (final var language : this.languages.languages()) {
            final var options = PluginCalls.formatOptions(language);
            if (!options.isEmpty()) {
                pages.add(new SettingsDialog.LanguagePage(language.id(), PluginCalls.displayName(language), options,
                        this.settings.formatSettings(language.id(), options),
                        selected.filter(tab -> documentIndent(tab, language)).isPresent()));
            }
        }
        return pages;
    }

    /// Tells whether a document has a language and the user or its EditorConfig files prescribe its indentation.
    private static boolean documentIndent(final EditorTab tab, final Language language) {
        final var source = tab.indentProperty().get().source();
        return tab.document().language().language().map(Language::id).filter(language.id()::equals).isPresent()
                && (source == Indent.Source.USER || source == Indent.Source.EDITOR_CONFIG);
    }

    /// Returns the values the settings dialog starts with: what is in use now.
    ///
    /// @return the values
    SettingsDialog.Values settingsValues() {
        final var formats = new HashMap<String, FormatSettings>();
        formatLanguages().forEach(page -> formats.put(page.id(), page.current()));
        final var view = this.view.get();
        return new SettingsDialog.Values(this.tabs.editorSettings(), this.themes.themeProperty().get(), view.wrap(),
                view.whitespace(), formats);
    }

    /// Uses and keeps the values the user applied in the settings dialog.
    ///
    /// @param values the values
    void applySettings(final SettingsDialog.Values values) {
        this.settings.editorSettings(values.editor());
        this.tabs.editorSettings(values.editor());
        this.themes.themeProperty().set(values.theme());
        this.view.set(this.view.get().withWrap(values.wrap()).withWhitespace(values.whitespace()));
        values.formats().forEach((id, chosen) -> this.languages.byId(id).ifPresent(language ->
                this.settings.formatSettings(id, PluginCalls.formatOptions(language), chosen)));
    }

    /// Opens a folder in the tree and puts it at the top of the folders used last; the side shows the tree, also if
    /// it was hidden.
    ///
    /// @param folder the folder
    void openFolder(final Path folder) {
        this.recent.folders().add(folder);
        showSide(Side.FOLDER);
        show(folder);
    }

    /// Returns the files and folders that were used last.
    ///
    /// @return the lists
    RecentViewModel recent() {
        return this.recent;
    }

    /// Opens a file or folder of a list of the ones used last; an entry that was found missing is removed instead.
    /// Whether it still exists is checked in the background first: one that is gone now is marked and not opened.
    ///
    /// @param list the list
    /// @param entry the entry
    /// @return completes on the JavaFX thread with `false` if the entry was found gone, `true` otherwise
    CompletableFuture<Boolean> openRecent(final RecentList list, final RecentList.Entry entry) {
        if (entry.missing()) {
            list.remove(entry);
            return CompletableFuture.completedFuture(true);
        }
        final var path = entry.path();
        return this.tasks.submit(() -> list.exists(path)).thenApplyAsync(exists -> {
            if (!exists) {
                list.missing(path);
            } else if (list == this.recent.folders()) {
                openFolder(path);
            } else {
                this.tabs.open(List.of(path));
            }
            return exists;
        }, FX);
    }

    /// Shows a folder in the tree.
    private void show(final Path folder) {
        this.tree.open(folder).thenRun(this::revealSelected);
    }

    /// Opens the plugin folder in the file manager, created first if it does not exist yet.
    ///
    /// @return completes when it is shown; fails with what went wrong
    CompletableFuture<Void> showPluginFolder() {
        final var folder = this.languages.pluginFolder().orElseThrow();
        return this.tasks.submit(() -> {
            Files.createDirectories(folder);
            FileManager.system().open(folder);
            return null;
        });
    }

    /// Returns what the dialog "Plugins" shows: the plugins, which of them are switched off, and where the changes
    /// go, namely into the settings.
    ///
    /// @param filter which plugins are shown first
    /// @param openFolder opens the plugin folder; used only if there is one
    /// @return the request for the dialog
    PluginsDialog.Request plugins(final PluginsViewModel.Filter filter, final Runnable openFolder) {
        return new PluginsDialog.Request(this.languages.plugins(), this.settings.disabledPlugins(), filter,
                this.languages.pluginFolder().map(_ -> openFolder), this.settings::disabledPlugins);
    }

    /// Passes changes on the disk to the tree and to the open documents; to be called on the JavaFX thread.
    ///
    /// @param directories the folders whose content changed
    void changedOnDisk(final Set<Path> directories) {
        this.tree.changedOnDisk(directories);
        this.tabs.changedOnDisk(directories);
        final var folders = directories.stream().map(MainViewModel::normalize).collect(Collectors.toSet());
        this.tasks.submit(() -> {
            this.index.refresh(folders);
            return null;
        }).whenCompleteAsync((_, _) -> this.quickOpen.indexChanged(), FX);
    }

    /// Returns the bounds of the window of the last run.
    ///
    /// @return the bounds, empty on the first run
    Optional<WindowBounds> windowBounds() {
        return this.settings.windowBounds();
    }

    /// Keeps the bounds of the window for the next run.
    ///
    /// @param bounds the bounds
    void windowBounds(final WindowBounds bounds) {
        this.settings.windowBounds(bounds);
    }

    /// Closes every document and keeps what was open for the next start; the user may keep a document with unsaved
    /// changes.
    ///
    /// @return completes with `true` once every document is closed
    CompletableFuture<Boolean> closeAll() {
        // the documents that are open before they are closed
        final var open = this.tabs.tabs();
        final var selected = this.tabs.selectedProperty().get();
        return this.tabs.closeAll().thenApply(closed -> {
            if (closed) {
                this.settings.session(session(open, selected));
            }
            return closed;
        });
    }

    /// Opens the folder and the files of the last session; what no longer exists is left out. A language the user
    /// chose that no plugin brings now is kept for the next session, so it comes back with its plugin.
    void restore() {
        final var session = this.settings.session();
        session.languages().forEach((file, id) -> {
            if (!id.isEmpty() && this.languages.byId(id).isEmpty()) {
                this.unknownLanguages.put(file, id);
            }
        });
        session.folder().ifPresent(folder -> this.tasks.submit(() -> Files.isDirectory(folder))
                .thenAcceptAsync(exists -> {
                    if (exists && this.tree.workspaceProperty().get() == null) {
                        show(folder);
                    }
                }, FX));
        this.tabs.restore(session.files(), session.selected(), session.languages());
    }

    /// Follows a file or folder that was renamed or moved, beside the open documents: in the recent files and folders,
    /// in the index, and with the languages that no plugin brings now.
    ///
    /// @param from the file or folder before
    /// @param to the file or folder now
    void moved(final Path from, final Path to) {
        this.recent.moved(from, to);
        final var source = normalize(from);
        final var target = normalize(to);
        for (final var file : List.copyOf(this.unknownLanguages.keySet())) {
            if (file.startsWith(source)) {
                this.unknownLanguages.put(target.resolve(source.relativize(file)), this.unknownLanguages.remove(file));
            }
        }
        this.index.moved(source, target);
        this.quickOpen.indexChanged();
    }

    /// Returns what is open, to restore it on the next start: the files of the documents as they are now, so a new
    /// document that was saved while closing counts with its file.
    Session session(final List<EditorTab> open, final EditorTab selectedTab) {
        final var files = open.stream().flatMap(tab -> tab.document().path().stream()).toList();
        final var selected = Optional.ofNullable(selectedTab).flatMap(tab -> tab.document().path());
        final var folder = Optional.ofNullable(this.tree.workspaceProperty().get()).map(Workspace::root);
        // only the languages the user chose; the others are found again from the files
        final var chosen = new HashMap<Path, String>();
        for (final var tab : open) {
            if (tab.document().language() instanceof LanguageChoice.ByUser(final var language)) {
                tab.document().path().ifPresent(file -> chosen.put(file, language.map(Language::id).orElse("")));
            } else {
                tab.document().path().filter(this.unknownLanguages::containsKey)
                        .ifPresent(file -> chosen.put(file, this.unknownLanguages.get(file)));
            }
        }
        return new Session(folder, files, selected, chosen);
    }

    /// Selects the file of the current document in the tree, or nothing if it has none in the tree.
    private void revealSelected() {
        Optional.ofNullable(this.tabs.selectedProperty().get())
                .flatMap(tab -> tab.document().path())
                .ifPresentOrElse(this.tree::reveal, this.tree::unselect);
    }

    /// An open document for Quick Open.
    ///
    /// @param tab the tab of the document
    private record TabDocument(EditorTab tab) implements QuickOpenViewModel.OpenDocument {

        @Override
        public String name() {
            return this.tab.name();
        }

        @Override
        public Optional<Path> path() {
            return this.tab.document().path().map(MainViewModel::normalize);
        }
    }

    /// What Quick Open needs of the window: the index of the folder, the open documents and the files used last.
    private final class QuickOpenContext implements QuickOpenViewModel.Context {

        @Override
        public FileIndex.Snapshot index() {
            return MainViewModel.this.index.snapshot();
        }

        @Override
        public void refresh() {
            indexFolder();
        }

        @Override
        public List<QuickOpenViewModel.OpenDocument> documents() {
            return MainViewModel.this.tabs.tabs().stream()
                    .<QuickOpenViewModel.OpenDocument>map(TabDocument::new).toList();
        }

        @Override
        public List<Path> recentFiles() {
            return MainViewModel.this.recent.files().entries().stream().filter(entry -> !entry.missing())
                    .map(entry -> normalize(entry.path())).toList();
        }

        @Override
        public String excluded() {
            return MainViewModel.this.search.excludeProperty().get();
        }

        @Override
        public OutlineIndex outline() {
            return Optional.ofNullable(MainViewModel.this.tabs.selectedProperty().get())
                    .map(tab -> tab.outlineProperty().get()).orElse(OutlineIndex.EMPTY);
        }

        @Override
        public OptionalInt lines() {
            return Optional.ofNullable(MainViewModel.this.tabs.selectedProperty().get())
                    .map(tab -> OptionalInt.of(tab.editor().area().getParagraphCount())).orElse(OptionalInt.empty());
        }

        @Override
        public void show(final QuickOpenViewModel.OpenDocument document, final Optional<LinePosition> position) {
            if (document instanceof TabDocument(final var tab)) {
                MainViewModel.this.tabs.show(tab, position);
            }
        }

        @Override
        public void open(final Path file, final Optional<LinePosition> position) {
            MainViewModel.this.tabs.show(file, position);
        }

        @Override
        public void goToLine(final LinePosition position) {
            withSelected(tab -> MainViewModel.this.tabs.show(tab, Optional.of(position)));
        }

        @Override
        public void focusEditor() {
            withSelected(tab -> tab.editor().area().requestFocus());
        }
    }

    /// What the search needs of the window: the folder of the tree and the open documents.
    private final class SearchContext implements SearchViewModel.Context {

        @Override
        public Optional<Path> folder() {
            return Optional.ofNullable(MainViewModel.this.tree.workspaceProperty().get()).map(Workspace::root);
        }

        @Override
        public Map<Path, FileSearch.OpenText> openTexts(final Path folder) {
            return MainViewModel.this.tabs.openTexts(folder);
        }

        @Override
        public Optional<String> selectedText() {
            return Optional.ofNullable(MainViewModel.this.tabs.selectedProperty().get()).flatMap(tab -> {
                final var area = tab.editor().area();
                final var selection = area.getSelection();
                if (selection == null || !area.hasNonEmptySelection()
                        || selection.getMin().index() != selection.getMax().index()) {
                    return Optional.empty();
                }
                final var line = area.getPlainText(selection.getMin().index());
                return Optional.of(line.substring(selection.getMin().offset(), selection.getMax().offset()));
            });
        }

        @Override
        public CompletableFuture<Void> open(final Path file, final Match match) {
            return MainViewModel.this.tabs.openAt(file, match.line(), match.start(), match.end());
        }

        @Override
        public void focusEditor() {
            withSelected(tab -> tab.editor().area().requestFocus());
        }
    }
}
