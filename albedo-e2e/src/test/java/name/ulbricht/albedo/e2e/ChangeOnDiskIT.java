package name.ulbricht.albedo.e2e;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.file.Files;
import java.nio.file.Path;

import javafx.scene.input.KeyCode;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/// Another program changes the files of the opened folder while Albedo runs.
final class ChangeOnDiskIT {

    private static final String BAR = "changed-bar";
    private static final String QUESTION = "notes.txt was changed on the disk.";

    @TempDir
    private Path folder;

    @Test
    void changesOfAnotherProgramArriveAndNeverReplaceUnsavedOnes() throws Exception {
        final var file = Files.writeString(this.folder.resolve("notes.txt"), "one\n");
        final var albedo = RunningAlbedo.start(this.folder, file);
        albedo.awaitDocument("notes.txt");
        // the tree is there, so the folder is watched
        albedo.awaitShown(RunningAlbedo.TREE, "notes.txt");

        Files.writeString(this.folder.resolve("new.txt"), "");
        albedo.awaitShown(RunningAlbedo.TREE, "new.txt");

        // without unsaved changes the file is read again
        Files.writeString(file, "two\n");
        albedo.awaitEditorText("two\n");

        // with unsaved changes the user is asked first
        albedo.clickEditor();
        albedo.press(KeyCode.CONTROL, KeyCode.HOME);
        albedo.type("x");
        Files.writeString(file, "three\n");
        albedo.awaitShown(BAR, QUESTION);
        albedo.awaitEditorText("xtwo\n");
        albedo.click(BAR, "Reload");
        albedo.awaitEditorText("three\n");
        albedo.eventually("no question", () -> !albedo.shows(BAR, QUESTION));

        // no unsaved changes are left, so nothing is asked
        albedo.exit();
        assertEquals("three\n", Files.readString(file));
    }
}
