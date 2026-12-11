package name.ulbricht.albedo.core.settings;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.time.DayOfWeek;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import name.ulbricht.albedo.core.testing.InMemoryPreferences;
import name.ulbricht.albedo.core.testing.TestLanguage;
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
    void windowBoundsAreKept() {
        assertTrue(this.store.windowBounds().isEmpty());
        final var bounds = new WindowBounds(10, -20, 800, 600, true);
        this.store.windowBounds(bounds);
        assertEquals(Optional.of(bounds), new SettingsStore(this.node).windowBounds());
    }

    @Test
    void invalidWindowBoundsAreIgnored() {
        this.node.node("window").putDouble("width", 0);
        this.node.node("window").putDouble("height", 600);
        assertTrue(this.store.windowBounds().isEmpty());
        assertThrows(IllegalArgumentException.class, () -> new WindowBounds(0, 0, -1, 600, false));
    }
}
