package name.ulbricht.albedo.compare;

import java.util.Optional;
import java.util.concurrent.CompletableFuture;

import javafx.beans.property.ReadOnlyStringProperty;
import javafx.beans.value.ObservableValue;
import javafx.scene.Parent;

import name.ulbricht.albedo.Views;
import name.ulbricht.albedo.core.task.TaskService;
import name.ulbricht.albedo.editor.EditorView;
import name.ulbricht.albedo.spi.Highlighter;

import jfx.incubator.scene.control.richtext.model.CodeTextModel;

/// A document next to its file on the disk, in the place of its editor: the file on the left, which cannot be
/// edited, the document on the right, where the user goes on editing, and between them an overview of the blocks in
/// which they differ. Lines that differ get a background, and so do the characters that differ within changed lines.
///
/// The layout is `CompareView.fxml`, the comparison the [CompareViewModel]; the texts are compared in the
/// background, again whenever typing pauses. A block can be taken over from the disk into the document.
public final class CompareView {

    private final CompareViewModel model;
    private final CompareController controller;
    private final EditorView disk;
    private final Parent root;

    private CompareView(final EditorView document, final Optional<Highlighter> highlighter, final TaskService tasks) {
        final var disk = new EditorView();
        disk.area().setEditable(false);
        disk.fontOf(document);
        disk.whitespaceOf(document);
        disk.tabSizeOf(document);
        // the lines of both sides stay next to each other
        document.suspendWrap(true);
        disk.highlighter(highlighter);
        this.disk = disk;
        this.model = new CompareViewModel(document, disk, tasks);
        this.controller = new CompareController(this.model, document, disk);
        this.root = Views.load(CompareView.class, this.controller);
    }

    /// Loads the view; the editor of the document moves into it until [#close()].
    ///
    /// @param document the editor of the document
    /// @param highlighter the highlighter of the language of the document, for the text on the disk
    /// @param tasks compares in the background
    /// @return the view, still without the text on the disk
    public static CompareView load(final EditorView document, final Optional<Highlighter> highlighter,
            final TaskService tasks) {
        return new CompareView(document, highlighter, tasks);
    }

    /// Returns the view.
    ///
    /// @return the root of the view
    public Parent node() {
        return this.root;
    }

    /// Shows the text on the disk and compares it with the document; it may be called again when the file changed.
    ///
    /// @param model the text of the file, created with [EditorView#model(String)]
    public void disk(final CodeTextModel model) {
        this.model.disk(model);
    }

    /// Colours the text on the disk in another language, as the document.
    ///
    /// @param highlighter the highlighter, or empty for plain text
    public void highlighter(final Optional<Highlighter> highlighter) {
        this.disk.highlighter(highlighter);
    }

    /// Moves to the next or the previous block, going round at the ends.
    ///
    /// @param forward `true` for the next block
    public void next(final boolean forward) {
        this.model.next(forward);
    }

    /// Takes the current block over from the disk into the document, as one edit that can be undone.
    ///
    /// @return completes with `true` once it is taken over
    public CompletableFuture<Boolean> adopt() {
        return this.model.adopt();
    }

    /// Tells whether no block is the current one, which [#adopt()] would take over.
    ///
    /// @return the property, `true` while no block is selected
    public ObservableValue<Boolean> noCurrentProperty() {
        return this.model.currentProperty().map(index -> index.intValue() < 0);
    }

    /// Returns how many blocks differ or that the comparison failed, as a line for the user, empty until the texts are
    /// compared.
    ///
    /// @return the property
    public ReadOnlyStringProperty statusProperty() {
        return this.model.statusProperty();
    }

    /// Returns how many blocks differ, for tests and for the bar.
    ///
    /// @return the number of blocks of the last comparison
    public int count() {
        return this.model.comparisonProperty().get().hunks().size();
    }

    /// Ends the comparison and gives the editor of the document back, without the colours of the comparison.
    public void close() {
        this.model.close();
        this.controller.close();
    }
}
