package name.ulbricht.albedo.tabs;

import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;
import java.util.function.UnaryOperator;

import javafx.animation.PauseTransition;
import javafx.application.Platform;
import javafx.css.PseudoClass;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.Tooltip;
import javafx.scene.input.KeyCode;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.util.Duration;

import name.ulbricht.albedo.Messages;
import name.ulbricht.albedo.core.edit.Search;
import name.ulbricht.albedo.core.edit.Search.Count;
import name.ulbricht.albedo.core.edit.Search.Match;
import name.ulbricht.albedo.core.edit.Search.Query;
import name.ulbricht.albedo.core.task.TaskService;
import name.ulbricht.albedo.editor.EditorView;

import jfx.incubator.scene.control.richtext.TextPos;

/// The bar below an editor that finds and replaces text: a field for the text, switches for case, whole words and
/// regular expressions, the number of matches, and on a second row the replacement.
///
/// The text is searched in the background; a result counts only if the text was not edited meanwhile and no later
/// search was started. Replacing all changes the text in the background too, as one edit; it can be undone unless it
/// changes more than a million characters.
final class FindBar {

    private static final Executor FX = Platform::runLater;
    private static final PseudoClass INVALID = PseudoClass.getPseudoClass("invalid");
    // the order of matches in the text
    private static final Comparator<Match> ORDER = Comparator.comparingInt(Match::line).thenComparingInt(Match::start);
    // how long typing pauses before the matches are found again
    private static final Duration REFRESH_DELAY = Duration.millis(150);

    private final EditorView editor;
    private final TaskService tasks;
    private final Function<UnaryOperator<String>, CompletableFuture<Boolean>> transform;
    private final TextField find = new TextField();
    private final TextField replace = new TextField();
    private final ToggleButton matchCase = toggle("Aa", "find.matchCase");
    private final ToggleButton wholeWord = toggle("W", "find.wholeWord");
    private final ToggleButton regex = toggle(".*", "find.regex");
    private final Label count = new Label();
    private final HBox replaceRow;
    private final VBox root;
    private final Runnable close;
    // counts the searches: only the latest one shows its result
    private long searches;
    // whether the bar is shown, so the matches follow the edits
    private boolean shown;

    /// Creates the bar of an editor.
    ///
    /// @param editor the editor
    /// @param tasks searches in the background
    /// @param transform changes the whole text in the background as one edit
    /// @param close hides the bar
    FindBar(final EditorView editor, final TaskService tasks,
            final Function<UnaryOperator<String>, CompletableFuture<Boolean>> transform, final Runnable close) {
        this.editor = editor;
        this.tasks = tasks;
        this.transform = transform;
        this.close = close;
        this.find.setPromptText(Messages.get("find.prompt"));
        this.find.getStyleClass().add("find-field");
        this.replace.setPromptText(Messages.get("find.replacePrompt"));
        this.replace.getStyleClass().add("find-field");
        this.replace.textProperty().subscribe(_ -> this.replace.pseudoClassStateChanged(INVALID, false));
        this.count.getStyleClass().add("find-count");
        HBox.setHgrow(this.find, Priority.ALWAYS);
        HBox.setHgrow(this.replace, Priority.ALWAYS);
        final var findRow = row(this.find, this.matchCase, this.wholeWord, this.regex, this.count,
                button("↑", "find.previous", () -> next(false)), button("↓", "find.next", () -> next(true)),
                button("✕", "find.close", this.close));
        this.replaceRow = row(this.replace, button(Messages.get("find.replace"), null, this::replaceOne),
                button(Messages.get("find.replaceAll"), null, this::replaceAll));
        this.root = new VBox(findRow, this.replaceRow);
        this.root.getStyleClass().add("find-bar");

        this.find.textProperty().subscribe(() -> searchFromSelection());
        this.matchCase.selectedProperty().subscribe(() -> searchFromSelection());
        this.wholeWord.selectedProperty().subscribe(() -> searchFromSelection());
        this.regex.selectedProperty().subscribe(() -> searchFromSelection());
        this.find.setOnKeyPressed(event -> {
            if (event.getCode() == KeyCode.ENTER) {
                next(!event.isShiftDown());
                event.consume();
            }
        });
        this.replace.setOnKeyPressed(event -> {
            if (event.getCode() == KeyCode.ENTER) {
                replaceOne();
                event.consume();
            }
        });
        this.root.setOnKeyPressed(event -> {
            if (event.getCode() == KeyCode.ESCAPE) {
                this.close.run();
                event.consume();
            }
        });
        final var pause = new PauseTransition(REFRESH_DELAY);
        pause.setOnFinished(_ -> refresh());
        this.editor.addEditListener(pause::playFromStart);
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
        this.shown = true;
        this.replaceRow.setVisible(withReplace);
        this.replaceRow.setManaged(withReplace);
        final var selection = this.editor.area().getSelection();
        if (selection != null && this.editor.area().hasNonEmptySelection()
                && selection.getMin().index() == selection.getMax().index()) {
            final var line = this.editor.area().getPlainText(selection.getMin().index());
            this.find.setText(line.substring(selection.getMin().offset(), selection.getMax().offset()));
        }
        Platform.runLater(() -> {
            this.find.requestFocus();
            this.find.selectAll();
        });
        searchFromSelection();
    }

