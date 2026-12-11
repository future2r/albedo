package name.ulbricht.albedo.core.settings;

/// The position and size of a window, and whether it is maximized.
///
/// @param x the left edge in screen coordinates
/// @param y the top edge in screen coordinates
/// @param width the width, greater than zero
/// @param height the height, greater than zero
/// @param maximized whether the window is maximized; the other values are then those to restore
public record WindowBounds(double x, double y, double width, double height, boolean maximized) {

    /// Checks the size.
    ///
    /// @throws IllegalArgumentException if the width or the height is not greater than zero
    public WindowBounds {
        if (!(width > 0 && height > 0)) {
            throw new IllegalArgumentException("Invalid window size " + width + " × " + height);
        }
    }
}
