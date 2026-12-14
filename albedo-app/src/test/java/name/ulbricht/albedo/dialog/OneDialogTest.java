package name.ulbricht.albedo.dialog;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

final class OneDialogTest {

    @Test
    void aSecondDialogIsNotShownWhileTheFirstIsOpen() {
        final var dialogs = new OneDialog();
        final var result = dialogs.show(() -> "first " + dialogs.show(() -> "second", "busy"), "busy");
        assertEquals("first busy", result);
    }

    @Test
    void theNextDialogIsShownAfterTheFirstClosed() {
        final var dialogs = new OneDialog();
        assertEquals("first", dialogs.show(() -> "first", "busy"));
        assertEquals("second", dialogs.show(() -> "second", "busy"));
    }

    @Test
    void aDialogThatFailsDoesNotBlockTheNext() {
        final var dialogs = new OneDialog();
        assertThrows(IllegalStateException.class, () -> dialogs.show(() -> {
            throw new IllegalStateException("no owner");
        }, "busy"));
        assertEquals("next", dialogs.show(() -> "next", "busy"));
    }
}
