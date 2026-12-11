package name.ulbricht.albedo.status;

import static name.ulbricht.albedo.FxTesting.eventually;
import static name.ulbricht.albedo.FxTesting.onFx;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Locale;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import javafx.scene.control.ProgressBar;

import name.ulbricht.albedo.core.task.TaskService;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

final class TaskFieldTest {

    private Locale locale;
    private TaskService tasks;

    @BeforeEach
    void setUp() {
        this.locale = Locale.getDefault();
        Locale.setDefault(Locale.ROOT);
        this.tasks = new TaskService();
    }

    @AfterEach
    void tearDown() {
        this.tasks.running().forEach(task -> task.cancel());
        this.tasks.close();
        Locale.setDefault(this.locale);
    }

    @Test
    void aLongTaskIsShownWithItsProgressAndCanBeCancelled() throws Exception {
        final var field = onFx(() -> new TaskField(this.tasks));
        assertFalse(onFx(field::isVisible), "nothing runs");

        final var started = new CountDownLatch(1);
        final var task = this.tasks.run("Opening big.txt", () -> {
            TaskService.progress(1, 4);
            started.countDown();
            new CountDownLatch(1).await();
            return null;
        });
        started.await(5, TimeUnit.SECONDS);
        eventually("the task is shown", field::isVisible);
        assertEquals("Opening big.txt", onFx(field::getText));
        assertEquals(0.25, onFx(() -> ((ProgressBar) field.getGraphic()).getProgress()));

        final var items = onFx(() -> TaskField.items(this.tasks));
        assertEquals(1, items.size());
        assertEquals("Cancel: Opening big.txt", items.getFirst().getText());
        onFx(() -> {
            items.getFirst().fire();
            return null;
        });
        assertThrows(CancellationException.class, () -> task.result().get(5, TimeUnit.SECONDS));
        eventually("a finished task is hidden", () -> !field.isVisible());
    }

    @Test
    void quickWorkIsNotShown() throws Exception {
        final var task = this.tasks.run("Quick", () -> "done");
        task.result().get(5, TimeUnit.SECONDS);
        assertTrue(TaskField.shown(this.tasks).isEmpty());
    }

    @Test
    void moreTasksAreCounted() throws Exception {
        final var finish = new CountDownLatch(1);
        for (var i = 1; i <= 3; i++) {
            this.tasks.run("Task " + i, () -> {
                finish.await();
                return null;
            });
        }
        eventually("all are shown", () -> TaskField.shown(this.tasks).size() == 3);
        assertEquals("Task 1 +2", TaskField.text(TaskField.shown(this.tasks)));
        finish.countDown();
    }
}
