package name.ulbricht.albedo.log;

import java.util.function.Consumer;

import javafx.application.Platform;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import javafx.scene.layout.Region;

import name.ulbricht.albedo.Views;

/// The log of the application, shown below the editors. The layout is `LogView.fxml`, the state the [LogViewModel].
public final class LogView {

    private final LogController controller;
    private final Region root;

    private LogView(final LogViewModel model, final Consumer<String> clipboard) {
        this.controller = new LogController(model, clipboard);
        this.root = Views.load(LogView.class, this.controller);
    }

    /// Loads the view of the log.
    ///
    /// @param model the view model
    /// @return the view
    public static LogView load(final LogViewModel model) {
        return load(model, text -> {
            final var content = new ClipboardContent();
            content.putString(text);
            Clipboard.getSystemClipboard().setContent(content);
        });
    }

    /// Loads the view of the log.
    ///
    /// @param model the view model
    /// @param clipboard puts a text into the clipboard
    /// @return the view
    static LogView load(final LogViewModel model, final Consumer<String> clipboard) {
        return new LogView(model, clipboard);
    }

    /// Returns the view.
    ///
    /// @return the node of the view
    public Region node() {
        return this.root;
    }

    /// Selects the newest entry and gives the list the focus, once the view is shown.
    public void focus() {
        Platform.runLater(this.controller::focus);
    }
}
