package name.ulbricht.albedo.lang.xml;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.Optional;

import name.ulbricht.albedo.spi.FormatException;
import name.ulbricht.albedo.spi.FormatSettings;

import org.junit.jupiter.api.Test;

final class XmlFormatterTest {

    private final XmlFormatter formatter = new XmlFormatter();

    @Test
    void everyItemOnALineOfItsOwn() throws FormatException {
        assertEquals("""
                <?xml version="1.0"?>
                <!-- people -->
                <people>
                  <person id="1">
                    <name>Ada</name>
                    <tags/>
                    <empty>  </empty>
                    <space> </space>
                  </person>

                  <person id="2"/>
                </people>
                """, this.formatter.format("<?xml version=\"1.0\"?><!-- people --><people>\n\n<person id=\"1\">"
                + "<name>Ada</name>  <tags/><empty>  </empty><space> </space></person>\n\n  "
                + "<person id=\"2\"/></people>\n",
                FormatSettings.defaults()));
    }

    @Test
    void contentWithTextStaysAsItIs() throws FormatException {
        assertEquals("<doc>\n    <p>Some <b>bold</b>\n   text</p>\n    <pre xml:space=\"preserve\">\n  <x/>\n</pre>\n"
                + "    <c><![CDATA[ <raw> ]]></c>\n</doc>",
                this.formatter.format("<doc><p>Some <b>bold</b>\n   text</p><pre xml:space=\"preserve\">\n  <x/>\n"
                        + "</pre><c><![CDATA[ <raw> ]]></c></doc>",
                        FormatSettings.defaults().with(XmlFormatter.INDENT, 4)));
        assertEquals("<a>\n\t<b/>\n</a>", this.formatter.format("<a><b/></a>",
                FormatSettings.defaults().withIndent(Optional.of("\t"))));
    }

    @Test
    void referencesAndTheDocumentTypeStay() throws FormatException {
        final var text = "<!DOCTYPE a [\n<!ENTITY c \"&#169;\">\n]>\n<a>\n  <b>&c; &amp; &#x20AC;</b>\n</a>\n";
        assertEquals(text, this.formatter.format(text, FormatSettings.defaults()));
    }

    @Test
    void aTextThatIsNotWellFormedIsNotFormatted() {
        final var problem = assertThrows(FormatException.class,
                () -> this.formatter.format("<a>\n<b>\n</a>", FormatSettings.defaults()));
        assertEquals(2, "<a>\n<b>\n</a>".substring(0, problem.offset()).chars().filter(c -> c == '\n').count());
    }

    @Test
    void deeplyNestedElementsAreFormatted() throws FormatException {
        final var text = "<a>".repeat(150) + "</a>".repeat(150);
        final var formatted = this.formatter.format(text, FormatSettings.defaults());
        assertEquals(299, formatted.lines().count());
        assertEquals("  ".repeat(149) + "<a></a>", formatted.lines().skip(149).findFirst().orElseThrow());
    }

    @Test
    void instructionsInTheSubsetStay() throws FormatException {
        assertEquals("<!DOCTYPE a [<?x ]?>]>\n<a/>",
                this.formatter.format("<!DOCTYPE a [<?x ]?>]><a/>", FormatSettings.defaults()));
        assertEquals("<!DOCTYPE a [<?n don't?>]>\n<a>\n  <b/>\n</a>",
                this.formatter.format("<!DOCTYPE a [<?n don't?>]><a><b/></a>", FormatSettings.defaults()));
    }

    @Test
    void onlyXmlWhiteSpaceIsLeftOut() throws FormatException {
        assertEquals("<a>　<b/></a>", this.formatter.format("<a>　<b/></a>", FormatSettings.defaults()));
        assertEquals("<a> <b/> </a>",
                this.formatter.format("<a> <b/> </a>", FormatSettings.defaults()));
    }

    @Test
    void formattingTwiceChangesNothing() throws FormatException {
        final var once = this.formatter.format("<a><!--x--><b c=\"1\"\n   d=\"2\"><e/></b><f>g</f></a>",
                FormatSettings.defaults());
        assertEquals(once, this.formatter.format(once, FormatSettings.defaults()));
    }
}
