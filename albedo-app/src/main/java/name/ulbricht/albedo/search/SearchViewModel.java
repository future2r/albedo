package name.ulbricht.albedo.search;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Queue;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import javafx.application.Platform;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.ReadOnlyBooleanProperty;
import javafx.beans.property.ReadOnlyBooleanWrapper;
import javafx.beans.property.ReadOnlyObjectProperty;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.beans.property.ReadOnlyStringProperty;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.beans.property.SimpleStringProperty;
import javafx.beans.property.StringProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;

import name.ulbricht.albedo.Errors;
import name.ulbricht.albedo.Messages;
import name.ulbricht.albedo.core.edit.Search.Match;
import name.ulbricht.albedo.core.edit.Search.Query;
import name.ulbricht.albedo.core.search.FileFilter;
import name.ulbricht.albedo.core.search.FileMatches;
import name.ulbricht.albedo.core.search.FileSearch;
import name.ulbricht.albedo.core.search.LineMatches;
import name.ulbricht.albedo.core.search.Skipped;
import name.ulbricht.albedo.core.settings.SearchSettings;
import name.ulbricht.albedo.core.settings.SettingsStore;
import name.ulbricht.albedo.core.task.Task;
import name.ulbricht.albedo.core.task.TaskService;

/// The view model of the search in the files of the opened folder: what to look for and in which files, the
/// matches found so far, and the match the user went to.
///
/// A search runs in the background as a task the user can cancel; its matches appear file by file while it runs.
/// A new search cancels the one before. The switches and the globs are kept in the settings.
public final class SearchViewModel {

    private static final Executor FX = Platform::runLater;

    /// How many skipped files are listed.
    static final int LISTED = 20;

    private final TaskService tasks;
    private final FileSearch search;
    private final SettingsStore settings;
    private final Context context;
    private final StringProperty text = new SimpleStringProperty(this, "text", "");
    private final BooleanProperty matchCase = new SimpleBooleanProperty(this, "matchCase");
    private final BooleanProperty wholeWord = new SimpleBooleanProperty(this, "wholeWord");
    private final BooleanProperty regex = new SimpleBooleanProperty(this, "regex");
    private final StringProperty include = new SimpleStringProperty(this, "include", "");
    private final StringProperty exclude = new SimpleStringProperty(this, "exclude", "");
    private final BooleanProperty shown = new SimpleBooleanProperty(this, "shown");
    private final ReadOnlyBooleanWrapper invalid = new ReadOnlyBooleanWrapper(this, "invalid");
    private final ReadOnlyBooleanWrapper running = new ReadOnlyBooleanWrapper(this, "running");
    private final ReadOnlyBooleanWrapper found = new ReadOnlyBooleanWrapper(this, "found");
    private final ReadOnlyStringWrapper summary = new ReadOnlyStringWrapper(this, "summary", "");
    private final ReadOnlyStringWrapper skippedText = new ReadOnlyStringWrapper(this, "skipped", "");
    private final ReadOnlyObjectWrapper<Hit> current = new ReadOnlyObjectWrapper<>(this, "current");
    private final ObservableList<FileMatches> results = FXCollections.observableArrayList();
    // kept, as the view listens to its changes: it passes them on only as long as it is referenced
    private final ObservableList<FileMatches> readOnlyResults = FXCollections.unmodifiableObservableList(this.results);
    private final List<Hit> hits = new ArrayList<>();
    // the folder of the last search, to show the folders of the files relative to it
    private Optional<Path> folder = Optional.empty();
    private Optional<Task<FileSearch.Summary>> task = Optional.empty();
    // counts the searches: only the latest one shows its matches
    private long searches;
    private int matches;

