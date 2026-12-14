package name.ulbricht.albedo.dialog;

import java.util.function.Supplier;

/// Shows one dialog at a time. A native file dialog runs a nested event loop on the JavaFX thread: while it is open,
/// a key that still reaches the main window (when another program brings the locked window to the front, for
/// example) would run the same action again and open a second dialog on top of the first.
final class OneDialog {

    private boolean showing;

    /// Shows a dialog unless one is showing already.
    ///
    /// @param <T> the result of the dialog
    /// @param dialog shows the dialog and returns its result
    /// @param busy the result when another dialog is showing
    /// @return the result of the dialog, or `busy`
    <T> T show(final Supplier<T> dialog, final T busy) {
        if (this.showing) {
            return busy;
        }
        this.showing = true;
        try {
            return dialog.get();
        } finally {
            this.showing = false;
        }
    }
}
