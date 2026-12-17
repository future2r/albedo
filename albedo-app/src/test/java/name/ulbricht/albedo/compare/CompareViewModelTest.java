package name.ulbricht.albedo.compare;

import static name.ulbricht.albedo.FxTesting.await;
import static name.ulbricht.albedo.FxTesting.eventually;
import static name.ulbricht.albedo.FxTesting.onFx;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.OptionalInt;

import javafx.scene.Scene;
import javafx.scene.layout.StackPane;

import name.ulbricht.albedo.Messages;
import name.ulbricht.albedo.core.task.TaskService;
import name.ulbricht.albedo.editor.EditorView;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import jfx.incubator.scene.control.richtext.CodeArea;
import jfx.incubator.scene.control.richtext.TextPos;
import jfx.incubator.scene.control.richtext.model.StyleAttributeMap;

final class CompareViewModelTest {

    private final TaskService tasks = new TaskService();
    private Locale locale;
    private EditorView document;
    private CompareViewModel model;

    @BeforeEach
    void compare() throws Exception {
        this.locale = Locale.getDefault();
        Locale.setDefault(Locale.ROOT);
        this.model = onFx(() -> {
            this.document = new EditorView();
            // the area undoes through its skin, which it gets with the style sheets of a scene
            new Scene(new StackPane(this.document.area())).getRoot().applyCss();
            this.document.load("one\nmine\nthree\nfour\nadded");
            final var disk = new EditorView();
            disk.area().setEditable(false);
            final var created = new CompareViewModel(this.document, disk, this.tasks);
            created.disk(EditorView.model("one\ntheirs\nthree\nfour"));
            return created;
        });
        eventually("compared", () -> this.model.comparisonProperty().get().hunks().size() == 2);
    }

    @AfterEach
    void stop() {
        this.tasks.close();
        Locale.setDefault(this.locale);
    }

    @Test
    void theStatusCountsTheBlocks() throws Exception {
        assertEquals(Messages.format("compare.count", 2), onFx(() -> this.model.statusProperty().get()));
        assertEquals("2 differences", onFx(() -> this.model.statusProperty().get()));
        assertEquals(-1, onFx(() -> this.model.currentProperty().get()), "none selected at first");
    }

    @Test
    void tabsAreAsWideOnBothSides() throws Exception {
        final var sizes = onFx(() -> {
            final var editor = new EditorView();
            editor.tabSize(OptionalInt.of(3));
            final var view = CompareView.load(editor, Optional.empty(), this.tasks);
            final var areas = view.node().lookupAll(".code-area").stream().map(CodeArea.class::cast).toList();
            final var first = areas.stream().map(CodeArea::getTabSize).toList();
            editor.tabSize(OptionalInt.of(5));
            return List.of(first, areas.stream().map(CodeArea::getTabSize).toList());
        });
        assertEquals(List.of(List.of(3, 3), List.of(5, 5)), sizes);
    }

    @Test
    void nextAndPreviousGoRoundAndMoveTheCaret() throws Exception {
        assertEquals(0, onFx(() -> {
            this.model.next(true);
            return this.model.currentProperty().get();
        }));
        assertEquals(1, onFx(() -> this.document.area().getCaretPosition().index()));
        assertEquals(1, onFx(() -> {
            this.model.next(true);
            return this.model.currentProperty().get();
        }));
        assertEquals(4, onFx(() -> this.document.area().getCaretPosition().index()));
        assertEquals(0, onFx(() -> {
            this.model.next(true);
            return this.model.currentProperty().get();
        }), "round to the first");
        assertEquals(1, onFx(() -> {
            this.model.next(false);
            return this.model.currentProperty().get();
        }), "round to the last");
    }

    @Test
    void aBlockIsTakenOverAsOneEditThatCanBeUndone() throws Exception {
        onFx(() -> {
            this.model.select(0);
            return null;
        });
        assertTrue(await(onFx(this.model::adopt)));
        assertEquals("one\ntheirs\nthree\nfour\nadded", onFx(() -> this.document.text()));
        eventually("compared again", () -> this.model.comparisonProperty().get().hunks().size() == 1);
        assertEquals(0, onFx(() -> this.model.currentProperty().get()), "the next block is the current one");
        assertTrue(await(onFx(this.model::adopt)), "the added line is removed");
        assertEquals("one\ntheirs\nthree\nfour", onFx(() -> this.document.text()));
        eventually("no differences", () -> this.model.comparisonProperty().get().hunks().isEmpty());
        assertEquals("no differences", onFx(() -> this.model.statusProperty().get()));
        assertFalse(await(onFx(this.model::adopt)), "nothing left to take over");
        onFx(() -> {
            this.document.area().undo();
            this.document.area().undo();
            return null;
        });
        assertEquals("one\nmine\nthree\nfour\nadded", onFx(() -> this.document.text()));
    }

    @Test
    void aBlockOfAnOlderTextIsNotTakenOver() throws Exception {
        final var adopted = onFx(() -> {
            this.model.select(0);
            // the comparison does not know the new first line yet
            this.document.area().insertText(TextPos.ofLeading(0, 0), "new\n", StyleAttributeMap.EMPTY);
            return this.model.adopt();
        });
        assertFalse(await(adopted));
        assertEquals("new\none\nmine\nthree\nfour\nadded", onFx(() -> this.document.text()), "nothing replaced");
        eventually("compared again at once", () -> this.model.comparisonProperty().get().hunks().size() == 3);
        assertTrue(await(onFx(() -> {
            this.model.select(1);
            return this.model.adopt();
        })));
        assertEquals("new\none\ntheirs\nthree\nfour\nadded", onFx(() -> this.document.text()));
    }

    @Test
    void aComparisonThatFailsTakesTheBlocksAwayAndSaysSo() throws Exception {
        // a closed service refuses the work, so the comparison fails
        this.tasks.close();
        onFx(() -> {
            this.model.select(0);
            this.model.compare();
            return null;
        });
        eventually("the failure is shown", () -> this.model.statusProperty().get().equals("comparison failed"));
        assertTrue(onFx(() -> this.model.comparisonProperty().get().hunks().isEmpty()));
        assertEquals(-1, onFx(() -> this.model.currentProperty().get()));
    }

    @Test
    void editsAreComparedAgainWhenTypingPauses() throws Exception {
        onFx(() -> this.document.area().insertText(TextPos.ofLeading(3, 0), "new\n", StyleAttributeMap.EMPTY));
        eventually("the new line is a block", () -> this.model.comparisonProperty().get().hunks().size() == 3);
        onFx(() -> {
            this.model.close();
            return this.document.area().insertText(TextPos.ofLeading(0, 0), "after\n", StyleAttributeMap.EMPTY);
        });
        Thread.sleep(600);
        assertEquals(3, onFx(() -> this.model.comparisonProperty().get().hunks().size()), "closed: not followed");
    }
}
