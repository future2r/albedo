package name.ulbricht.albedo.log;

import javafx.scene.layout.Region;

import name.ulbricht.albedo.core.log.Log;

/// Access for tests to the view of the log.
public final class LogTesting {

    private LogTesting() {
    }

    /// Loads the view with the newest entry selected.
    ///
    /// @param log the log to show
    /// @return the node of the view
    public static Region view(final Log log) {
        final var view = LogView.load(new LogViewModel(log));
        view.focus();
        return view.node();
    }
}
