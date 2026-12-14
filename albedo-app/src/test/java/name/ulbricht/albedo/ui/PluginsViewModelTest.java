package name.ulbricht.albedo.ui;

import static name.ulbricht.albedo.FxTesting.onFx;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import javafx.scene.Node;
import javafx.scene.control.DialogPane;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TableView;

import name.ulbricht.albedo.Messages;
import name.ulbricht.albedo.core.language.Plugin;
import name.ulbricht.albedo.core.language.PluginProblem;
import name.ulbricht.albedo.core.language.PluginProblem.Kind;
import name.ulbricht.albedo.core.testing.TestLanguage;
import name.ulbricht.albedo.spi.Language;
import name.ulbricht.albedo.ui.PluginsViewModel.Capability;
import name.ulbricht.albedo.ui.PluginsViewModel.Filter;
import name.ulbricht.albedo.ui.PluginsViewModel.Row;

import org.junit.jupiter.api.Test;

final class PluginsViewModelTest {

    private static final Path FOLDER = Path.of("plugins");
    private static final PluginProblem PROBLEM = new PluginProblem(FOLDER.resolve("broken.jar"), Kind.UNRESOLVED,
            "missing.module");

    private static final Plugin BUILT_IN = new Plugin(Optional.empty(), List.of(), List.of(TestLanguage.of("zeta")),
            new Plugin.Loaded());
    private static final Plugin ONE = new Plugin(Optional.of(FOLDER.resolve("one.jar")),
            List.of(new Plugin.ModuleVersion("plugin.one", Optional.of("1.2"))),
            List.of(new TestLanguage("alpha", "Alpha Text", Set.of("alp", "al")), new Bare()), new Plugin.Loaded());
    private static final Plugin BROKEN = new Plugin(Optional.of(FOLDER.resolve("broken.jar")), List.of(), List.of(),
            new Plugin.Failed(PROBLEM));
    private static final Plugin OFF = new Plugin(Optional.of(FOLDER.resolve("off.jar")),
            List.of(new Plugin.ModuleVersion("plugin.off", Optional.empty())), List.of(), new Plugin.Disabled());

    private final PluginsViewModel model = new PluginsViewModel(List.of(BUILT_IN, ONE, BROKEN, OFF),
            Set.of("off.jar", "gone.jar"));

    @Test
    void everyPluginIsARowAndTheFirstIsSelected() {
        assertEquals(List.of(Messages.get("plugins.builtIn"), "one.jar", "broken.jar", "off.jar"),
                this.model.rows().stream().map(Row::name).toList());
        final var one = this.model.rows().get(1);
        assertEquals("1.2", one.version());
        assertEquals("Alpha Text, Bare", one.languages());
        assertEquals(Messages.get("plugins.state.loaded"), one.state());
        assertEquals(Messages.get("plugins.state.failed"), this.model.rows().get(2).state());
        assertEquals(Messages.get("plugins.state.disabled"), this.model.rows().get(3).state());
        assertFalse(this.model.rows().get(3).enabled().get(), "switched off as stored");
        assertTrue(this.model.rows().get(2).enabled().get());
        assertEquals(BUILT_IN, this.model.selectedProperty().get().plugin());
    }

    @Test
    void theSearchLooksAtNamesModulesLanguagesAndExtensions() {
        this.model.searchProperty().set("ALP");
        assertEquals(List.of("one.jar"), shown());
        this.model.searchProperty().set(".al");
        assertEquals(List.of("one.jar"), shown(), "an extension is found with its dot");
        this.model.searchProperty().set("plugin.off");
        assertEquals(List.of("off.jar"), shown());
        assertEquals("off.jar", this.model.selectedProperty().get().name(), "the selection follows the search");
        this.model.searchProperty().set("nothing like it");
        assertEquals(List.of(), shown());
        assertNull(this.model.selectedProperty().get());
        this.model.searchProperty().set(" ");
        assertEquals(4, shown().size());
        assertEquals(Messages.get("plugins.builtIn"), this.model.selectedProperty().get().name());
    }

    @Test
    void theFilterShowsOneKindOfPlugins() {
        this.model.filterProperty().set(Filter.NOT_LOADED);
        assertEquals(List.of("broken.jar"), shown());
        this.model.filterProperty().set(Filter.DISABLED);
        assertEquals(List.of("off.jar"), shown());
        this.model.filterProperty().set(Filter.LOADED);
        assertEquals(List.of(Messages.get("plugins.builtIn"), "one.jar"), shown());
        for (final var filter : Filter.values()) {
            assertFalse(filter.text().isBlank(), filter.name());
        }
    }

    @Test
    void switchingAPluginNeedsARestartAndKeepsTheNamesOfMissingPlugins() {
        assertFalse(this.model.restartNeededProperty().get());
        assertEquals(Set.of("gone.jar", "off.jar"), this.model.disabled());

        this.model.rows().get(1).enabled().set(false);
        this.model.rows().get(3).enabled().set(true);
        assertTrue(this.model.restartNeededProperty().get());
        assertEquals(Set.of("gone.jar", "one.jar"), this.model.disabled());

        this.model.rows().get(1).enabled().set(true);
        this.model.rows().get(3).enabled().set(false);
        assertFalse(this.model.restartNeededProperty().get(), "back as at the start");
        assertFalse(BUILT_IN.switchable());
    }

