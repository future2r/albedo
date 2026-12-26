package name.ulbricht.albedo.tree;

import static name.ulbricht.albedo.FxTesting.await;
import static name.ulbricht.albedo.FxTesting.eventually;
import static name.ulbricht.albedo.FxTesting.onFx;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import javafx.scene.control.MenuItem;
import javafx.scene.control.SeparatorMenuItem;
import javafx.stage.WindowEvent;

import name.ulbricht.albedo.core.io.DocumentReader;
import name.ulbricht.albedo.core.language.LanguageRegistry;
import name.ulbricht.albedo.core.language.LanguageResolver;
import name.ulbricht.albedo.core.settings.SettingsStore;
import name.ulbricht.albedo.core.task.TaskService;
import name.ulbricht.albedo.core.testing.InMemoryPreferences;
import name.ulbricht.albedo.core.testing.TestLanguage;
import name.ulbricht.albedo.core.text.LineSeparator;
import name.ulbricht.albedo.core.workspace.DiskWatcher;
import name.ulbricht.albedo.core.workspace.FileOperations;
import name.ulbricht.albedo.dialog.FileDialogs;
import name.ulbricht.albedo.spi.Language;
import name.ulbricht.albedo.tabs.EditorTab;
import name.ulbricht.albedo.tabs.EditorTabs;
import name.ulbricht.albedo.theme.Theme;
import name.ulbricht.albedo.theme.ThemeManager;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

final class TreeActionsTest {

    private static final TestLanguage ALPHA = TestLanguage.of("alpha");
    private static final TestLanguage BETA = TestLanguage.of("beta");

    private final TaskService tasks = new TaskService();
    private final List<Path> trashed = new ArrayList<>();
    private DiskWatcher watcher;
    private EditorTabs tabs;
    private WorkspaceTree tree;
    private TreeActions actions;

    @TempDir
    private Path directory;

    @BeforeEach
    void createTree() throws Exception {
        // the tests pass changes on the disk themselves
        this.watcher = new DiskWatcher(_ -> { });
        final var reader = new DocumentReader(StandardCharsets.UTF_8, LineSeparator.LF);
        final var resolver = new LanguageResolver(new LanguageRegistry(List.of(ALPHA, BETA)));
        final var dialogs = new FileDialogs(new SettingsStore(InMemoryPreferences.root()).lastDirectories(),
                this.tasks);
        final var files = new FileManager() {

            @Override
            public boolean hasTrash(final Path path) {
                return true;
            }

            @Override
            public void moveToTrash(final Path path) throws IOException {
                TreeActionsTest.this.trashed.add(path);
                FileOperations.delete(path);
            }

            @Override
            public void show(final Path path) {
                throw new UnsupportedOperationException();
            }

            @Override
            public void open(final Path folder) {
                throw new UnsupportedOperationException();
            }
        };
        onFx(() -> {
            final var themes = new ThemeManager(Theme.LIGHT);
            this.tabs = new EditorTabs(this.tasks, reader, resolver, dialogs, themes, this.watcher);
            this.tree = new WorkspaceTree(this.tasks, this.watcher, file -> this.tabs.open(List.of(file)));
            this.actions = TreeActions.install(this.tree, this.tabs, this.tasks, themes, files);
            return null;
        });
        Files.createDirectories(this.directory.resolve("src").resolve("main"));
        Files.writeString(this.directory.resolve("src").resolve("main").resolve("App.alpha"), "app");
        Files.writeString(this.directory.resolve("notes.alpha"), "notes");
        await(onFx(() -> this.tree.open(this.directory)));
    }

    @AfterEach
    void stop() throws Exception {
        this.watcher.close();
        this.tasks.close();
    }

    @Test
    void newFilesAndFoldersAreShownAndSelectedAtOnce() throws Exception {
        final var folder = await(onFx(() -> this.actions.createDirectory(this.directory, "docs"))).orElseThrow();
        assertTrue(Files.isDirectory(folder));
        assertEquals(List.of("docs", "src", "notes.alpha"), onFx(this::names));
        assertEquals(Optional.of(folder), onFx(() -> this.tree.selected().map(entry -> entry.path())));

        final var file = await(onFx(() -> this.actions.createFile(folder, "new.beta"))).orElseThrow();
        assertEquals(0, Files.size(file));
        assertEquals(Optional.of(file), onFx(() -> this.tree.selected().map(entry -> entry.path())));
        eventually("the new file is open",
                () -> this.tabs.tabs().stream().anyMatch(tab -> tab.document().isFile(file)));
    }

