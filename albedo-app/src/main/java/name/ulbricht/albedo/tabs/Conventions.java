package name.ulbricht.albedo.tabs;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;

import javafx.application.Platform;

import name.ulbricht.albedo.core.document.Document;
import name.ulbricht.albedo.core.editorconfig.EditorConfig;
import name.ulbricht.albedo.core.editorconfig.EditorConfigLookup;
import name.ulbricht.albedo.core.language.LanguageChoice;
import name.ulbricht.albedo.core.language.PluginCalls;
import name.ulbricht.albedo.core.settings.EditorSettings;
import name.ulbricht.albedo.core.task.TaskService;
import name.ulbricht.albedo.core.text.Encoding;
import name.ulbricht.albedo.spi.EditingRules;
import name.ulbricht.albedo.spi.IndentRule;

/// The conventions the open documents follow: the indentation, the charset and the line separator that the user, the
/// EditorConfig files, the settings or the language give them, in this order.
final class Conventions {

    // the spaces of one level in place of a tab when nothing gives their number
    private static final int SPACES = 4;

    private final TaskService tasks;
    private final EditorConfigLookup editorConfigs;
    private final Supplier<List<EditorTab>> tabs;
    private final Supplier<EditorSettings> settings;
    // the folder whose EditorConfig files a new document follows
    private Supplier<Optional<Path>> folder = Optional::empty;

    /// Creates the conventions.
    ///
    /// @param tasks runs the reading of the EditorConfig files
    /// @param editorConfigs finds the EditorConfig properties of a file
    /// @param tabs gives the open documents
    /// @param settings gives what the user chose for every editor
    Conventions(final TaskService tasks, final EditorConfigLookup editorConfigs, final Supplier<List<EditorTab>> tabs,
            final Supplier<EditorSettings> settings) {
        this.tasks = tasks;
        this.editorConfigs = editorConfigs;
        this.tabs = tabs;
        this.settings = settings;
    }

    /// Names the folder whose EditorConfig files a new document follows until it is saved.
    ///
    /// @param supplier tells the folder, empty while none is open
    void folder(final Supplier<Optional<Path>> supplier) {
        this.folder = supplier;
    }

    /// Gives a document another language. A document that was never saved takes the charset of its EditorConfig files
    /// or of its language, unless the user chose another one.
    ///
    /// @param document the document
    /// @param choice the language
    void language(final Document document, final LanguageChoice choice) {
        if (document.path().isEmpty()
                && document.encoding().equals(newEncoding(document.editorConfig(), document.language()))) {
            document.encoding(newEncoding(document.editorConfig(), choice));
        }
        document.language(choice);
    }

    private static Encoding newEncoding(final EditorConfig config, final LanguageChoice choice) {
        return config.charset().orElseGet(() -> new Encoding(
                choice.language().map(PluginCalls::defaultCharset).orElse(StandardCharsets.UTF_8), false));
    }

    /// Returns the file whose EditorConfig properties a document follows: its own file, or for a new document a
    /// file in the opened folder with the first extension of its language.
    Optional<Path> editorConfigFile(final Document document) {
        if (document.path().isPresent()) {
            return document.path();
        }
        final var extension = document.language().language()
                .flatMap(language -> PluginCalls.extensions(language).stream().sorted().findFirst())
                .map(name -> "." + name).orElse("");
        return this.folder.get().map(folder -> folder.toAbsolutePath().normalize().resolve("Untitled" + extension));
    }

    /// Finds the EditorConfig properties of a document in the background and applies them, unless the document got
    /// another file meanwhile.
    ///
    /// @return completes on the JavaFX thread when they are applied
    CompletableFuture<Void> lookUpEditorConfig(final EditorTab tab) {
        final var file = editorConfigFile(tab.document());
        if (file.isEmpty()) {
            editorConfig(tab, EditorConfig.NONE);
            return CompletableFuture.completedFuture(null);
        }
        return this.tasks.submit(() -> this.editorConfigs.lookup(file.get())).thenAcceptAsync(config -> {
            if (this.tabs.get().contains(tab) && editorConfigFile(tab.document()).equals(file)) {
                editorConfig(tab, config);
            }
        }, Platform::runLater);
    }

