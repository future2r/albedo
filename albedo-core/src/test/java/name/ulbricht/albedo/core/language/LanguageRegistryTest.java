package name.ulbricht.albedo.core.language;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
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

    @Test
    void languagesWithoutAPluginFolderAreOneBuiltInPlugin() {
        final var registry = new LanguageRegistry(List.of(TestLanguage.of("beta"), TestLanguage.of("alpha")));
        assertEquals(1, registry.plugins().size());
        final var plugin = registry.plugins().getFirst();
        assertTrue(plugin.path().isEmpty());
        assertFalse(plugin.switchable());
        assertEquals(new Plugin.Loaded(), plugin.state());
        assertEquals(List.of("beta", "alpha"), plugin.languages().stream().map(Language::id).toList());
        assertTrue(new LanguageRegistry(List.of()).plugins().isEmpty());
    }

    @Test
    void theLanguagesAndProblemsComeFromThePlugins() {
        final var problem = new PluginProblem(Path.of("broken.jar"), PluginProblem.Kind.UNREADABLE, "bad");
        final var registry = new LanguageRegistry(List.of(
                new Plugin(Optional.of(Path.of("one")), List.of(), List.of(TestLanguage.of("zeta")),
                        new Plugin.Loaded()),
                new Plugin(Optional.of(Path.of("broken.jar")), List.of(), List.of(), new Plugin.Failed(problem)),
                new Plugin(Optional.of(Path.of("off")), List.of(), List.of(), new Plugin.Disabled()),
                new Plugin(Optional.of(Path.of("two")), List.of(), List.of(TestLanguage.of("alpha")),
                        new Plugin.Loaded())), Optional.of(Path.of("plugins")));
        assertEquals(List.of("alpha", "zeta"), registry.languages().stream().map(Language::id).toList());
        assertEquals(List.of(problem), registry.problems());
        assertEquals(4, registry.plugins().size());
    }
}
