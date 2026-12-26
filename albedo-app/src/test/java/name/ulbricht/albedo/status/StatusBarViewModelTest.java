package name.ulbricht.albedo.status;

import static name.ulbricht.albedo.FxTesting.await;
import static name.ulbricht.albedo.FxTesting.eventually;
import static name.ulbricht.albedo.FxTesting.onFx;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

import name.ulbricht.albedo.core.io.DocumentReader;
import name.ulbricht.albedo.core.language.LanguageChoice;
import name.ulbricht.albedo.core.language.LanguageRegistry;
import name.ulbricht.albedo.core.language.LanguageResolver;
import name.ulbricht.albedo.core.settings.SettingsStore;
import name.ulbricht.albedo.core.task.TaskService;
import name.ulbricht.albedo.core.testing.InMemoryPreferences;
import name.ulbricht.albedo.core.testing.TestLanguage;
import name.ulbricht.albedo.core.text.Encoding;
import name.ulbricht.albedo.core.text.LineSeparator;
import name.ulbricht.albedo.core.workspace.DiskWatcher;
import name.ulbricht.albedo.dialog.FileDialogs;
import name.ulbricht.albedo.editor.Mark;
import name.ulbricht.albedo.spi.EditingRules;
import name.ulbricht.albedo.spi.IndentRule;
import name.ulbricht.albedo.spi.Language;
import name.ulbricht.albedo.spi.Severity;
import name.ulbricht.albedo.tabs.EditorTabs;
import name.ulbricht.albedo.tabs.Indent;
import name.ulbricht.albedo.theme.Theme;
import name.ulbricht.albedo.theme.ThemeManager;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

final class StatusBarViewModelTest {

    private Locale locale;

    @BeforeEach
    void english() {
        this.locale = Locale.getDefault();
        Locale.setDefault(Locale.ROOT);
    }

    @AfterEach
    void restore() {
        Locale.setDefault(this.locale);
    }

    @Test
    void separators() {
        assertEquals("CRLF", StatusBarViewModel.separator(LineSeparator.CRLF, false));
        assertEquals("Mixed (LF)", StatusBarViewModel.separator(LineSeparator.LF, true));
    }

    @Test
    void languages() {
        final var alpha = TestLanguage.of("alpha");
        assertEquals("Plain Text", StatusBarViewModel.language(new LanguageChoice.Fallback()));
        assertEquals("Plain Text", StatusBarViewModel.language(new LanguageChoice.ByUser(Optional.empty())));
        assertEquals("Test alpha", StatusBarViewModel.language(new LanguageChoice.ByContent(alpha)));
    }

    @Test
    void marks() {
        assertEquals("1 error, no warnings", StatusBarViewModel.marks(List.of(new Mark(0, 0, 1, Severity.ERROR, "e"))));
        assertEquals("2 errors, 1 warning", StatusBarViewModel.marks(List.of(new Mark(0, 0, 1, Severity.ERROR, "e"),
                new Mark(1, 0, 1, Severity.ERROR, "e"), new Mark(2, 0, 1, Severity.WARNING, "w"))));
    }

    @Test
    void theMenuOfTheMarksGoesToAProblemAndShowsAllOfThem(@TempDir final Path directory) throws Exception {
        final var file = Files.writeString(directory.resolve("a.alpha"), "bad\n".repeat(StatusBarViewModel.LISTED + 2));
        try (var tasks = new TaskService(); var watcher = new DiskWatcher(_ -> { })) {
            final var tabs = onFx(() -> new EditorTabs(tasks, new DocumentReader(StandardCharsets.UTF_8,
                    LineSeparator.LF), new LanguageResolver(new LanguageRegistry(List.of(TestLanguage.of("alpha")))),
                    new FileDialogs(new SettingsStore(InMemoryPreferences.root()).lastDirectories(), tasks),
                    new ThemeManager(Theme.LIGHT), watcher));
            final var model = onFx(() -> new StatusBarViewModel(tabs, tasks));
            final var shown = new AtomicInteger();
            model.onShowProblems(shown::incrementAndGet);
            await(onFx(() -> tabs.open(List.of(file))));
            eventually("marked", () -> model.marksShownProperty().getValue());
            final var entries = onFx(model::markEntries);
            assertEquals(StatusBarViewModel.LISTED + 2, entries.size(), "the first problems, a line and the list");
            assertEquals("Line 2: Word bad", entries.get(1).text());
            onFx(() -> {
                entries.get(1).action().run();
                entries.getLast().action().run();
                return null;
            });
            assertEquals(1, onFx(() -> tabs.selectedProperty().get().editor().area().getCaretPosition().index()));
            assertEquals(1, shown.get());
        }
    }

    @Test
    void encodings() {
        assertEquals("UTF-8", StatusBarViewModel.encoding(Encoding.UTF_8));
        assertEquals("UTF-16LE with BOM", StatusBarViewModel.encoding(new Encoding(StandardCharsets.UTF_16LE, true)));
        assertEquals("ISO-8859-1", StatusBarViewModel.encoding(new Encoding(StandardCharsets.ISO_8859_1, false)));
    }

