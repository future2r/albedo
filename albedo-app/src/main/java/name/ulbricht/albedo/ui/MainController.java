package name.ulbricht.albedo.ui;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

import javafx.application.Platform;
import javafx.beans.binding.Bindings;
import javafx.beans.value.ObservableValue;
import javafx.collections.ListChangeListener;
import javafx.fxml.FXML;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.control.CheckMenuItem;
import javafx.scene.control.Hyperlink;
import javafx.scene.control.Label;
import javafx.scene.control.Menu;
import javafx.scene.control.MenuItem;
import javafx.scene.control.RadioMenuItem;
import javafx.scene.control.SeparatorMenuItem;
import javafx.scene.control.SplitPane;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.control.Tooltip;
import javafx.scene.image.ImageView;
import javafx.scene.input.KeyCharacterCombination;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyCodeCombination;
import javafx.scene.input.KeyCombination;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.ScrollEvent;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.stage.Window;

import name.ulbricht.albedo.Errors;
import name.ulbricht.albedo.Messages;
import name.ulbricht.albedo.dialog.ErrorDialog;
import name.ulbricht.albedo.dialog.SettingsDialog;
import name.ulbricht.albedo.log.LogView;
import name.ulbricht.albedo.outline.OutlineView;
import name.ulbricht.albedo.problems.ProblemsView;
import name.ulbricht.albedo.quickopen.QuickOpenView;
import name.ulbricht.albedo.search.SearchView;
import name.ulbricht.albedo.spi.Language;
import name.ulbricht.albedo.status.StatusBarView;
import name.ulbricht.albedo.theme.Theme;

import jfx.incubator.scene.control.richtext.CodeArea;

/// The controller of `MainView.fxml`: binds the menus to the [MainViewModel], puts the tree, the editors and the
/// status bar into their places and runs the commands of the menus.
///
/// Without a folder the left side offers to open one; the middle shows the most important shortcuts while no
/// document is open.
final class MainController {

    // how many lines the wheel turns at least for one step of the zoom; a notch turns as many as the system says,
    // usually three
    private static final double STEP_LINES = 1;
    // how many lines a notch turns where the system scrolls a page at once
    private static final double PAGE_LINES = 3;
    // how many pixels a line scrolls where an event does not tell
    private static final double LINE = 10;
    // how long the zoom waits at least between two steps, so that a touchpad does not race through them
    private static final long STEP_PAUSE = 80_000_000L;
    // how many files and folders the welcome page lists
    private static final int WELCOME_ENTRIES = 5;
    // where the divider above the log stands when it is shown for the first time
    private static final double LOG_DIVIDER = 0.7;

    private final MainViewModel model;
    private final StatusBarView status;
    private final BiConsumer<Window, PluginsDialog.Request> pluginsDialog;
    // the search in the files of the folder, on the side instead of the tree
    private SearchView searchView;
    // the structure of the selected document, on the side instead of the tree
    private OutlineView outlineView;
    // the problems of the open documents, on the side instead of the tree
    private ProblemsView problemsView;
    // the log, below the editors while it is shown
    private LogView logView;
    // finds a file of the folder or a line or a symbol of the selected document, over the editors
    private QuickOpenView quickOpenView;
    // how many lines the wheel turned with the shortcut key held, not yet enough for a step of the zoom
    private double zoomScroll;
    // when the zoom last took a step, in nanoseconds
    private long zoomStepped = System.nanoTime() - STEP_PAUSE;
    // where the divider of the layout stands, and how wide the side was when it was hidden, to bring it back so
    private double sideDivider;
    private double sideWidth;
    // how high the log was when it was hidden
    private double logHeight;

