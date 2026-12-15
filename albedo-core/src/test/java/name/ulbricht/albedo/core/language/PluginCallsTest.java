package name.ulbricht.albedo.core.language;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import org.junit.jupiter.api.Test;

import name.ulbricht.albedo.core.testing.TestLanguage;
import name.ulbricht.albedo.spi.EditingRules;
import name.ulbricht.albedo.spi.Formatter;
import name.ulbricht.albedo.spi.Highlighter;
import name.ulbricht.albedo.spi.Language;

class PluginCallsTest {

    @Test
    void returnsWhatTheModuleReturns() {
        final var language = TestLanguage.of("test");
        assertEquals(language.displayName(), PluginCalls.displayName(language));
        assertEquals(language.extensions(), PluginCalls.extensions(language));
        assertEquals(language.defaultCharset(), PluginCalls.defaultCharset(language));
        assertEquals(language.editingRules().brackets(), PluginCalls.editingRules(language).brackets());
    }

    @Test
    void aModuleThatFailsGivesNothing() {
        final var language = new Failing();
        assertEquals("failing", PluginCalls.displayName(language));
        assertEquals(Set.of(), PluginCalls.extensions(language));
        assertEquals(StandardCharsets.UTF_8, PluginCalls.defaultCharset(language));
        assertEquals(Optional.empty(), PluginCalls.highlighter(language));
        assertEquals(Optional.empty(), PluginCalls.formatter(language));
        assertEquals(List.of(), PluginCalls.formatOptions(language));
        assertEquals(EditingRules.NONE, PluginCalls.editingRules(language));
    }

    /// A language that fails wherever it is asked for more than its identifier.
    private static final class Failing implements Language {

        @Override
        public String id() {
            return "failing";
        }

        @Override
        public String displayName() {
            return null;
        }

        @Override
        public Set<String> extensions() {
            throw new IllegalStateException("extensions");
        }

        @Override
        public Charset defaultCharset() {
            throw new IllegalStateException("defaultCharset");
        }

        @Override
        public Optional<Highlighter> highlighter() {
            throw new IllegalStateException("highlighter");
        }

        @Override
        public Optional<Formatter> formatter() {
            throw new IllegalStateException("formatter");
        }

        @Override
        public EditingRules editingRules() {
            throw new IllegalStateException("editingRules");
        }
    }
}
