package name.ulbricht.albedo.lang.xml;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.Test;

final class XmlEscapesTest {

    @Test
    void textAndAttributeValuesGetCharacterReferences() {
        final var encoder = StandardCharsets.ISO_8859_1.newEncoder();
        assertEquals("<a t=\"&#x20AC;\">\u00e4 &#x20AC; &#x1F600;<!-- \u20ac --><![CDATA[\u20ac]]></a>",
                new XmlEscapes().escape(
                        "<a t=\"\u20ac\">\u00e4 \u20ac \uD83D\uDE00<!-- \u20ac --><![CDATA[\u20ac]]></a>", encoder));
    }
}
