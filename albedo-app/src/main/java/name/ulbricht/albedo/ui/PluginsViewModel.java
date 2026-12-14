package name.ulbricht.albedo.ui;

import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.stream.Collectors;

import javafx.beans.property.BooleanProperty;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.ReadOnlyBooleanProperty;
import javafx.beans.property.ReadOnlyBooleanWrapper;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.beans.property.SimpleStringProperty;
import javafx.beans.property.StringProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.collections.transformation.FilteredList;

import name.ulbricht.albedo.Messages;
import name.ulbricht.albedo.core.language.Plugin;
import name.ulbricht.albedo.core.language.PluginCalls;
import name.ulbricht.albedo.core.language.PluginProblem;
import name.ulbricht.albedo.spi.CharacterEscaper;
import name.ulbricht.albedo.spi.EditingRules;
import name.ulbricht.albedo.spi.Formatter;
import name.ulbricht.albedo.spi.Highlighter;
import name.ulbricht.albedo.spi.Language;
import name.ulbricht.albedo.spi.LanguageCommand;
import name.ulbricht.albedo.spi.Outliner;
import name.ulbricht.albedo.spi.Validator;

/// The view model of the dialog "Plugins": every plugin as a row that can be searched and filtered, the details of the
/// selected one, and which plugins the user switches off for the next start.
final class PluginsViewModel {

    private final ObservableList<Row> rows;
    private final FilteredList<Row> shown;
    private final StringProperty search = new SimpleStringProperty(this, "search", "");
    private final ObjectProperty<Filter> filter = new SimpleObjectProperty<>(this, "filter", Filter.ALL);
    private final ObjectProperty<Row> selected = new SimpleObjectProperty<>(this, "selected");
    private final ReadOnlyBooleanWrapper restartNeeded = new ReadOnlyBooleanWrapper(this, "restartNeeded");
    private final Set<String> stored;

    /// Creates the view model.
    ///
    /// @param plugins the plugins Albedo found at its start
    /// @param disabled the file names of the plugins that are switched off, as stored in the settings; names of
    ///     plugins that are no longer there are kept
    PluginsViewModel(final List<Plugin> plugins, final Set<String> disabled) {
        this.stored = Set.copyOf(disabled);
        this.rows = FXCollections.observableArrayList(plugins.stream()
                .map(plugin -> new Row(plugin,
                        !plugin.switchable() || plugin.fileName().filter(disabled::contains).isEmpty()))
                .toList());
        this.rows.forEach(row -> row.enabled().subscribe(_ -> updateRestart()));
        this.shown = new FilteredList<>(this.rows);
        this.search.subscribe(this::updateShown);
        this.filter.subscribe(this::updateShown);
        if (!this.rows.isEmpty()) {
            this.selected.set(this.rows.getFirst());
        }
    }

    /// Returns all rows, in the order of the plugins.
    ///
    /// @return the rows
    ObservableList<Row> rows() {
        return this.rows;
    }

    /// Returns the rows that match the search and the filter.
    ///
    /// @return the rows that are shown
    ObservableList<Row> shown() {
        return this.shown;
    }

    /// The text to search for in the names of the plugins, their modules, and the names and extensions of their
    /// languages; case is ignored.
    ///
    /// @return the property
    StringProperty searchProperty() {
        return this.search;
    }

    /// Which plugins are shown.
    ///
    /// @return the property
    ObjectProperty<Filter> filterProperty() {
        return this.filter;
    }

    /// The row whose details are shown.
    ///
    /// @return the property, `null` while nothing is selected
    ObjectProperty<Row> selectedProperty() {
        return this.selected;
    }

    /// Whether a plugin is switched on or off other than at this start, so the change takes effect only at the next
    /// start; also when it was switched in an earlier opening of the dialog.
    ///
    /// @return the property
    ReadOnlyBooleanProperty restartNeededProperty() {
        return this.restartNeeded.getReadOnlyProperty();
    }

    /// Returns the file names of the plugins that are switched off, to be stored: the switched-off rows and the
    /// stored names of plugins that are no longer there.
    ///
    /// @return the file names, sorted
    Set<String> disabled() {
        final var names = new TreeSet<String>(this.stored);
        for (final var row : this.rows.stream().filter(found -> found.plugin().switchable()).toList()) {
            row.plugin().fileName().ifPresent(name -> {
                if (row.enabled().get()) {
                    names.remove(name);
                } else {
                    names.add(name);
                }
            });
        }
        return names;
    }

    /// Describes a plugin in full, as the details show it.
    ///
    /// @param plugin the plugin
    /// @return the details
    static Details details(final Plugin plugin) {
        final var facts = new ArrayList<String>();
        plugin.path().ifPresent(path -> facts.add(Messages.format("plugins.path", path)));
        for (final var module : plugin.modules()) {
            facts.add(module.version()
                    .map(version -> Messages.format("plugins.module.version", module.name(), version))
                    .orElseGet(() -> Messages.format("plugins.module", module.name())));
        }
        final var problem = plugin.state() instanceof Plugin.Failed(final var failure)
                ? Optional.of(reason(failure)) : Optional.<String>empty();
        final var languages = plugin.languages().stream()
                .sorted(Comparator.comparing((final Language language) -> name(language).toLowerCase(Locale.ROOT)))
                .map(PluginsViewModel::language)
                .toList();
        return new Details(name(plugin), state(plugin), facts, problem, languages);
    }

