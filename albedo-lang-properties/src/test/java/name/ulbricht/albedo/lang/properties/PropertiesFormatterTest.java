package name.ulbricht.albedo.lang.properties;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.io.StringReader;
import java.util.List;
import java.util.Optional;
import java.util.Properties;

import name.ulbricht.albedo.spi.FormatSettings;

import org.junit.jupiter.api.Test;

final class PropertiesFormatterTest {

    private final PropertiesFormatter formatter = new PropertiesFormatter();

    @Test
    void oneSeparatorStyleAndNoLeadingWhiteSpace() {
        assertEquals("# comment\n\na = 1\nlonger = two words \nempty =\n",
                this.formatter.format("   # comment   \n  \n  a:1\nlonger   two words \nempty\n",
                        FormatSettings.defaults()));
    }

    @Test
    void continuedLinesAreIndentedEvenly() {
        assertEquals("list = one, \\\n    two, \\\n    three\nnext = \\\n    value",
                this.formatter.format("list=one, \\\n two, \\\n          three\nnext \\\n value",
                        FormatSettings.defaults()));
        assertEquals("a = x\\\n  y", this.formatter.format("a=x\\\ny",
                FormatSettings.defaults().with(PropertiesFormatter.INDENT, 2)));
        assertEquals("a = x\\\n\ty", this.formatter.format("a=x\\\ny",
                FormatSettings.defaults().withIndent(Optional.of("\t"))));
    }

    @Test
    void separatorsOfABlockAreAligned() {
        final var settings = FormatSettings.defaults().with(PropertiesFormatter.ALIGN, true);
        assertEquals("a      = 1\nlonger = 2\n\nb = 3", this.formatter.format("a=1\nlonger=2\n\nb=3", settings));
    }

    @Test
    void aBackslashAloneOnALineJoinsNothing() throws IOException {
        for (final var text : List.of("\\\n\t", "\\\n\n", "\\\n\nb=1", "\\\n# comment\nb=1", "\\\n\\\n \nb=1",
                "\\\nb=1", "\\", "\\\n", "a=1\n\\", "a=1\n\\\n")) {
            final var formatted = this.formatter.format(text, FormatSettings.defaults());
            assertEquals(load(text), load(formatted), text);
            assertEquals(formatted, this.formatter.format(formatted, FormatSettings.defaults()), text);
        }
    }

    @Test
    void whatAProgramReadsStaysTheSame() throws IOException {
        final var text = """
                # Greetings
                greeting   Hello, World!\\u0020
                multi : first \\
                   second \\\\
                key\\ with\\ spaces=value
                key\\=equals:value
                empty
                ke\\
                  y = split key
                trailing = space\\\s
                path = C:\\\\temp
                \\#not = a comment
                continued = \\

                after = blank
                """;
        final var formatted = this.formatter.format(text, FormatSettings.defaults()
                .with(PropertiesFormatter.ALIGN, true));
        assertEquals(load(text), load(formatted));
        assertEquals(formatted, this.formatter.format(formatted, FormatSettings.defaults()
                .with(PropertiesFormatter.ALIGN, true)), "formatting twice changes nothing");
    }

    private static Properties load(final String text) throws IOException {
        final var properties = new Properties();
        properties.load(new StringReader(text));
        return properties;
    }
}
