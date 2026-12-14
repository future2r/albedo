package name.ulbricht.albedo.dialog;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;

import javafx.scene.text.Font;
import javafx.scene.text.Text;

/// Finds the fonts whose characters all have one width, which suit an editor.
final class Fonts {

    // the size the widths are measured with
    private static final double SIZE = 20;
    // how much the widths may differ and still count as one
    private static final double TOLERANCE = 0.5;

    private Fonts() {
    }

    /// Returns the families of the installed fonts whose narrow and wide characters have the same width. It measures
    /// every family, so it is called in the background.
    ///
    /// @param stop tells when the result is no longer needed; the families found until then are returned
    /// @return the families
    static List<String> monospaced(final BooleanSupplier stop) {
        final var found = new ArrayList<String>();
        for (final var family : Font.getFamilies()) {
            if (stop.getAsBoolean()) {
                break;
            }
            final var font = Font.font(family, SIZE);
            // a family the system cannot load comes back as the default font
            if (!font.getFamily().equals(family)) {
                continue;
            }
            final var narrow = width("iiiiii", font);
            if (narrow > 0 && Math.abs(narrow - width("WWWWWW", font)) < TOLERANCE
                    && Math.abs(narrow - width("......", font)) < TOLERANCE) {
                found.add(family);
            }
        }
        return found;
    }

    private static double width(final String text, final Font font) {
        final var node = new Text(text);
        node.setFont(font);
        return node.getLayoutBounds().getWidth();
    }
}
