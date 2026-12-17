package name.ulbricht.albedo.dialog;

import static name.ulbricht.albedo.FxTesting.onFx;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.Charset;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;

import javafx.beans.property.SimpleBooleanProperty;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Spinner;
import javafx.scene.layout.GridPane;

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
        final var names = EncodingDialog.names(false);
        assertEquals("UTF-8", names.getFirst());
        assertEquals(names.size(), new HashSet<>(names).size(), "no duplicates");
        assertTrue(names.containsAll(Charset.availableCharsets().keySet()));
    }

    @Test
    void forWritingOnlyCharsetsThatCanEncodeAreOffered() {
        final var names = EncodingDialog.names(true);
        assertEquals("UTF-8", names.getFirst());
        assertEquals(List.of(), names.stream().filter(name -> !Charset.forName(name).canEncode()).toList());
        assertEquals(Charset.availableCharsets().values().stream().filter(Charset::canEncode).count(), names.size());
    }

    @Test
    void theOptionsOfAFormatterBecomeFields() throws Exception {
        final var chosen = onFx(() -> {
            final var model = new FormatOptionsViewModel(List.of(TestLanguage.UPPER, TestLanguage.WIDTH),
                    FormatSettings.defaults().with(TestLanguage.WIDTH, 100));
            final var grid = new GridPane();
            final var form = new FormatOptionsForm(grid, model, new SimpleBooleanProperty());
            final var box = (CheckBox) grid.getChildren().get(0);
            final var spinner = (Spinner<?>) grid.getChildren().get(2);
            assertEquals(100, spinner.getValue());
            box.setSelected(true);
            form.commit();
            final var typed = model.apply(FormatSettings.defaults());
            // typed without Enter, and not a number
            spinner.getEditor().setText("120");
            form.commit();
            final var number = model.apply(FormatSettings.defaults());
            spinner.getEditor().setText("many");
            form.commit();
            final var word = model.apply(FormatSettings.defaults());
            spinner.getEditor().setText("");
            form.commit();
            final var emptied = model.apply(FormatSettings.defaults());
            assertEquals("120", spinner.getEditor().getText());
            // a field that loses the focus takes the empty text itself
            spinner.getEditor().setText("");
            spinner.commitValue();
            assertEquals(FormatSettings.defaults().with(TestLanguage.UPPER, true),
                    model.apply(FormatSettings.defaults()));
            return List.of(typed, number, word, emptied);
        });
        final var expected = FormatSettings.defaults().with(TestLanguage.UPPER, true);
        assertEquals(List.of(expected.with(TestLanguage.WIDTH, 100), expected.with(TestLanguage.WIDTH, 120),
                expected.with(TestLanguage.WIDTH, 120), expected.with(TestLanguage.WIDTH, 120)), chosen);
    }

    @Test
    void unmappableCharactersShowTheirCodePoint() {
        assertEquals("Line 1234, column 5: € (U+20AC)",
                UnmappableDialog.describe(new Unmappable(1234, 5, '€')));
        assertEquals("Line 2, column 1: 𝄞 (U+1D11E)", UnmappableDialog.describe(new Unmappable(2, 1, 0x1D11E)));
    }
}
