package name.ulbricht.albedo.dialog;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

final class NameDialogTest {

    @Test
    void theNameWithoutItsExtensionIsSelected() {
        assertEquals(5, NameDialog.stem("notes.txt"));
        assertEquals(11, NameDialog.stem("archive.tar.gz"));
        assertEquals(10, NameDialog.stem(".gitignore"));
        assertEquals(6, NameDialog.stem("folder"));
    }
}
