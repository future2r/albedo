package name.ulbricht.albedo.core.settings;

import java.util.List;

/// How the editors show their text: whether long lines wrap, whether spaces and tabs are drawn, and how far the text
/// is zoomed. Unlike [EditorSettings] these are switched in the View menu, and they apply to every document.
///
/// @param wrap `true` if lines longer than the editor is wide continue in the next row
/// @param whitespace `true` if every space is drawn as a dot and every tab as a line
/// @param zoom the size of the text in percent of the size of the font, from [#MIN_ZOOM] to [#MAX_ZOOM]
public record ViewSettings(boolean wrap, boolean whitespace, int zoom) {

    /// The smallest zoom, in percent.
    public static final int MIN_ZOOM = 50;

    /// The largest zoom, in percent.
    public static final int MAX_ZOOM = 300;

    /// The zoom at which the text has the size of the font, in percent.
    public static final int DEFAULT_ZOOM = 100;

    /// The zooms that zooming in and out goes through, in percent.
    public static final List<Integer> ZOOM_STEPS = List.of(50, 67, 75, 80, 90, 100, 110, 125, 150, 175, 200, 250,
            300);

    /// Nothing switched: lines do not wrap, white space is not drawn, and the text has the size of the font.
    public static final ViewSettings DEFAULTS = new ViewSettings(false, false, DEFAULT_ZOOM);

    /// Checks the zoom.
    ///
    /// @param wrap whether lines wrap
    /// @param whitespace whether white space is drawn
    /// @param zoom the zoom in percent
    /// @throws IllegalArgumentException if the zoom is out of range
    public ViewSettings {
        if (!validZoom(zoom)) {
            throw new IllegalArgumentException("Zoom out of range: " + zoom);
        }
    }

    /// Tells whether a zoom is in range.
    ///
    /// @param zoom the zoom in percent
    /// @return `true` from [#MIN_ZOOM] to [#MAX_ZOOM]
    public static boolean validZoom(final int zoom) {
        return zoom >= MIN_ZOOM && zoom <= MAX_ZOOM;
    }

    /// Returns the settings with lines wrapped or not.
    ///
    /// @param wrapped `true` to wrap lines
    /// @return the changed settings
    public ViewSettings withWrap(final boolean wrapped) {
        return new ViewSettings(wrapped, this.whitespace, this.zoom);
    }

    /// Returns the settings with white space drawn or not.
    ///
    /// @param shown `true` to draw white space
    /// @return the changed settings
    public ViewSettings withWhitespace(final boolean shown) {
        return new ViewSettings(this.wrap, shown, this.zoom);
    }

    /// Returns the settings with another zoom.
    ///
    /// @param percent the zoom in percent
    /// @return the changed settings
    /// @throws IllegalArgumentException if the zoom is out of range
    public ViewSettings withZoom(final int percent) {
        return new ViewSettings(this.wrap, this.whitespace, percent);
    }

    /// Returns the settings zoomed in to the next of the [#ZOOM_STEPS]; at [#MAX_ZOOM] they stay.
    ///
    /// @return the changed settings
    public ViewSettings zoomIn() {
        return withZoom(ZOOM_STEPS.stream().filter(step -> step > this.zoom).findFirst().orElse(MAX_ZOOM));
    }

    /// Returns the settings zoomed out to the one before in the [#ZOOM_STEPS]; at [#MIN_ZOOM] they stay.
    ///
    /// @return the changed settings
    public ViewSettings zoomOut() {
        return withZoom(ZOOM_STEPS.reversed().stream().filter(step -> step < this.zoom).findFirst()
                .orElse(MIN_ZOOM));
    }

    /// Returns the size the text has with a font of a size, within the sizes a font may have.
    ///
    /// @param size the size of the font in points
    /// @return the zoomed size, from [EditorSettings#MIN_FONT_SIZE] to [EditorSettings#MAX_FONT_SIZE]
    public double zoomed(final double size) {
        final var zoomed = size * this.zoom / DEFAULT_ZOOM;
        return Math.clamp(zoomed, EditorSettings.MIN_FONT_SIZE, EditorSettings.MAX_FONT_SIZE);
    }
}
