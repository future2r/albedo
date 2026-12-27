package name.ulbricht.albedo.quickopen;

import java.io.File;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.concurrent.CancellationException;
import java.util.concurrent.Executor;
import java.util.function.BooleanSupplier;

import javafx.application.Platform;
import javafx.beans.property.IntegerProperty;
import javafx.beans.property.ReadOnlyBooleanProperty;
import javafx.beans.property.ReadOnlyBooleanWrapper;
import javafx.beans.property.ReadOnlyStringProperty;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.beans.property.SimpleIntegerProperty;
import javafx.beans.property.SimpleStringProperty;
import javafx.beans.property.StringProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;

import name.ulbricht.albedo.Messages;
import name.ulbricht.albedo.core.edit.LinePosition;
import name.ulbricht.albedo.core.outline.OutlineIndex;
import name.ulbricht.albedo.core.search.FileIndex;
import name.ulbricht.albedo.core.search.FuzzyMatch;
import name.ulbricht.albedo.core.task.TaskService;

/// The view model of Quick Open: what the user typed, the files that fit it best, the row the user selected, and
/// what the footer says.
///
/// Without a query the open documents and the files used last are listed. A name finds files of the opened folder,
/// open documents and files used last, whose characters it has in its order ([FuzzyMatch]); the better match comes
/// first, and among equal ones open documents and files used last. `name:line:column` opens the file at a position,
/// `:line:column` alone goes there in the selected document. Many files are rated in the background; only the result
/// for the latest query is shown.
/// `@name` finds the parts of the structure of the selected document by their names, the same way, and goes to one.
public final class QuickOpenViewModel {

    /// What a query starts with to find a part of the structure of the selected document.
    static final String SYMBOL = "@";
    /// How many files are listed at most.
    static final int SHOWN = 50;
    /// How many files are rated on the JavaFX thread; more are rated in the background.
    static final int AT_ONCE = 2_000;

    private static final Executor FX = Platform::runLater;
    // how much higher an open document and a file used last rank among equal matches
    private static final int OPEN = 40;
    private static final int RECENT = 4;
    // how many rows a page up or down moves
    private static final int PAGE = 8;
    // how many files are rated between two looks whether a newer query came
    private static final int CHECK = 256;
    // where nothing was looked for
    private static final FuzzyMatch.Match NO_MATCH = new FuzzyMatch.Match(0, List.of());

    private final TaskService tasks;
    private final Context context;
    private final StringProperty query = new SimpleStringProperty(this, "query", "");
    private final ObservableList<Row> rows = FXCollections.observableArrayList();
    private final ObservableList<Row> readOnlyRows = FXCollections.unmodifiableObservableList(this.rows);
    private final IntegerProperty selected = new SimpleIntegerProperty(this, "selected", -1);
    private final ReadOnlyStringWrapper status = new ReadOnlyStringWrapper(this, "status", "");
    private final ReadOnlyBooleanWrapper shown = new ReadOnlyBooleanWrapper(this, "shown");
    // counts the queries: only the result of the latest one is shown, and a match in the background stops once it
    // is no longer the latest
    private volatile long queries;
    // the query the rows were found for
    private String shownQuery = "";
    // whether the rows for the query typed now are still being found in the background
    private boolean matching;
    // whether Enter was pressed while they were, to open the first of them once they are there
    private boolean acceptLater;

    /// Creates the view model.
    ///
    /// @param tasks rates many files in the background
    /// @param context what Quick Open needs of the window
    public QuickOpenViewModel(final TaskService tasks, final Context context) {
        this.tasks = tasks;
        this.context = context;
        this.query.subscribe(() -> {
            if (this.shown.get()) {
                update();
            }
        });
    }

    /// What the user typed.
    ///
    /// @return the property
    public StringProperty queryProperty() {
        return this.query;
    }

    /// The rows of the list: files, symbols, headings, a line to go to or a message.
    ///
    /// @return the rows, changed only by the view model
    public ObservableList<Row> rows() {
        return this.readOnlyRows;
    }

    /// The index of the selected row; only files, symbols and a line can be selected.
    ///
    /// @return the property; -1 while no row is selected
    public IntegerProperty selectedProperty() {
        return this.selected;
    }

