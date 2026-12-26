package name.ulbricht.albedo.status;

import javafx.scene.Parent;

import name.ulbricht.albedo.Views;
import name.ulbricht.albedo.core.task.TaskService;
import name.ulbricht.albedo.tabs.EditorTabs;

/// The status bar below the editors: on the left the running tasks and a notice, on the right fields that describe
/// the selected document. The layout is `StatusBarView.fxml`, the state the [StatusBarViewModel].
public final class StatusBarView {

    private final StatusBarViewModel model;
    private final Parent root;

    private StatusBarView(final StatusBarViewModel model) {
        this.model = model;
        this.root = Views.load(StatusBarView.class, new StatusBarController(model));
    }

    /// Loads the status bar.
    ///
    /// @param tabs the open documents
    /// @param tasks the work that runs in the background
    /// @return the status bar
    public static StatusBarView load(final EditorTabs tabs, final TaskService tasks) {
        return new StatusBarView(new StatusBarViewModel(tabs, tasks));
    }

    /// Returns the root of the view.
    ///
    /// @return the status bar
    public Parent root() {
        return this.root;
    }

    /// Shows a notice on the left, after the running tasks; a click on it runs an action.
    ///
    /// @param text the notice
    /// @param action what a click does
    public void notice(final String text, final Runnable action) {
        this.model.notice(text, action);
    }

    /// Names what the menu of the problems does to show those of every open document.
    ///
    /// @param action shows the problems
    public void onShowProblems(final Runnable action) {
        this.model.onShowProblems(action);
    }
}
