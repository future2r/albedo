package name.ulbricht.albedo.tabs;

import java.util.concurrent.CompletableFuture;
import java.util.function.Function;
import java.util.function.UnaryOperator;

import javafx.application.Platform;
import javafx.scene.Node;

import name.ulbricht.albedo.Views;
import name.ulbricht.albedo.core.edit.Search.Query;
import name.ulbricht.albedo.core.task.TaskService;
import name.ulbricht.albedo.editor.EditorView;

/// The bar below an editor that finds and replaces text: a field for the text, switches for case, whole words and
/// regular expressions, the number of matches, and on a second row the replacement. The layout is
/// `FindBarView.fxml`, the state and the search the [FindBarViewModel].
final class FindBarView {

    private final FindBarViewModel model;
    private final FindBarController controller;
    private final Node root;

    private FindBarView(final FindBarViewModel model) {
        this.model = model;
        this.controller = new FindBarController(model);
        this.root = Views.load(FindBarView.class, this.controller);
    }

    /// Loads the bar of an editor.
    ///
    /// @param editor the editor
    /// @param tasks searches in the background
    /// @param transform changes the whole text in the background as one edit
    /// @param close hides the bar
    /// @return the bar
    static FindBarView load(final EditorView editor, final TaskService tasks,
            final Function<UnaryOperator<String>, CompletableFuture<Boolean>> transform, final Runnable close) {
        return new FindBarView(new FindBarViewModel(editor, tasks, transform, close));
    }

    /// Returns the bar.
    ///
    /// @return the node of the bar
    Node node() {
        return this.root;
    }

    /// Prepares the bar to be shown: a selection within one line becomes the text to find, and the field gets the
    /// focus.
    ///
    /// @param withReplace `true` to show the row of the replacement too
    void open(final boolean withReplace) {
        this.model.open(withReplace);
        Platform.runLater(this.controller::focus);
    }

    /// Stops showing the matches.
    void closed() {
        this.model.closed();
    }

    /// Selects the next or the previous match.
    ///
    /// @param forward `true` for the next one
    /// @return completes when the match is selected, or there is none
    CompletableFuture<Void> next(final boolean forward) {
        return this.model.next(forward);
    }

    /// Returns the query of the bar.
    ///
    /// @return what the bar looks for
    Query query() {
        return this.model.query();
    }

    /// Sets what the bar looks for, as if the user had typed it.
    ///
    /// @param query the query
    /// @param replacement the replacement
    void query(final Query query, final String replacement) {
        this.model.query(query, replacement);
    }

    /// Returns what the bar shows about the matches.
    ///
    /// @return the text of the count
    String status() {
        return this.model.countProperty().get();
    }

    /// Replaces the selected match and selects the next one; without a selected match it only finds the next one.
    ///
    /// @return completes when the next match is selected
    CompletableFuture<Void> replaceOne() {
        return this.model.replaceOne();
    }

    /// Replaces every match, as one edit.
    ///
    /// @return completes with `true` once the text is replaced
    CompletableFuture<Boolean> replaceAll() {
        return this.model.replaceAll();
    }
}