    @FXML
    private BorderPane root;
    @FXML
    private MenuItem closeFolder;
    @FXML
    private MenuItem save;
    @FXML
    private MenuItem saveAs;
    @FXML
    private MenuItem compare;
    @FXML
    private MenuItem close;
    @FXML
    private Menu edit;
    @FXML
    private MenuItem undo;
    @FXML
    private MenuItem redo;
    @FXML
    private MenuItem cut;
    @FXML
    private MenuItem copy;
    @FXML
    private MenuItem paste;
    @FXML
    private MenuItem toggleComment;
    @FXML
    private MenuItem duplicateLines;
    @FXML
    private MenuItem moveLinesUp;
    @FXML
    private MenuItem moveLinesDown;
    @FXML
    private MenuItem deleteLines;
    @FXML
    private MenuItem expandSelection;
    @FXML
    private MenuItem shrinkSelection;
    @FXML
    private Menu code;
    @FXML
    private MenuItem format;
    @FXML
    private MenuItem formatOptions;
    @FXML
    private MenuItem quickFix;
    @FXML
    private CheckMenuItem wrap;
    @FXML
    private CheckMenuItem whitespace;
    @FXML
    private MenuItem zoomIn;
    @FXML
    private MenuItem zoomOut;
    @FXML
    private Menu theme;
    @FXML
    private MenuItem findInFiles;
    @FXML
    private MenuItem nextResult;
    @FXML
    private MenuItem previousResult;
    @FXML
    private CheckMenuItem sideBar;
    @FXML
    private MenuItem folderSide;
    @FXML
    private Tooltip folderTip;
    @FXML
    private Tooltip searchTip;
    @FXML
    private Tooltip structureTip;
    @FXML
    private Tooltip problemsTip;
    @FXML
    private MenuItem structureSide;
    @FXML
    private MenuItem problemsSide;
    @FXML
    private CheckMenuItem logItem;
    @FXML
    private SplitPane split;
    @FXML
    private SplitPane editorSplit;
    @FXML
    private ToggleButton showFolder;
    @FXML
    private ToggleButton showSearch;
    @FXML
    private ToggleButton showStructure;
    @FXML
    private ToggleButton showProblems;
    @FXML
    private StackPane side;
    @FXML
    private Node treePlaceholder;
    @FXML
    private StackPane editorArea;
    @FXML
    private Node welcome;
    @FXML
    private ImageView welcomeIcon;
    @FXML
    private Label newShortcut;
    @FXML
    private Label openShortcut;
    @FXML
    private Label quickOpenShortcut;
    @FXML
    private Label openFolderShortcut;
    @FXML
    private Menu recentFiles;
    @FXML
    private Menu recentFolders;
    @FXML
    private VBox welcomeFiles;
    @FXML
    private VBox welcomeFolders;

    /// Creates the controller.
    ///
    /// @param model the view model of the window
    /// @param status the status bar
    /// @param pluginsDialog shows the dialog "Plugins" over a window
    MainController(final MainViewModel model, final StatusBarView status,
            final BiConsumer<Window, PluginsDialog.Request> pluginsDialog) {
        this.model = model;
        this.status = status;
        this.pluginsDialog = pluginsDialog;
    }

