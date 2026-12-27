package name.ulbricht.albedo.tabs;

import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.function.UnaryOperator;
import java.util.regex.Pattern;

import javafx.animation.PauseTransition;
import javafx.application.Platform;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.ReadOnlyBooleanProperty;
import javafx.beans.property.ReadOnlyBooleanWrapper;
import javafx.beans.property.ReadOnlyStringProperty;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.beans.property.SimpleStringProperty;
import javafx.beans.property.StringProperty;
import javafx.util.Duration;

import name.ulbricht.albedo.Messages;
import name.ulbricht.albedo.core.edit.Search;
import name.ulbricht.albedo.core.edit.Search.Count;
import name.ulbricht.albedo.core.edit.Search.Match;
import name.ulbricht.albedo.core.edit.Search.Query;
import name.ulbricht.albedo.core.task.TaskService;
import name.ulbricht.albedo.editor.EditorView;

import jfx.incubator.scene.control.richtext.TextPos;

/// The view model of the find bar of an editor: the text to find, the switches for case, whole words and regular
/// expressions, the replacement and what the bar tells about the matches.
///
/// The text is searched in the background; a result counts only if the text was not edited meanwhile and no later
/// search was started. Replacing all changes the text in the background too, as one edit; it can be undone unless it
/// is a very large one.
final class FindBarViewModel {

    private static final Executor FX = Platform::runLater;
    // the order of matches in the text
    private static final Comparator<Match> ORDER = Comparator.comparingInt(Match::line).thenComparingInt(Match::start);
    // how long typing pauses before the matches are found again
    private static final Duration REFRESH_DELAY = Duration.millis(150);

    private final EditorView editor;
    private final TaskService tasks;
    private final Function<UnaryOperator<String>, CompletableFuture<Boolean>> transform;
    private final Runnable close;
    private final StringProperty find = new SimpleStringProperty(this, "find", "");
    private final StringProperty replace = new SimpleStringProperty(this, "replace", "");
    private final BooleanProperty matchCase = new SimpleBooleanProperty(this, "matchCase");
    private final BooleanProperty wholeWord = new SimpleBooleanProperty(this, "wholeWord");
    private final BooleanProperty regex = new SimpleBooleanProperty(this, "regex");
    private final ReadOnlyStringWrapper count = new ReadOnlyStringWrapper(this, "count", "");
    private final ReadOnlyBooleanWrapper findInvalid = new ReadOnlyBooleanWrapper(this, "findInvalid");
    private final ReadOnlyBooleanWrapper replaceInvalid = new ReadOnlyBooleanWrapper(this, "replaceInvalid");
    private final ReadOnlyBooleanWrapper replacing = new ReadOnlyBooleanWrapper(this, "replacing");
    // counts the searches: only the latest one shows its result, and those before stop in the background
    private volatile int searches;
    // counts how often the matches were found again: only the latest time counts, too
    private volatile int refreshes;
    // whether the bar is shown, so the matches follow the edits
    private boolean shown;

    /// Creates the view model of the bar of an editor.
    ///
    /// @param editor the editor
    /// @param tasks searches in the background
    /// @param transform changes the whole text in the background as one edit
    /// @param close hides the bar
    FindBarViewModel(final EditorView editor, final TaskService tasks,
            final Function<UnaryOperator<String>, CompletableFuture<Boolean>> transform, final Runnable close) {
        this.editor = editor;
        this.tasks = tasks;
        this.transform = transform;
        this.close = close;
        this.replace.subscribe(_ -> this.replaceInvalid.set(false));
        this.find.subscribe(() -> searchFromSelection());
        this.matchCase.subscribe(() -> searchFromSelection());
        this.wholeWord.subscribe(() -> searchFromSelection());
        this.regex.subscribe(() -> searchFromSelection());
        final var pause = new PauseTransition(REFRESH_DELAY);
        pause.setOnFinished(_ -> refresh());
        this.editor.addEditListener(pause::playFromStart);
        // another text was loaded
        this.editor.area().modelProperty().subscribe((_, _) -> pause.playFromStart());
    }

