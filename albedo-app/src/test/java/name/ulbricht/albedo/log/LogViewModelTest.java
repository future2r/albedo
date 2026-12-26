package name.ulbricht.albedo.log;

import static name.ulbricht.albedo.FxTesting.eventually;
import static name.ulbricht.albedo.FxTesting.onFx;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.OutputStream;
import java.io.PrintStream;
import java.util.ArrayList;
import java.util.List;

import javafx.event.ActionEvent;
import javafx.scene.control.Button;
import javafx.scene.control.SplitPane;
import javafx.scene.control.TableView;
import javafx.scene.control.TextArea;
import javafx.scene.layout.VBox;

import org.junit.jupiter.api.Test;

import name.ulbricht.albedo.core.log.Log;
import name.ulbricht.albedo.core.log.LogEntry;

final class LogViewModelTest {

    private final Log log = new Log(() -> new PrintStream(OutputStream.nullOutputStream()));

    private void awaitMessages(final LogViewModel model, final String... messages) throws Exception {
        eventually(String.join(", ", messages), () -> model.entries().stream().map(LogEntry::message).toList()
                .equals(List.of(messages)));
    }

    private static SplitPane split(final LogView view) {
        return (SplitPane) ((VBox) view.node()).getChildren().getLast();
    }

    @Test
    void theNewestEntryComesFirstAndOldOnesGo() throws Exception {
        this.log.info("test", "one");
        final var model = onFx(() -> new LogViewModel(this.log));
        this.log.info("test", "two");
        awaitMessages(model, "two", "one");
        this.log.clear();
        this.log.info("test", "three");
        awaitMessages(model, "three");
        for (var i = 0; i < Log.MAX; i++) {
            this.log.info("test", "entry " + i);
        }
        eventually("the first entry is gone", () -> model.entries().size() == Log.MAX
                && model.entries().getLast().message().equals("entry 0"));
        this.log.info("test", "last");
        eventually("one more is gone", () -> model.entries().getFirst().message().equals("last")
                && model.entries().getLast().message().equals("entry 1"));
    }

    @Test
    void onlyAnErrorThatCameWhileTheLogWasHiddenIsUnseen() throws Exception {
        this.log.error("test", "before");
        final var model = onFx(() -> new LogViewModel(this.log));
        this.log.info("test", "info");
        awaitMessages(model, "info", "before");
        assertFalse(onFx(() -> model.unseenProperty().get()), "neither an information nor what was there before");
        this.log.error("test", "error");
        eventually("unseen", () -> model.unseenProperty().get());
        onFx(() -> {
            model.shownProperty().set(true);
            return null;
        });
        assertFalse(onFx(() -> model.unseenProperty().get()));
        this.log.error("test", "while shown");
        awaitMessages(model, "while shown", "error", "info", "before");
        assertFalse(onFx(() -> model.unseenProperty().get()));
    }

    @Test
    void theDetailsGoWithTheEntryTheyBelongTo() throws Exception {
        this.log.info("test", "first");
        final var model = onFx(() -> new LogViewModel(this.log));
        final var details = onFx(() -> {
            final var view = LogView.load(model);
            view.focus();
            return (TextArea) split(view).getItems().getLast();
        });
        this.log.info("test", "second");
        awaitMessages(model, "second", "first");
        assertEquals("test\nfirst", onFx(details::getText), "a new entry does not change the selection");
        for (var i = 0; i < Log.MAX - 1; i++) {
            this.log.info("test", "entry " + i);
        }
        eventually("the first entry is gone", () -> model.entries().getLast().message().equals("second"));
        assertFalse(onFx(details::getText).contains("first"), "the entry is gone");
        this.log.clear();
        awaitMessages(model);
        assertEquals("", onFx(details::getText));
    }

    @Test
    void theViewShowsTheDetailsOfTheSelectedEntryAndCopiesAll() throws Exception {
        this.log.info("start", "ready");
        this.log.error("plugin", "Failed", new IllegalStateException("broken"));
        final var model = onFx(() -> new LogViewModel(this.log));
        final var copied = new ArrayList<String>();
        final var view = onFx(() -> LogView.load(model, copied::add));
        onFx(() -> {
            view.focus();
            return null;
        });
        onFx(() -> {
            final var split = split(view);
            final var table = (TableView<?>) split.getItems().getFirst();
            final var details = (TextArea) split.getItems().getLast();
            assertTrue(details.getText().startsWith("plugin\nFailed: java.lang.IllegalStateException: broken\n\n"),
                    "the newest entry is selected");
            table.getSelectionModel().select(1);
            assertEquals("start\nready", details.getText());
            view.node().lookupAll(".button").stream().map(Button.class::cast).filter(button -> !button.isDisabled())
                    .findFirst().orElseThrow().fireEvent(new ActionEvent());
            return null;
        });
        final var lines = copied.getFirst().lines().toList();
        assertTrue(lines.getFirst().endsWith(" INFO start - ready"), lines.getFirst());
        assertTrue(lines.get(1).endsWith(" ERROR plugin - Failed: java.lang.IllegalStateException: broken"));
        assertTrue(lines.get(3).startsWith("\tat "), "with the stack trace");
        onFx(() -> {
            model.clear();
            return null;
        });
        awaitMessages(model);
    }
}