    @FXML
    private void initialize() {
        final var noDocument = this.model.noDocumentProperty();
        this.closeFolder.disableProperty().bind(this.model.noFolderProperty());
        this.save.disableProperty().bind(noDocument);
        this.saveAs.disableProperty().bind(noDocument);
        this.compare.disableProperty().bind(this.model.compareDisabledProperty());
        this.close.disableProperty().bind(noDocument);
        // every item of the Edit menu acts on the selected document
        this.edit.getItems().forEach(item -> item.disableProperty().bind(noDocument));
        // these only when its editor can do something now, as in the menu of the editor
        rebind(this.undo, this.model.undoDisabledProperty());
        rebind(this.redo, this.model.redoDisabledProperty());
        rebind(this.cut, this.model.cutDisabledProperty());
        rebind(this.copy, this.model.copyDisabledProperty());
        rebind(this.paste, this.model.pasteDisabledProperty());
        // but the search acts on the opened folder
        final var search = this.model.search();
        rebind(this.findInFiles, this.model.noFolderProperty());
        rebind(this.nextResult, search.foundProperty().not());
        rebind(this.previousResult, search.foundProperty().not());
        // the shortcut is the character "/", which needs Shift on many keyboards
        this.toggleComment.setAccelerator(new KeyCharacterCombination("/", KeyCombination.SHORTCUT_DOWN,
                KeyCombination.SHIFT_ANY));
        // the keys of these commands act on the document only from its editor, not while the user
        // types in the find bar or moves in the tree: there they reach the window, which would run the commands of
        // the menu
        final var editorCommands = List.of(this.toggleComment, this.duplicateLines, this.moveLinesUp,
                this.moveLinesDown, this.deleteLines, this.expandSelection, this.shrinkSelection);
        this.root.addEventHandler(KeyEvent.KEY_PRESSED, event -> {
            if (editorCommands.stream().anyMatch(item -> item.getAccelerator().match(event))
                    && !inSelectedEditor(event.getTarget())) {
                event.consume();
            }
        });
        this.format.disableProperty().bind(this.model.formatDisabledProperty());
        this.formatOptions.disableProperty().bind(this.model.formatOptionsDisabledProperty());
        this.quickFix.disableProperty().bind(this.model.quickFixDisabledProperty());
        themeMenu();
        viewMenu();

        side();

        final var editors = this.model.tabs().pane();
        this.editorArea.getChildren().add(editors);
        final var noTabs = Bindings.isEmpty(editors.getTabs());
        this.welcome.visibleProperty().bind(noTabs);
        editors.visibleProperty().bind(noTabs.not());
        this.welcomeIcon.setImage(AppIcons.image(128));
        this.newShortcut.setText(shortcut("Shortcut+N"));
        this.openShortcut.setText(shortcut("Shortcut+O"));
        this.quickOpenShortcut.setText(shortcut("Shortcut+P"));
        this.openFolderShortcut.setText(shortcut("Shortcut+Shift+O"));
        recent();

        // Quick Open lies over the editors and the welcome page; Go to Line shows it with ":"
        this.quickOpenView = QuickOpenView.load(this.model.quickOpen());
        this.editorArea.getChildren().add(this.quickOpenView.node());
        this.model.onGoToLine(this.quickOpenView::openLine);

        this.root.setBottom(this.status.root());
        this.status.onShowProblems(this::showProblemsSide);
        this.logView = LogView.load(this.model.log());
        this.model.log().shownProperty().subscribe(this::showLog);
        this.model.log().unseenProperty().subscribe(this::notice);
    }

    /// Shows in the status bar what should not go unnoticed: an error that came to the log since the user looked at it
    /// last, otherwise the plugins that were not loaded, which say why.
    private void notice(final boolean unseen) {
        if (unseen) {
            this.status.notice(Messages.get("status.log"), () -> this.model.log().shownProperty().set(true));
        } else {
            this.status.notice(this.model.pluginNotice().orElse(""),
                    () -> showPlugins(PluginsViewModel.Filter.NOT_LOADED));
        }
    }

    /// Returns the root of the window.
    ///
    /// @return the root
    Parent root() {
        return this.root;
    }

    /// Closes the window once every document is closed; the user may keep a document with unsaved changes.
    @FXML
    void exit() {
        this.model.closeAll().thenAccept(closed -> {
            if (closed) {
                window().hide();
            }
        });
    }