    /// The text to find.
    ///
    /// @return the property
    StringProperty findProperty() {
        return this.find;
    }

    /// The replacement.
    ///
    /// @return the property
    StringProperty replaceProperty() {
        return this.replace;
    }

    /// Whether the case of letters counts.
    ///
    /// @return the property
    BooleanProperty matchCaseProperty() {
        return this.matchCase;
    }

    /// Whether only whole words match.
    ///
    /// @return the property
    BooleanProperty wholeWordProperty() {
        return this.wholeWord;
    }

    /// Whether the text to find is a regular expression.
    ///
    /// @return the property
    BooleanProperty regexProperty() {
        return this.regex;
    }

    /// What the bar tells about the matches.
    ///
    /// @return the property
    ReadOnlyStringProperty countProperty() {
        return this.count.getReadOnlyProperty();
    }

    /// Whether the text to find is not a valid regular expression.
    ///
    /// @return the property
    ReadOnlyBooleanProperty findInvalidProperty() {
        return this.findInvalid.getReadOnlyProperty();
    }

    /// Whether the replacement refers to a group the expression does not have.
    ///
    /// @return the property
    ReadOnlyBooleanProperty replaceInvalidProperty() {
        return this.replaceInvalid.getReadOnlyProperty();
    }

    /// Whether the row of the replacement is shown.
    ///
    /// @return the property
    ReadOnlyBooleanProperty replacingProperty() {
        return this.replacing.getReadOnlyProperty();
    }

    /// Prepares the bar to be shown: a selection within one line becomes the text to find.
    ///
    /// @param withReplace `true` to show the row of the replacement too
    void open(final boolean withReplace) {
        this.shown = true;
        this.replacing.set(withReplace);
        final var area = this.editor.area();
        final var selection = area.getSelection();
        if (selection != null && area.hasNonEmptySelection()
                && selection.getMin().index() == selection.getMax().index()) {
            final var line = area.getPlainText(selection.getMin().index());
            this.find.set(line.substring(selection.getMin().offset(), selection.getMax().offset()));
        }
        searchFromSelection();
    }

    /// Hides the bar.
    void close() {
        this.close.run();
    }

    /// Stops showing the matches.
    void closed() {
        this.shown = false;
        this.searches++;
        this.editor.showMatches(List.of());
    }

    /// Returns the query of the bar.
    ///
    /// @return what the bar looks for
    Query query() {
        return new Query(this.find.get(), this.matchCase.get(), this.wholeWord.get(), this.regex.get());
    }

    /// Sets what the bar looks for, as if the user had typed it.
    ///
    /// @param query the query
    /// @param replacement the replacement
    void query(final Query query, final String replacement) {
        this.matchCase.set(query.matchCase());
        this.wholeWord.set(query.wholeWord());
        this.regex.set(query.regex());
        this.find.set(query.text());
        this.replace.set(replacement);
    }

    /// Selects the next or the previous match.
    ///
    /// @param forward `true` for the next one
    /// @return completes when the match is selected, or there is none
    CompletableFuture<Void> next(final boolean forward) {
        final var selection = this.editor.area().getSelection();
        if (selection == null) {
            return search(TextPos.ZERO, forward);
        }
        return search(forward ? selection.getMax() : selection.getMin(), forward);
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
        final var area = this.editor.area();
        final var selection = area.getSelection();
        if (pattern.isPresent() && selection != null && area.hasNonEmptySelection()) {
            final var start = selection.getMin();
            final var end = selection.getMax();
            if (start.index() == end.index()) {
                return replace(query, pattern.get(), start, end);
            }
        }
        return next(true);
    }

