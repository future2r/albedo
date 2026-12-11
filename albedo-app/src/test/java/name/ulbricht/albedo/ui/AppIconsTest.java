package name.ulbricht.albedo.ui;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.Test;

/// The generated icons: the window icon resources and the jpackage icons in `albedo-dist/src/packaging`.
final class AppIconsTest {

    private static final Path PACKAGING = Path.of("../albedo-dist/src/packaging");

    @Test
    void windowsGetAllSizes() {
        // The same loading as for the windows, with ImageIO instead of JavaFX (no toolkit needed)
        final var images = AppIcons.load(ImageIO::read);
        assertEquals(AppIcons.SIZES, images.stream().map(image -> image.getWidth()).toList());
        assertEquals(AppIcons.SIZES, images.stream().map(image -> image.getHeight()).toList());
    }

    @Test
    void windowsIconContainsAllSizes() throws IOException {
        final var ico = ByteBuffer.wrap(Files.readAllBytes(PACKAGING.resolve("windows/albedo.ico")))
                .order(ByteOrder.LITTLE_ENDIAN);
        assertEquals(0, ico.getShort(0));
        assertEquals(1, ico.getShort(2));
        final var count = ico.getShort(4);
        final var sizes = new ArrayList<Integer>();
        for (var i = 0; i < count; i++) {
            final var entry = 6 + 16 * i;
            final var width = Byte.toUnsignedInt(ico.get(entry));
            final var height = Byte.toUnsignedInt(ico.get(entry + 1));
            assertEquals(width, height);
            final var length = ico.getInt(entry + 8);
            final var offset = ico.getInt(entry + 12);
            final var png = new byte[length];
            ico.get(offset, png);
            final var size = width == 0 ? 256 : width;
            assertEquals(size, ImageIO.read(new ByteArrayInputStream(png)).getWidth());
            sizes.add(size);
        }
        assertEquals(List.of(16, 20, 24, 32, 40, 48, 64, 256), sizes);
    }

    @Test
    void linuxIconIs256Pixels() throws IOException {
        final var image = ImageIO.read(PACKAGING.resolve("linux/albedo.png").toFile());
        assertEquals(256, image.getWidth());
        assertEquals(256, image.getHeight());
    }

    @Test
    void macIconContainsAllSizes() throws IOException {
        final var icns = ByteBuffer.wrap(Files.readAllBytes(PACKAGING.resolve("macos/albedo.icns")));
        assertArrayEquals("icns".getBytes(StandardCharsets.US_ASCII), bytes(icns, 0, 4));
        assertEquals(icns.capacity(), icns.getInt(4));
        final var types = new ArrayList<String>();
        final var sizes = new ArrayList<Integer>();
        var position = 8;
        while (position < icns.capacity()) {
            types.add(new String(bytes(icns, position, 4), StandardCharsets.US_ASCII));
            final var length = icns.getInt(position + 4);
            final var png = bytes(icns, position + 8, length - 8);
            sizes.add(ImageIO.read(new ByteArrayInputStream(png)).getWidth());
            position += length;
        }
        assertEquals(List.of("icp4", "icp5", "icp6", "ic07", "ic08", "ic09", "ic10"), types);
        assertEquals(List.of(16, 32, 64, 128, 256, 512, 1024), sizes);
    }

    private static byte[] bytes(final ByteBuffer buffer, final int offset, final int length) {
        final var result = new byte[length];
        buffer.get(offset, result);
        return result;
    }
}
