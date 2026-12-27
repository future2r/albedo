package name.ulbricht.albedo.ui;

import static name.ulbricht.albedo.FxTesting.onFx;
import static name.ulbricht.albedo.FxTesting.runOnFx;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;

import javafx.scene.control.Hyperlink;
import javafx.scene.control.Label;

import name.ulbricht.albedo.Messages;
import name.ulbricht.albedo.core.language.LanguageRegistry;
import name.ulbricht.albedo.core.language.Plugin;
import name.ulbricht.albedo.core.language.PluginProblem;
import name.ulbricht.albedo.core.language.PluginProblem.Kind;
import name.ulbricht.albedo.core.testing.TestLanguage;

import org.junit.jupiter.api.Test;

final class AboutTest {

    @Test
    void theSummaryCountsLanguagesAndPluginsAndThoseThatWereNotLoaded() {
        final var folder = Path.of("plugins");
        final var registry = new LanguageRegistry(List.of(
                new Plugin(Optional.of(folder.resolve("one.jar")), List.of(),
                        List.of(TestLanguage.of("alpha"), TestLanguage.of("beta")), new Plugin.Loaded()),
                new Plugin(Optional.of(folder.resolve("off.jar")), List.of(), List.of(), new Plugin.Disabled()),
                new Plugin(Optional.of(folder.resolve("broken.jar")), List.of(), List.of(),
                        new Plugin.Failed(new PluginProblem(folder.resolve("broken.jar"), Kind.NO_LANGUAGE, "")))),
                Optional.of(folder));
        final var model = new AboutViewModel(registry);
        assertEquals(Messages.format("about.summary.problems", Messages.format("about.summary", 2, 1L), 1),
                model.summary());
        assertTrue(model.problems());

        final var plain = new AboutViewModel(new LanguageRegistry(List.of(TestLanguage.of("alpha"))));
        assertEquals(Messages.format("about.summary.builtIn", 1), plain.summary(),
                "without a plugin folder the languages are built in, not a plugin");
    }

    @Test
    void theDialogShowsTheSummaryAndLinksToThePlugins() throws Exception {
        final var opened = new AtomicBoolean();
        final var pane = onFx(() -> AboutDialog.pane(new LanguageRegistry(List.of()), () -> opened.set(true)));
        final var texts = onFx(() -> pane.getContent().lookupAll(".label").stream()
                .filter(node -> !(node instanceof Hyperlink))
                .map(node -> ((Label) node).getText())
                .toList());
        assertEquals(Messages.format("about.summary.builtIn", 0), texts.getLast());
        final var link = (Hyperlink) onFx(() -> pane.getContent().lookup(".about-link"));
        runOnFx(() -> link.fire());
        assertTrue(opened.get(), "the link shows the plugins");
    }
}
