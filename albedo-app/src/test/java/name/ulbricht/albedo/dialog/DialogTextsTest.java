package name.ulbricht.albedo.dialog;

import static name.ulbricht.albedo.FxTesting.onFx;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.Charset;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;

import javafx.scene.control.CheckBox;
import javafx.scene.control.Spinner;

import name.ulbricht.albedo.core.testing.TestLanguage;
import name.ulbricht.albedo.core.text.Unmappable;
import name.ulbricht.albedo.spi.FormatSettings;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

final class DialogTextsTest {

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
    void commonCharsetsComeFirstAndNoneIsMissing() {
        final var names = EncodingDialog.names();
        assertEquals("UTF-8", names.getFirst());
        assertEquals(names.size(), new HashSet<>(names).size(), "no duplicates");
        assertTrue(names.containsAll(Charset.availableCharsets().keySet()));
    }

    @Test
    void theOptionsOfAFormatterBecomeFields() throws Exception {
        final var chosen = onFx(() -> {
            final var form = FormatOptionsDialog.form(List.of(TestLanguage.UPPER, TestLanguage.WIDTH),
                    FormatSettings.defaults().with(TestLanguage.WIDTH, 100), false);
            final var box = (CheckBox) form.fields().getChildren().get(0);
            final var spinner = (Spinner<?>) form.fields().getChildren().get(2);
            assertEquals(100, spinner.getValue());
            box.setSelected(true);
            final var typed = form.values().apply(FormatSettings.defaults());
            // typed without Enter, and not a number
            spinner.getEditor().setText("120");
            final var number = form.values().apply(FormatSettings.defaults());
            spinner.getEditor().setText("many");
            return List.of(typed, number, form.values().apply(FormatSettings.defaults()));
        });
        final var expected = FormatSettings.defaults().with(TestLanguage.UPPER, true);
        assertEquals(List.of(expected.with(TestLanguage.WIDTH, 100), expected.with(TestLanguage.WIDTH, 120),
                expected.with(TestLanguage.WIDTH, 120)), chosen);
    }

    @Test
    void aPrescribedIndentationIsNoted() throws Exception {
        final var shown = onFx(() -> List.of(
                FormatOptionsDialog.form(List.of(TestLanguage.WIDTH), FormatSettings.defaults(), true).pane()
                        .lookup(".format-note").isVisible(),
                FormatOptionsDialog.form(List.of(TestLanguage.WIDTH), FormatSettings.defaults(), false).pane()
                        .lookup(".format-note").isVisible()));
        assertEquals(List.of(true, false), shown);
    }

    @Test
    void unmappableCharactersShowTheirCodePoint() {
        assertEquals("Line 1234, column 5: € (U+20AC)",
                UnmappableDialog.describe(new Unmappable(1234, 5, '€')));
        assertEquals("Line 2, column 1: 𝄞 (U+1D11E)", UnmappableDialog.describe(new Unmappable(2, 1, 0x1D11E)));
    }
}
