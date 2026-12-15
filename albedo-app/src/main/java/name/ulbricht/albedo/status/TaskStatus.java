package name.ulbricht.albedo.status;

import java.util.List;

import javafx.animation.Animation;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.application.Platform;
import javafx.beans.property.ReadOnlyBooleanProperty;
import javafx.beans.property.ReadOnlyBooleanWrapper;
import javafx.beans.property.ReadOnlyDoubleProperty;
import javafx.beans.property.ReadOnlyDoubleWrapper;
import javafx.beans.property.ReadOnlyStringProperty;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.scene.control.ProgressBar;
import javafx.util.Duration;

import name.ulbricht.albedo.Messages;
import name.ulbricht.albedo.core.task.Task;
import name.ulbricht.albedo.core.task.TaskService;

/// The running tasks as the status bar shows them: the title and the progress of the first one, and how many more
/// run; its menu cancels a task. Part of the [StatusBarViewModel].
///
/// A task appears only after it has run for a moment, so quick work does not flicker in the status bar. While
/// tasks run, the progress is asked from the service ten times a second.
final class TaskStatus {

    /// How long a task runs before it is shown.
    static final long SHOW_AFTER_MILLIS = 300;

    private static final Duration REFRESH = Duration.millis(100);

    private final TaskService tasks;
    private final ReadOnlyBooleanWrapper shown = new ReadOnlyBooleanWrapper(this, "shown");
    private final ReadOnlyStringWrapper text = new ReadOnlyStringWrapper(this, "text", "");
    private final ReadOnlyDoubleWrapper progress = new ReadOnlyDoubleWrapper(this, "progress");
    private final Timeline refresh = new Timeline(new KeyFrame(REFRESH, _ -> refresh()));

    TaskStatus(final TaskService tasks) {
        this.tasks = tasks;
        this.refresh.setCycleCount(Animation.INDEFINITE);
        tasks.addListener(() -> Platform.runLater(this::changed));
        refresh();
    }

    /// Whether a task is shown.
    ///
    /// @return the property
    ReadOnlyBooleanProperty shownProperty() {
        return this.shown.getReadOnlyProperty();
    }

    /// The title of the first task and how many more run.
    ///
    /// @return the property
    ReadOnlyStringProperty textProperty() {
        return this.text.getReadOnlyProperty();
    }

    /// The progress of the first task, [ProgressBar#INDETERMINATE_PROGRESS] while it is unknown.
    ///
    /// @return the property
    ReadOnlyDoubleProperty progressProperty() {
        return this.progress.getReadOnlyProperty();
    }

    /// Returns the tasks to show: those that have run for a moment.
    ///
    /// @param tasks the task service
    /// @return the tasks in the order they started
    static List<Task<?>> shown(final TaskService tasks) {
        return tasks.running().stream().filter(task -> task.runningMillis() >= SHOW_AFTER_MILLIS).toList();
    }

    /// Returns the text of the field: the title of the first task and how many more run.
    ///
    /// @param shown the tasks to show, at least one
    /// @return the text
    static String text(final List<Task<?>> shown) {
        final var title = shown.getFirst().title();
        return shown.size() == 1 ? title : title + " " + Messages.format("task.more", String.valueOf(shown.size() - 1));
    }

    /// Returns the menu: one item per shown task that cancels it.
    ///
    /// @return the entries
    List<MenuEntry> entries() {
        return shown(this.tasks).stream()
                .map(task -> MenuEntry.plain(Messages.format("task.cancel", task.title()), task::cancel).verbatim())
                .toList();
    }

    private void changed() {
        if (this.tasks.running().isEmpty()) {
            this.refresh.stop();
        } else {
            this.refresh.play();
        }
        refresh();
    }

    private void refresh() {
        final var running = shown(this.tasks);
        this.shown.set(!running.isEmpty());
        if (!running.isEmpty()) {
            final var first = running.getFirst().progress();
            this.progress.set(first < 0 ? ProgressBar.INDETERMINATE_PROGRESS : first);
            this.text.set(text(running));
        }
    }
}
