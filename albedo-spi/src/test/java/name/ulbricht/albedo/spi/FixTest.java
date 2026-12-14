package name.ulbricht.albedo.spi;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

final class FixTest {

    @Test
    void theFactoriesMakeOneChange() {
        assertEquals(List.of(new Fix.Replacement(2, 0, ",")), Fix.insert("Insert", 2, ",").replacements());
        assertEquals(List.of(new Fix.Replacement(2, 3, "")), Fix.delete("Delete", 2, 3).replacements());
        assertEquals(List.of(new Fix.Replacement(2, 3, "x")), Fix.replace("Replace", 2, 3, "x").replacements());
    }

    @Test
    void changesAreOrderedAndDoNotOverlap() {
        new Fix("Two", List.of(new Fix.Replacement(0, 2, "a"), new Fix.Replacement(2, 1, "b")));
        assertThrows(IllegalArgumentException.class,
                () -> new Fix("Overlap", List.of(new Fix.Replacement(0, 3, "a"), new Fix.Replacement(2, 1, "b"))));
        assertThrows(IllegalArgumentException.class,
                () -> new Fix("Unordered", List.of(new Fix.Replacement(5, 0, "a"), new Fix.Replacement(2, 0, "b"))));
        assertThrows(IllegalArgumentException.class, () -> new Fix("None", List.of()));
        assertThrows(IllegalArgumentException.class, () -> new Fix.Replacement(-1, 0, ""));
        assertThrows(IllegalArgumentException.class, () -> new Fix.Replacement(0, -1, ""));
    }

    @Test
    void theChangesAreCopied() {
        final var changes = new ArrayList<Fix.Replacement>();
        changes.add(new Fix.Replacement(0, 0, "a"));
        final var fix = new Fix("Copy", changes);
        changes.clear();
        assertEquals(1, fix.replacements().size());
    }

    @Test
    void aDiagnosticWithoutFixesHasNone() {
        final var diagnostic = new Diagnostic(1, 2, Severity.ERROR, "Problem");
        assertEquals(List.of(), diagnostic.fixes());
        final var fix = Fix.delete("Delete", 1, 2);
        final var fixed = diagnostic.withFixes(fix);
        assertEquals(List.of(fix), fixed.fixes());
        assertEquals(diagnostic.message(), fixed.message());
    }
}
