package name.ulbricht.albedo.spi;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.Test;

final class FormatSettingsTest {

    private static final FormatOption<Integer> SPACES = FormatOption.number("indent", "Indent", 2, 0, 16);

    @Test
    void thePrescribedIndentationComesBeforeTheOption() {
        final var settings = FormatSettings.defaults().with(SPACES, 4);
        assertEquals("    ", settings.indentUnit(SPACES));
        assertEquals("\t", settings.withIndent(Optional.of("\t")).indentUnit(SPACES));
        assertEquals(Optional.of("\t"), settings.withIndent(Optional.of("\t")).with(SPACES, 3).indent(),
                "a changed value keeps the indentation");
        assertEquals("  ", FormatSettings.defaults().indentUnit(SPACES));
    }

    @Test
    void anIndentationIsMadeOfSpacesOrTabs() {
        assertThrows(IllegalArgumentException.class, () -> new FormatSettings(Map.of(), Optional.of("")));
        assertThrows(IllegalArgumentException.class, () -> new FormatSettings(Map.of(), Optional.of("x")));
        assertEquals(Optional.empty(), new FormatSettings(Map.of()).indent());
    }
}