    /// Describes a plugin as text for the clipboard.
    ///
    /// @param plugin the plugin
    /// @return the text, one fact per line
    static String text(final Plugin plugin) {
        final var details = details(plugin);
        final var text = new StringBuilder(details.name()).append(" (").append(details.state()).append(")\n");
        details.facts().forEach(fact -> text.append(fact).append('\n'));
        details.problem().ifPresent(problem -> text.append(problem).append('\n'));
        for (final var language : details.languages()) {
            text.append('\n').append(language.name()).append('\n');
            language.facts().forEach(fact -> text.append("  ").append(fact).append('\n'));
            language.capabilities().stream().filter(Capability::present)
                    .forEach(capability -> text.append("  ✓ ").append(capability.text()).append('\n'));
        }
        return text.toString();
    }

    /// Returns why a plugin was not loaded.
    ///
    /// @param problem the problem
    /// @return the reason, without the name of the plugin
    static String reason(final PluginProblem problem) {
        final var key = switch (problem.kind()) {
            case UNREADABLE -> "plugin.unreadable";
            case UNRESOLVED -> "plugin.unresolved";
            case DUPLICATE_MODULE -> "plugin.duplicateModule";
            case DUPLICATE_LANGUAGE -> "plugin.duplicateLanguage";
            case NO_LANGUAGE -> "plugin.noLanguage";
            case FAILED -> "plugin.failed";
        };
        return Messages.format(key, problem.detail());
    }

    /// Returns the name of a plugin: its file name, or a text for the languages built into the application.
    ///
    /// @param plugin the plugin
    /// @return the name
    static String name(final Plugin plugin) {
        return plugin.fileName().orElseGet(() -> Messages.get("plugins.builtIn"));
    }

    /// Returns the state of a plugin as text.
    ///
    /// @param plugin the plugin
    /// @return the state
    static String state(final Plugin plugin) {
        return Messages.get(switch (plugin.state()) {
            case Plugin.Loaded _ -> "plugins.state.loaded";
            case Plugin.Disabled _ -> "plugins.state.disabled";
            case Plugin.Failed _ -> "plugins.state.failed";
        });
    }

    private void updateShown() {
        final var words = this.search.get().strip().toLowerCase(Locale.ROOT);
        final var wanted = this.filter.get();
        final Predicate<Row> match = row -> wanted.test(row.plugin())
                && (words.isEmpty() || row.searchText().contains(words));
        this.shown.setPredicate(match);
        if (this.selected.get() != null && !this.shown.contains(this.selected.get())) {
            this.selected.set(this.shown.isEmpty() ? null : this.shown.getFirst());
        } else if (this.selected.get() == null && !this.shown.isEmpty()) {
            this.selected.set(this.shown.getFirst());
        }
    }

    private void updateRestart() {
        // a plugin is loaded at the next start if its box is ticked; it was loaded at this start unless switched off
        this.restartNeeded.set(this.rows.stream().anyMatch(row -> row.plugin().switchable()
                && row.enabled().get() == (row.plugin().state() instanceof Plugin.Disabled)));
    }

    private static LanguageInfo language(final Language language) {
        final var facts = new ArrayList<String>();
        facts.add(Messages.format("plugins.language.id", call(language, "id", language::id, "")));
        final var extensions = call(language, "extensions", language::extensions, Set.<String>of()).stream()
                .sorted().map(extension -> "." + extension).collect(Collectors.joining(", "));
        if (!extensions.isEmpty()) {
            facts.add(Messages.format("plugins.language.extensions", extensions));
        }
        final var names = call(language, "fileNames", language::fileNames, Set.<String>of()).stream()
                .sorted().collect(Collectors.joining(", "));
        if (!names.isEmpty()) {
            facts.add(Messages.format("plugins.language.fileNames", names));
        }
        facts.add(Messages.format("plugins.language.charset",
                call(language, "defaultCharset", language::defaultCharset, Charset.defaultCharset()).name()));

        final Optional<Highlighter> highlighter = call(language, "highlighter", language::highlighter,
                Optional.empty());
        final Optional<Validator> validator = call(language, "validator", language::validator, Optional.empty());
        final Optional<Outliner> outliner = call(language, "outliner", language::outliner, Optional.empty());
        final Optional<Formatter> formatter = call(language, "formatter", language::formatter, Optional.empty());
        final Optional<CharacterEscaper> escaper = call(language, "escaper", language::escaper, Optional.empty());
        final List<LanguageCommand> commands = call(language, "commands", language::commands, List.of());
        final var rules = call(language, "editingRules", language::editingRules, EditingRules.NONE);
        final var options = formatter.map(found -> call(language, "options", found::options, List.of()).size())
                .orElse(0);
        final var capabilities = List.of(
                new Capability(Messages.get("plugins.capability.highlighter"), highlighter.isPresent()),
                new Capability(Messages.get("plugins.capability.validator"), validator.isPresent()),
                new Capability(Messages.get("plugins.capability.outliner"), outliner.isPresent()),
                new Capability(options == 0 ? Messages.get("plugins.capability.formatter")
                        : Messages.format("plugins.capability.formatterOptions", options), formatter.isPresent()),
                new Capability(Messages.get("plugins.capability.escaper"), escaper.isPresent()),
                new Capability(commands.isEmpty() ? Messages.get("plugins.capability.commands")
                        : Messages.format("plugins.capability.commandCount", commands.size()), !commands.isEmpty()),
                new Capability(Messages.get("plugins.capability.comments"),
                        rules.lineComment().isPresent() || rules.blockComment().isPresent()),
                new Capability(Messages.get("plugins.capability.brackets"), !rules.brackets().isEmpty()));
        return new LanguageInfo(name(language), facts, capabilities);
    }

