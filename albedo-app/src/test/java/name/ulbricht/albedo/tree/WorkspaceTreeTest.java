package name.ulbricht.albedo.tree;

import static name.ulbricht.albedo.FxTesting.await;
import static name.ulbricht.albedo.FxTesting.eventually;
import static name.ulbricht.albedo.FxTesting.onFx;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import javafx.scene.control.TreeItem;

import name.ulbricht.albedo.core.task.TaskService;
import name.ulbricht.albedo.core.workspace.DiskWatcher;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

final class WorkspaceTreeTest {

    private final TaskService tasks = new TaskService();
    private final List<Path> opened = new ArrayList<>();
    private DiskWatcher watcher;
    private WorkspaceTree tree;

    @TempDir
    private Path directory;

    @BeforeEach
    void createTree() throws Exception {
        // the tests pass changes on the disk themselves
        this.watcher = new DiskWatcher(_ -> { });
        this.tree = onFx(() -> new WorkspaceTree(this.tasks, this.watcher, this.opened::add));
        Files.createDirectories(this.directory.resolve("src").resolve("main"));
        Files.writeString(this.directory.resolve("src").resolve("main").resolve("App.txt"), "");
        Files.createDirectory(this.directory.resolve("empty"));
        Files.writeString(this.directory.resolve("README.txt"), "");
    }

    @AfterEach
    void stop() throws Exception {
        this.watcher.close();
        this.tasks.close();
    }

    @Test
    void aFolderShowsFoldersFirstAndListsSubfoldersLater() throws Exception {
        await(onFx(() -> this.tree.open(this.directory)));
        assertEquals(List.of("empty", "src", "README.txt"), onFx(() -> names(this.tree.view().getRoot())));
        assertTrue(onFx(() -> child(this.tree.view().getRoot(), "src").getChildren().isEmpty()),
                "a folder is listed when it is expanded");
        assertFalse(onFx(() -> child(this.tree.view().getRoot(), "src").isLeaf()));
        assertTrue(this.watcher.isWatched(this.directory));
        assertFalse(this.watcher.isWatched(this.directory.resolve("src")));

        onFx(() -> {
            child(this.tree.view().getRoot(), "empty").setExpanded(true);
            return null;
        });
        eventually("an empty folder has no arrow", () -> child(this.tree.view().getRoot(), "empty").isLeaf());
    }

    @Test
    void onlyTheLatestRevealSelectsItsFile() throws Exception {
        await(onFx(() -> this.tree.open(this.directory)));
        final var deep = this.directory.resolve("src").resolve("main").resolve("App.txt");
        final var top = this.directory.resolve("README.txt");
        final var reveals = onFx(() -> List.of(this.tree.reveal(deep), this.tree.reveal(top)));
        assertFalse(await(reveals.get(0)), "the folders below load after the second call");
        assertTrue(await(reveals.get(1)));
        assertEquals(top.toAbsolutePath(),
                onFx(() -> this.tree.view().getSelectionModel().getSelectedItem().getValue()));
    }

    @Test
    void aFileOutsideOfTheFolderSelectsNothing() throws Exception {
        await(onFx(() -> this.tree.open(this.directory)));
        assertTrue(await(onFx(() -> this.tree.reveal(this.directory.resolve("README.txt")))));
        assertFalse(await(onFx(() -> this.tree.reveal(this.directory.resolveSibling("elsewhere.txt")))));
        assertNull(onFx(() -> this.tree.view().getSelectionModel().getSelectedItem()), "the file before is unselected");

        final var deep = this.directory.resolve("src").resolve("main").resolve("App.txt");
        final var pending = onFx(() -> {
            final var reveal = this.tree.reveal(deep);
            this.tree.unselect();
            return reveal;
        });
        assertFalse(await(pending), "unselecting stops a reveal under way");
        assertNull(onFx(() -> this.tree.view().getSelectionModel().getSelectedItem()));
    }

    @Test
    void aFileNewerThanTheTreeIsRevealed() throws Exception {
        await(onFx(() -> this.tree.open(this.directory)));
        assertTrue(await(onFx(() -> this.tree.reveal(this.directory.resolve("README.txt")))));
        final var added = Files.writeString(this.directory.resolve("added.txt"), "");
        assertTrue(await(onFx(() -> this.tree.reveal(added))));
        assertEquals(added.toAbsolutePath(),
                onFx(() -> this.tree.view().getSelectionModel().getSelectedItem().getValue()));
        assertFalse(await(onFx(() -> this.tree.reveal(this.directory.resolve("missing.txt")))));
        assertNull(onFx(() -> this.tree.view().getSelectionModel().getSelectedItem()), "the file before is unselected");
    }

