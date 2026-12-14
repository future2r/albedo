package name.ulbricht.albedo.ui;

import java.nio.file.Files;
import java.nio.file.Path;

import name.ulbricht.albedo.core.settings.SettingsStore;
import name.ulbricht.albedo.core.task.TaskService;
import name.ulbricht.albedo.tree.PathChanges;

/// The files and the folders that were used last; both follow what is renamed and deleted in the tree.
final class RecentViewModel implements PathChanges {

    private final RecentList files;
    private final RecentList folders;

    /// Creates the lists from what the settings keep.
    ///
    /// @param settings the settings to read and write
    /// @param tasks checks in the background whether the entries still exist
    RecentViewModel(final SettingsStore settings, final TaskService tasks) {
        this.files = new RecentList(settings.recentFiles(), Files::isRegularFile, tasks);
        this.folders = new RecentList(settings.recentFolders(), Files::isDirectory, tasks);
    }

    /// Returns the files that were opened or saved last.
    ///
    /// @return the list
    RecentList files() {
        return this.files;
    }

    /// Returns the folders that were opened last.
    ///
    /// @return the list
    RecentList folders() {
        return this.folders;
    }

    @Override
    public void moved(final Path from, final Path to) {
        this.files.moved(from, to);
        this.folders.moved(from, to);
    }

    @Override
    public void deleted(final Path path) {
        this.files.deleted(path);
        this.folders.deleted(path);
    }
}