    /// What the footer says about the files: how many fit, or that the folder is still being indexed.
    ///
    /// @return the property
    public ReadOnlyStringProperty statusProperty() {
        return this.status.getReadOnlyProperty();
    }

    /// Whether Quick Open is shown.
    ///
    /// @return the property
    public ReadOnlyBooleanProperty shownProperty() {
        return this.shown.getReadOnlyProperty();
    }

    /// Shows Quick Open with a text already typed and indexes the opened folder again in the background.
    ///
    /// @param text the text, such as `:` to go to a line
    public void open(final String text) {
        this.shown.set(true);
        this.context.refresh();
        if (this.query.get().equals(text)) {
            update();
        } else {
            this.query.set(text);
        }
    }

    /// Hides Quick Open and gives the editor the focus again.
    public void close() {
        hide();
        this.context.focusEditor();
    }

    /// Hides Quick Open and leaves the focus where it is, as when the user went on elsewhere.
    public void hide() {
        this.shown.set(false);
        // the next time the first row is selected again
        this.selected.set(-1);
        this.matching = false;
        this.acceptLater = false;
        // a result that arrives later is not shown
        this.queries++;
    }

    /// Shows the rows anew, after the index of the folder or the structure of the selected document changed; nothing
    /// happens while Quick Open is hidden.
    public void indexChanged() {
        if (this.shown.get()) {
            update();
        }
    }

    /// Selects the row that can be selected some rows above or below the selected one; at the ends it stops.
    ///
    /// @param rows how many rows to move; negative to move up
    public void move(final int rows) {
        final var selectable = new ArrayList<Integer>();
        for (var i = 0; i < this.rows.size(); i++) {
            if (this.rows.get(i).selectable()) {
                selectable.add(i);
            }
        }
        if (selectable.isEmpty()) {
            return;
        }
        final var last = selectable.size() - 1;
        final var at = selectable.indexOf(this.selected.get());
        if (at < 0) {
            this.selected.set(selectable.get(rows > 0 ? 0 : last));
        } else {
            this.selected.set(selectable.get(Math.clamp(at + (long) rows, 0, last)));
        }
    }

    /// Selects the row a page above or below the selected one.
    ///
    /// @param down `true` for the page below
    public void page(final boolean down) {
        move(down ? PAGE : -PAGE);
    }

    /// Opens the file of the selected row, or goes to its line, and hides Quick Open. While the files for what the
    /// user typed are still being found, the best of them is opened once they are there.
    public void accept() {
        if (this.matching) {
            this.acceptLater = true;
            return;
        }
        accept(this.selected.get());
    }

    /// Opens the file of a row, or goes to its line, and hides Quick Open; a row that cannot be selected does
    /// nothing.
    ///
    /// @param index the index of the row
    public void accept(final int index) {
        if (index < 0 || index >= this.rows.size()) {
            return;
        }
        switch (this.rows.get(index)) {
            case FileRow row -> {
                hide();
                row.document().ifPresentOrElse(document -> this.context.show(document, row.position()),
                        () -> row.file().ifPresent(file -> this.context.open(file, row.position())));
            }
            case LineRow(final var position, _) -> {
                hide();
                this.context.goToLine(position);
            }
            case SymbolRow row -> {
                hide();
                this.context.goToLine(row.position());
            }
            case Section _, Message _ -> {
                // nothing to open
            }
        }
    }

