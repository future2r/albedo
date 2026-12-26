package name.ulbricht.albedo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import name.ulbricht.albedo.core.log.Log;

final class AlbedoAppTest {

    @Test
    void anExceptionNobodyCaughtIsLoggedAndGoesToTheHandlerThereWas() throws Exception {
        final var before = Thread.getDefaultUncaughtExceptionHandler();
        final var handled = new ArrayList<Throwable>();
        final var error = new IllegalStateException("expected by the test");
        try {
            Thread.setDefaultUncaughtExceptionHandler((_, uncaught) -> handled.add(uncaught));
            AlbedoApp.logUncaught();
            Thread.ofPlatform().name("failing").start(() -> {
                throw error;
            }).join();
        } finally {
            Thread.setDefaultUncaughtExceptionHandler(before);
        }
        assertEquals(List.of(error), handled);
        assertTrue(Log.application().entries().stream().anyMatch(entry -> entry.source().equals("failing")
                && entry.message().equals("Uncaught exception: " + error)));
    }
}
