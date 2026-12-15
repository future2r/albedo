package name.ulbricht.albedo.e2e;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

import javafx.scene.input.KeyCode;

import name.ulbricht.albedo.core.settings.SettingsStore;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/// A user opens a JSON file of the folder of the last session, edits, formats and saves it, and leaves Albedo. It
/// stands for all formats, which take the same way through the application.
final class EditJsonFileIT {

    /// The keys from the start of the file to the end of the name.
    private static final int TO_END_OF_NAME = "{\"name\":\"al".length();

    @TempDir
    private Path folder;

    @Test
    void aJsonFileIsOpenedEditedFormattedAndSaved() throws Exception {
        final var file = Files.writeString(this.folder.resolve("data.json"), "{\"name\":\"al\",\"list\":[1,2]}\n");
        final var albedo = RunningAlbedo.start(this.folder);
        assertEquals("Albedo", albedo.title());

        albedo.doubleClick(RunningAlbedo.TREE, "data.json");
        albedo.awaitDocument("data.json");
        albedo.clickEditor();
        albedo.press(KeyCode.CONTROL, KeyCode.HOME);
        for (var i = 0; i < TO_END_OF_NAME; i++) {
            albedo.press(KeyCode.RIGHT);
        }
        albedo.type("bedo");
        albedo.awaitEditorText("{\"name\":\"albedo\",\"list\":[1,2]}\n");

        albedo.press(KeyCode.SHIFT, KeyCode.ALT, KeyCode.F);
        final var formatted = """
                {
                  "name": "albedo",
                  "list": [
                    1,
                    2
                  ]
                }
                """;
        albedo.awaitEditorText(formatted);

        albedo.press(KeyCode.CONTROL, KeyCode.S);
        albedo.eventually("the saved file", () -> Files.readString(file).equals(formatted));

        albedo.exit();
        final var session = SettingsStore.user().session();
        assertEquals(Optional.of(this.folder), session.folder());
        assertEquals(List.of(file), session.files());
    }
}
