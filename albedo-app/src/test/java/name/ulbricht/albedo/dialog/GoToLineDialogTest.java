package name.ulbricht.albedo.dialog;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Optional;

import name.ulbricht.albedo.dialog.GoToLineDialog.Position;

import org.junit.jupiter.api.Test;

final class GoToLineDialogTest {

    @Test
    void aLineAndOptionallyAColumn() {
        assertEquals(Optional.of(new Position(12, 1)), GoToLineDialog.parse(" 12 ", 20));
        assertEquals(Optional.of(new Position(12, 5)), GoToLineDialog.parse("12:5", 20));
        assertEquals(Optional.of(new Position(3, 7)), GoToLineDialog.parse("3, 7", 20));
        assertEquals(Optional.empty(), GoToLineDialog.parse("21", 20));
        assertEquals(Optional.empty(), GoToLineDialog.parse("0", 20));
        assertEquals(Optional.empty(), GoToLineDialog.parse("a", 20));
        assertEquals(Optional.empty(), GoToLineDialog.parse("", 20));
    }
}