    /// Shows the rows for what the user typed now.
    private void update() {
        final var id = ++this.queries;
        if (this.query.get().startsWith(SYMBOL)) {
            final var found = symbols(this.query.get().substring(SYMBOL.length()).strip(),
                    this.context.lines().isPresent(), this.context.outline());
            show(id, found.rows(), found.status());
            return;
        }
        final var split = LinePosition.split(this.query.get());
        final var name = split.name().strip();
        if (split.suffixed() && name.isEmpty()) {
            show(id, lineRows(split.position()), Messages.get("quickOpen.keys.line"));
            return;
        }
        final var documents = this.context.documents();
        final var recent = this.context.recentFiles();
        if (name.isEmpty()) {
            show(id, recentRows(this.context.index().root(), documents, recent), "");
            return;
        }
        final var index = this.context.index();
        final var position = split.suffixed() ? split.position() : Optional.<LinePosition>empty();
        final var excluded = this.context.excluded();
        if (index.entries().size() <= AT_ONCE) {
            final var found = find(name, position, index, documents, recent, () -> false);
            show(id, found.rows(excluded), found.status(index));
            return;
        }
        // the rows shown now belong to another query until the new ones are there
        this.matching |= !this.query.get().equals(this.shownQuery);
        this.tasks.submit(() -> find(name, position, index, documents, recent, () -> id != this.queries))
                .whenCompleteAsync((found, error) -> {
                    if (id != this.queries) {
                        return;
                    }
                    if (error == null) {
                        show(id, found.rows(excluded), found.status(index));
                    } else {
                        this.matching = false;
                        this.acceptLater = false;
                    }
                }, FX);
    }

    /// Shows rows found for the query typed now. For the same query as before, such as after the index changed,
    /// the row the user selected stays selected if it is still there.
    private void show(final long id, final List<Row> found, final String text) {
        if (id != this.queries) {
            return;
        }
        final var query = this.query.get();
        final var at = this.selected.get();
        final var before = query.equals(this.shownQuery) && at >= 0 && at < this.rows.size()
                ? this.rows.get(at) : null;
        this.rows.setAll(found);
        this.status.set(text);
        this.shownQuery = query;
        this.matching = false;
        final var kept = before == null ? -1 : this.rows.indexOf(before);
        this.selected.set(kept);
        if (kept < 0) {
            move(1);
        }
        if (this.acceptLater) {
            this.acceptLater = false;
            accept();
        }
    }

    /// The row of a line of the selected document, or why there is none.
    private List<Row> lineRows(final Optional<LinePosition> typed) {
        final var lines = this.context.lines();
        if (lines.isEmpty()) {
            return List.of(new Message(Messages.get("quickOpen.noDocument"), ""));
        }
        final var count = lines.getAsInt();
        return typed.filter(position -> position.line() <= count)
                .<List<Row>>map(position -> List.of(new LineRow(position, position.column() == 1
                        ? Messages.format("quickOpen.goToLine", position.line(), count)
                        : Messages.format("quickOpen.goToColumn", position.line(), position.column(), count))))
                .orElseGet(() -> List.of(new Message(Messages.format("quickOpen.lineInvalid", count), "")));
    }

    /// The parts of the structure of the selected document whose names hold the characters of a query, the best
    /// first; without a query every part in the order of the text. There are few enough parts to rate them at once.
    private static Symbols symbols(final String name, final boolean document, final OutlineIndex outline) {
        if (!document) {
            return new Symbols(List.of(new Message(Messages.get("quickOpen.noDocument"), "")), "");
        }
        if (!outline.available()) {
            return new Symbols(List.of(new Message(Messages.get("quickOpen.noStructure"), "")), "");
        }
        if (outline.pending()) {
            // shown again when it is found
            return new Symbols(List.of(new Message(Messages.get("quickOpen.structurePending"), "")), "");
        }
        final var nodes = outline.nodes();
        final var rated = new ArrayList<RatedSymbol>();
        for (var i = 0; i < nodes.size(); i++) {
            final var node = nodes.get(i);
            final var order = i;
            FuzzyMatch.match(name, node.symbol().name())
                    .ifPresent(match -> rated.add(new RatedSymbol(node, match, order)));
        }
        if (!name.isEmpty()) {
            rated.sort(Comparator.comparingInt((final RatedSymbol found) -> found.match().score()).reversed()
                    .thenComparingInt(RatedSymbol::order));
        }
        final List<Row> rows = rated.stream().limit(SHOWN)
                .map(found -> (Row) new SymbolRow(found.node().symbol().name(), found.match().positions(),
                        found.node().path(), found.node().symbol().detail(),
                        new LinePosition(found.node().line() + 1, found.node().column() + 1)))
                .toList();
        return new Symbols(rows.isEmpty() ? List.of(new Message(Messages.get("quickOpen.noSymbol"), "")) : rows,
                Messages.format("quickOpen.symbols", rated.size(), nodes.size()));
    }

