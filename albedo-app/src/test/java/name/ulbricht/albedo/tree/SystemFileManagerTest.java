package name.ulbricht.albedo.tree;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;

final class SystemFileManagerTest {

    @Test
    void explorerGetsThePathInQuotes() {
        // a comma ends an argument of Explorer
        final var path = Path.of("a,b", "c.txt");
        assertEquals(List.of("explorer.exe", "/select,", "\"" + path + "\""), SystemFileManager.explorer(path, true));
        assertEquals(List.of("explorer.exe", "\"" + path + "\""), SystemFileManager.explorer(path, false));
    }
}
