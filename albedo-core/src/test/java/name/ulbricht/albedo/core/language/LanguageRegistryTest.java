package name.ulbricht.albedo.core.language;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Optional;

import name.ulbricht.albedo.core.testing.TestLanguage;
import name.ulbricht.albedo.spi.Language;

import org.junit.jupiter.api.Test;

final class LanguageRegistryTest {

    @Test
    void languagesAreOrderedById() {
        final var registry = new LanguageRegistry(
                List.of(TestLanguage.of("zeta"), TestLanguage.of("alpha"), TestLanguage.of("mu")));
        assertEquals(List.of("alpha", "mu", "zeta"), registry.languages().stream().map(Language::id).toList());
    }

    @Test
    void findsALanguageById() {
        final var mu = TestLanguage.of("mu");
        final var registry = new LanguageRegistry(List.of(TestLanguage.of("alpha"), mu));
        assertEquals(Optional.of(mu), registry.byId("mu"));
        assertTrue(registry.byId("other").isEmpty());
    }

    @Test
    void refusesTwoLanguagesWithTheSameId() {
        final var languages = List.of(TestLanguage.of("alpha"), TestLanguage.of("alpha"));
        assertThrows(IllegalArgumentException.class, () -> new LanguageRegistry(languages));
    }

    @Test
    void loadsWithoutLanguageModules() {
        // The core alone has no providers on its module path
        assertTrue(LanguageRegistry.load().languages().isEmpty());
    }
}