    /// The switches follow the settings; zooming also works with the keys of the number pad and with the mouse wheel
    /// while the shortcut key is held.
    private void viewMenu() {
        this.model.viewProperty().subscribe(view -> {
            this.wrap.setSelected(view.wrap());
            this.whitespace.setSelected(view.whitespace());
        });
        // the shortcuts are the characters "+" and "-", which need Shift on some keyboards
        this.zoomIn.setAccelerator(new KeyCharacterCombination("+", KeyCombination.SHORTCUT_DOWN,
                KeyCombination.SHIFT_ANY));
        this.zoomOut.setAccelerator(new KeyCharacterCombination("-", KeyCombination.SHORTCUT_DOWN,
                KeyCombination.SHIFT_ANY));
        final var padIn = new KeyCodeCombination(KeyCode.ADD, KeyCombination.SHORTCUT_DOWN);
        final var padOut = new KeyCodeCombination(KeyCode.SUBTRACT, KeyCombination.SHORTCUT_DOWN);
        this.root.addEventHandler(KeyEvent.KEY_PRESSED, event -> {
            if (padIn.match(event)) {
                this.model.zoomIn();
                event.consume();
            } else if (padOut.match(event)) {
                this.model.zoomOut();
                event.consume();
            }
        });
        this.editorArea.addEventFilter(ScrollEvent.SCROLL, this::scrollZoom);
    }

    /// Zooms one step for every notch of the mouse wheel while the shortcut key is held. The lines the wheel or a
    /// touchpad turns are added up; once they are enough, the zoom takes one step, never more for one event and at
    /// most one in [#STEP_PAUSE]. Scrolling on after the fingers are lifted from a touchpad is ignored.
    private void scrollZoom(final ScrollEvent event) {
        if (!event.isShortcutDown()) {
            this.zoomScroll = 0;
            return;
        }
        event.consume();
        if (event.isInertia()) {
            return;
        }
        final var lines = switch (event.getTextDeltaYUnits()) {
            case LINES -> event.getTextDeltaY();
            case PAGES -> Math.signum(event.getTextDeltaY()) * PAGE_LINES;
            case NONE -> event.getDeltaY() / LINE;
        };
        if (Math.signum(lines) != Math.signum(this.zoomScroll)) {
            // the other way round: what was turned before does not count
            this.zoomScroll = 0;
        }
        this.zoomScroll += lines;
        final var now = System.nanoTime();
        if (Math.abs(this.zoomScroll) < STEP_LINES || now - this.zoomStepped < STEP_PAUSE) {
            return;
        }
        if (this.zoomScroll > 0) {
            this.model.zoomIn();
        } else {
            this.model.zoomOut();
        }
        this.zoomScroll = 0;
        this.zoomStepped = now;
    }

    @FXML
    private void wrap() {
        this.model.wrap(this.wrap.isSelected());
    }

    @FXML
    private void showWhitespace() {
        this.model.showWhitespace(this.whitespace.isSelected());
    }

    @FXML
    private void zoomIn() {
        this.model.zoomIn();
    }

    @FXML
    private void zoomOut() {
        this.model.zoomOut();
    }

    @FXML
    private void resetZoom() {
        this.model.resetZoom();
    }

    /// Fills the menus and the welcome page with the files and folders used last, whenever the lists change; which
    /// of them still exist is checked when the welcome page appears and when the File menu opens.
    private void recent() {
        final var files = this.model.recent().files();
        final var folders = this.model.recent().folders();
        recentMenu(this.recentFiles, files, false);
        recentMenu(this.recentFolders, folders, true);
        welcomeList(this.welcomeFiles, files, false);
        welcomeList(this.welcomeFolders, folders, true);
        this.welcome.visibleProperty().subscribe(shown -> {
            if (shown) {
                files.check();
                folders.check();
            }
        });
    }

    private void recentMenu(final Menu menu, final RecentList list, final boolean folders) {
        final Runnable fill = () -> {
            final var items = new ArrayList<MenuItem>();
            for (final var entry : list.entries()) {
                final var item = new MenuItem(folders ? entry.path().toString() : fileLabel(entry.path()));
                item.setMnemonicParsing(false);
                missing(item.getStyleClass(), entry);
                item.setOnAction(_ -> openRecent(list, entry, folders));
                items.add(item);
            }
            final var clear = new MenuItem(Messages.get("menu.file.recent.clear"));
            clear.setOnAction(_ -> list.clear());
            items.add(new SeparatorMenuItem());
            items.add(clear);
            menu.getItems().setAll(items);
        };
        list.entries().addListener((ListChangeListener<RecentList.Entry>) _ -> fill.run());
        fill.run();
        menu.disableProperty().bind(Bindings.isEmpty(list.entries()));
    }

