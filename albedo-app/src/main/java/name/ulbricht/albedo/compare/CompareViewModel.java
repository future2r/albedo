package name.ulbricht.albedo.compare;

import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;

import javafx.animation.PauseTransition;
import javafx.application.Platform;
import javafx.beans.property.ReadOnlyIntegerProperty;
import javafx.beans.property.ReadOnlyIntegerWrapper;
import javafx.beans.property.ReadOnlyObjectProperty;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.beans.property.ReadOnlyStringProperty;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.util.Duration;
import javafx.util.Subscription;

import name.ulbricht.albedo.Messages;
import name.ulbricht.albedo.core.task.TaskService;
import name.ulbricht.albedo.editor.EditorView;
import name.ulbricht.albedo.editor.TextEdit;

import jfx.incubator.scene.control.richtext.model.CodeTextModel;

/// The state of a comparison of a document with its file on the disk: the text on the disk, the blocks in which
/// they differ, the block the user looks at, and a line that counts the blocks.
///
/// The document stays editable; when typing pauses, the texts are compared again in the background. A block can be
/// taken over from the disk into the document, as one edit that can be undone. Every method is called on the JavaFX
/// thread.
final class CompareViewModel {

    // how long typing pauses before the texts are compared again
    private static final Duration DELAY = Duration.millis(300);

    private final EditorView document;
    private final EditorView disk;
    private final TaskService tasks;
    private final ReadOnlyObjectWrapper<Comparison> comparison =
            new ReadOnlyObjectWrapper<>(this, "comparison", Comparison.NONE);
    private final ReadOnlyIntegerWrapper current = new ReadOnlyIntegerWrapper(this, "current", -1);
    private final ReadOnlyStringWrapper status = new ReadOnlyStringWrapper(this, "status", "");
    private final PauseTransition pause = new PauseTransition(DELAY);
    private final Subscription edits;
    private List<String> diskLines = List.of("");
    // the texts the shown comparison was made of; a block can only be taken over while they are the same
    private long comparedVersion = -1;
    private List<String> comparedDisk = List.of();
    // one comparison at a time: the next one starts when the running one is done
    private boolean comparing;
    private boolean again;
    private boolean closed;

    /// Creates the view model.
    ///
    /// @param document the editor of the document
    /// @param disk the editor that shows the file on the disk, which cannot be edited
    /// @param tasks compares in the background
    CompareViewModel(final EditorView document, final EditorView disk, final TaskService tasks) {
        this.document = document;
        this.disk = disk;
        this.tasks = tasks;
        this.pause.setOnFinished(_ -> compare());
        this.edits = document.addEditListener(this.pause::playFromStart);
    }

    /// Returns the result of the last comparison.
    ///
    /// @return the property
    ReadOnlyObjectProperty<Comparison> comparisonProperty() {
        return this.comparison.getReadOnlyProperty();
    }

    /// Returns the index of the block the user looks at.
    ///
    /// @return the property, -1 if none
    ReadOnlyIntegerProperty currentProperty() {
        return this.current.getReadOnlyProperty();
    }

    /// Returns a line that counts the blocks or says that the comparison failed, empty until the texts are compared.
    ///
    /// @return the property
    ReadOnlyStringProperty statusProperty() {
        return this.status.getReadOnlyProperty();
    }

    /// Shows the text on the disk and compares it with the document.
    ///
    /// @param model the text of the file, created with [EditorView#model(String)]
    void disk(final CodeTextModel model) {
        this.disk.load(model);
        this.diskLines = this.disk.lines();
        compare();
    }

    /// Compares the texts in the background, unless a comparison runs; then it compares once more after it.
    void compare() {
        if (this.closed) {
            return;
        }
        if (this.comparing) {
            this.again = true;
            return;
        }
        this.comparing = true;
        final var version = this.document.version();
        final var lines = this.document.lines();
        final var onDisk = this.diskLines;
        this.tasks.run(Messages.get("task.compare"), () -> Comparison.of(onDisk, lines)).result()
                .whenCompleteAsync((result, error) -> {
                    this.comparing = false;
                    if (this.closed) {
                        return;
                    }
                    if (result != null && !this.again && this.document.version() == version
                            && onDisk == this.diskLines) {
                        show(result, version, onDisk);
                    } else if (result != null || this.again) {
                        // the text changed meanwhile
                        this.again = false;
                        compare();
                    } else if (!(error instanceof CancellationException)) {
                        failed();
                    }
                }, Platform::runLater);
    }

    /// Takes the blocks of the last comparison away, which no longer fit the texts, and says that it failed.
    private void failed() {
        this.comparison.set(Comparison.NONE);
        this.current.set(-1);
        this.status.set(Messages.get("compare.failed"));
    }

    private void show(final Comparison result, final long version, final List<String> onDisk) {
        this.comparedVersion = version;
        this.comparedDisk = onDisk;
        this.comparison.set(result);
        final var count = result.hunks().size();
        if (this.current.get() >= count) {
            this.current.set(count - 1);
        }
        this.status.set(Messages.format("compare.count", count));
    }

    /// Moves to the next or the previous block, going round at the ends, and shows it on both sides.
    ///
    /// @param forward `true` for the next block
    void next(final boolean forward) {
        final var count = this.comparison.get().hunks().size();
        if (count == 0) {
            return;
        }
        final var index = this.current.get();
        if (forward) {
            select((index + 1) % count);
        } else {
            select(index <= 0 ? count - 1 : index - 1);
        }
    }

    /// Makes a block the one the user looks at and shows it on both sides; the document gets the caret.
    ///
    /// @param index the index of the block
    void select(final int index) {
        final var hunk = this.comparison.get().hunks().get(index);
        this.current.set(index);
        this.disk.moveTo(hunk.oldStart(), 0);
        this.document.moveTo(hunk.newStart(), 0);
    }

    /// Takes the block the user looks at over from the disk into the document.
    ///
    /// @return completes with `true` once the document holds the lines of the disk, `false` if there is no block or
    ///     the texts changed since they were compared; then they are compared again at once
    CompletableFuture<Boolean> adopt() {
        final var hunks = this.comparison.get().hunks();
        final var index = this.current.get();
        if (index < 0 || index >= hunks.size()) {
            return CompletableFuture.completedFuture(false);
        }
        if (this.document.version() != this.comparedVersion || this.diskLines != this.comparedDisk) {
            // the blocks belong to an older text
            this.pause.stop();
            compare();
            return CompletableFuture.completedFuture(false);
        }
        final var hunk = hunks.get(index);
        final var version = this.document.version();
        final var lines = this.document.lines();
        final var replacement = List.copyOf(this.diskLines.subList(hunk.oldStart(), hunk.oldEnd()));
        return this.tasks.submit(() -> TextEdit.replace(lines, hunk.newStart(), hunk.newEnd(), replacement))
                .thenApplyAsync(edit -> {
                    if (this.closed || this.document.version() != version) {
                        return false;
                    }
                    edit.ifPresent(this.document::apply);
                    // the edit compares again when typing pauses; the user sees the result at once
                    this.pause.stop();
                    compare();
                    return true;
                }, Platform::runLater);
    }

    /// Ends the comparison: edits of the document are no longer followed.
    void close() {
        this.closed = true;
        this.pause.stop();
        this.edits.unsubscribe();
    }
}
