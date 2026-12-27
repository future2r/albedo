package name.ulbricht.albedo.ui;

import javafx.event.EventHandler;
import javafx.scene.input.ScrollEvent;

/// Zooms one step for every notch of the mouse wheel while the shortcut key is held. The lines the wheel or a touchpad
/// turns are added up; once they are enough, the zoom takes one step, never more for one event and at most one in
/// [#STEP_PAUSE]. Scrolling on after the fingers are lifted from a touchpad is ignored.
final class WheelZoom implements EventHandler<ScrollEvent> {

    // how many lines the wheel turns at least for one step of the zoom; a notch turns as many as the system says,
    // usually three
    private static final double STEP_LINES = 1;
    // how many lines a notch turns where the system scrolls a page at once
    private static final double PAGE_LINES = 3;
    // how many pixels a line scrolls where an event does not tell
    private static final double LINE = 10;
    // how long the zoom waits at least between two steps, so that a touchpad does not race through them
    private static final long STEP_PAUSE = 80_000_000L;

    private final Runnable zoomIn;
    private final Runnable zoomOut;
    // how many lines the wheel turned with the shortcut key held, not yet enough for a step of the zoom
    private double turned;
    // when the zoom last took a step, in nanoseconds
    private long stepped = System.nanoTime() - STEP_PAUSE;

    /// Creates the zoom.
    ///
    /// @param zoomIn takes one step in
    /// @param zoomOut takes one step out
    WheelZoom(final Runnable zoomIn, final Runnable zoomOut) {
        this.zoomIn = zoomIn;
        this.zoomOut = zoomOut;
    }

    @Override
    public void handle(final ScrollEvent event) {
        if (!event.isShortcutDown()) {
            this.turned = 0;
            return;
        }
        event.consume();
        if (event.isInertia()) {
            return;
        }
        final var lines = switch (event.getTextDeltaYUnits()) {
            case LINES -> event.getTextDeltaY();
            case PAGES -> Math.signum(event.getTextDeltaY()) * PAGE_LINES;
            case NONE -> event.getDeltaY() / LINE;
        };
        if (Math.signum(lines) != Math.signum(this.turned)) {
            // the other way round: what was turned before does not count
            this.turned = 0;
        }
        this.turned += lines;
        final var now = System.nanoTime();
        if (Math.abs(this.turned) < STEP_LINES || now - this.stepped < STEP_PAUSE) {
            return;
        }
        if (this.turned > 0) {
            this.zoomIn.run();
        } else {
            this.zoomOut.run();
        }
        this.turned = 0;
        this.stepped = now;
    }
}
