import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.MultipleGradientPaint;
import java.awt.RadialGradientPaint;
import java.awt.RenderingHints;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.geom.Point2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import javax.imageio.ImageIO;

/// Generates the application icon of Albedo: a night-blue rounded square with a pair of curly braces (the editor)
/// around a sphere lit from the upper left (albedo is the light a surface reflects).
///
/// Run from the project root with JDK 27: `java tools/IconGenerator.java`. It overwrites the window icons
/// (`app-<size>.png` in the resources of `albedo-app`) and the jpackage icons in `albedo-dist/src/packaging` (Windows
/// `.ico`, Linux `.png`, macOS `.icns`). Every size is drawn separately at its own resolution.
public final class IconGenerator {

    private static final Path WINDOW_ICONS = Path.of("albedo-app/src/main/resources/name/ulbricht/albedo/icons");
    private static final Path WINDOWS_ICON = Path.of("albedo-dist/src/packaging/windows/albedo.ico");
    private static final Path LINUX_ICON = Path.of("albedo-dist/src/packaging/linux/albedo.png");
    private static final Path MACOS_ICON = Path.of("albedo-dist/src/packaging/macos/albedo.icns");

    private static final int[] WINDOW_SIZES = {16, 20, 24, 32, 40, 48, 64, 128, 256};
    private static final int[] ICO_SIZES = {16, 20, 24, 32, 40, 48, 64, 256};
    private static final int LINUX_SIZE = 256;
    private static final int[] ICNS_SIZES = {16, 32, 64, 128, 256, 512, 1024};
    private static final String[] ICNS_TYPES = {"icp4", "icp5", "icp6", "ic07", "ic08", "ic09", "ic10"};

    private static final Color BACKGROUND_TOP = new Color(0x2B3A67);
    private static final Color BACKGROUND_BOTTOM = new Color(0x111827);
    private static final Color LIGHT_CENTER = new Color(0xFFFBF0);
    private static final Color LIGHT_MIDDLE = new Color(0xFBE3A6);
    private static final Color LIGHT_EDGE = new Color(0xF2B84B);
    private static final Color BRACES = new Color(0x6FD3FF);

    private IconGenerator() {
    }

    /// Writes all icon files.
    ///
    /// @param args not used
    /// @throws IOException if a file cannot be written
    public static void main(final String[] args) throws IOException {
        Files.createDirectories(WINDOW_ICONS);
        for (final var size : WINDOW_SIZES) {
            writePng(WINDOW_ICONS.resolve("app-" + size + ".png"), size);
        }
        writeIco(WINDOWS_ICON, ICO_SIZES);
        writePng(LINUX_ICON, LINUX_SIZE);
        writeIcns(MACOS_ICON);
    }