    /// Creates the view model; the switches, the globs and whether the search is shown come from the settings.
    ///
    /// @param tasks runs the search in the background
    /// @param search searches the files
    /// @param settings keeps the switches and the globs
    /// @param context what the search needs of the window
    public SearchViewModel(final TaskService tasks, final FileSearch search, final SettingsStore settings,
            final Context context) {
        this.tasks = tasks;
        this.search = search;
        this.settings = settings;
        this.context = context;
        final var stored = settings.searchSettings();
        this.matchCase.set(stored.matchCase());
        this.wholeWord.set(stored.wholeWord());
        this.regex.set(stored.regex());
        this.include.set(stored.include());
        this.exclude.set(stored.exclude());
        this.shown.set(stored.shown());
        this.text.subscribe(() -> this.invalid.set(query().isInvalid()));
        this.regex.subscribe(() -> this.invalid.set(query().isInvalid()));
        // a changed switch searches again, once there was a search
        this.matchCase.subscribe((_, _) -> searchAgain());
        this.wholeWord.subscribe((_, _) -> searchAgain());
        this.regex.subscribe((_, _) -> searchAgain());
        this.shown.subscribe((_, _) -> store());
    }

    /// The text to look for, or the regular expression.
    ///
    /// @return the property
    public StringProperty textProperty() {
        return this.text;
    }

    /// Whether the case of letters counts.
    ///
    /// @return the property
    public BooleanProperty matchCaseProperty() {
        return this.matchCase;
    }

    /// Whether a match must be a whole word.
    ///
    /// @return the property
    public BooleanProperty wholeWordProperty() {
        return this.wholeWord;
    }

    /// Whether the text is a regular expression.
    ///
    /// @return the property
    public BooleanProperty regexProperty() {
        return this.regex;
    }

    /// The globs of the files to include, separated by commas.
    ///
    /// @return the property
    public StringProperty includeProperty() {
        return this.include;
    }

    /// The globs of the files and folders to exclude, separated by commas.
    ///
    /// @return the property
    public StringProperty excludeProperty() {
        return this.exclude;
    }

    /// Whether the side of the window shows the search instead of the folder.
    ///
    /// @return the property
    public BooleanProperty shownProperty() {
        return this.shown;
    }

    /// Whether the text is a regular expression with an error.
    ///
    /// @return the property
    public ReadOnlyBooleanProperty invalidProperty() {
        return this.invalid.getReadOnlyProperty();
    }

    /// Whether a search is running.
    ///
    /// @return the property
    public ReadOnlyBooleanProperty runningProperty() {
        return this.running.getReadOnlyProperty();
    }

    /// Whether there are matches to go through.
    ///
    /// @return the property
    public ReadOnlyBooleanProperty foundProperty() {
        return this.found.getReadOnlyProperty();
    }

    /// What the search found, for the user.
    ///
    /// @return the property
    public ReadOnlyStringProperty summaryProperty() {
        return this.summary.getReadOnlyProperty();
    }

    /// The files the search left out and why, one per line; empty if there are none.
    ///
    /// @return the property
    public ReadOnlyStringProperty skippedProperty() {
        return this.skippedText.getReadOnlyProperty();
    }

    /// The match the user went to last.
    ///
    /// @return the property; `null` while there is none
    public ReadOnlyObjectProperty<Hit> currentProperty() {
        return this.current.getReadOnlyProperty();
    }

    /// The files with matches, in their order.
    ///
    /// @return the list, changed only by the view model
    public ObservableList<FileMatches> results() {
        return this.readOnlyResults;
    }

    /// Shows the search and takes a selection within one line of the selected document as the text to look for.
    public void open() {
        this.shown.set(true);
        this.context.selectedText().filter(selected -> !selected.isEmpty() && !selected.contains("\n"))
                .ifPresent(this.text::set);
    }

