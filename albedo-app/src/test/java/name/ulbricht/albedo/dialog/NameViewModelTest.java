package name.ulbricht.albedo.dialog;

import static name.ulbricht.albedo.FxTesting.onFx;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;

import javafx.scene.control.ButtonType;
import javafx.scene.control.DialogPane;

import name.ulbricht.albedo.Views;

import org.junit.jupiter.api.Test;

final class NameViewModelTest {

    @Test
    void theNameWithoutItsExtensionIsSelected() {
        assertEquals(5, NameViewModel.stem("notes.txt"));
        assertEquals(11, NameViewModel.stem("archive.tar.gz"));
        assertEquals(10, NameViewModel.stem(".gitignore"));
        assertEquals(6, NameViewModel.stem("folder"));
    }

    @Test
    void onlyANewNameAFileCanHaveIsTaken() throws Exception {
        final var states = onFx(() -> {
            final var model = new NameViewModel("notes.txt");
            final DialogPane pane = Views.load(NameDialog.class, new NameController(model));
            final var ok = pane.lookupButton(ButtonType.OK);
            final var hint = pane.getContent().lookup(".name-hint");
            final var unchanged = List.of(ok.isDisable(), hint.isVisible());
            model.nameProperty().set("a/b");
            final var invalid = List.of(ok.isDisable(), hint.isVisible());
            model.nameProperty().set("ideas.txt");
            final var valid = List.of(ok.isDisable(), hint.isVisible());
            model.nameProperty().set("");
            return List.of(unchanged, invalid, valid, List.of(ok.isDisable(), hint.isVisible()));
        });
        assertEquals(List.of(true, false), states.get(0), "unchanged");
        assertEquals(List.of(true, true), states.get(1), "not a name");
        assertEquals(List.of(false, false), states.get(2), "a new name");
        assertEquals(List.of(true, false), states.get(3), "empty: no hint");
    }
}
