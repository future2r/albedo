package name.ulbricht.albedo.core.settings;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.time.DayOfWeek;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.OptionalInt;
import java.util.Set;
import java.util.prefs.Preferences;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import name.ulbricht.albedo.core.testing.InMemoryPreferences;
import name.ulbricht.albedo.core.testing.TestLanguage;
import name.ulbricht.albedo.core.text.LineSeparator;
import name.ulbricht.albedo.spi.FormatOption;
import name.ulbricht.albedo.spi.FormatSettings;

import org.junit.jupiter.api.Test;

final class SettingsStoreTest {

    private final InMemoryPreferences node = InMemoryPreferences.root();
    private final SettingsStore store = new SettingsStore(this.node);

    @Test
    void enumSettingFallsBackToTheDefault() {
        assertEquals(DayOfWeek.MONDAY, this.store.get("day", DayOfWeek.MONDAY));
        this.store.put("day", DayOfWeek.FRIDAY);
        assertEquals(DayOfWeek.FRIDAY, this.store.get("day", DayOfWeek.MONDAY));
        this.node.put("day", "NOT_A_DAY");
        assertEquals(DayOfWeek.MONDAY, this.store.get("day", DayOfWeek.MONDAY));
    }

    @Test
    void theSessionIsKept() {
        assertEquals(Session.EMPTY, this.store.session());
        final var first = Path.of("project", "a.txt").toAbsolutePath();
        final var second = Path.of("other", "b.txt").toAbsolutePath();
        final var session = new Session(Optional.of(Path.of("project").toAbsolutePath()), List.of(first, second),
                Optional.of(second));
        this.store.session(session);
        assertEquals(session, new SettingsStore(this.node).session());

        final var fewer = new Session(Optional.empty(), List.of(second), Optional.empty());
        this.store.session(fewer);
        assertEquals(fewer, this.store.session(), "files of the last session are forgotten");
    }

    @Test
    void pathsTooLongForThePreferencesAreLeftOutOfTheSession() {
        final var first = Path.of("a.txt").toAbsolutePath();
        final var last = Path.of("b.txt").toAbsolutePath();
        final var tooLong = Path.of("x".repeat(Preferences.MAX_VALUE_LENGTH)).toAbsolutePath();
        this.store.session(new Session(Optional.of(tooLong), List.of(first, tooLong, last), Optional.of(tooLong),
                Map.of(tooLong, "alpha", last, "beta")));
        assertEquals(new Session(Optional.empty(), List.of(first, last), Optional.empty(), Map.of(last, "beta")),
                this.store.session());
        final var directories = this.store.lastDirectories();
        directories.remember(LastDirectories.Kind.FILE, tooLong);
        assertEquals(Optional.empty(), directories.get(LastDirectories.Kind.FILE));
    }

    @Test
    void formatSettingsAreKeptPerLanguage() {
        final var options = List.<FormatOption<?>>of(TestLanguage.UPPER, TestLanguage.WIDTH);
        assertEquals(FormatSettings.defaults(), this.store.formatSettings("alpha", options));
        final var chosen = FormatSettings.defaults().with(TestLanguage.UPPER, true).with(TestLanguage.WIDTH, 120);
        this.store.formatSettings("alpha", options, chosen);
        assertEquals(chosen, this.store.formatSettings("alpha", options));
        assertEquals(FormatSettings.defaults(), this.store.formatSettings("beta", options));

        this.node.node("format").node("alpha").put("width", "5");
        this.node.node("format").node("alpha").put("upper", "maybe");
        final var invalid = this.store.formatSettings("alpha", options);
        assertEquals(80, invalid.get(TestLanguage.WIDTH), "out of range");
        assertEquals(false, invalid.get(TestLanguage.UPPER));
    }

    @Test
    void theLanguagesTheUserChoseAreKeptWithTheirFiles() {
        final var first = Path.of("a.txt").toAbsolutePath();
        final var second = Path.of("b.txt").toAbsolutePath();
        final var session = new Session(Optional.empty(), List.of(first, second), Optional.empty(),
                Map.of(second, "alpha"));
        this.store.session(session);
        assertEquals(session, new SettingsStore(this.node).session());

        final var plain = new Session(Optional.empty(), List.of(first), Optional.empty(), Map.of(first, ""));
        this.store.session(plain);
        assertEquals(plain, this.store.session(), "plain text chosen by the user");
        assertThrows(IllegalArgumentException.class, () -> new Session(Optional.empty(), List.of(),
                Optional.empty(), Map.of(first, "alpha")));
    }

    @Test
    void editorSettingsAreKept() {
        assertEquals(EditorSettings.DEFAULTS, this.store.editorSettings());
        final var chosen = new EditorSettings(Optional.of(LineSeparator.CRLF), OptionalInt.of(4),
                IndentChoice.spaces(3), Optional.of("Consolas"), OptionalDouble.of(14.5));
        this.store.editorSettings(chosen);
        assertTrue(this.store.editorSettings().autoClose());
        assertFalse(this.store.editorSettings().formatOnSave());
        assertEquals(chosen, new SettingsStore(this.node).editorSettings());

        final var tabs = new EditorSettings(Optional.empty(), OptionalInt.empty(), IndentChoice.TABS,
                Optional.empty(), OptionalDouble.empty());
        this.store.editorSettings(new EditorSettings(Optional.empty(), OptionalInt.empty(), IndentChoice.TABS,
                Optional.empty(), OptionalDouble.empty(), false, true));
        assertFalse(this.store.editorSettings().autoClose());
        assertTrue(this.store.editorSettings().formatOnSave());
        this.store.editorSettings(tabs);
        assertEquals(tabs, this.store.editorSettings(), "values that are empty again are removed");
        this.store.editorSettings(EditorSettings.DEFAULTS);
        assertEquals(EditorSettings.DEFAULTS, this.store.editorSettings());
    }

