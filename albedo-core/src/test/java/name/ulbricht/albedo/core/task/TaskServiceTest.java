package name.ulbricht.albedo.core.task;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.IOException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;

final class TaskServiceTest {

    @Test
    void workRunsOnAVirtualThread() throws Exception {
        try (var tasks = new TaskService()) {
            assertEquals(Boolean.TRUE, tasks.submit(() -> Thread.currentThread().isVirtual()).get(5, TimeUnit.SECONDS));
        }
    }

    @Test
    void exceptionsReachTheResult() {
        try (var tasks = new TaskService()) {
            final var result = tasks.submit(() -> {
                throw new IOException("broken");
            });
            final var e = assertThrows(ExecutionException.class, () -> result.get(5, TimeUnit.SECONDS));
            assertInstanceOf(IOException.class, e.getCause());
        }
    }
}
