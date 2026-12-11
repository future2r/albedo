package name.ulbricht.albedo.status;

import java.util.List;

import javafx.animation.Animation;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.application.Platform;
import javafx.scene.control.MenuItem;
import javafx.scene.control.ProgressBar;
import javafx.util.Duration;

import name.ulbricht.albedo.Messages;
import name.ulbricht.albedo.core.task.Task;
import name.ulbricht.albedo.core.task.TaskService;

/// The field of the status bar that shows the running tasks: the title and the progress of the first one, and how
/// many more run. A click opens a menu that cancels a task.
///
/// A task appears only after it has run for a moment, so quick work does not flicker in the status bar. While
/// tasks run, the field asks the service for their progress ten times a second.
final class TaskField extends MenuField {

    /// How long a task runs before it is shown.
    static final long SHOW_AFTER_MILLIS = 300;

    private static final Duration REFRESH = Duration.millis(100);

    private final TaskService tasks;
    private final ProgressBar bar = new ProgressBar();
    private final Timeline refresh = new Timeline(new KeyFrame(REFRESH, _ -> refresh()));

    TaskField(final TaskService tasks) {
        super(() -> items(tasks));
        this.tasks = tasks;
        getStyleClass().add("task-field");
        this.bar.getStyleClass().add("task-progress");
        setGraphic(this.bar);
        this.refresh.setCycleCount(Animation.INDEFINITE);
        tasks.addListener(() -> Platform.runLater(this::changed));
        refresh();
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

    private void changed() {
        if (this.tasks.running().isEmpty()) {
            this.refresh.stop();
        } else {
            this.refresh.play();
        }
        refresh();
    }

    private void refresh() {
        final var shown = shown(this.tasks);
        setVisible(!shown.isEmpty());
        setManaged(!shown.isEmpty());
        if (!shown.isEmpty()) {
            final var progress = shown.getFirst().progress();
            this.bar.setProgress(progress < 0 ? ProgressBar.INDETERMINATE_PROGRESS : progress);
            setText(text(shown));
        }
    }

    /// Returns the menu of the field: one item per shown task that cancels it.
    ///
    /// @param tasks the task service
    /// @return the items
    static List<MenuItem> items(final TaskService tasks) {
        return shown(tasks).stream().map(task -> {
            final var item = new MenuItem(Messages.format("task.cancel", task.title()));
            item.setOnAction(_ -> task.cancel());
            return item;
        }).toList();
    }
}