    private void welcomeList(final VBox box, final RecentList list, final boolean folders) {
        // the first child is the title of the list
        final var title = box.getChildren().getFirst();
        final Runnable fill = () -> {
            final var links = list.entries().stream().limit(WELCOME_ENTRIES).map(entry -> {
                final var name = entry.path().getFileName();
                final var link = new Hyperlink(name == null ? entry.path().toString() : name.toString());
                link.setMnemonicParsing(false);
                link.setTooltip(new Tooltip(folders ? entry.path().toString() : fileLabel(entry.path())));
                missing(link.getStyleClass(), entry);
                link.setOnAction(_ -> openRecent(list, entry, folders));
                return (Node) link;
            }).toList();
            box.getChildren().setAll(title);
            box.getChildren().addAll(links);
        };
        list.entries().addListener((ListChangeListener<RecentList.Entry>) _ -> fill.run());
        fill.run();
        final var filled = Bindings.isNotEmpty(list.entries());
        box.visibleProperty().bind(filled);
        box.managedProperty().bind(filled);
    }

    /// Opens an entry of a list of the files or folders used last; one that is gone by now is marked, and the user
    /// is told, as when the check itself fails.
    private void openRecent(final RecentList list, final RecentList.Entry entry, final boolean folders) {
        this.model.openRecent(list, entry).whenCompleteAsync((opened, error) -> {
            if (error != null) {
                ErrorDialog.show(window(), this.model.themes(), Messages.format("error.open", entry.path()),
                        Errors.details(error));
            } else if (!opened) {
                ErrorDialog.show(window(), this.model.themes(), Messages.format("error.open", entry.path()),
                        Messages.get(folders ? "error.missingFolder" : "error.missing"));
            }
        }, Platform::runLater);
    }

    /// The name of a file and, after it, its folder.
    private static String fileLabel(final Path file) {
        final var name = file.getFileName();
        final var parent = file.getParent();
        return name == null || parent == null ? file.toString() : Messages.format("recent.file", name, parent);
    }

    /// Marks an entry that was found missing: a click removes it.
    private static void missing(final List<String> styleClass, final RecentList.Entry entry) {
        if (entry.missing()) {
            styleClass.add("recent-missing");
        }
    }

    // checked when the File menu opens, not its submenus: an open submenu does not show items replaced meanwhile
    @FXML
    private void fileMenuShowing() {
        this.model.recent().files().check();
        this.model.recent().folders().check();
    }

    /// One item for each theme; the selected one follows the theme.
    private void themeMenu() {
        final var group = new ToggleGroup();
        for (final var choice : Theme.values()) {
            final var item = new RadioMenuItem(choice.displayName());
            item.setUserData(choice);
            item.setToggleGroup(group);
            this.theme.getItems().add(item);
        }
        final var property = this.model.themes().themeProperty();
        property.subscribe(current -> group.getToggles().stream()
                .filter(toggle -> toggle.getUserData() == current)
                .findFirst()
                .ifPresent(group::selectToggle));
        group.selectedToggleProperty().subscribe(toggle -> {
            if (toggle != null) {
                property.set((Theme) toggle.getUserData());
            }
        });
    }

    /// Finds the commands of the language of the selected document anew whenever the Code menu opens.
    @FXML
    private void codeMenuShowing() {
        this.code.getItems().setAll(this.format, this.formatOptions, this.quickFix);
        final var commands = this.model.commands();
        if (!commands.isEmpty()) {
            this.code.getItems().add(new SeparatorMenuItem());
        }
        for (final var command : commands) {
            final var item = new MenuItem(command.displayName());
            item.setMnemonicParsing(false);
            item.setOnAction(_ -> this.model.run(command));
            this.code.getItems().add(item);
        }
    }

