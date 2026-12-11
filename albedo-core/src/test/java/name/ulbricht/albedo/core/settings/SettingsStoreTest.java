package name.ulbricht.albedo.core.settings;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.DayOfWeek;
import java.util.Optional;

import name.ulbricht.albedo.core.testing.InMemoryPreferences;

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
