package name.ulbricht.albedo.lang.json;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;
import java.util.Optional;

import name.ulbricht.albedo.spi.FormatException;
import name.ulbricht.albedo.spi.FormatSettings;

import org.junit.jupiter.api.Test;

final class JsonFormatterTest {

    private final JsonFormatter json = new JsonFormatter(false);
    private final JsonFormatter jsonc = new JsonFormatter(true);

    @Test
    void oneMemberPerLineIndentedByItsDepth() throws FormatException {
        assertEquals("""
                {
                  "a": [
                    1,
                    2
                  ],
                  "b": {},
                  "c": []
                }
                """, this.json.format("{\"a\":[1,2],\"b\" : { },\n\"c\":[]}\n", FormatSettings.defaults()));
        assertEquals("[\n    true\n]", this.json.format("[true]",
                FormatSettings.defaults().with(JsonFormatter.INDENT, 4)));
        assertEquals("[\n\ttrue\n]", this.json.format("[true]",
                FormatSettings.defaults().with(JsonFormatter.INDENT, 4).withIndent(Optional.of("\t"))),
                "a prescribed indentation comes first");
    }

    @Test
    void aValueOtherThanAnObjectOrArrayMayStandAtTheTop() throws FormatException {
        assertEquals("\"x\"", this.json.format(" \"x\" ", FormatSettings.defaults()));
        assertEquals("1\n", this.json.format("1\n", FormatSettings.defaults()));
        assertEquals("null", this.json.format("null", FormatSettings.defaults()));
    }

    @Test
    void compactIsOneLineWithoutSpaces() throws FormatException {
        assertEquals("{\"a\":[1,2],\"b\":{\"c\":null}}", this.json.format(
                "{\n  \"a\": [1, 2],\n  \"b\": {\"c\": null}\n}",
                FormatSettings.defaults().with(JsonFormatter.COMPACT, true)));
    }

    @Test
    void blankLinesBetweenMembersAndCommentsStay() throws FormatException {
        assertEquals("""
                // settings
                {
                  "a": 1, // one

                  /* the second */
                  "b": /* inline */ 2
                }
                """, this.jsonc.format("// settings\n{\"a\":1, // one\n\n  /* the second */\n\"b\":/* inline */2}\n",
                FormatSettings.defaults()));
    }

    @Test
    void noBlankLinesRightInsideBrackets() throws FormatException {
        assertEquals("[\n  1,\n\n  2\n]", this.json.format("[\n\n1,\n\n2\n\n]", FormatSettings.defaults()));
    }

    @Test
    void aTextWithAnErrorIsNotFormatted() {
        final var problem = assertThrows(FormatException.class,
                () -> this.json.format("{\"a\": 1 \"b\": 2}", FormatSettings.defaults()));
        assertEquals(8, problem.offset());
        assertThrows(FormatException.class, () -> this.json.format("// c\n{}", FormatSettings.defaults()),
                "comments are errors in JSON");
    }

    @Test
    void compactCommentsStandApartFromWhatIsBeforeThem() throws FormatException {
        final var compact = FormatSettings.defaults().with(JsonFormatter.COMPACT, true);
        assertEquals("1 // e\n", this.jsonc.format("1\n  // e\n", compact));
        assertEquals("// head\n[1, /* two */ 2 // e\n]",
                this.jsonc.format("// head\n[\n1,\n/* two */\n2\n// e\n]", compact));
        for (final var text : List.of("1\n  // e\n", "[\n/* a */\n/* b */ 1\n/* c */\n,2\n/* d */]",
                "{\n// a\n\"b\"\n/* c */\n:1}")) {
            final var once = this.jsonc.format(text, compact);
            assertEquals(once, this.jsonc.format(once, compact));
        }
    }

    @Test
    void formattingTwiceChangesNothing() throws FormatException {
        final var once = this.jsonc.format("{\"a\":[1,{\"b\":[]}],/*x*/\"c\":\"d\" // e\n}", FormatSettings.defaults());
        assertEquals(once, this.jsonc.format(once, FormatSettings.defaults()));
    }
}
