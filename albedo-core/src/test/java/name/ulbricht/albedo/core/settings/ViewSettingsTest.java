package name.ulbricht.albedo.core.settings;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.ArrayList;

import org.junit.jupiter.api.Test;

final class ViewSettingsTest {

    @Test
    void zoomingGoesThroughTheStepsAndStopsAtTheEnds() {
        var settings = ViewSettings.DEFAULTS.withZoom(ViewSettings.MIN_ZOOM);
        final var zooms = new ArrayList<Integer>();
        for (var step = 0; step < ViewSettings.ZOOM_STEPS.size(); step++) {
            zooms.add(settings.zoom());
            settings = settings.zoomIn();
        }
        assertEquals(ViewSettings.ZOOM_STEPS, zooms);
        assertEquals(ViewSettings.MAX_ZOOM, settings.zoom(), "it stays at the largest zoom");
        assertEquals(250, settings.zoomOut().zoom());
        assertEquals(ViewSettings.MIN_ZOOM, ViewSettings.DEFAULTS.withZoom(ViewSettings.MIN_ZOOM).zoomOut().zoom());
    }

    @Test
    void aZoomBetweenTheStepsGoesToTheNextStep() {
        final var settings = ViewSettings.DEFAULTS.withZoom(130);
        assertEquals(150, settings.zoomIn().zoom());
        assertEquals(125, settings.zoomOut().zoom());
    }

    @Test
    void theZoomedSizeStaysWithinTheSizesOfAFont() {
        assertEquals(19.5, ViewSettings.DEFAULTS.withZoom(150).zoomed(13));
        assertEquals(EditorSettings.MIN_FONT_SIZE, ViewSettings.DEFAULTS.withZoom(50).zoomed(8));
        assertEquals(EditorSettings.MAX_FONT_SIZE, ViewSettings.DEFAULTS.withZoom(300).zoomed(40));
    }

    @Test
    void theSwitchesChangeOnlyTheirValue() {
        final var settings = new ViewSettings(false, true, 200);
        assertEquals(new ViewSettings(true, true, 200), settings.withWrap(true));
        assertEquals(new ViewSettings(false, false, 200), settings.withWhitespace(false));
        assertThrows(IllegalArgumentException.class, () -> settings.withZoom(ViewSettings.MAX_ZOOM + 1));
        assertThrows(IllegalArgumentException.class, () -> new ViewSettings(false, false, 49));
    }
}
