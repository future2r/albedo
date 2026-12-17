package name.ulbricht.albedo.ui;

import static name.ulbricht.albedo.FxTesting.await;
import static name.ulbricht.albedo.FxTesting.onFx;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Predicate;

import name.ulbricht.albedo.core.settings.SettingsStore;
import name.ulbricht.albedo.core.task.TaskService;
import name.ulbricht.albedo.core.testing.InMemoryPreferences;
import name.ulbricht.albedo.ui.RecentList.Entry;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

final class RecentListTest {

    // how many seconds a test waits for a check at most
    private static final long TIMEOUT = 30;

    private final TaskService tasks = new TaskService();
    private final InMemoryPreferences node = InMemoryPreferences.root();

    @TempDir
    private Path directory;

    @AfterEach
    void stop() {
        this.tasks.close();
    }

    @Test
    void entriesThatAreGoneAreMarkedInTheBackground() throws Exception {
        final var kept = Files.writeString(this.directory.resolve("kept.txt"), "kept");
        final var gone = Files.writeString(this.directory.resolve("gone.txt"), "gone");
        final var list = onFx(() -> files());
        onFx(() -> {
            list.add(gone);
            list.add(kept);
            return null;
        });
        Files.delete(gone);
        // the check reads the disk, which the JavaFX thread must not
        await(onFx(list::check));
        assertEquals(List.of(new Entry(kept, false), new Entry(gone, true)), onFx(() -> List.copyOf(list.entries())));

        final var added = this.directory.resolve("added.txt");
        onFx(() -> {
            list.add(added);
            return null;
        });
        assertEquals(List.of(new Entry(added, false), new Entry(kept, false), new Entry(gone, true)),
                onFx(() -> List.copyOf(list.entries())), "a change keeps the marks");

        Files.writeString(gone, "back");
        await(onFx(list::check));
        assertEquals(new Entry(gone, false), onFx(() -> list.entries().getLast()), "a file that is back");
    }

    @Test
    void anEntryUsedAgainIsNoLongerMarked() throws Exception {
        final var file = this.directory.resolve("notes.txt");
        final var other = this.directory.resolve("other.txt");
        final var list = onFx(() -> files());
        onFx(() -> {
            list.add(file);
            list.add(other);
            list.missing(this.directory.resolve("sub").resolve("..").resolve("notes.txt"));
            return null;
        });
        assertEquals(List.of(new Entry(other, false), new Entry(file, true)), onFx(() -> List.copyOf(list.entries())));
        onFx(() -> {
            list.add(file);
            return null;
        });
        assertEquals(List.of(new Entry(file, false), new Entry(other, false)), onFx(() -> List.copyOf(list.entries())),
                "the file was found again, so it is used");
    }

    @Test
    void aListThatChangedDuringTheCheckIsCheckedAgain() throws Exception {
        final var kept = Files.writeString(this.directory.resolve("kept.txt"), "kept");
        final var gone = this.directory.resolve("gone.txt");
        final var list = onFx(() -> files());
        onFx(() -> {
            list.add(kept);
            return null;
        });
        // the entry is added before the result of the check reaches the JavaFX thread
        await(onFx(() -> {
            final var check = list.check();
            list.add(gone);
            return check;
        }));
        assertEquals(List.of(new Entry(gone, true), new Entry(kept, false)), onFx(() -> List.copyOf(list.entries())));
    }

    @Test
    void aMarkChangedDuringTheCheckIsNotOverwrittenByItsResult() throws Exception {
        final var file = this.directory.resolve("notes.txt");
        final var release = new CountDownLatch(1);
        final var calls = new AtomicInteger();
        // the first check finds the file gone, but only after it was used meanwhile; later checks find it
        final Predicate<Path> exists = _ -> {
            if (calls.getAndIncrement() > 0) {
                return true;
            }
            try {
                return !release.await(TIMEOUT, TimeUnit.SECONDS);
            } catch (final InterruptedException e) {
                Thread.currentThread().interrupt();
                return false;
            }
        };
        final var list = onFx(() -> new RecentList(new SettingsStore(this.node).recentFiles(), exists, this.tasks));
        final var check = onFx(() -> {
            list.add(file);
            final var started = list.check();
            // the mark changes, and changes back, while the paths stay the same
            list.missing(file);
            list.add(file);
            return started;
        });
        release.countDown();
        await(check);
        assertEquals(List.of(new Entry(file, false)), onFx(() -> List.copyOf(list.entries())));
    }

    @Test
    void changesAreKeptInTheSettings() throws Exception {
        final var a = this.directory.resolve("a.txt");
        final var b = this.directory.resolve("b.txt");
        final var list = onFx(() -> files());
        onFx(() -> {
            list.add(a);
            list.add(b);
            list.remove(new Entry(a, true));
            return null;
        });
        assertEquals(List.of(new Entry(b, false)), onFx(() -> List.copyOf(files().entries())));
        onFx(() -> {
            list.clear();
            return null;
        });
        assertEquals(List.of(), onFx(() -> List.copyOf(files().entries())));
    }

    @Test
    void aNameThatChangedOnlyInCaseIsShown() throws Exception {
        final var list = onFx(() -> files());
        onFx(() -> {
            list.add(this.directory.resolve("readme.txt"));
            list.moved(this.directory.resolve("readme.txt"), this.directory.resolve("README.txt"));
            return null;
        });
        assertEquals(List.of("README.txt"), onFx(() -> list.entries().stream()
                .map(entry -> entry.path().getFileName().toString()).toList()));
    }

    @Test
    void theEntriesCannotBeChangedFromOutside() throws Exception {
        final var list = onFx(() -> files());
        assertThrows(UnsupportedOperationException.class,
                () -> list.entries().add(new Entry(this.directory, false)));
    }

    @Test
    void theViewModelFollowsRenamedAndDeletedPaths() throws Exception {
        final var folder = this.directory.resolve("folder");
        final var file = folder.resolve("a.txt");
        final var recent = onFx(() -> new RecentViewModel(new SettingsStore(this.node), this.tasks));
        onFx(() -> {
            recent.files().add(file);
            recent.folders().add(folder);
            recent.moved(folder, this.directory.resolve("renamed"));
            return null;
        });
        assertEquals(List.of(new Entry(this.directory.resolve("renamed").resolve("a.txt"), false)),
                onFx(() -> List.copyOf(recent.files().entries())));
        assertEquals(List.of(new Entry(this.directory.resolve("renamed"), false)),
                onFx(() -> List.copyOf(recent.folders().entries())));
        onFx(() -> {
            recent.deleted(this.directory.resolve("renamed"));
            return null;
        });
        assertEquals(List.of(), onFx(() -> List.copyOf(recent.files().entries())));
        assertEquals(List.of(), onFx(() -> List.copyOf(recent.folders().entries())));
    }

    private RecentList files() {
        return new RecentList(new SettingsStore(this.node).recentFiles(), Files::isRegularFile, this.tasks);
    }
}