    /// Gives a document new EditorConfig properties. A new document takes their charset and line separator, as
    /// long as it still has the ones the properties before gave it.
    private void editorConfig(final EditorTab tab, final EditorConfig config) {
        final var document = tab.document();
        final var before = document.editorConfig();
        if (config.equals(before)) {
            return;
        }
        if (document.path().isEmpty()) {
            if (document.encoding().equals(newEncoding(before, document.language()))) {
                document.encoding(newEncoding(config, document.language()));
            }
            final var ofNewFiles = this.settings.get().separatorOfNewFiles();
            if (!tab.separatorChosen() && document.lineSeparator() == before.endOfLine().orElse(ofNewFiles)) {
                document.lineSeparator(config.endOfLine().orElse(ofNewFiles));
            }
        }
        document.editorConfig(config);
        applyIndent(tab);
        tab.update();
    }

    /// Returns the unit of indentation that comes before the one of the language of a document when nothing else
    /// prescribes one: the one of the settings, or the one of the language.
    private String baseIndent(final EditingRules rules) {
        return this.settings.get().indent().unit().orElse(rules.indent().unit());
    }

    /// Returns the indentation the EditorConfig files of a document prescribe; when they name spaces but no number,
    /// the unit of the settings or of the language stays, and a tab of it becomes as many spaces as the tab width of
    /// the settings, otherwise four.
    private Optional<String> editorConfigIndent(final EditorConfig config, final EditingRules rules) {
        return config.indentUnit(baseIndent(rules), this.settings.get().tabWidth().orElse(SPACES));
    }

    /// Returns the indentation the user, the EditorConfig files or the settings prescribe for a document, before the
    /// one of its language, and who of them it is. EditorConfig files that name spaces but no number keep the unit of
    /// the settings or of the language. A language whose unit is fixed has none prescribed.
    private Optional<PrescribedIndent> prescribedIndent(final Document document, final EditorConfig config,
            final EditingRules rules) {
        if (rules.indent().fixed()) {
            return Optional.empty();
        }
        return document.indentOverride().map(unit -> new PrescribedIndent(unit, Indent.Source.USER))
                .or(() -> editorConfigIndent(config, rules)
                        .map(unit -> new PrescribedIndent(unit, Indent.Source.EDITOR_CONFIG)))
                .or(() -> this.settings.get().indent().unit()
                        .map(unit -> new PrescribedIndent(unit, Indent.Source.SETTINGS)));
    }

    /// An indentation that comes before the one of the language, and who prescribes it.
    private record PrescribedIndent(String unit, Indent.Source source) {
    }

    /// Gives the editor of a document the indentation of the user, of its EditorConfig files, of the settings or of
    /// its language, and the tab width of its EditorConfig files or of the settings.
    void applyIndent(final EditorTab tab) {
        final var rules = tab.languageRules();
        final var language = rules.indent().unit();
        final var prescribed = prescribedIndent(tab.document(), tab.document().editorConfig(), rules);
        final var unit = prescribed.map(PrescribedIndent::unit).orElse(language);
        tab.editor().editingRules(unit.equals(language) ? rules
                : rules.withIndent(new IndentRule(unit, rules.indent().opens(), rules.indent().fixed(),
                        rules.indent().next())));
        final var width = tab.document().editorConfig().tabWidth();
        tab.editor().tabSize(width.isPresent() ? width : this.settings.get().tabWidth());
        tab.indent(new Indent(unit, tab.editor().tabSize(),
                prescribed.map(PrescribedIndent::source).orElse(Indent.Source.LANGUAGE)));
    }

    /// Returns the indentation the user, the EditorConfig files or the settings prescribe for a document.
    ///
    /// @param tab the document
    /// @return the text of one level, empty if only the language gives it
    Optional<String> prescribedUnit(final EditorTab tab) {
        return prescribedUnit(tab.document(), tab.document().editorConfig(), tab.languageRules());
    }

    /// Returns the indentation the user, EditorConfig files or the settings prescribe for a document that is about to
    /// get another file, whose EditorConfig files and language count already.
    ///
    /// @param document the document
    /// @param config the EditorConfig properties of the file
    /// @param rules the editing rules of the language of the file
    /// @return the text of one level, empty if only the language gives it
    Optional<String> prescribedUnit(final Document document, final EditorConfig config, final EditingRules rules) {
        return prescribedIndent(document, config, rules).map(PrescribedIndent::unit);
    }
}
