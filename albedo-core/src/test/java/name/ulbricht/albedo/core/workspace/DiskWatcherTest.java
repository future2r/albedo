package name.ulbricht.albedo.core.workspace;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

final class DiskWatcherTest {

    private static final long TIMEOUT = 10;

    private final LinkedBlockingQueue<Set<Path>> changes = new LinkedBlockingQueue<>();
    private DiskWatcher watcher;

    @TempDir
    private Path directory;

    @BeforeEach
    void start() throws Exception {
        this.watcher = new DiskWatcher(this.changes::add);
    }

    @AfterEach
    void stop() throws Exception {
        this.watcher.close();
    }

    @Test
    void aNewFileReportsItsFolder() throws Exception {
        this.watcher.watch(this.directory);
        Files.writeString(this.directory.resolve("a.txt"), "a");
        assertEquals(Set.of(this.directory.toAbsolutePath()), this.changes.poll(TIMEOUT, TimeUnit.SECONDS));
    }

    @Test
    void changesThatGoOnAndOnAreReportedMeanwhile() throws Exception {
        this.watcher.watch(this.directory);
        final var log = this.directory.resolve("app.log");
        final var end = System.nanoTime() + TimeUnit.SECONDS.toNanos(TIMEOUT);
        Set<Path> reported = null;
        while (reported == null && System.nanoTime() < end) {
            Files.writeString(log, "line\n", StandardOpenOption.CREATE, StandardOpenOption.APPEND);
            reported = this.changes.poll(10, TimeUnit.MILLISECONDS);
        }
        assertEquals(Set.of(this.directory.toAbsolutePath()), reported);
    }

    @Test
    void aFailingListenerDoesNotStopTheWatcher() throws Exception {
        final var failed = new CountDownLatch(1);
        try (var failing = new DiskWatcher(changed -> {
            if (failed.getCount() > 0) {
                failed.countDown();
                throw new IllegalStateException("broken listener (expected by the test)");
            }
            this.changes.add(changed);
        })) {
            failing.watch(this.directory);
            Files.writeString(this.directory.resolve("a.txt"), "a");
            assertTrue(failed.await(TIMEOUT, TimeUnit.SECONDS));
            // the first report failed; a later change still arrives
            Files.writeString(this.directory.resolve("b.txt"), "b");
            assertEquals(Set.of(this.directory.toAbsolutePath()), this.changes.poll(TIMEOUT, TimeUnit.SECONDS));
        }
    }

    @Test
    void aFolderIsWatchedUntilEveryReasonIsGone() throws Exception {
        this.watcher.watch(this.directory);
        this.watcher.watch(this.directory);
        this.watcher.unwatch(this.directory);
        assertTrue(this.watcher.isWatched(this.directory));
        this.watcher.unwatch(this.directory);
        assertFalse(this.watcher.isWatched(this.directory));
    }

    @Test
    void theReasonsCountOnWhenTheFolderIsDeletedAndCreatedAgain() throws Exception {
        final var folder = Files.createDirectory(this.directory.resolve("folder"));
        this.watcher.watch(folder);
        this.watcher.watch(folder);
        Files.delete(folder);
        for (var i = 0; i < 200 && this.watcher.isWatched(folder); i++) {
            Thread.sleep(50);
        }
        assertFalse(this.watcher.isWatched(folder), "gone");
        Files.createDirectory(folder);
        // one of the two watches it again, then the other one lets it go
        this.watcher.unwatch(folder);
        this.watcher.watch(folder);
        assertTrue(this.watcher.isWatched(folder));
        this.watcher.unwatch(folder);
        assertTrue(this.watcher.isWatched(folder));
        this.watcher.unwatch(folder);
        assertFalse(this.watcher.isWatched(folder));
    }

    @Test
    void aReleasedFolderCanBeRenamedAndIsWatchedAgainOnlyWhereItStillIs() throws Exception {
        final var folder = Files.createDirectories(this.directory.resolve("folder").resolve("inner"));
        this.watcher.watch(folder);
        this.watcher.watch(folder);
        assertThrows(IOException.class, () -> this.watcher.released(this.directory.resolve("folder"), () -> {
            throw new IOException("failed");
        }));
        assertTrue(this.watcher.isWatched(folder), "a folder that is still there is watched again");
        final var renamed = this.watcher.released(this.directory.resolve("folder"),
                () -> Files.move(this.directory.resolve("folder"), this.directory.resolve("renamed")));
        assertFalse(this.watcher.isWatched(folder));
        assertEquals(this.directory.resolve("renamed"), renamed);
        this.watcher.unwatch(folder);
    }

    @Test
    void aFolderWatchedUnderTwoNamesReportsBothUntilEachIsUnwatched() throws Exception {
        final var folder = Files.createDirectory(this.directory.resolve("folder")).toAbsolutePath();
        final var link = this.directory.resolve("link").toAbsolutePath();
        linkFolder(link, folder);
        try {
            this.watcher.watch(folder);
            this.watcher.watch(link);
            Files.writeString(folder.resolve("a.txt"), "a");
            assertTrue(reported(Set.of(folder, link)), "both names");
            this.watcher.unwatch(folder);
            Files.writeString(folder.resolve("b.txt"), "b");
            assertTrue(reported(Set.of(link)), "the name that is still watched");
        } finally {
            Files.delete(link);
        }
    }

    @Test
    void aReleasedFolderIsWatchedAgainUnderItsOtherNameToo() throws Exception {
        final var folder = Files.createDirectory(this.directory.resolve("folder")).toAbsolutePath();
        final var link = this.directory.resolve("link").toAbsolutePath();
        linkFolder(link, folder);
        try {
            this.watcher.watch(folder);
            this.watcher.watch(link);
            this.watcher.released(folder, () -> null);
            Files.writeString(folder.resolve("a.txt"), "a");
            assertTrue(reported(Set.of(folder, link)));
        } finally {
            Files.delete(link);
        }
    }

    // waits for a report of exactly these folders; changes made before may be reported first
    private boolean reported(final Set<Path> folders) throws InterruptedException {
        for (var changed = this.changes.poll(TIMEOUT, TimeUnit.SECONDS); changed != null;
                changed = this.changes.poll(TIMEOUT, TimeUnit.SECONDS)) {
            if (changed.equals(folders)) {
                return true;
            }
        }
        return false;
    }

    private static void linkFolder(final Path link, final Path folder) throws Exception {
        try {
            Files.createSymbolicLink(link, folder);
        } catch (final IOException | UnsupportedOperationException e) {
            // without the right to create symbolic links, Windows still creates junctions
            Assumptions.assumeTrue(System.getProperty("os.name").startsWith("Windows"), e::toString);
            assertEquals(0, new ProcessBuilder("cmd", "/c", "mklink", "/J", link.toString(), folder.toString())
                    .redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start().waitFor());
        }
    }

    @Test
    void askingForAFolderDoesNotWaitForAnOperation() throws Exception {
        final var other = Files.createDirectory(this.directory.resolve("other"));
        this.watcher.watch(this.directory);
        final var watched = this.watcher.released(this.directory, () -> CompletableFuture.supplyAsync(
                () -> List.of(this.watcher.isWatched(this.directory), this.watcher.isWatched(other)))
                .get(TIMEOUT, TimeUnit.SECONDS));
        assertEquals(List.of(true, false), watched, "a released folder is not lost");
    }

    @Test
    void aMissingFolderIsIgnored() {
        this.watcher.watch(this.directory.resolve("missing"));
        assertFalse(this.watcher.isWatched(this.directory.resolve("missing")));
    }
}