    @Test
    void aSwitchFromAnEarlierOpeningStillNeedsARestart() {
        // one.jar was switched off when the dialog was open before, but it is loaded until the next start
        final var reopened = new PluginsViewModel(List.of(BUILT_IN, ONE, BROKEN, OFF), Set.of("one.jar"));
        assertFalse(reopened.rows().get(1).enabled().get());
        assertTrue(reopened.restartNeededProperty().get(), "the stored switch differs from this start");
        reopened.rows().get(1).enabled().set(true);
        assertTrue(reopened.restartNeededProperty().get(), "off.jar is on, but was switched off at this start");
        reopened.rows().get(3).enabled().set(false);
        assertFalse(reopened.restartNeededProperty().get(), "everything as at this start");
    }

    @Test
    void aPluginFolderThatCannotBeListedCannotBeSwitched() {
        final var unreadable = new Plugin(Optional.of(FOLDER), List.of(), List.of(),
                new Plugin.Failed(new PluginProblem(FOLDER, Kind.UNREADABLE, "denied")), false);
        final var folderModel = new PluginsViewModel(List.of(unreadable), Set.of("plugins"));
        final var row = folderModel.rows().getFirst();
        assertTrue(row.enabled().get(), "shown as switched on, whatever is stored");
        row.enabled().set(false);
        assertEquals(Set.of("plugins"), folderModel.disabled(), "its name is not added or removed");
        assertFalse(folderModel.restartNeededProperty().get());
    }

    @Test
    void theDetailsListTheModulesTheProblemAndWhatEachLanguageBrings() {
        final var details = PluginsViewModel.details(ONE);
        assertEquals("one.jar", details.name());
        assertEquals(List.of(Messages.format("plugins.path", FOLDER.resolve("one.jar")),
                Messages.format("plugins.module.version", "plugin.one", "1.2")), details.facts());
        assertTrue(details.problem().isEmpty());
        assertEquals(List.of("Alpha Text", "Bare"),
                details.languages().stream().map(PluginsViewModel.LanguageInfo::name).toList());

        final var alpha = details.languages().getFirst();
        assertTrue(alpha.facts().contains(Messages.format("plugins.language.extensions", ".al, .alp")),
                alpha.facts().toString());
        assertTrue(alpha.capabilities().stream().allMatch(Capability::present), alpha.capabilities().toString());
        assertTrue(alpha.capabilities().contains(
                new Capability(Messages.format("plugins.capability.formatterOptions", 2), true)));
        assertTrue(alpha.capabilities().contains(
                new Capability(Messages.format("plugins.capability.commandCount", 3), true)));
        final var bare = details.languages().getLast();
        assertTrue(bare.capabilities().stream().noneMatch(Capability::present), bare.capabilities().toString());

        final var broken = PluginsViewModel.details(BROKEN);
        assertEquals(Optional.of(Messages.format("plugin.unresolved", "missing.module")), broken.problem());
        assertEquals(List.of(Messages.format("plugins.module", "plugin.off")),
                PluginsViewModel.details(OFF).facts().subList(1, 2));
    }

    @Test
    void everyKindOfProblemHasAReason() {
        for (final var kind : Kind.values()) {
            final var text = PluginsViewModel.reason(new PluginProblem(Path.of("x.jar"), kind, "detail"));
            assertFalse(text.isBlank(), kind.name());
        }
    }

    @Test
    void theTextForTheClipboardHasTheDetails() {
        final var text = PluginsViewModel.text(ONE);
        assertTrue(text.startsWith("one.jar (" + Messages.get("plugins.state.loaded") + ")\n"), text);
        assertTrue(text.contains("\nAlpha Text\n"), text);
        assertTrue(text.contains("✓ " + Messages.get("plugins.capability.highlighter")), text);
        assertTrue(PluginsViewModel.text(BROKEN).contains(Messages.format("plugin.unresolved", "missing.module")));
    }

    @Test
    void theDialogShowsThePluginsAndTheDetailsOfTheSelectedOne() throws Exception {
        final var pane = onFx(() -> PluginsDialog.pane(this.model, Optional.empty()));
        @SuppressWarnings("unchecked")
        final var table = (TableView<Row>) onFx(() -> pane.lookup(".plugins-table"));
        assertEquals(4, onFx(() -> table.getItems().size()));
        final var name = onFx(() -> ((Label) details(pane).lookup(".plugins-name")).getText());
        assertEquals(Messages.get("plugins.builtIn"), name);
        assertTrue(onFx(() -> pane.lookup(".plugins-bottom .button").isDisabled()), "no folder to open");
        assertFalse(onFx(() -> pane.lookup(".plugins-restart").isVisible()));

        onFx(() -> {
            this.model.filterProperty().set(Filter.NOT_LOADED);
            return null;
        });
        assertEquals(1, onFx(() -> table.getItems().size()));
        assertEquals("broken.jar", onFx(() -> ((Label) details(pane).lookup(".plugins-name")).getText()));
        assertEquals(Messages.format("plugin.unresolved", "missing.module"),
                onFx(() -> ((Label) details(pane).lookup(".plugins-problem")).getText()));

        onFx(() -> {
            this.model.rows().get(2).enabled().set(false);
            return null;
        });
        assertTrue(onFx(() -> pane.lookup(".plugins-restart").isVisible()));
    }

    // a scroll pane shows its content only once it has a skin
    private static Node details(final DialogPane pane) {
        return ((ScrollPane) pane.lookup(".plugins-details-scroll")).getContent();
    }

    private List<String> shown() {
        return this.model.shown().stream().map(Row::name).toList();
    }

    /// A language that brings nothing but its name.
    private static final class Bare implements Language {

        @Override
        public String id() {
            return "bare";
        }

        @Override
        public String displayName() {
            return "Bare";
        }

        @Override
        public Set<String> extensions() {
            return Set.of();
        }
    }
}
