package name.ulbricht.albedo.tabs;

import java.nio.file.Path;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

import name.ulbricht.albedo.core.task.TaskService;
import name.ulbricht.albedo.core.workspace.DiskWatcher;

/// Watches the folders of the open files. Starting and stopping happen in the background, in the order of the calls.
final class FolderWatch {

    private final TaskService tasks;
    private final DiskWatcher watcher;
    private CompletableFuture<Void> last = CompletableFuture.completedFuture(null);

    /// Creates the watch.
    ///
    /// @param tasks runs the starting and stopping
    /// @param watcher watches the folders
    FolderWatch(final TaskService tasks, final DiskWatcher watcher) {
        this.tasks = tasks;
        this.watcher = watcher;
    }

    /// Starts watching the folder of a document.
    ///
    /// @param file the file of the document, if it has one
    void start(final Optional<Path> file) {
        file.map(Path::getParent).ifPresent(folder -> next(() -> this.watcher.watch(folder)));
    }

    /// Stops watching the folder of a document.
    ///
    /// @param file the file of the document, if it has one
    void stop(final Optional<Path> file) {
        file.map(Path::getParent).ifPresent(folder -> next(() -> this.watcher.unwatch(folder)));
    }

    private void next(final Runnable step) {
        // a call that failed must not stop the later ones
        this.last = this.last.exceptionally(_ -> null).thenCompose(_ -> this.tasks.submit(() -> {
            step.run();
            return null;
        }));
    }
}