    @FXML
    private void newFile() {
        this.model.tabs().newFile();
    }

    @FXML
    private void open() {
        this.model.tabs().open();
    }

    /// Asks for a folder and opens it in the tree.
    @FXML
    private void openFolder() {
        this.model.dialogs().openFolder(window()).thenAccept(folder -> folder.ifPresent(this.model::openFolder));
    }

    @FXML
    private void closeFolder() {
        this.model.tree().close();
    }

    @FXML
    private void save() {
        this.model.tabs().saveSelected();
    }

    @FXML
    private void saveAs() {
        this.model.tabs().saveSelectedAs();
    }

    @FXML
    private void compareWithFile() {
        this.model.withSelected(tab -> this.model.tabs().compareWithFile(tab));
    }

    @FXML
    private void close() {
        this.model.tabs().closeSelected();
    }

    // the shortcuts of undo, redo and the clipboard are handled by the editor itself, so their items have none
    @FXML
    private void undo() {
        onArea(area -> area.undo());
    }

    @FXML
    private void redo() {
        onArea(area -> area.redo());
    }

    @FXML
    private void cut() {
        onArea(area -> area.cut());
    }

    @FXML
    private void copy() {
        onArea(area -> area.copy());
    }

    @FXML
    private void paste() {
        onArea(area -> area.paste());
    }

    @FXML
    private void selectAll() {
        onArea(area -> area.selectAll());
    }

    @FXML
    private void find() {
        this.model.withSelected(tab -> this.model.tabs().find(tab, false));
    }

    @FXML
    private void replace() {
        this.model.withSelected(tab -> this.model.tabs().find(tab, true));
    }

    @FXML
    private void findNext() {
        this.model.withSelected(tab -> this.model.tabs().findNext(tab, true));
    }

    @FXML
    private void findPrevious() {
        this.model.withSelected(tab -> this.model.tabs().findNext(tab, false));
    }

    @FXML
    private void goToLine() {
        this.model.withSelected(this.model.tabs()::goToLine);
    }

    /// Shows Quick Open, or hides it if it is shown.
    @FXML
    private void quickOpen() {
        this.quickOpenView.toggle();
    }

    /// Shows Quick Open with `@`, to go to a part of the structure of the selected document.
    @FXML
    private void goToSymbol() {
        this.quickOpenView.openSymbols();
    }

    /// Puts the tree, the search, the structure and the problems on the left side: without a folder it offers to open
    /// one; with a folder the bar on the left shows the tree or the search; the others need no folder. A click on the
    /// button of what the side shows hides the side.
    private void side() {
        final var tree = this.model.tree().view();
        this.searchView = SearchView.load(this.model.search());
        final var search = this.searchView.node();
        this.outlineView = OutlineView.load(this.model.outline());
        final var structure = this.outlineView.node();
        this.problemsView = ProblemsView.load(this.model.problems());
        final var problems = this.problemsView.node();
        this.side.getChildren().addAll(tree, search, structure, problems);
        final var noFolder = this.model.noFolderProperty();
        final var shown = this.model.sideProperty();
        final var folder = shown.map(which -> which == Side.FOLDER);
        this.treePlaceholder.visibleProperty().bind(Bindings.createBooleanBinding(
                () -> noFolder.getValue() && folder.getValue(), noFolder, folder));
        tree.visibleProperty().bind(Bindings.createBooleanBinding(
                () -> !noFolder.getValue() && folder.getValue(), noFolder, folder));
        search.visibleProperty().bind(shown.map(which -> which == Side.SEARCH));
        structure.visibleProperty().bind(shown.map(which -> which == Side.STRUCTURE));
        problems.visibleProperty().bind(shown.map(which -> which == Side.PROBLEMS));
        this.showSearch.disableProperty().bind(noFolder);
        this.folderTip.setText(Messages.format("side.tip", Messages.get("side.folder"),
                this.folderSide.getAccelerator().getDisplayText()));
        this.searchTip.setText(Messages.format("side.tip", Messages.get("side.search"),
                this.findInFiles.getAccelerator().getDisplayText()));
        this.structureTip.setText(Messages.format("side.tip", Messages.get("side.structure"),
                this.structureSide.getAccelerator().getDisplayText()));
        this.problemsTip.setText(Messages.format("side.tip", Messages.get("side.problems"),
                this.problemsSide.getAccelerator().getDisplayText()));
        this.sideDivider = this.split.getDividerPositions()[0];
        final var hidden = this.model.sideHiddenProperty();
        hidden.subscribe(this::hideSide);
        hidden.subscribe(shut -> this.sideBar.setSelected(!shut));
        hidden.subscribe(this::selectSide);
        shown.subscribe(this::selectSide);
        selectSide();
    }