    @Test
    void theSelectedFileStaysSelectedWhenOthersComeAndGo() throws Exception {
        final var folder = Files.createDirectory(this.directory.resolve("conf"));
        Files.writeString(folder.resolve("a.txt"), "");
        Files.writeString(folder.resolve("b.txt"), "");
        Files.writeString(this.directory.resolve("z.txt"), "");
        await(onFx(() -> this.tree.open(this.directory)));
        await(onFx(() -> this.tree.reveal(folder.resolve("a.txt"))));
        final var file = this.directory.resolve("README.txt");
        assertTrue(await(onFx(() -> this.tree.reveal(file))));

        Files.writeString(folder.resolve("c.txt"), "");
        Files.writeString(folder.resolve("d.txt"), "");
        listAgain(folder);
        eventually("the new files are shown", () -> names(child(this.tree.view().getRoot(), "conf"))
                .equals(List.of("a.txt", "b.txt", "c.txt", "d.txt")));
        assertEquals(file.toAbsolutePath(), onFx(this::selected));

        Files.delete(folder.resolve("a.txt"));
        Files.delete(folder.resolve("c.txt"));
        Files.writeString(folder.resolve("ab.txt"), "");
        listAgain(folder);
        eventually("the files that are left are shown", () -> names(child(this.tree.view().getRoot(), "conf"))
                .equals(List.of("ab.txt", "b.txt", "d.txt")));
        assertEquals(file.toAbsolutePath(), onFx(this::selected));
    }

    private void listAgain(final Path folder) throws Exception {
        onFx(() -> {
            this.tree.changedOnDisk(Set.of(folder.toAbsolutePath()));
            return null;
        });
    }

    private Path selected() {
        return this.tree.view().getSelectionModel().getSelectedItem().getValue();
    }

    @Test
    void revealExpandsTheFoldersDownToAFile() throws Exception {
        await(onFx(() -> this.tree.open(this.directory)));
        final var file = this.directory.resolve("src").resolve("main").resolve("App.txt");
        assertTrue(await(onFx(() -> this.tree.reveal(file))));
        assertEquals(file.toAbsolutePath(),
                onFx(() -> this.tree.view().getSelectionModel().getSelectedItem().getValue()));
        assertTrue(onFx(() -> child(this.tree.view().getRoot(), "src").isExpanded()));
        assertFalse(await(onFx(() -> this.tree.reveal(this.directory.resolveSibling("elsewhere.txt")))));
    }

    @Test
    void changesOnTheDiskAreShown() throws Exception {
        await(onFx(() -> this.tree.open(this.directory)));
        Files.writeString(this.directory.resolve("added.txt"), "");
        Files.delete(this.directory.resolve("README.txt"));
        onFx(() -> {
            this.tree.changedOnDisk(Set.of(this.directory.toAbsolutePath()));
            return null;
        });
        eventually("the new content", () -> names(this.tree.view().getRoot())
                .equals(List.of("empty", "src", "added.txt")));
    }

    @Test
    void closingTheFolderStopsWatching() throws Exception {
        await(onFx(() -> this.tree.open(this.directory)));
        onFx(() -> {
            this.tree.close();
            return null;
        });
        assertNull(onFx(() -> this.tree.workspaceProperty().get()));
        eventually("no longer watched", () -> !this.watcher.isWatched(this.directory));
    }

    @Test
    void aCollapsedFolderIsNotWatchedAndListedAgainWhenExpanded() throws Exception {
        await(onFx(() -> this.tree.open(this.directory)));
        final var src = this.directory.resolve("src");
        expand("src", true);
        eventually("expanded and watched", () -> this.watcher.isWatched(src));
        expand("src", false);
        eventually("collapsed and no longer watched", () -> !this.watcher.isWatched(src));
        Files.writeString(src.resolve("later.txt"), "");
        expand("src", true);
        eventually("listed again", () -> names(child(this.tree.view().getRoot(), "src"))
                .equals(List.of("main", "later.txt")));
        assertTrue(this.watcher.isWatched(src));
    }

    @Test
    void aFolderCollapsedAndExpandedWhileItIsListedIsWatched() throws Exception {
        await(onFx(() -> this.tree.open(this.directory)));
        onFx(() -> {
            final var src = child(this.tree.view().getRoot(), "src");
            src.setExpanded(true);
            src.setExpanded(false);
            src.setExpanded(true);
            return null;
        });
        eventually("listed", () -> names(child(this.tree.view().getRoot(), "src")).equals(List.of("main")));
        eventually("watched", () -> this.watcher.isWatched(this.directory.resolve("src")));
    }

    @Test
    void aFolderCreatedAgainIsWatchedAgain() throws Exception {
        await(onFx(() -> this.tree.open(this.directory)));
        final var empty = this.directory.resolve("empty");
        expand("empty", true);
        eventually("watched", () -> this.watcher.isWatched(empty));
        Files.delete(empty);
        eventually("the watcher drops the deleted folder", () -> !this.watcher.isWatched(empty));
        Files.createDirectory(empty);
        Files.writeString(empty.resolve("new.txt"), "");
        onFx(() -> {
            this.tree.changedOnDisk(Set.of(this.directory.toAbsolutePath()));
            return null;
        });
        eventually("listed and watched again", () -> this.watcher.isWatched(empty)
                && names(child(this.tree.view().getRoot(), "empty")).equals(List.of("new.txt")));
    }

    private void expand(final String name, final boolean expanded) throws Exception {
        onFx(() -> {
            child(this.tree.view().getRoot(), name).setExpanded(expanded);
            return null;
        });
    }

    private static List<String> names(final TreeItem<Path> item) {
        return item.getChildren().stream().map(child -> String.valueOf(child.getValue().getFileName())).toList();
    }

    private static TreeItem<Path> child(final TreeItem<Path> item, final String name) {
        return item.getChildren().stream()
                .filter(child -> child.getValue().getFileName().toString().equals(name))
                .findFirst()
                .orElseThrow();
    }
}
