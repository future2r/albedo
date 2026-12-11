package name.ulbricht.albedo.dialog;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.Charset;
import java.util.HashSet;
import java.util.Locale;

import name.ulbricht.albedo.core.text.Unmappable;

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
    void unmappableCharactersShowTheirCodePoint() {
        assertEquals("Line 1234, column 5: € (U+20AC)",
                UnmappableDialog.describe(new Unmappable(1234, 5, '€')));
        assertEquals("Line 2, column 1: 𝄞 (U+1D11E)", UnmappableDialog.describe(new Unmappable(2, 1, 0x1D11E)));
    }
}
