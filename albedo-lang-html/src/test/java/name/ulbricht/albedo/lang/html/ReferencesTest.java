package name.ulbricht.albedo.lang.html;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Optional;

import org.junit.jupiter.api.Test;

final class ReferencesTest {

    @Test
    void theTableKnowsTheNamesOfHtml() {
        assertTrue(References.known("amp"));
        assertTrue(References.known("AMP"));
        assertTrue(References.known("euro"));
        assertTrue(References.known("NotNestedGreaterGreater"));
        assertFalse(References.known("Euro"), "upper and lower case count");
        assertFalse(References.known("foo"));
    }

    @Test
    void referencesEndWithASemicolon() {
        assertEquals(Optional.of(new References.Reference(1, 6, Optional.of("amp"))), References.at("x&amp;y", 1));
        assertEquals(Optional.of(new References.Reference(0, 8, Optional.empty())), References.at("&#x20AC;", 0));
        assertEquals(Optional.of(new References.Reference(0, 6, Optional.empty())), References.at("&#169;", 0));
        assertEquals(Optional.empty(), References.at("& x", 0));
        assertEquals(Optional.empty(), References.at("&#;", 0));
        assertEquals(Optional.empty(), References.at("&#xG;", 0));
        assertEquals(Optional.empty(), References.at("&amp", 0));
    }
}