    /// Searches the opened folder; a search that is still running is cancelled. Without a folder, or with an empty or
    /// invalid text, nothing is searched.
    public void search() {
        // the search before no longer counts, even if this one does not start
        reset();
        store();
        final var query = query();
        final var pattern = query.pattern();
        final var root = this.context.folder();
        if (pattern.isEmpty() || root.isEmpty()) {
            return;
        }
        final var id = this.searches;
        this.folder = root;
        final var open = this.context.openTexts(root.get());
        final var filter = FileFilter.of(this.include.get(), this.exclude.get());
        // the matches of each file reach the user interface in batches, as often as it takes them
        final Queue<FileMatches> queue = new ConcurrentLinkedQueue<>();
        final var scheduled = new AtomicBoolean();
        final var started = this.tasks.run(Messages.get("task.search"),
                () -> this.search.search(root.get(), pattern.get(), filter, open, result -> {
                    queue.add(result);
                    if (scheduled.compareAndSet(false, true)) {
                        Platform.runLater(() -> {
                            scheduled.set(false);
                            take(id, queue);
                        });
                    }
                }));
        this.task = Optional.of(started);
        this.running.set(true);
        this.summary.set(Messages.get("search.running"));
        started.result().whenCompleteAsync((done, error) -> {
            if (id != this.searches) {
                return;
            }
            take(id, queue);
            this.task = Optional.empty();
            this.running.set(false);
            if (error == null) {
                finished(done);
            } else if (Errors.cause(error) instanceof CancellationException) {
                this.summary.set(Messages.format("search.cancelled", counts()));
            } else {
                this.summary.set(Messages.format("search.failed", Errors.details(error)));
            }
        }, FX);
    }

    /// Cancels the search that is running; the matches found so far stay.
    public void cancel() {
        this.task.ifPresent(Task::cancel);
    }

    /// Forgets the matches, for example when another folder is opened; a running search is cancelled.
    public void reset() {
        cancel();
        // a search that ends now no longer counts
        this.searches++;
        this.task = Optional.empty();
        this.running.set(false);
        clear();
    }

    /// Goes to the next or the previous match and opens its file; it goes round at the ends.
    ///
    /// @param forward `true` for the next match
    /// @return completes when the match is shown
    public CompletableFuture<Void> next(final boolean forward) {
        if (this.hits.isEmpty()) {
            return CompletableFuture.completedFuture(null);
        }
        final var at = this.hits.indexOf(this.current.get());
        final int index;
        if (at < 0) {
            index = forward ? 0 : this.hits.size() - 1;
        } else {
            index = Math.floorMod(at + (forward ? 1 : -1), this.hits.size());
        }
        return go(this.hits.get(index));
    }

    /// Goes to a match and opens its file.
    ///
    /// @param hit the match
    /// @return completes when the match is shown
    public CompletableFuture<Void> go(final Hit hit) {
        this.current.set(hit);
        return this.context.open(hit.file().file(), hit.match());
    }

    /// Goes to the first match of a line.
    ///
    /// @param file the file
    /// @param line the line
    /// @return completes when the match is shown
    public CompletableFuture<Void> go(final FileMatches file, final LineMatches line) {
        return go(new Hit(file, line, line.matches().getFirst()));
    }

    /// Gives the editor the focus, so the user goes on typing there.
    public void backToEditor() {
        this.context.focusEditor();
    }

    /// Returns the folder of a file relative to the searched folder, for the user.
    ///
    /// @param result the matches of the file
    /// @return the folder with `/` as separator; empty for a file directly in the searched folder
    public String folderOf(final FileMatches result) {
        final var parent = result.file().getParent();
        return this.folder.filter(root -> parent != null && parent.startsWith(root))
                .map(root -> root.relativize(parent).toString().replace('\\', '/'))
                .orElse(parent == null ? "" : parent.toString());
    }

    private Query query() {
        return new Query(this.text.get(), this.matchCase.get(), this.wholeWord.get(), this.regex.get());
    }

    private void searchAgain() {
        if (this.folder.isPresent() && !this.text.get().isEmpty()) {
            search();
        }
    }

    private void clear() {
        this.results.clear();
        this.hits.clear();
        this.matches = 0;
        this.current.set(null);
        this.found.set(false);
        this.summary.set("");
        this.skippedText.set("");
    }