    private static String name(final Language language) {
        return call(language, "displayName", language::displayName, "?");
    }

    private static <T> T call(final Language language, final String what, final Supplier<T> call,
            final T fallback) {
        return PluginCalls.call(language, what, call, fallback);
    }

    /// Which plugins the table shows.
    enum Filter {

        /// Every plugin.
        ALL(_ -> true),

        /// The plugins that were loaded.
        LOADED(plugin -> plugin.state() instanceof Plugin.Loaded),

        /// The plugins that were not loaded because of a problem.
        NOT_LOADED(plugin -> plugin.state() instanceof Plugin.Failed),

        /// The plugins the user switched off.
        DISABLED(plugin -> plugin.state() instanceof Plugin.Disabled);

        private final Predicate<Plugin> test;

        Filter(final Predicate<Plugin> test) {
            this.test = test;
        }

        /// Returns whether a plugin passes the filter.
        ///
        /// @param plugin the plugin
        /// @return whether it is shown
        boolean test(final Plugin plugin) {
            return this.test.test(plugin);
        }

        /// Returns the text of the filter.
        ///
        /// @return the text
        String text() {
            return Messages.get("plugins.filter." + name().toLowerCase(Locale.ROOT));
        }
    }

    /// A plugin as the table shows it.
    static final class Row {

        private final Plugin plugin;
        private final BooleanProperty enabled;
        private final String languages;
        private final String version;
        private final String searchText;

        Row(final Plugin plugin, final boolean enabled) {
            this.plugin = plugin;
            this.enabled = new SimpleBooleanProperty(this, "enabled", enabled);
            this.languages = plugin.languages().stream().map(PluginsViewModel::name).sorted()
                    .collect(Collectors.joining(", "));
            this.version = plugin.modules().stream().flatMap(module -> module.version().stream()).distinct()
                    .collect(Collectors.joining(", "));
            final var words = new ArrayList<String>();
            words.add(PluginsViewModel.name(plugin));
            plugin.modules().forEach(module -> words.add(module.name()));
            for (final var language : plugin.languages()) {
                words.add(PluginsViewModel.name(language));
                // an extension is found with its dot too, as the details show it
                call(language, "extensions", language::extensions, Set.<String>of())
                        .forEach(extension -> words.add("." + extension));
            }
            this.searchText = String.join("\n", words).toLowerCase(Locale.ROOT);
        }

        /// Returns the plugin.
        ///
        /// @return the plugin
        Plugin plugin() {
            return this.plugin;
        }

        /// Whether the plugin is loaded at the next start; the built-in languages always are.
        ///
        /// @return the property
        BooleanProperty enabled() {
            return this.enabled;
        }

        /// Returns the name of the plugin.
        ///
        /// @return the file name, or a text for the built-in languages
        String name() {
            return PluginsViewModel.name(this.plugin);
        }

        /// Returns the versions of the modules of the plugin.
        ///
        /// @return the versions, empty if no module has one
        String version() {
            return this.version;
        }

        /// Returns the names of the languages of the plugin.
        ///
        /// @return the names, sorted and separated by commas
        String languages() {
            return this.languages;
        }

        /// Returns the state of the plugin.
        ///
        /// @return the state as text
        String state() {
            return PluginsViewModel.state(this.plugin);
        }

        // what the search looks at, in lower case
        private String searchText() {
            return this.searchText;
        }
    }

    /// The details of a plugin.
    ///
    /// @param name the name of the plugin
    /// @param state its state as text
    /// @param facts its path and its modules
    /// @param problem why it was not loaded, if it was not
    /// @param languages its languages
    record Details(String name, String state, List<String> facts, Optional<String> problem,
            List<LanguageInfo> languages) {
    }

    /// A language of a plugin.
    ///
    /// @param name the name of the language
    /// @param facts its identifier, extensions, file names and charset
    /// @param capabilities what it brings
    record LanguageInfo(String name, List<String> facts, List<Capability> capabilities) {
    }

    /// Something a language may bring.
    ///
    /// @param text what it is
    /// @param present whether the language brings it
    record Capability(String text, boolean present) {
    }
}
