package name.ulbricht.albedo.core.workspace;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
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
    void aFolderIsWatchedUntilEveryReasonIsGone() throws Exception {
        this.watcher.watch(this.directory);
        this.watcher.watch(this.directory);
        this.watcher.unwatch(this.directory);
        assertTrue(this.watcher.isWatched(this.directory));
        this.watcher.unwatch(this.directory);
        assertFalse(this.watcher.isWatched(this.directory));
    }

    @Test
    void aMissingFolderIsIgnored() {
        this.watcher.watch(this.directory.resolve("missing"));
        assertFalse(this.watcher.isWatched(this.directory.resolve("missing")));
    }
}
