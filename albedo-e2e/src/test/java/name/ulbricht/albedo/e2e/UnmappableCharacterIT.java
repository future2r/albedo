package name.ulbricht.albedo.e2e;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/// A user saves a properties file in a charset that does not have all of its characters, and lets the language write
/// them as escapes.
final class UnmappableCharacterIT {

    @TempDir
    private Path folder;

    @Test
    void theLanguageEscapesWhatTheCharsetCannotHold() throws Exception {
        final var file = Files.writeString(this.folder.resolve("price.properties"), "price=10 €\n");
        final var albedo = RunningAlbedo.start(this.folder, file);
        albedo.awaitDocument("price.properties");

        albedo.click(RunningAlbedo.STATUS_BAR, "UTF-8");
        albedo.click(RunningAlbedo.MENU, "Save with Encoding…");
        // opens the list of the charsets
        albedo.click(RunningAlbedo.DIALOG, "UTF-8");
        albedo.click("combo-box-popup", "US-ASCII");
        albedo.click(RunningAlbedo.DIALOG, "OK");
        albedo.awaitShown(RunningAlbedo.DIALOG, "US-ASCII cannot hold every character of price.properties.");
        albedo.click(RunningAlbedo.DIALOG, "Write as \\uXXXX");

        albedo.awaitEditorText("price=10 \\u20AC\n");
        albedo.awaitShown(RunningAlbedo.STATUS_BAR, "US-ASCII");
        albedo.exit();
        assertEquals("price=10 \\u20AC\n", Files.readString(file, StandardCharsets.US_ASCII));
    }
}