    /// Replaces a part of a line if it is a match, which is found out in the background, and selects the next match.
    private CompletableFuture<Void> replace(final Query query, final Pattern pattern, final TextPos start,
            final TextPos end) {
        final var call = ++this.searches;
        final var area = this.editor.area();
        final var line = area.getPlainText(start.index());
        final var replacement = this.replace.get();
        final var version = this.editor.version();
        return this.tasks.submit(() -> Search.find(List.of(line), pattern, 0, start.offset(), true)
                .filter(found -> found.start() == start.offset() && found.end() == end.offset())
                .map(found -> Search.replacement(query, pattern, line, found, replacement)),
                () -> call != this.searches).handleAsync((text, error) -> {
                    if (call != this.searches || version != this.editor.version()) {
                        return CompletableFuture.<Void>completedFuture(null);
                    }
                    if (error != null) {
                        failed();
                        return CompletableFuture.<Void>completedFuture(null);
                    }
                    if (text.isEmpty()) {
                        return next(true);
                    }
                    area.replaceText(start, end, text.get());
                    return search(TextPos.ofLeading(start.index(), start.offset() + text.get().length()), true);
                }, FX).thenCompose(next -> next);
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
        final var replacement = this.replace.get();
        final var replaced = new AtomicInteger();
        return this.transform.apply(text -> {
            final var result = Search.replaceAll(text, query, pattern.get(), replacement);
            replaced.set(result.count());
            return result.text();
        }).thenApplyAsync(done -> {
            if (done) {
                this.count.set(Messages.format("find.replaced", String.valueOf(replaced.get())));
            }
            return done;
        }, FX);
    }

    /// Finds the matches again after an edit or in another text, in the background, and shows them; the selection and
    /// the count stay. A search that is still running goes on, since it selects its match, too.
    private void refresh() {
        final var pattern = query().pattern();
        if (!this.shown || pattern.isEmpty()) {
            return;
        }
        final var call = this.searches;
        final var refresh = ++this.refreshes;
        final BooleanSupplier outdated = () -> call != this.searches || refresh != this.refreshes;
        final var lines = this.editor.lines();
        final var version = this.editor.version();
        this.tasks.submit(() -> Search.all(lines, pattern.get()), outdated).handleAsync((all, error) -> {
            if (!outdated.getAsBoolean() && version == this.editor.version()) {
                if (error == null) {
                    this.editor.showMatches(all);
                } else {
                    failed();
                }
            }
            return null;
        }, FX);
    }

    /// Shows that a search failed: an expression may need more memory than there is for a long line.
    private void failed() {
        this.editor.showMatches(List.of());
        this.count.set(Messages.get("find.failed"));
    }

    /// Marks a replacement that refers to a group the expression does not have, and says so in the count.
    private boolean isValidReplacement(final Query query) {
        final var valid = !query.regex() || query.pattern()
                .map(pattern -> Search.isValidReplacement(pattern, this.replace.get())).orElse(true);
        this.replaceInvalid.set(!valid);
        if (!valid) {
            this.count.set(Messages.get("find.invalidReplacement"));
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
        this.findInvalid.set(query.isInvalid());
        if (pattern.isEmpty()) {
            this.editor.showMatches(List.of());
            this.count.set(query.isInvalid() ? Messages.get("find.invalid") : "");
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
        }, () -> call != this.searches).handleAsync((result, error) -> {
            if (call != this.searches || version != this.editor.version()) {
                return null;
            }
            if (error != null) {
                failed();
                return null;
            }
            this.editor.showMatches(result.all());
            result.match().ifPresent(match -> this.editor.select(match.line(), match.start(), match.end()));
            this.count.set(result.count().total() == 0 ? Messages.get("find.none")
                    : Messages.format("find.count", String.valueOf(result.count().position()),
                            String.valueOf(result.count().total())));
            return null;
        }, FX);
    }

    /// A match, all matches and their count.
    private record Result(Optional<Match> match, List<Match> all, Count count) {
    }
}
