package name.ulbricht.albedo.e2e;

import java.nio.file.Files;
import java.nio.file.Path;

import javafx.scene.input.KeyCode;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/// A user works without the mouse: the focus has to be where the next key belongs.
final class KeyboardOnlyIT {

    @TempDir
    private Path folder;

    @Test
    void theFocusFollowsFromQuickOpenToTheEditorToTheFindBarAndBack() throws Exception {
        Files.writeString(this.folder.resolve("notes.txt"), "alpha\nbeta\n");
        Files.writeString(this.folder.resolve("other.txt"), "");
        final var albedo = RunningAlbedo.start(this.folder);
        albedo.awaitShown(RunningAlbedo.TREE, "notes.txt");

        albedo.press(KeyCode.CONTROL, KeyCode.P);
        albedo.type("notes");
        albedo.press(KeyCode.ENTER);
        albedo.awaitDocument("notes.txt");
        albedo.awaitEditorFocus();
        albedo.type("x");
        albedo.awaitEditorText("xalpha\nbeta\n");

        albedo.press(KeyCode.CONTROL, KeyCode.F);
        albedo.type("beta");
        albedo.awaitShown("find-bar", "1 of 1");
        albedo.press(KeyCode.ENTER);
        // in the find bar the key that deletes the lines of the editor does nothing
        albedo.press(KeyCode.CONTROL, KeyCode.SHIFT, KeyCode.K);
        albedo.awaitEditorText("xalpha\nbeta\n");
        albedo.press(KeyCode.ESCAPE);
        albedo.awaitEditorFocus();
        // the match is selected, so typing replaces it
        albedo.type("y");
        albedo.awaitEditorText("xalpha\ny\n");
        // back in the editor the key works
        albedo.press(KeyCode.CONTROL, KeyCode.SHIFT, KeyCode.K);
        albedo.awaitEditorText("xalpha\n");

        albedo.press(KeyCode.CONTROL, KeyCode.S);
        albedo.eventually("the saved file",
                () -> "xalpha\n".equals(Files.readString(this.folder.resolve("notes.txt"))));
        albedo.exit();
    }
}