    @Test
    void invalidEditorSettingsFallBackToTheDefaults() {
        final var editor = this.node.node("editor");
        editor.put("separator", "NEL");
        editor.put("tabWidth", "0");
        editor.put("indent", "spaces");
        editor.put("indentSize", "99");
        editor.put("fontFamily", " ");
        editor.put("fontSize", "NaN");
        assertEquals(EditorSettings.DEFAULTS, this.store.editorSettings());
        editor.put("indent", "wavy");
        assertEquals(IndentChoice.LANGUAGE, this.store.editorSettings().indent());
        assertThrows(IllegalArgumentException.class, () -> IndentChoice.spaces(0));
        assertThrows(IllegalArgumentException.class, () -> new EditorSettings(Optional.empty(), OptionalInt.of(33),
                IndentChoice.LANGUAGE, Optional.empty(), OptionalDouble.empty()));
    }

    @Test
    void indentChoicesHaveTheirUnit() {
        assertEquals(Optional.empty(), IndentChoice.LANGUAGE.unit());
        assertEquals(Optional.of("\t"), IndentChoice.TABS.unit());
        assertEquals(Optional.of("  "), IndentChoice.spaces(2).unit());
        assertEquals(LineSeparator.system(), EditorSettings.DEFAULTS.separatorOfNewFiles());
    }

    @Test
    void viewSettingsAreKept() {
        assertEquals(ViewSettings.DEFAULTS, this.store.viewSettings());
        final var chosen = new ViewSettings(true, true, 150);
        this.store.viewSettings(chosen);
        assertEquals(chosen, new SettingsStore(this.node).viewSettings());

        this.node.node("view").put("zoom", "1000");
        assertEquals(ViewSettings.DEFAULT_ZOOM, this.store.viewSettings().zoom(), "out of range");
        this.node.node("view").put("zoom", "big");
        assertEquals(ViewSettings.DEFAULT_ZOOM, this.store.viewSettings().zoom(), "not a number");
    }

    @Test
    void searchSettingsAreKept() {
        assertEquals(SearchSettings.DEFAULTS, this.store.searchSettings());
        final var chosen = new SearchSettings(true, false, true, "*.json, docs/**", "", true);
        this.store.searchSettings(chosen);
        assertEquals(chosen, new SettingsStore(this.node).searchSettings());
        this.store.searchSettings(new SearchSettings(true, false, true, "x".repeat(8193), "", true));
        assertEquals(new SearchSettings(true, false, true, SearchSettings.DEFAULTS.include(), "", true),
                this.store.searchSettings(), "more than the preferences can keep");
    }

    @Test
    void theDisabledPluginsAreKept() {
        assertEquals(Set.of(), this.store.disabledPlugins());
        this.store.disabledPlugins(Set.of("albedo-lang-json-1.0.jar", "my plugin"));
        assertEquals(Set.of("albedo-lang-json-1.0.jar", "my plugin"), new SettingsStore(this.node).disabledPlugins());
        this.store.disabledPlugins(Set.of());
        assertEquals(Set.of(), this.store.disabledPlugins());
        // far more than one value of the preferences could hold
        final var many = IntStream.range(0, 400).mapToObj(i -> "albedo-lang-number-" + i + "-1.0.0.jar")
                .collect(Collectors.toSet());
        this.store.disabledPlugins(many);
        assertEquals(many, this.store.disabledPlugins());
        this.store.disabledPlugins(Set.of("a/b"));
        assertEquals(Set.of("a/b"), this.store.disabledPlugins(), "fewer names leave no old ones behind");
    }

    @Test
    void windowBoundsAreKept() {
        assertTrue(this.store.windowBounds().isEmpty());
        final var bounds = new WindowBounds(10, -20, 800, 600, true);
        this.store.windowBounds(bounds);
        assertEquals(Optional.of(bounds), new SettingsStore(this.node).windowBounds());
    }

    @Test
    void whetherTheSideIsHiddenIsKept() {
        assertFalse(this.store.sideHidden(), "shown on the first run");
        this.store.sideHidden(true);
        assertTrue(new SettingsStore(this.node).sideHidden());
        this.store.sideHidden(false);
        assertFalse(new SettingsStore(this.node).sideHidden());
    }

    @Test
    void invalidWindowBoundsAreIgnored() {
        this.node.node("window").putDouble("width", 0);
        this.node.node("window").putDouble("height", 600);
        assertTrue(this.store.windowBounds().isEmpty());
        assertThrows(IllegalArgumentException.class, () -> new WindowBounds(0, 0, -1, 600, false));
    }
}
