package name.ulbricht.albedo.lang.xml;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import java.util.Set;

import name.ulbricht.albedo.spi.Language;

import org.junit.jupiter.api.Test;

final class XmlLanguageTest {

    @Test
    void isProvidedAsService() {
        // The module descriptor names the class as provider of the service
        final var provides = XmlLanguage.class.getModule().getDescriptor().provides();
        assertEquals(1, provides.size());
        final var service = provides.iterator().next();
        assertEquals(Language.class.getName(), service.service());
        assertEquals(List.of(XmlLanguage.class.getName()), service.providers());
    }

    @Test
    void claimsItsExtensions() {
        assertEquals(Set.of("xml", "xsd", "xsl", "xslt", "svg", "pom"), new XmlLanguage().extensions());
    }
}