    @Test
    void theMenuOffersOnlyWhatTheSelectionAllows() throws Exception {
        onFx(() -> {
            this.tree.view().getSelectionModel().clearSelection();
            return null;
        });
        assertEquals(List.of(false, false, true, true, false), onFx(this::disabledItems),
                "without a selection the opened folder is meant, which keeps its name");
        await(onFx(() -> this.tree.reveal(this.directory.resolve("notes.alpha"))));
        assertEquals(List.of(false, false, false, false, false), onFx(this::disabledItems));
        onFx(() -> {
            this.tree.close();
            return null;
        });
        assertEquals(List.of(true, true, true, true, true), onFx(this::disabledItems), "no folder is open");
    }

    // which items are disabled when the menu opens: new file, new folder, rename, delete and show
    private List<Boolean> disabledItems() {
        final var menu = this.tree.view().getContextMenu();
        menu.getOnShowing().handle(new WindowEvent(menu, WindowEvent.WINDOW_SHOWING));
        return menu.getItems().stream().filter(item -> !(item instanceof SeparatorMenuItem)).map(MenuItem::isDisable)
                .toList();
    }

    @Test
    void openDocumentsFollowARenamedFileOrFolder() throws Exception {
        final var notes = open(this.directory.resolve("notes.alpha"));
        final var app = open(this.directory.resolve("src").resolve("main").resolve("App.alpha"));
        onFx(() -> app.editor().area().appendText(" changed"));

        final var renamed = await(onFx(() -> this.actions.rename(this.directory.resolve("notes.alpha"), "notes.beta")))
                .orElseThrow();
        assertEquals(Optional.of(renamed), onFx(() -> notes.document().path()));
        assertEquals(Optional.<Language>of(BETA), onFx(() -> notes.document().language().language()),
                "the new name finds its language");
        assertEquals("notes.beta", onFx(() -> notes.name()));

        final var source = await(onFx(() -> this.actions.rename(this.directory.resolve("src"), "source")))
                .orElseThrow();
        assertEquals(Optional.of(source.resolve("main").resolve("App.alpha")), onFx(() -> app.document().path()));
        assertEquals("app changed", onFx(() -> app.editor().text()), "unsaved changes stay");
        assertEquals(List.of("source", "notes.beta"), onFx(this::names));

        final var cased = await(onFx(() -> this.actions.rename(renamed, "Notes.beta"))).orElseThrow();
        assertEquals(List.of("source", "Notes.beta"), onFx(this::names), "a name that changed only in case");
        assertEquals("Notes.beta", onFx(() -> String.valueOf(notes.document().path().orElseThrow().getFileName())));
        assertEquals(Optional.of(cased), onFx(() -> this.tree.selected().map(entry -> entry.path())));
    }

    @Test
    void deletingClosesTheDocumentsWithoutUnsavedChanges() throws Exception {
        final var notes = open(this.directory.resolve("notes.alpha"));
        final var app = open(this.directory.resolve("src").resolve("main").resolve("App.alpha"));
        onFx(() -> app.editor().area().appendText(" changed"));

        assertTrue(await(onFx(() -> this.actions.delete(this.directory.resolve("notes.alpha"), true))));
        assertTrue(await(onFx(() -> this.actions.delete(this.directory.resolve("src"), false))));
        assertEquals(List.of(this.directory.resolve("notes.alpha")), this.trashed, "only the first went to the trash");
        assertFalse(Files.exists(this.directory.resolve("src")));
        assertEquals(List.of(), onFx(this::names));
        assertEquals(List.of(app), onFx(() -> this.tabs.tabs()), "a document with unsaved changes stays open");
        assertFalse(onFx(() -> this.tabs.tabs().contains(notes)));
    }

    @Test
    void renamedAndDeletedPathsAreFollowed() throws Exception {
        final var changes = new ArrayList<String>();
        onFx(() -> {
            this.actions.follow(new PathChanges() {

                @Override
                public void moved(final Path from, final Path to) {
                    changes.add(from.getFileName() + " > " + to.getFileName());
                }

                @Override
                public void deleted(final Path path) {
                    changes.add("- " + path.getFileName());
                }
            });
            return null;
        });
        await(onFx(() -> this.actions.rename(this.directory.resolve("notes.alpha"), "notes.beta"))).orElseThrow();
        assertTrue(await(onFx(() -> this.actions.delete(this.directory.resolve("src"), true))));
        assertEquals(List.of("notes.alpha > notes.beta", "- src"), onFx(() -> List.copyOf(changes)));
    }

    private EditorTab open(final Path file) throws Exception {
        onFx(() -> this.tabs.open(List.of(file)));
        eventually("the file is open", () -> this.tabs.tabs().stream().anyMatch(tab -> tab.document().isFile(file)));
        return onFx(() -> this.tabs.tabs().stream()
                .filter(tab -> tab.document().isFile(file))
                .findFirst()
                .orElseThrow());
    }

    private List<String> names() {
        return this.tree.view().getRoot().getChildren().stream()
                .map(child -> String.valueOf(child.getValue().getFileName()))
                .toList();
    }
}
