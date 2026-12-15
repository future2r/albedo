package name.ulbricht.albedo.e2e;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import javafx.scene.input.KeyCode;

import name.ulbricht.albedo.core.settings.SettingsStore;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/// A user leaves Albedo with unsaved changes in two documents and answers the question for each of them.
final class UnsavedChangesIT {

    private static final String QUESTION = "Do you want to save the changes to %s?";

    @TempDir
    private Path folder;

    @Test
    void leavingAsksForEachDocumentAndLosesNothingWithoutConsent() throws Exception {
        final var first = Files.writeString(this.folder.resolve("first.txt"), "one\n");
        final var second = Files.writeString(this.folder.resolve("second.txt"), "two\n");
        final var albedo = RunningAlbedo.start(this.folder, first, second);
        change(albedo, "first.txt");
        change(albedo, "second.txt");
        final var changedFirst = "xone\n";
        final var changedSecond = "xtwo\n";

        // the first is saved, but the user keeps the second: Albedo stays with both
        albedo.menu("File", "Exit");
        albedo.awaitShown(RunningAlbedo.DIALOG, QUESTION.formatted("first.txt"));
        albedo.click(RunningAlbedo.DIALOG, "Save");
        albedo.awaitShown(RunningAlbedo.DIALOG, QUESTION.formatted("second.txt"));
        assertEquals(changedFirst, Files.readString(first));
        albedo.click(RunningAlbedo.DIALOG, "Cancel");
        albedo.eventually("no dialog", () -> !albedo.shows(RunningAlbedo.DIALOG, "Cancel"));
        albedo.awaitDocument("second.txt");
        assertTrue(albedo.shows(RunningAlbedo.TABS, "first.txt"));
        albedo.awaitEditorText(changedSecond);
        assertEquals("two\n", Files.readString(second));

        // now the user gives up the changes
        albedo.menu("File", "Exit");
        albedo.awaitShown(RunningAlbedo.DIALOG, QUESTION.formatted("second.txt"));
        albedo.click(RunningAlbedo.DIALOG, "Don't Save");
        albedo.awaitEnd();
        assertEquals(changedFirst, Files.readString(first));
        assertEquals("two\n", Files.readString(second));
        assertEquals(List.of(first, second), SettingsStore.user().session().files());
    }

    /// Types a letter at the start of a document that is open.
    private static void change(final RunningAlbedo albedo, final String name) throws Exception {
        albedo.click(RunningAlbedo.TABS, name);
        albedo.awaitDocument(name);
        albedo.clickEditor();
        albedo.press(KeyCode.CONTROL, KeyCode.HOME);
        albedo.type("x");
        albedo.awaitShown(RunningAlbedo.TABS, name + " ●");
    }
}