    @Test
    void indents() {
        assertEquals("Spaces: 4", StatusBarViewModel.indent(new Indent("    ", 8, Indent.Source.LANGUAGE)));
        assertEquals("Tab Width: 3", StatusBarViewModel.indent(new Indent("\t", 3, Indent.Source.EDITOR_CONFIG)));
    }

    @Test
    void theMenuOfTheIndentationChoosesAndShowsTheEditorConfig(@TempDir final Path directory) throws Exception {
        final var config = Files.writeString(directory.resolve(".editorconfig"), "root = true\n[*]\nindent_size = 3\n");
        final var file = Files.writeString(directory.resolve("a.txt"), "a");
        try (var tasks = new TaskService(); var watcher = new DiskWatcher(_ -> { })) {
            final var tabs = onFx(() -> new EditorTabs(tasks, new DocumentReader(StandardCharsets.UTF_8,
                    LineSeparator.LF), new LanguageResolver(new LanguageRegistry(List.of())),
                    new FileDialogs(new SettingsStore(InMemoryPreferences.root()).lastDirectories(), tasks),
                    new ThemeManager(Theme.LIGHT), watcher));
            final var model = onFx(() -> new StatusBarViewModel(tabs, tasks));
            await(onFx(() -> tabs.open(List.of(file))));
            // plain text indents with tabs, which the size of the EditorConfig file does not change
            assertEquals("Tab Width: 3", onFx(() -> model.indentProperty().getValue()));
            assertEquals(false, onFx(() -> model.configuredProperty().getValue()));

            final var entries = onFx(model::indentEntries);
            assertEquals(List.of("Indent with 2 Spaces", "Indent with 4 Spaces", "Indent with 8 Spaces",
                    "Indent with _Tabs", "_Follow .editorconfig, Settings and Language", "", "indent_size = 3", "",
                    "Open " + config.toAbsolutePath().normalize()),
                    entries.stream().map(MenuEntry::text).toList());
            assertEquals(true, entries.get(4).selected());
            onFx(() -> {
                entries.get(1).action().run();
                return null;
            });
            assertEquals("Spaces: 4", onFx(() -> model.indentProperty().getValue()));
            assertEquals(true, onFx(() -> model.indentEntries().get(1).selected()));
        }
    }

    @Test
    void theMenuOfTheIndentationOffersNothingWhereTheLanguageFixesIt(@TempDir final Path directory) throws Exception {
        final var fixed = new FixedLanguage("fixed_tabs");
        final var file = Files.writeString(directory.resolve("a.fixed"), "a");
        try (var tasks = new TaskService(); var watcher = new DiskWatcher(_ -> { })) {
            final var tabs = onFx(() -> new EditorTabs(tasks, new DocumentReader(StandardCharsets.UTF_8,
                    LineSeparator.LF), new LanguageResolver(new LanguageRegistry(List.of(fixed))),
                    new FileDialogs(new SettingsStore(InMemoryPreferences.root()).lastDirectories(), tasks),
                    new ThemeManager(Theme.LIGHT), watcher));
            final var model = onFx(() -> new StatusBarViewModel(tabs, tasks));
            await(onFx(() -> tabs.open(List.of(file))));
            final var entries = onFx(model::indentEntries);
            assertEquals(List.of(true, true, true, true, true),
                    entries.subList(0, 5).stream().map(MenuEntry::disabled).toList(), "a choice would change nothing");
            assertEquals(true, entries.get(4).selected());

            final var languages = onFx(model::languageEntries);
            assertEquals("fixed_tabs", languages.getLast().text());
            assertEquals(true, languages.getLast().literal(), "an underscore in the name is shown");

            onFx(() -> {
                tabs.chooseLanguage(tabs.selectedProperty().get(), Optional.empty());
                return null;
            });
            assertEquals(false, onFx(() -> model.indentEntries().getFirst().disabled()));
        }
    }

    @Test
    void aLanguageWhoseNameFailsIsShownWithItsIdentifier() {
        assertEquals("broken", StatusBarViewModel.language(new LanguageChoice.ByContent(new Language() {

            @Override
            public String id() {
                return "broken";
            }

            @Override
            public String displayName() {
                throw new IllegalStateException("broken (expected by the test)");
            }

            @Override
            public Set<String> extensions() {
                return Set.of();
            }
        })));
    }

    /// A language whose Tab always inserts a tab.
    private record FixedLanguage(String displayName) implements Language {

        @Override
        public String id() {
            return "fixed";
        }

        @Override
        public Set<String> extensions() {
            return Set.of("fixed");
        }

        @Override
        public EditingRules editingRules() {
            return EditingRules.NONE.withIndent(IndentRule.fixed("\t"));
        }
    }
}
