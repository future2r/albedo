package name.ulbricht.albedo.ui;

import static name.ulbricht.albedo.FxTesting.onFx;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

import javafx.scene.Node;
import javafx.scene.control.Label;

import name.ulbricht.albedo.Messages;
import name.ulbricht.albedo.core.language.LanguageRegistry;
import name.ulbricht.albedo.core.language.PluginProblem;
import name.ulbricht.albedo.core.language.PluginProblem.Kind;
import name.ulbricht.albedo.core.testing.TestLanguage;

import org.junit.jupiter.api.Test;

final class AboutTest {

    @Test
    void everyKindOfProblemHasAText() {
        for (final var kind : Kind.values()) {
            final var text = AboutViewModel.describe(new PluginProblem(Path.of("plugins", "x.jar"), kind, "detail"));
            assertTrue(text.startsWith("x.jar: "), text);
        }
        assertEquals("x.jar: " + Messages.format("plugin.duplicateLanguage", "alpha"),
                AboutViewModel.describe(new PluginProblem(Path.of("x.jar"), Kind.DUPLICATE_LANGUAGE, "alpha")));
    }

    @Test
    void theLanguagesAndThePluginsThatWereNotLoadedAreListed() throws Exception {
        final var registry = new LanguageRegistry(List.of(TestLanguage.of("alpha")), Optional.of(Path.of("plugins")),
                List.of(new PluginProblem(Path.of("plugins", "broken.jar"), Kind.NO_LANGUAGE, "")));
        // the labels that are shown, in their order
        final var texts = onFx(() -> AboutDialog.pane(registry).getContent().lookupAll(".label").stream()
                .filter(Node::isVisible)
                .map(node -> ((Label) node).getText())
                .toList());
        assertTrue(texts.contains(Messages.get("about.builtIn")), texts.toString());
        assertTrue(texts.contains(Messages.get("about.problems")), texts.toString());
        assertFalse(texts.contains(Messages.get("about.languages.none")), texts.toString());
        assertEquals("broken.jar: " + Messages.get("plugin.noLanguage"), texts.getLast());
    }

    @Test
    void withoutLanguagesAndProblemsTheDialogSaysSo() throws Exception {
        final var texts = onFx(() -> AboutDialog.pane(new LanguageRegistry(List.of())).getContent()
                .lookupAll(".label").stream()
                .filter(Node::isVisible)
                .map(node -> ((Label) node).getText())
                .toList());
        assertEquals(Messages.get("about.languages.none"), texts.getLast());
        assertFalse(texts.contains(Messages.get("about.problems")), texts.toString());
    }
}
