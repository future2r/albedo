package name.ulbricht.albedo.core.editorconfig;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

final class EditorConfigFileTest {

    @Test
    void theRootIsTakenFromThePreamble() {
        assertTrue(EditorConfigFile.parse("root = TRUE\n[*]\n").root());
        assertFalse(EditorConfigFile.parse("[*]\nroot = true\n").root(), "only in the preamble");
        assertFalse(EditorConfigFile.parse("").root());
    }

    @Test
    void sectionsKeepTheirPropertiesInOrder() {
        final var file = EditorConfigFile.parse("""
                ﻿# comment
                ; another comment
                root=true

                [*]
                Indent_Style = Space
                  indent_size=4\s\s
                not a property
                = no key

                [*.md]
                trim_trailing_whitespace = false
                """.replace("\n", "\r\n"));
        assertTrue(file.root());
        assertEquals(2, file.sections().size());
        assertEquals(Map.of("indent_style", "Space", "indent_size", "4"), file.sections().get(0).pairs());
        assertEquals(List.of("indent_style", "indent_size"), List.copyOf(file.sections().get(0).pairs().keySet()));
        assertTrue(file.sections().get(1).matches("doc/a.md"));
        assertFalse(file.sections().get(1).matches("a.txt"));
    }

    @Test
    void anEmptySectionHeaderIsSkipped() {
        final var file = EditorConfigFile.parse("[]\nkey = value\n[*]\nother = 1\n");
        assertEquals(1, file.sections().size());
        assertEquals(Map.of("other", "1"), file.sections().getFirst().pairs());
    }
}
