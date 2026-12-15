package name.ulbricht.albedo.core.workspace;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterEach;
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
