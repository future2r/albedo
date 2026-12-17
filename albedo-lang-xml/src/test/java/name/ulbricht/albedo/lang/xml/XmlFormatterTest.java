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
    void anElementMayHaveAnyNumberOfAttributes() throws FormatException {
        final var tag = new StringBuilder("<b");
        for (var i = 0; i < 1000; i++) {
            tag.append(" a").append(i).append("=\"\"");
        }
        tag.append("/>");
        assertEquals("<a>\n  " + tag + "\n</a>",
                this.formatter.format("<a>" + tag + "</a>", FormatSettings.defaults()));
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
        assertEquals("<a>\u3000<b/></a>", this.formatter.format("<a>\u3000<b/></a>", FormatSettings.defaults()));
        assertEquals("<a>\u2028<b/>\u00A0</a>",
                this.formatter.format("<a>\u2028<b/>\u00A0</a>", FormatSettings.defaults()));
    }

    @Test
    void formattingTwiceChangesNothing() throws FormatException {
        final var once = this.formatter.format("<a><!--x--><b c=\"1\"\n   d=\"2\"><e/></b><f>g</f></a>",
                FormatSettings.defaults());
        assertEquals(once, this.formatter.format(once, FormatSettings.defaults()));
    }

    @Test
    void compactLeavesOutTheWhiteSpaceBetweenItems() throws FormatException {
        assertEquals("<?xml version=\"1.0\"?><!-- people --><people><person id=\"1\"><name>Ada</name><tags/>"
                + "</person><person id=\"2\"/></people>\n",
                compact("<?xml version=\"1.0\"?>\n<!-- people -->\n<people>\n\n  <person id=\"1\">\n"
                        + "    <name>Ada</name>\n    <tags />\n  </person>\n"
                        + "  <person id = \"2\"\n     />\n</people>\n"));
        assertEquals("<a/>", compact("  <a/>  "), "no line separator at the end if the text has none");
    }

    @Test
    void compactWritesTagsWithLittleWhiteSpaceButKeepsTheirValues() throws FormatException {
        assertEquals("<a b=\"1\" c='x  y'/>", compact("<a\n   b = \"1\"\n\tc='x  y'  />"));
        assertEquals("<a d=\"&#10; >\"></a>", compact("<a  d=\"&#10; >\" ></a >"));
        assertEquals("<b/>", Markup.normalizeTag("<b />"));
        assertEquals("</b>", Markup.normalizeTag("</b\n>"));
    }

    @Test
    void compactKeepsContentWithTextCommentsAndTheDocumentType() throws FormatException {
        final var text = "<!DOCTYPE a [\n<!ENTITY c \"&#169;\">\n]>\n<a>\n  <!-- note -->\n  <p>Some <b>bold</b>\n"
                + "   text &c;</p>\n  <pre xml:space=\"preserve\">\n  <x/>\n</pre>\n  <c><![CDATA[ <raw> ]]></c>\n"
                + "  <e>  </e>\n</a>";
        assertEquals("<!DOCTYPE a [\n<!ENTITY c \"&#169;\">\n]><a><!-- note --><p>Some <b>bold</b>\n   text &c;</p>"
                + "<pre xml:space=\"preserve\">\n  <x/>\n</pre><c><![CDATA[ <raw> ]]></c><e>  </e></a>", compact(text));
    }

    @Test
    void compactKeepsSpacesWithinALineThatMaySeparateWords() throws FormatException {
        assertEquals("<doc><p><b>very</b> <i>good</i></p><q><b>a</b><i>b</i></q></doc>",
                compact("<doc>\n  <p><b>very</b> <i>good</i></p>\n  <q>\n    <b>a</b>\n    <i>b</i>\n  </q>\n</doc>"));
        assertEquals("<a/><!-- x -->", compact("<a/>  <!-- x -->"), "outside of the root nothing counts");
    }

    @Test
    void compactIgnoresTheIndentationAndChangesNothingTheSecondTime() throws FormatException {
        final var settings = FormatSettings.defaults().with(XmlFormatter.COMPACT, true).with(XmlFormatter.INDENT, 8)
                .withIndent(Optional.of("\t"));
        final var once = this.formatter.format("<a>\n  <b c=\"1\"\n     d=\"2\">\n    <e/>\n  </b>\n</a>\n", settings);
        assertEquals("<a><b c=\"1\" d=\"2\"><e/></b></a>\n", once);
        assertEquals(once, this.formatter.format(once, settings));
        assertEquals(this.formatter.format(once, FormatSettings.defaults()),
                this.formatter.format("<a>\n  <b c=\"1\" d=\"2\">\n    <e/>\n  </b>\n</a>\n",
                        FormatSettings.defaults()),
                "formatting the compact text gives the same as formatting the original");
    }

    @Test
    void compactDoesNotChangeATextThatIsNotWellFormed() {
        final var problem = assertThrows(FormatException.class, () -> compact("<a>\n<b>\n</a>"));
        assertEquals(2, "<a>\n<b>\n</a>".substring(0, problem.offset()).chars().filter(c -> c == '\n').count());
    }

    private String compact(final String text) throws FormatException {
        return this.formatter.format(text, FormatSettings.defaults().with(XmlFormatter.COMPACT, true));
    }
}
