package name.ulbricht.albedo.lang.json;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import name.ulbricht.albedo.spi.FormatException;

import org.junit.jupiter.api.Test;

final class JsonPathTest {

    private static final String TEXT = """
            {
              "servers": [
                {"name": "one", "ports": [80, 443]},
                {"two words": true, "it's": null}
              ]
            }
            """;

    @Test
    void theCaretOnANameOrValueLeadsToItsMemberOrElement() throws FormatException {
        assertEquals("$.servers", at("\"servers\"", 3));
        assertEquals("$.servers[0].name", at("\"one\"", 1));
        assertEquals("$.servers[0].name", at("\"name\"", 2));
        assertEquals("$.servers[0].ports[1]", at("443", 1));
        assertEquals("$.servers[0].ports[0]", at("80", 1));
        assertEquals("$.servers[0].ports[0]", at("80", 0), "at the start of the element");
        assertEquals("$.servers[0].name", at("\"name\"", 0), "at the start of the name");
        assertEquals("$.servers[1]", at("{\"two", 0), "at the start of an object");
        assertEquals("$.servers[0].ports", at("[80", 0));
        assertEquals("$[1]", JsonPath.at("[1, 2]", false, 4));
        assertEquals("$[1]", JsonPath.at("[1,2]", false, 3));
        assertEquals("$[0]", JsonPath.at("[1]", false, 2), "right after the element");
    }

    @Test
    void namesThatAreNoIdentifiersStandInBrackets() throws FormatException {
        assertEquals("$.servers[1]['two words']", at("true", 2));
        assertEquals("$.servers[1]['it\\'s']", at("null", 2));
        assertEquals("$['a\\\\b']", JsonPath.at("{\"a\\\\b\": 1}", false, 8));
    }

    @Test
    void betweenMembersOrOnABracketThePathLeadsToTheContainer() throws FormatException {
        assertEquals("$", path(0));
        assertEquals("$", path(1), "after the opening bracket");
        assertEquals("$.servers[0]", path(TEXT.indexOf("\"ports\"") - 1), "after a comma");
        assertEquals("$.servers", path(TEXT.indexOf("[\n") + 1), "inside the array, before an element");
        assertEquals("$.servers[1]", path(TEXT.indexOf("null}") + 5), "after the closing bracket of an element");
        assertEquals("$", JsonPath.at("[]", false, 1));
        assertEquals("$", JsonPath.at("", false, 0));
    }

    @Test
    void onlyAnErrorBeforeTheCaretMatters() throws FormatException {
        final var text = "{\"a\": [1, 2], \"b\": oops}";
        assertEquals("$.a[1]", JsonPath.at(text, false, text.indexOf('2') + 1));
        final var error = assertThrows(FormatException.class, () -> JsonPath.at(text, false, text.length()));
        assertEquals(text.indexOf("oops"), error.offset());
    }

    @Test
    void commentsAreSkippedWhereTheyAreAllowed() throws FormatException {
        final var text = "{ // first\n  \"a\": /* value */ [1, /* x */ 2]\n}";
        assertEquals("$.a[1]", JsonPath.at(text, true, text.indexOf('2') + 1));
        assertThrows(FormatException.class, () -> JsonPath.at(text, false, text.indexOf('2')));
    }

    // the path at a piece of the text, with the caret that many characters into it
    private static String at(final String piece, final int into) throws FormatException {
        return path(TEXT.indexOf(piece) + into);
    }

    private static String path(final int caret) throws FormatException {
        return JsonPath.at(TEXT, false, caret);
    }
}
