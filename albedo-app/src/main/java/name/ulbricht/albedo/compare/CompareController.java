package name.ulbricht.albedo.compare;

import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import javafx.application.Platform;
import javafx.fxml.FXML;
import javafx.geometry.Insets;
import javafx.geometry.Orientation;
import javafx.scene.Parent;
import javafx.scene.canvas.Canvas;
import javafx.scene.control.ScrollBar;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.Pane;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.paint.Color;
import javafx.scene.text.Text;
import javafx.util.Subscription;

import name.ulbricht.albedo.compare.Comparison.Kind;
import name.ulbricht.albedo.core.diff.Hunk;
import name.ulbricht.albedo.editor.EditorView;

import jfx.incubator.scene.control.richtext.CodeArea;

/// The controller of `CompareView.fxml`: puts the editors of the disk and of the document into their places,
/// colours their lines with the colours of the legend, draws the overview of the blocks between them and keeps the
/// two sides scrolled to corresponding lines.
///
/// The overview shows each block at its place in the whole text: on the left at its lines on the disk, on the right
/// at its lines in the document, joined by a band. A click on a band makes its block the current one.
final class CompareController {

    // the width of the bars of the overview at the left and the right edge
    private static final double BAR = 6;
    // the least height of a block in the overview, so that a block of one line in a long text stays visible
    private static final double MIN_HEIGHT = 3;

    private final CompareViewModel model;
    private final EditorView document;
    private final EditorView disk;
    private Subscription subscriptions = Subscription.EMPTY;
    private boolean scrolling;
    private boolean following;
    private boolean closed;

    @FXML
    private Parent root;
    @FXML
    private StackPane diskSide;
    @FXML
    private StackPane documentSide;
    @FXML
    private Pane strip;
    @FXML
    private Canvas canvas;
    @FXML
    private Region changed;
    @FXML
    private Region added;
    @FXML
    private Region removed;

    /// Creates the controller.
    ///
    /// @param model the view model
    /// @param document the editor of the document
    /// @param disk the editor of the file on the disk
    CompareController(final CompareViewModel model, final EditorView document, final EditorView disk) {
        this.model = model;
        this.document = document;
        this.disk = disk;
    }

    @FXML
    private void initialize() {
        this.diskSide.getChildren().add(this.disk.area());
        this.documentSide.getChildren().add(this.document.area());
        this.canvas.widthProperty().bind(this.strip.widthProperty());
        this.canvas.heightProperty().bind(this.strip.heightProperty());
        this.canvas.setOnMouseClicked(this::clicked);
        this.subscriptions = Subscription.combine(
                this.model.comparisonProperty().subscribe(this::colourLines),
                this.model.currentProperty().subscribe(this::draw),
                this.canvas.widthProperty().subscribe(this::draw),
                this.canvas.heightProperty().subscribe(this::draw),
                // the bands are as high as the lines, which change with the font and the zoom
                this.document.area().fontProperty().subscribe(this::draw),
                // the colours come from the stylesheet and change with the theme
                this.changed.backgroundProperty().subscribe(this::colourLines),
                this.added.backgroundProperty().subscribe(this::colourLines),
                this.removed.backgroundProperty().subscribe(this::colourLines),
                this.disk.area().skinProperty().subscribe(this::followScrolling),
                this.document.area().skinProperty().subscribe(this::followScrolling));
    }

    /// Returns the root of the view.
    ///
    /// @return the view
    Parent root() {
        return this.root;
    }

    /// Stops following the comparison and gives the editor of the document back, without the colours of the
    /// comparison.
    void close() {
        this.closed = true;
        this.subscriptions.unsubscribe();
        this.document.showDifferences(Map.of(), List.of());
        this.document.suspendWrap(false);
        this.documentSide.getChildren().clear();
    }

    private Map<Kind, Color> colours() {
        final var colours = new EnumMap<Kind, Color>(Kind.class);
        swatchColour(this.changed).ifPresent(colour -> colours.put(Kind.CHANGED, colour));
        swatchColour(this.added).ifPresent(colour -> colours.put(Kind.ADDED, colour));
        swatchColour(this.removed).ifPresent(colour -> colours.put(Kind.REMOVED, colour));
        return colours;
    }

    private static Optional<Color> swatchColour(final Region swatch) {
        final var background = swatch.getBackground();
        if (background == null || background.getFills().isEmpty()) {
            return Optional.empty();
        }
        return background.getFills().getFirst().getFill() instanceof final Color colour ? Optional.of(colour)
                : Optional.empty();
    }

    /// Colours the lines of both sides and draws the overview.
    private void colourLines() {
        final var comparison = this.model.comparisonProperty().get();
        final var colours = colours();
        this.disk.showDifferences(lines(comparison.diskLines(), colours), comparison.diskCharacters());
        this.document.showDifferences(lines(comparison.documentLines(), colours), comparison.documentCharacters());
        draw();
    }

    private static Map<Integer, Color> lines(final Map<Integer, Kind> kinds, final Map<Kind, Color> colours) {
        final var lines = new HashMap<Integer, Color>(kinds.size() * 2);
        kinds.forEach((line, kind) -> {
            final var colour = colours.get(kind);
            if (colour != null) {
                lines.put(line, colour);
            }
        });
        return lines;
    }

