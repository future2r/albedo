package name.ulbricht.albedo.log;

import javafx.scene.control.DialogPane;

import name.ulbricht.albedo.core.log.Log;

/// Access for tests to the window of the log.
public final class LogTesting {

    private LogTesting() {
    }

    /// Loads the pane of the window without showing it.
    ///
    /// @param log the log to show
    /// @return the dialog pane
    public static DialogPane pane(final Log log) {
        return LogDialog.pane(new LogViewModel(log), _ -> { });
    }
}
