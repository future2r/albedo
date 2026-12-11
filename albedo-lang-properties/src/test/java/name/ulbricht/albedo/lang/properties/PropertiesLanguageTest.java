package name.ulbricht.albedo.lang.properties;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import java.util.Set;

import name.ulbricht.albedo.spi.Language;

import org.junit.jupiter.api.Test;

final class PropertiesLanguageTest {

    @Test
    void isProvidedAsService() {
        // The module descriptor names the class as provider of the service
        final var provides = PropertiesLanguage.class.getModule().getDescriptor().provides();
        assertEquals(1, provides.size());
        final var service = provides.iterator().next();
        assertEquals(Language.class.getName(), service.service());
        assertEquals(List.of(PropertiesLanguage.class.getName()), service.providers());
    }

    @Test
    void claimsItsExtensions() {
        assertEquals(Set.of("properties"), new PropertiesLanguage().extensions());
    }
}