    /// Takes the side out of the window or puts it back as wide as it was. Before the first layout the side has no
    /// width yet; then it comes back where the divider of the layout stands.
    private void hideSide(final boolean hidden) {
        final var items = this.split.getItems();
        if (hidden && items.contains(this.side)) {
            if (this.side.getWidth() > 0) {
                this.sideWidth = this.side.getWidth();
            }
            items.remove(this.side);
        } else if (!hidden && !items.contains(this.side)) {
            items.addFirst(this.side);
            final var width = this.split.getWidth();
            this.split.setDividerPositions(this.sideWidth > 0 && width > 0 ? this.sideWidth / width
                    : this.sideDivider);
        }
    }

    @FXML
    private void toggleSide() {
        this.model.sideHiddenProperty().set(!this.sideBar.isSelected());
    }

    @FXML
    private void showFolderSide() {
        this.model.showSide(Side.FOLDER);
    }

    @FXML
    private void showStructureSide() {
        this.model.showSide(Side.STRUCTURE);
        this.outlineView.focus();
    }

    @FXML
    private void showProblemsSide() {
        this.model.showSide(Side.PROBLEMS);
        this.problemsView.focus();
    }

    /// Marks the button of what the side shows; none while it is hidden.
    private void selectSide() {
        final var shown = !this.model.sideHiddenProperty().get();
        final var which = this.model.sideProperty().getValue();
        this.showFolder.setSelected(shown && which == Side.FOLDER);
        this.showSearch.setSelected(shown && which == Side.SEARCH);
        this.showStructure.setSelected(shown && which == Side.STRUCTURE);
        this.showProblems.setSelected(shown && which == Side.PROBLEMS);
    }

    @FXML
    private void showFolder() {
        this.model.side(Side.FOLDER);
        // the button changed itself on the click
        selectSide();
    }

    @FXML
    private void showSearch() {
        this.model.side(Side.SEARCH);
        selectSide();
    }

    @FXML
    private void showStructure() {
        this.model.side(Side.STRUCTURE);
        selectSide();
    }

    @FXML
    private void showProblems() {
        this.model.side(Side.PROBLEMS);
        selectSide();
    }

    @FXML
    private void findInFiles() {
        this.model.sideHiddenProperty().set(false);
        this.searchView.open();
    }

    @FXML
    private void nextResult() {
        this.model.search().next(true);
    }

    @FXML
    private void previousResult() {
        this.model.search().next(false);
    }

    /// Binds whether an item is disabled anew.
    private static void rebind(final MenuItem item, final ObservableValue<Boolean> disabled) {
        item.disableProperty().unbind();
        item.disableProperty().bind(disabled);
    }

    @FXML
    private void toggleComment() {
        this.model.withSelected(tab -> tab.editor().toggleComment());
    }

    /// Tells whether a node is the editor of the selected document or inside it.
    private boolean inSelectedEditor(final Object target) {
        final var tab = this.model.tabs().selectedProperty().get();
        if (tab == null || !(target instanceof final Node node)) {
            return false;
        }
        final var editor = tab.editor().area();
        for (Node current = node; current != null; current = current.getParent()) {
            if (current == editor) {
                return true;
            }
        }
        return false;
    }

