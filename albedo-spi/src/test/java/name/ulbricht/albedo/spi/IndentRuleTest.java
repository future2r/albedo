package name.ulbricht.albedo.spi;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

final class IndentRuleTest {

    @Test
    void aRuleGivesWayToAPrescribedUnitUnlessItIsFixed() {
        assertFalse(IndentRule.keep("  ").fixed());
        assertFalse(new IndentRule("\t", _ -> true).fixed());
        final var fixed = IndentRule.fixed("\t");
        assertTrue(fixed.fixed());
        assertEquals("\t", fixed.unit());
        assertFalse(fixed.opens().test("{"));
    }

    @Test
    void aUnitIsBlank() {
        assertThrows(IllegalArgumentException.class, () -> IndentRule.fixed(""));
        assertThrows(IllegalArgumentException.class, () -> IndentRule.fixed("x"));
    }
}