    private record RatedSymbol(OutlineIndex.Node node, FuzzyMatch.Match match, int order) {
    }

    /// The parts of the structure for a query.
    ///
    /// @param rows the rows of the best parts, or a message
    /// @param status what the footer says
    private record Symbols(List<Row> rows, String status) {
    }

    /// The open documents and the files used last that are not open.
    private static List<Row> recentRows(final Optional<Path> root, final List<OpenDocument> documents,
            final List<Path> recent) {
        final var rows = new ArrayList<Row>();
        final var open = new HashSet<Path>();
        if (!documents.isEmpty()) {
            rows.add(new Section(Messages.get("quickOpen.open")));
            for (final var document : documents) {
                document.path().ifPresent(open::add);
                rows.add(fileRow(Candidate.of(document, root, 0), NO_MATCH, Optional.empty()));
            }
        }
        final var others = recent.stream().filter(file -> !open.contains(file)).toList();
        if (!others.isEmpty()) {
            rows.add(new Section(Messages.get("quickOpen.recent")));
            others.forEach(file -> rows.add(fileRow(Candidate.of(file, root, Optional.empty(), 0), NO_MATCH,
                    Optional.empty())));
        }
        if (rows.isEmpty()) {
            rows.add(new Message(Messages.get("quickOpen.empty"), ""));
        }
        return rows;
    }

    /// Rates every file and keeps the best ones; called in the background for many files.
    private static Found find(final String name, final Optional<LinePosition> position,
            final FileIndex.Snapshot index, final List<OpenDocument> documents, final List<Path> recent,
            final BooleanSupplier superseded) {
        final var candidates = candidates(index, documents, recent);
        final var rated = new ArrayList<Rated>();
        for (var i = 0; i < candidates.size(); i++) {
            // a newer query makes the rest of the work useless
            if (i % CHECK == 0 && superseded.getAsBoolean()) {
                throw new CancellationException("superseded");
            }
            final var candidate = candidates.get(i);
            FuzzyMatch.match(name, candidate.text())
                    .ifPresent(match -> rated.add(new Rated(candidate, match)));
        }
        rated.sort(Comparator.comparingInt((final Rated found) -> found.match().score())
                .thenComparingInt(found -> found.candidate().bonus()).reversed()
                .thenComparingInt(found -> found.candidate().text().length())
                .thenComparing(found -> found.candidate().text().toLowerCase(Locale.ROOT)));
        final var rows = rated.stream().limit(SHOWN)
                .map(found -> (Row) fileRow(found.candidate(), found.match(), position)).toList();
        return new Found(rows, rated.size(), candidates.size());
    }

    /// The files of the index, the open documents and the files used last, each once, with how much higher it ranks
    /// among equal matches.
    private static List<Candidate> candidates(final FileIndex.Snapshot index, final List<OpenDocument> documents,
            final List<Path> recent) {
        final var bonus = new HashMap<Path, Integer>();
        for (var i = 0; i < recent.size(); i++) {
            bonus.merge(recent.get(i), (recent.size() - i) * RECENT, Math::max);
        }
        final var candidates = new ArrayList<Candidate>(index.entries().size() + documents.size() + recent.size());
        final var taken = new HashSet<Path>();
        final Map<Path, OpenDocument> open = new HashMap<>();
        for (final var document : documents) {
            document.path().ifPresentOrElse(path -> open.put(path, document),
                    () -> candidates.add(Candidate.of(document, index.root(), OPEN)));
        }
        for (final var entry : index.entries()) {
            final var document = Optional.ofNullable(open.get(entry.path()));
            final var extra = bonus.getOrDefault(entry.path(), 0) + (document.isPresent() ? OPEN : 0);
            candidates.add(new Candidate(entry.relative(), entry.nameStart(), false, Optional.of(entry.path()),
                    document, extra));
            taken.add(entry.path());
        }
        open.forEach((path, document) -> {
            if (taken.add(path)) {
                candidates.add(Candidate.of(path, index.root(), Optional.of(document),
                        OPEN + bonus.getOrDefault(path, 0)));
            }
        });
        for (final var path : recent) {
            if (taken.add(path)) {
                candidates.add(Candidate.of(path, index.root(), Optional.empty(), bonus.getOrDefault(path, 0)));
            }
        }
        return candidates;
    }