    /// Draws the motif: the rounded square with a diagonal gradient, two bold curly braces that nearly reach its
    /// edges, and between them the sphere lit from the upper left. Coordinates are given for a square of 100 units.
    ///
    /// @param g the graphics to draw on, with a transparent background
    /// @param size the width and height of the icon in pixels
    private static void draw(final Graphics2D g, final int size) {
        g.setPaint(new GradientPaint(0, 0, BACKGROUND_TOP, size, size, BACKGROUND_BOTTOM));
        final var corner = size * 0.35;
        g.fill(new RoundRectangle2D.Double(0, 0, size, size, corner, corner));

        final var unit = size / 100.0;
        g.setStroke(new BasicStroke((float) (10 * unit), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.setColor(BRACES);
        g.draw(brace(unit, true));
        g.draw(brace(unit, false));

        final var radius = 20 * unit;
        final var center = 50 * unit;
        g.setPaint(new RadialGradientPaint(new Point2D.Double(center, center), (float) radius,
                new Point2D.Double(center - radius * 0.35, center - radius * 0.35),
                new float[] {0f, 0.45f, 1f}, new Color[] {LIGHT_CENTER, LIGHT_MIDDLE, LIGHT_EDGE},
                MultipleGradientPaint.CycleMethod.NO_CYCLE));
        g.fill(new Ellipse2D.Double(center - radius, center - radius, 2 * radius, 2 * radius));
    }

    /// Returns one curly brace as an open path from its top end over the tip in the middle to its bottom end.
    ///
    /// @param unit the size of one unit of the 100-unit square in pixels
    /// @param left `true` for the opening brace on the left, `false` for the closing brace mirrored on the right
    /// @return the path of the brace
    private static Path2D brace(final double unit, final boolean left) {
        final var outer = left ? 36 : 64;
        final var stem = left ? 22 : 78;
        final var tip = left ? 12 : 88;
        final var path = new Path2D.Double();
        path.moveTo(outer * unit, 12 * unit);
        path.quadTo(stem * unit, 12 * unit, stem * unit, 26 * unit);
        path.lineTo(stem * unit, 40 * unit);
        path.quadTo(stem * unit, 50 * unit, tip * unit, 50 * unit);
        path.quadTo(stem * unit, 50 * unit, stem * unit, 60 * unit);
        path.lineTo(stem * unit, 74 * unit);
        path.quadTo(stem * unit, 88 * unit, outer * unit, 88 * unit);
        return path;
    }

    private static byte[] render(final int size) throws IOException {
        final var image = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        final var g = image.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
            draw(g, size);
        } finally {
            g.dispose();
        }
        final var bytes = new ByteArrayOutputStream();
        ImageIO.write(image, "png", bytes);
        return bytes.toByteArray();
    }

    private static void writePng(final Path file, final int size) throws IOException {
        Files.createDirectories(file.toAbsolutePath().getParent());
        Files.write(file, render(size));
    }

    /// Writes a Windows ICO file whose entries are PNG images (supported since Windows Vista).
    private static void writeIco(final Path file, final int... sizes) throws IOException {
        final var pngs = new byte[sizes.length][];
        var total = 6 + 16 * sizes.length;
        for (var i = 0; i < sizes.length; i++) {
            pngs[i] = render(sizes[i]);
            total += pngs[i].length;
        }
        final var buffer = ByteBuffer.allocate(total).order(ByteOrder.LITTLE_ENDIAN);
        buffer.putShort((short) 0).putShort((short) 1).putShort((short) sizes.length);
        var offset = 6 + 16 * sizes.length;
        for (var i = 0; i < sizes.length; i++) {
            final var dimension = (byte) (sizes[i] >= 256 ? 0 : sizes[i]);
            buffer.put(dimension).put(dimension).put((byte) 0).put((byte) 0);
            buffer.putShort((short) 1).putShort((short) 32);
            buffer.putInt(pngs[i].length).putInt(offset);
            offset += pngs[i].length;
        }
        for (final var png : pngs) {
            buffer.put(png);
        }
        Files.createDirectories(file.toAbsolutePath().getParent());
        Files.write(file, buffer.array());
    }

    /// Writes a macOS ICNS file whose entries are PNG images.
    private static void writeIcns(final Path file) throws IOException {
        final var entries = new ByteArrayOutputStream();
        for (var i = 0; i < ICNS_SIZES.length; i++) {
            final var png = render(ICNS_SIZES[i]);
            entries.write(ICNS_TYPES[i].getBytes(StandardCharsets.US_ASCII));
            entries.write(ByteBuffer.allocate(4).putInt(8 + png.length).array());
            entries.write(png);
        }
        final var icns = new ByteArrayOutputStream();
        icns.write("icns".getBytes(StandardCharsets.US_ASCII));
        icns.write(ByteBuffer.allocate(4).putInt(8 + entries.size()).array());
        entries.writeTo(icns);
        Files.createDirectories(file.toAbsolutePath().getParent());
        Files.write(file, icns.toByteArray());
    }
}