    @FXML
    private void expandSelection() {
        this.model.withSelected(tab -> tab.editor().expandSelection());
    }

    @FXML
    private void shrinkSelection() {
        this.model.withSelected(tab -> tab.editor().shrinkSelection());
    }

    @FXML
    private void duplicateLines() {
        this.model.withSelected(tab -> tab.editor().duplicateLines());
    }

    @FXML
    private void moveLinesUp() {
        this.model.withSelected(tab -> tab.editor().moveLines(true));
    }

    @FXML
    private void moveLinesDown() {
        this.model.withSelected(tab -> tab.editor().moveLines(false));
    }

    @FXML
    private void deleteLines() {
        this.model.withSelected(tab -> tab.editor().deleteLines());
    }

    @FXML
    private void nextProblem() {
        this.model.withSelected(tab -> tab.editor().nextMark(false));
    }

    @FXML
    private void previousProblem() {
        this.model.withSelected(tab -> tab.editor().nextMark(true));
    }

    @FXML
    private void format() {
        this.model.formatSelected();
    }

    @FXML
    private void quickFix() {
        this.model.quickFix();
    }

    /// Shows the settings, with the settings of the editor first.
    @FXML
    private void settings() {
        showSettings(Optional.empty());
    }

    /// Shows the settings, with the options of the formatter of the language of the selected document first.
    @FXML
    private void formatOptions() {
        showSettings(this.model.selectedLanguage().map(Language::id));
    }

    private void showSettings(final Optional<String> page) {
        SettingsDialog.show(window(), this.model.themes(), this.model.tasks(), this.model.settingsValues(),
                this.model.formatLanguages(), page, this.model::applySettings);
    }

    /// Shows the plugins.
    @FXML
    private void showPlugins() {
        showPlugins(PluginsViewModel.Filter.ALL);
    }

    @FXML
    private void toggleLog() {
        this.model.log().shownProperty().set(this.logItem.isSelected());
    }

    /// Puts the log below the editors, as high as it was, and gives it the focus, or takes it out of the window; then
    /// the focus it had goes to the editor.
    private void showLog(final boolean shown) {
        this.logItem.setSelected(shown);
        final var items = this.editorSplit.getItems();
        final var log = this.logView.node();
        if (shown && !items.contains(log)) {
            items.add(log);
            final var height = this.editorSplit.getHeight();
            this.editorSplit.setDividerPositions(this.logHeight > 0 && height > 0 ? 1 - this.logHeight / height
                    : LOG_DIVIDER);
            this.logView.focus();
        } else if (!shown && items.contains(log)) {
            this.logHeight = log.getHeight();
            final var focused = log.isFocusWithin();
            items.remove(log);
            if (focused) {
                this.model.withSelected(tab -> tab.editor().area().requestFocus());
            }
        }
    }

    private void showPlugins(final PluginsViewModel.Filter filter) {
        this.pluginsDialog.accept(window(), this.model.plugins(filter, this::showPluginFolder));
    }

    /// Shows the plugin folder in the file manager.
    private void showPluginFolder() {
        this.model.showPluginFolder().exceptionallyAsync(error -> {
            final var folder = this.model.languages().pluginFolder().map(Path::getFileName).orElse(null);
            ErrorDialog.show(window(), this.model.themes(), Messages.format("error.show", folder),
                    Errors.details(error));
            return null;
        }, Platform::runLater);
    }

    @FXML
    private void about() {
        AboutDialog.show(window(), this.model.themes(), this.model.languages(), this::showPlugins);
    }

    private void onArea(final Consumer<CodeArea> action) {
        this.model.withSelected(tab -> action.accept(tab.editor().area()));
    }

    private Window window() {
        return this.root.getScene().getWindow();
    }

    private static String shortcut(final String shortcut) {
        return KeyCombination.keyCombination(shortcut).getDisplayText();
    }
}