    private static FileRow fileRow(final Candidate candidate, final FuzzyMatch.Match match,
            final Optional<LinePosition> position) {
        final var text = candidate.text();
        final var nameStart = candidate.nameStart();
        final var nameHits = new ArrayList<Integer>();
        final var folderHits = new ArrayList<Integer>();
        for (final var at : match.positions()) {
            if (at >= nameStart) {
                nameHits.add(at - nameStart);
            } else {
                folderHits.add(at);
            }
        }
        var folder = nameStart > 0 ? text.substring(0, nameStart - 1) : "";
        if (candidate.outside()) {
            folder = folder.replace('/', File.separatorChar);
        }
        return new FileRow(text.substring(nameStart), nameHits, folder, folderHits,
                candidate.document().isPresent(), candidate.file(), candidate.document(), position);
    }

    /// A file that may be listed.
    ///
    /// @param text what the query is looked for in: the path relative to the folder, the whole path of a file
    ///     outside of it, or the name of a document without a file
    /// @param nameStart where the name starts in the text
    /// @param outside whether the text is the whole path of a file outside the folder
    /// @param file the file; empty for a document without one
    /// @param document the open document of the file
    /// @param bonus how much higher it ranks among equal matches
    private record Candidate(String text, int nameStart, boolean outside, Optional<Path> file,
            Optional<OpenDocument> document, int bonus) {

        static Candidate of(final OpenDocument document, final Optional<Path> root, final int bonus) {
            return document.path().map(path -> of(path, root, Optional.of(document), bonus))
                    .orElseGet(() -> new Candidate(document.name(), 0, false, Optional.empty(),
                            Optional.of(document), bonus));
        }

        static Candidate of(final Path file, final Optional<Path> root, final Optional<OpenDocument> document,
                final int bonus) {
            final var inside = root.filter(file::startsWith).isPresent() && !file.equals(root.get());
            final var text = (inside ? root.get().relativize(file) : file).toString()
                    .replace(File.separatorChar, '/');
            return new Candidate(text, text.lastIndexOf('/') + 1, !inside, Optional.of(file), document, bonus);
        }
    }

    private record Rated(Candidate candidate, FuzzyMatch.Match match) {
    }

    /// The best files for a query.
    ///
    /// @param shown the rows of the best files
    /// @param matches how many files fit
    /// @param files how many files were rated
    private record Found(List<Row> shown, int matches, int files) {

        List<Row> rows(final String excluded) {
            if (!this.shown.isEmpty()) {
                return this.shown;
            }
            return List.of(new Message(Messages.get("quickOpen.none"), excluded.isBlank()
                    ? Messages.get("quickOpen.excludedHidden") : Messages.format("quickOpen.excluded", excluded)));
        }

        String status(final FileIndex.Snapshot index) {
            if (!index.complete()) {
                return Messages.format("quickOpen.indexing", index.entries().size());
            }
            final var count = Messages.format("quickOpen.count", this.matches, this.files);
            return index.truncated() ? count + Messages.format("quickOpen.truncated", index.entries().size())
                    : count;
        }
    }

    /// A row of the list.
    public sealed interface Row permits FileRow, LineRow, SymbolRow, Section, Message {

        /// Tells whether the row can be selected and opened.
        ///
        /// @return `true` for a file, a symbol or a line
        default boolean selectable() {
            return false;
        }

        /// Returns what a screen reader says for the row: everything it shows, without the hits.
        ///
        /// @return the texts of the row, separated by commas
        String accessibleText();
    }

