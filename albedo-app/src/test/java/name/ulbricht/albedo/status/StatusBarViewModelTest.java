package name.ulbricht.albedo.status;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

import name.ulbricht.albedo.core.language.LanguageChoice;
import name.ulbricht.albedo.core.testing.TestLanguage;
import name.ulbricht.albedo.core.text.Encoding;
import name.ulbricht.albedo.core.text.LineSeparator;
import name.ulbricht.albedo.editor.Mark;
import name.ulbricht.albedo.spi.Severity;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

final class StatusBarViewModelTest {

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
    void separators() {
        assertEquals("CRLF", StatusBarViewModel.separator(LineSeparator.CRLF, false));
        assertEquals("Mixed (LF)", StatusBarViewModel.separator(LineSeparator.LF, true));
    }

    @Test
    void languages() {
        final var alpha = TestLanguage.of("alpha");
        assertEquals("Plain Text", StatusBarViewModel.language(new LanguageChoice.Fallback()));
        assertEquals("Plain Text", StatusBarViewModel.language(new LanguageChoice.ByUser(Optional.empty())));
        assertEquals("Test alpha", StatusBarViewModel.language(new LanguageChoice.ByContent(alpha)));
    }

    @Test
    void marks() {
        assertEquals("1 error, no warnings", StatusBarViewModel.marks(List.of(new Mark(0, 0, 1, Severity.ERROR, "e"))));
        assertEquals("2 errors, 1 warning", StatusBarViewModel.marks(List.of(new Mark(0, 0, 1, Severity.ERROR, "e"),
                new Mark(1, 0, 1, Severity.ERROR, "e"), new Mark(2, 0, 1, Severity.WARNING, "w"))));
    }

    @Test
    void encodings() {
        assertEquals("UTF-8", StatusBarViewModel.encoding(Encoding.UTF_8));
        assertEquals("UTF-16LE with BOM", StatusBarViewModel.encoding(new Encoding(StandardCharsets.UTF_16LE, true)));
        assertEquals("ISO-8859-1", StatusBarViewModel.encoding(new Encoding(StandardCharsets.ISO_8859_1, false)));
    }
}