    /// Stops showing the matches.
    void closed() {
        this.shown = false;
        this.searches++;
        this.editor.showMatches(List.of());
    }

    /// Finds the matches again after an edit, in the background, and shows them; the selection and the count stay.
    private void refresh() {
        final var pattern = query().pattern();
        if (!this.shown || pattern.isEmpty()) {
            return;
        }
        final var call = ++this.searches;
        final var lines = this.editor.lines();
        final var version = this.editor.version();
        this.tasks.submit(() -> Search.all(lines, pattern.get())).thenAcceptAsync(all -> {
            if (call == this.searches && version == this.editor.version()) {
                this.editor.showMatches(all);
            }
        }, FX);
    }

    /// Selects the next or the previous match.
    ///
    /// @param forward `true` for the next one
    /// @return completes when the match is selected, or there is none
    CompletableFuture<Void> next(final boolean forward) {
        final var selection = this.editor.area().getSelection();
        final var from = selection == null ? TextPos.ZERO : forward ? selection.getMax() : selection.getMin();
        return search(from, forward);
    }

    /// Returns the query of the bar.
    ///
    /// @return what the bar looks for
    Query query() {
        return new Query(this.find.getText(), this.matchCase.isSelected(), this.wholeWord.isSelected(),
                this.regex.isSelected());
    }

    /// Sets what the bar looks for, as if the user had typed it.
    ///
    /// @param query the query
    /// @param replacement the replacement
    void query(final Query query, final String replacement) {
        this.matchCase.setSelected(query.matchCase());
        this.wholeWord.setSelected(query.wholeWord());
        this.regex.setSelected(query.regex());
        this.find.setText(query.text());
        this.replace.setText(replacement);
    }

    /// Returns what the bar shows about the matches.
    ///
    /// @return the text of the count
    String status() {
        return this.count.getText();
    }

    /// Replaces the selected match and selects the next one; without a selected match it only finds the next one.
    ///
    /// @return completes when the next match is selected
    CompletableFuture<Void> replaceOne() {
        final var query = query();
        final var pattern = query.pattern();
        if (!isValidReplacement(query)) {
            return CompletableFuture.completedFuture(null);
        }
        final var selection = this.editor.area().getSelection();
        if (pattern.isPresent() && selection != null && this.editor.area().hasNonEmptySelection()) {
            final var start = selection.getMin();
            final var end = selection.getMax();
            final var line = this.editor.area().getPlainText(start.index());
            final var found = start.index() == end.index()
                    ? Search.find(List.of(line), pattern.get(), 0, start.offset(), true)
                    : Optional.<Match>empty();
            if (found.isPresent() && found.get().start() == start.offset() && found.get().end() == end.offset()) {
                final var text = Search.replacement(query, pattern.get(), line, found.get(), this.replace.getText());
                this.editor.area().replaceText(start, end, text);
                return search(TextPos.ofLeading(start.index(), start.offset() + text.length()), true);
            }
        }
        return next(true);
    }