    private void draw() {
        final var width = this.canvas.getWidth();
        final var height = this.canvas.getHeight();
        final var graphics = this.canvas.getGraphicsContext2D();
        graphics.clearRect(0, 0, width, height);
        if (width <= 0 || height <= 0) {
            return;
        }
        final var comparison = this.model.comparisonProperty().get();
        final var colours = colours();
        final var hunks = comparison.hunks();
        final var line = lineHeight();
        for (var index = 0; index < hunks.size(); index++) {
            final var band = band(comparison, hunks.get(index), line, height);
            final var colour = colours.getOrDefault(kind(hunks.get(index)), Color.GRAY);
            graphics.setFill(colour);
            graphics.fillRect(0, band[0], BAR, band[1] - band[0]);
            graphics.fillRect(width - BAR, band[2], BAR, band[3] - band[2]);
            graphics.fillPolygon(new double[] {BAR, width - BAR, width - BAR, BAR},
                    new double[] {band[0], band[2], band[3], band[1]}, 4);
            if (index == this.model.currentProperty().get()) {
                graphics.setStroke(colour.deriveColor(0, 1, 0.5, 1));
                graphics.setLineWidth(1.5);
                graphics.strokePolygon(new double[] {0, width, width, 0},
                        new double[] {band[0], band[2], band[3], band[1]}, 4);
            }
        }
    }

    private static Kind kind(final Hunk hunk) {
        return hunk.isInsertion() ? Kind.ADDED : hunk.isDeletion() ? Kind.REMOVED : Kind.CHANGED;
    }

    /// Returns where a block is in the overview: top and bottom on the left, top and bottom on the right.
    /// A text that fits into the overview is drawn at the height of its lines, so that its blocks lie next to their
    /// lines while the editors are not scrolled; a longer text is drawn shrunk to the height of the overview.
    private double[] band(final Comparison comparison, final Hunk hunk, final double line, final double height) {
        final var top = Optional.ofNullable(this.document.area().getContentPadding()).map(Insets::getTop).orElse(0.0);
        final var diskScale = Math.min(line, (height - top) / Math.max(1, comparison.diskSize()));
        final var documentScale = Math.min(line, (height - top) / Math.max(1, comparison.documentSize()));
        final var left = span(top + hunk.oldStart() * diskScale, top + hunk.oldEnd() * diskScale, height);
        final var right = span(top + hunk.newStart() * documentScale, top + hunk.newEnd() * documentScale, height);
        return new double[] {left[0], left[1], right[0], right[1]};
    }

    private double lineHeight() {
        final var area = this.document.area();
        final var text = new Text("Xg");
        text.setFont(area.getFont());
        return text.getLayoutBounds().getHeight() + area.getLineSpacing();
    }

    private static double[] span(final double top, final double bottom, final double height) {
        if (bottom - top >= MIN_HEIGHT) {
            return new double[] {top, bottom};
        }
        final var start = Math.clamp((top + bottom - MIN_HEIGHT) / 2, 0, Math.max(0, height - MIN_HEIGHT));
        return new double[] {start, start + MIN_HEIGHT};
    }

    private void clicked(final MouseEvent event) {
        final var comparison = this.model.comparisonProperty().get();
        final var width = this.canvas.getWidth();
        final var share = width <= 0 ? 0 : Math.clamp(event.getX() / width, 0, 1);
        final var hunks = comparison.hunks();
        final var line = lineHeight();
        for (var index = 0; index < hunks.size(); index++) {
            final var band = band(comparison, hunks.get(index), line, this.canvas.getHeight());
            final var top = band[0] + (band[2] - band[0]) * share;
            final var bottom = band[1] + (band[3] - band[1]) * share;
            if (event.getY() >= top - 1 && event.getY() <= bottom + 1) {
                this.model.select(index);
                return;
            }
        }
    }

    /// Keeps the other side at the corresponding line when one side is scrolled. The editors have no way to scroll
    /// to a line, so their scroll bars are moved: the value of a scroll bar is the share of the text above the view.
    private void followScrolling() {
        // the scroll bars exist once the skin has laid out its children
        Platform.runLater(() -> {
            final var diskBar = verticalBar(this.disk.area());
            final var documentBar = verticalBar(this.document.area());
            if (!this.closed && !this.following && diskBar.isPresent() && documentBar.isPresent()) {
                this.following = true;
                this.subscriptions = Subscription.combine(this.subscriptions,
                        diskBar.get().valueProperty().subscribe(() -> follow(diskBar.get(), documentBar.get(), true)),
                        documentBar.get().valueProperty().subscribe(
                                () -> follow(documentBar.get(), diskBar.get(), false)));
            }
        });
    }

    private static Optional<ScrollBar> verticalBar(final CodeArea area) {
        return area.lookupAll(".scroll-bar").stream()
                .filter(node -> node instanceof final ScrollBar bar && bar.getOrientation() == Orientation.VERTICAL)
                .map(ScrollBar.class::cast)
                .findFirst();
    }

    private void follow(final ScrollBar from, final ScrollBar to, final boolean fromDisk) {
        if (this.scrolling || from.getMax() <= from.getMin() || to.getMax() <= to.getMin()) {
            return;
        }
        final var comparison = this.model.comparisonProperty().get();
        final var fromSize = fromDisk ? comparison.diskSize() : comparison.documentSize();
        final var toSize = fromDisk ? comparison.documentSize() : comparison.diskSize();
        final var share = (from.getValue() - from.getMin()) / (from.getMax() - from.getMin());
        final var line = (int) Math.round(share * Math.max(0, fromSize - 1));
        final var target = fromDisk ? comparison.toDocument(line) : comparison.toDisk(line);
        final var targetShare = toSize <= 1 ? 0 : Math.clamp((double) target / (toSize - 1), 0, 1);
        this.scrolling = true;
        try {
            to.setValue(to.getMin() + targetShare * (to.getMax() - to.getMin()));
        } finally {
            this.scrolling = false;
        }
    }
}
