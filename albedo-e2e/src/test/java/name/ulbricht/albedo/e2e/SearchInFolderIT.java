package name.ulbricht.albedo.e2e;

import java.nio.file.Files;
import java.nio.file.Path;

import javafx.scene.input.KeyCode;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/// A user searches the folder and goes from match to match.
final class SearchInFolderIT {

    private static final String SEARCH = "search-view";

    @TempDir
    private Path folder;

    @Test
    void aMatchOpensItsFileAndTheNextOneTheOtherFile() throws Exception {
        Files.writeString(this.folder.resolve("first.txt"), "nothing\na needle\n");
        Files.writeString(this.folder.resolve("second.txt"), "needle\n");
        Files.writeString(this.folder.resolve("third.txt"), "nothing\n");
        final var albedo = RunningAlbedo.start(this.folder);
        albedo.awaitShown(RunningAlbedo.TREE, "first.txt");

        albedo.press(KeyCode.CONTROL, KeyCode.SHIFT, KeyCode.F);
        albedo.type("needle");
        albedo.press(KeyCode.ENTER);
        albedo.awaitShown(SEARCH, "2 matches in 2 files");

        albedo.doubleClick("search-hit", "needle");
        albedo.awaitDocument("first.txt");
        albedo.awaitShown(RunningAlbedo.STATUS_BAR, "Ln 2, Col 9 (6 selected)");
        albedo.press(KeyCode.F4);
        albedo.awaitDocument("second.txt");
        albedo.awaitShown(RunningAlbedo.STATUS_BAR, "Ln 1, Col 7 (6 selected)");

        albedo.exit();
    }
}
