package name.ulbricht.albedo.core.document;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

import name.ulbricht.albedo.core.io.TextFile;
import name.ulbricht.albedo.core.text.Encoding;
import name.ulbricht.albedo.core.text.LineSeparator;

import org.junit.jupiter.api.Test;

final class DocumentTest {

    @Test
    void newDocumentsTakeTheLowestFreeNumber() {
        final var one = untitled(1);
        final var three = untitled(3);
        assertEquals(1, Document.nextUntitled(List.of()));
        assertEquals(2, Document.nextUntitled(List.of(one, three)));
        assertEquals(1, Document.nextUntitled(List.of(three, file("a.txt"))));
    }

    @Test
    void savingGivesANewDocumentItsFile() {
        final var document = untitled(2);
        assertEquals(Optional.empty(), document.path());
        assertEquals(2, document.untitledNumber());
        document.savedAs(Path.of("dir", "..", "b.txt"));
        assertEquals(Optional.of(Path.of("b.txt").toAbsolutePath()), document.path());
        assertEquals(0, document.untitledNumber());
        assertTrue(document.isFile(Path.of("b.txt")));
        assertFalse(document.isFile(Path.of("c.txt")));
        assertEquals(1, Document.nextUntitled(List.of(document)));
    }

    private static Document untitled(final int number) {
        return Document.untitled(number, Encoding.UTF_8, LineSeparator.LF);
    }

    private static Document file(final String name) {
        return Document.of(Path.of(name), new TextFile("", Encoding.UTF_8, LineSeparator.LF));
    }
}