    /// Replaces every match, as one edit.
    ///
    /// @return completes with `true` once the text is replaced
    CompletableFuture<Boolean> replaceAll() {
        final var query = query();
        final var pattern = query.pattern();
        if (pattern.isEmpty() || !isValidReplacement(query)) {
            return CompletableFuture.completedFuture(false);
        }
        final var replacement = this.replace.getText();
        final var replaced = new AtomicInteger();
        return this.transform.apply(text -> {
            final var result = Search.replaceAll(text, query, pattern.get(), replacement);
            replaced.set(result.count());
            return result.text();
        }).thenApplyAsync(done -> {
            if (done) {
                this.count.setText(Messages.format("find.replaced", String.valueOf(replaced.get())));
            }
            return done;
        }, FX);
    }

    /// Marks a replacement that refers to a group the expression does not have, and says so in the count.
    private boolean isValidReplacement(final Query query) {
        final var valid = !query.regex() || query.pattern()
                .map(pattern -> Search.isValidReplacement(pattern, this.replace.getText())).orElse(true);
        this.replace.pseudoClassStateChanged(INVALID, !valid);
        if (!valid) {
            this.count.setText(Messages.get("find.invalidReplacement"));
        }
        return valid;
    }

    private void searchFromSelection() {
        final var selection = this.editor.area().getSelection();
        search(selection == null ? TextPos.ZERO : selection.getMin(), true);
    }

    /// Looks for the next or the previous match from a position on and counts the matches, in the background.
    private CompletableFuture<Void> search(final TextPos from, final boolean forward) {
        final var call = ++this.searches;
        final var query = query();
        final var pattern = query.pattern();
        this.find.pseudoClassStateChanged(INVALID, query.isInvalid());
        if (pattern.isEmpty()) {
            this.editor.showMatches(List.of());
            this.count.setText(query.isInvalid() ? Messages.get("find.invalid") : "");
            return CompletableFuture.completedFuture(null);
        }
        final var lines = this.editor.lines();
        final var version = this.editor.version();
        // the pattern of the user may take long: it runs only in the background, also for the backgrounds
        return this.tasks.submit(() -> {
            final var match = Search.find(lines, pattern.get(), from.index(), from.offset(), forward);
            final var all = Search.all(lines, pattern.get());
            final var position = match.map(found -> Collections.binarySearch(all, found, ORDER) + 1).orElse(0);
            return new Result(match, all, new Count(all.size(), Math.max(position, 0)));
        }).thenAcceptAsync(result -> {
            if (call != this.searches || version != this.editor.version()) {
                return;
            }
            this.editor.showMatches(result.all());
            result.match().ifPresent(match -> this.editor.select(match.line(), match.start(), match.end()));
            this.count.setText(result.count().total() == 0 ? Messages.get("find.none")
                    : Messages.format("find.count", String.valueOf(result.count().position()),
                            String.valueOf(result.count().total())));
        }, FX);
    }

    private static HBox row(final Node... nodes) {
        final var row = new HBox(4, nodes);
        row.setAlignment(Pos.CENTER_LEFT);
        return row;
    }

    private static ToggleButton toggle(final String text, final String tooltip) {
        final var toggle = new ToggleButton(text);
        toggle.setTooltip(new Tooltip(Messages.get(tooltip)));
        toggle.setFocusTraversable(false);
        return toggle;
    }

    private static Button button(final String text, final String tooltip, final Runnable action) {
        final var button = new Button(text);
        if (tooltip != null) {
            button.setTooltip(new Tooltip(Messages.get(tooltip)));
        }
        button.setOnAction(_ -> action.run());
        return button;
    }

    /// A match, all matches and their count.
    private record Result(Optional<Match> match, List<Match> all, Count count) {
    }
}
