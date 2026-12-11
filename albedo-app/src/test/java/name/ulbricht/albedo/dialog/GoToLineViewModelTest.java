package name.ulbricht.albedo.dialog;

import static name.ulbricht.albedo.FxTesting.onFx;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import java.util.Optional;

import javafx.scene.control.ButtonType;
import javafx.scene.control.DialogPane;
import javafx.scene.control.TextField;

import name.ulbricht.albedo.Views;
import name.ulbricht.albedo.dialog.GoToLineDialog.Position;

import org.junit.jupiter.api.Test;

final class GoToLineViewModelTest {

    @Test
    void aLineAndOptionallyAColumn() {
        assertEquals(Optional.of(new Position(12, 1)), GoToLineViewModel.parse(" 12 ", 20));
        assertEquals(Optional.of(new Position(12, 5)), GoToLineViewModel.parse("12:5", 20));
        assertEquals(Optional.of(new Position(3, 7)), GoToLineViewModel.parse("3, 7", 20));
        assertEquals(Optional.empty(), GoToLineViewModel.parse("21", 20));
        assertEquals(Optional.empty(), GoToLineViewModel.parse("0", 20));
        assertEquals(Optional.empty(), GoToLineViewModel.parse("a", 20));
        assertEquals(Optional.empty(), GoToLineViewModel.parse("", 20));
    }

    @Test
    void theFieldStartsAtTheCurrentLineAndOkTakesOnlyALineThatExists() throws Exception {
        final var states = onFx(() -> {
            final var model = new GoToLineViewModel(20, 7);
            final DialogPane pane = Views.load(GoToLineDialog.class, new GoToLineController(model));
            final var ok = pane.lookupButton(ButtonType.OK);
            final var field = (TextField) pane.getContent().lookup(".text-field");
            final var start = List.<Object>of(field.getText(), ok.isDisable());
            field.setText("21");
            final var missing = ok.isDisable();
            field.setText("3:4");
            return List.of(start, List.of(missing, ok.isDisable(), model.positionProperty().get()));
        });
        assertEquals(List.of("7", false), states.get(0));
        assertEquals(List.of(true, false, Optional.of(new Position(3, 4))), states.get(1));
    }
}
