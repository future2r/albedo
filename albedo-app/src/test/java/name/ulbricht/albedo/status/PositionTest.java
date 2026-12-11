package name.ulbricht.albedo.status;

import static name.ulbricht.albedo.FxTesting.onFx;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Locale;

import name.ulbricht.albedo.editor.EditorView;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import jfx.incubator.scene.control.richtext.TextPos;

final class PositionTest {

    private Locale locale;

    @BeforeEach
    void english() {
        this.locale = Locale.getDefault();
        Locale.setDefault(Locale.ROOT);
    }

    @AfterEach
    void restore() {
        Locale.setDefault(this.locale);
    }

    @Test
    void positionAndSelectionAreCountedFromOne() throws Exception {
        final var texts = onFx(() -> {
            final var editor = new EditorView();
            editor.load("first\nsecond\nthird");
            final var area = editor.area();
            area.select(TextPos.ofLeading(1, 2));
            final var caret = StatusBarViewModel.position(area, area.getSelection());
            area.select(TextPos.ofLeading(0, 3), TextPos.ofLeading(2, 1));
            final var lines = StatusBarViewModel.position(area, area.getSelection());
            area.select(TextPos.ofLeading(1, 1), TextPos.ofLeading(1, 4));
            return new String[] {caret, lines, StatusBarViewModel.position(area, area.getSelection())};
        });
        assertEquals("Ln 2, Col 3", texts[0]);
        assertEquals("Ln 3, Col 2 (11 selected)", texts[1]);
        assertEquals("Ln 2, Col 5 (3 selected)", texts[2]);
    }
}