    /// A file or an open document.
    ///
    /// @param name its name
    /// @param nameHits where the characters of the query are in the name
    /// @param folder its folder, relative to the opened folder or whole; empty for a document without a file or a
    ///     file directly in the opened folder
    /// @param folderHits where the characters of the query are in the folder
    /// @param open whether it is open
    /// @param file its file; empty for a document without one
    /// @param document its open document
    /// @param position where to go in it
    public record FileRow(String name, List<Integer> nameHits, String folder, List<Integer> folderHits, boolean open,
            Optional<Path> file, Optional<OpenDocument> document, Optional<LinePosition> position) implements Row {

        /// Copies the lists.
        public FileRow {
            nameHits = List.copyOf(nameHits);
            folderHits = List.copyOf(folderHits);
        }

        @Override
        public boolean selectable() {
            return true;
        }

        @Override
        public String accessibleText() {
            final var parts = new ArrayList<String>();
            parts.add(this.name);
            if (!this.folder.isEmpty()) {
                parts.add(this.folder);
            }
            this.position.ifPresent(at -> parts.add(Messages.format("quickOpen.line", at.line())));
            if (this.open) {
                parts.add(Messages.get("quickOpen.openTag"));
            }
            return String.join(", ", parts);
        }
    }

    /// A line of the selected document to go to.
    ///
    /// @param position the line and column
    /// @param text what the row says
    public record LineRow(LinePosition position, String text) implements Row {

        @Override
        public boolean selectable() {
            return true;
        }

        @Override
        public String accessibleText() {
            return this.text;
        }
    }

    /// A part of the structure of the selected document to go to.
    ///
    /// @param name its name
    /// @param nameHits where the characters of the query are in the name
    /// @param path its path, as its language writes it
    /// @param detail a short addition, such as its value; empty for none
    /// @param position where it is
    public record SymbolRow(String name, List<Integer> nameHits, String path, String detail, LinePosition position)
            implements Row {

        /// Copies the list.
        public SymbolRow {
            nameHits = List.copyOf(nameHits);
        }

        @Override
        public boolean selectable() {
            return true;
        }

        @Override
        public String accessibleText() {
            final var line = Messages.format("quickOpen.line", this.position.line());
            return this.detail.isEmpty() ? String.join(", ", this.name, this.path, line)
                    : String.join(", ", this.name, this.path, this.detail, line);
        }
    }

    /// The heading of a part of the list.
    ///
    /// @param title the heading
    public record Section(String title) implements Row {

        @Override
        public String accessibleText() {
            return this.title;
        }
    }

    /// A message instead of files.
    ///
    /// @param text the message
    /// @param detail more about it; empty if there is nothing more
    public record Message(String text, String detail) implements Row {

        @Override
        public String accessibleText() {
            return this.detail.isEmpty() ? this.text : this.text + ", " + this.detail;
        }
    }

    /// An open document.
    public interface OpenDocument {

        /// Returns the name of the document, as its tab shows it.
        ///
        /// @return the name
        String name();

        /// Returns the file of the document.
        ///
        /// @return the file, absolute and normalized; empty for a new document that was never saved
        Optional<Path> path();
    }

    /// What Quick Open needs of the window.
    public interface Context {

        /// Returns the files of the opened folder.
        ///
        /// @return the index as it is now
        FileIndex.Snapshot index();

        /// Indexes the opened folder again in the background and calls [QuickOpenViewModel#indexChanged()] when
        /// files were found; without a folder nothing happens.
        void refresh();

        /// Returns the open documents.
        ///
        /// @return the documents in the order of their tabs
        List<OpenDocument> documents();

        /// Returns the files used last that are not known to be missing.
        ///
        /// @return the files, the most recent first
        List<Path> recentFiles();

        /// Returns the globs of the files and folders left out of the index, as the user typed them.
        ///
        /// @return the globs separated by commas; blank for none
        String excluded();

        /// Returns the structure of the selected document.
        ///
        /// @return the structure; [OutlineIndex#EMPTY] without a selected document or if its language finds none
        OutlineIndex outline();

        /// Returns how many lines the selected document has.
        ///
        /// @return the number of lines; empty without a selected document
        OptionalInt lines();

        /// Selects an open document and goes to a position in it.
        ///
        /// @param document the document
        /// @param position the line and column; empty to leave the caret where it is
        void show(OpenDocument document, Optional<LinePosition> position);

        /// Opens a file and goes to a position in it.
        ///
        /// @param file the file
        /// @param position the line and column; empty to leave the caret where it is
        void open(Path file, Optional<LinePosition> position);

        /// Goes to a position in the selected document.
        ///
        /// @param position the line and column
        void goToLine(LinePosition position);

        /// Gives the editor of the selected document the focus.
        void focusEditor();
    }
}