    /// Takes the matches the search has found since the last time.
    private void take(final long id, final Queue<FileMatches> queue) {
        if (id != this.searches) {
            return;
        }
        final var taken = new ArrayList<FileMatches>();
        for (var result = queue.poll(); result != null; result = queue.poll()) {
            taken.add(result);
            for (final var line : result.lines()) {
                for (final var match : line.matches()) {
                    this.hits.add(new Hit(result, line, match));
                }
            }
            this.matches += result.count();
        }
        if (taken.isEmpty()) {
            return;
        }
        this.results.addAll(taken);
        this.found.set(true);
        if (this.running.get()) {
            this.summary.set(Messages.format("search.summary", counts()));
        }
    }

    private void finished(final FileSearch.Summary done) {
        final var text = new StringBuilder(this.matches == 0 ? Messages.get("search.none")
                : Messages.format("search.summary", counts()));
        if (!done.skipped().isEmpty()) {
            text.append(Messages.format("search.skipped", done.skipped().size()));
        }
        if (done.truncated()) {
            text.append(Messages.format("search.truncated", done.matches()));
        }
        this.summary.set(text.toString());
        final var listed = done.skipped().stream().limit(LISTED).map(SearchViewModel::skipped)
                .collect(Collectors.joining("\n"));
        final var more = done.skipped().size() - LISTED;
        this.skippedText.set(more > 0 ? listed + "\n" + Messages.format("search.skipped.more", more) : listed);
    }

    /// Returns what a screen reader says for a file in the results: its name, its folder and how many matches it has.
    ///
    /// @param file the matches of the file
    /// @return the text
    String accessibleText(final FileMatches file) {
        final var name = file.file().getFileName().toString();
        return Stream.of(file.unsaved() ? Messages.format("search.unsaved", name) : name, folderOf(file),
                Messages.format("search.matches", file.count()))
                .filter(text -> !text.isEmpty()).collect(Collectors.joining(", "));
    }

    /// Returns what a screen reader says for a line in the results: its number and its text as far as it is shown.
    ///
    /// @param line the matches of the line
    /// @return the text
    static String accessibleText(final LineMatches line) {
        return (line.line() + 1) + ": " + Excerpt.of(line.text(), line.matches()).stream().map(Excerpt.Piece::text)
                .collect(Collectors.joining());
    }

    private static String skipped(final Skipped skipped) {
        final var key = switch (skipped.reason()) {
            case BINARY -> "search.skipped.binary";
            case TOO_LARGE -> "search.skipped.large";
            case UNREADABLE -> "search.skipped.unreadable";
            case LINE_TOO_LONG -> "search.skipped.longLine";
        };
        return Messages.format(key, skipped.file());
    }

    private Object[] counts() {
        return new Object[] {this.matches, this.results.size()};
    }

    private void store() {
        this.settings.searchSettings(new SearchSettings(this.matchCase.get(), this.wholeWord.get(), this.regex.get(),
                this.include.get(), this.exclude.get(), this.shown.get()));
    }

    /// One match of a search.
    ///
    /// @param file the matches of its file
    /// @param line the matches of its line
    /// @param match the match
    public record Hit(FileMatches file, LineMatches line, Match match) {
    }

    /// What the search needs of the window.
    public interface Context {

        /// Returns the opened folder.
        ///
        /// @return the folder, absolute and normalized; empty while none is open
        Optional<Path> folder();

        /// Returns the texts of the open documents in a folder; called on the JavaFX thread.
        ///
        /// @param folder the folder
        /// @return the texts by their files
        Map<Path, FileSearch.OpenText> openTexts(Path folder);

        /// Returns the text selected in the selected document.
        ///
        /// @return the text, empty without a document or a selection
        Optional<String> selectedText();

        /// Opens a file and selects a match.
        ///
        /// @param file the file
        /// @param match the match
        /// @return completes when the match is shown
        CompletableFuture<Void> open(Path file, Match match);

        /// Gives the editor of the selected document the focus.
        void focusEditor();
    }
}
