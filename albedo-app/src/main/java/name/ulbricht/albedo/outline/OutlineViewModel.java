package name.ulbricht.albedo.outline;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.WeakHashMap;

import javafx.beans.property.ReadOnlyObjectProperty;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.beans.property.SimpleStringProperty;
import javafx.beans.property.StringProperty;
import javafx.beans.value.ObservableValue;

import name.ulbricht.albedo.Messages;
import name.ulbricht.albedo.core.outline.OutlineIndex;
import name.ulbricht.albedo.tabs.EditorTab;

import jfx.incubator.scene.control.richtext.TextPos;

/// The view model of the structure view: the structure of the selected document, narrowed to the parts whose names
/// hold the text of the filter, the part at the caret and what the view says when there is nothing to show.
///
/// The structure comes from the document, which finds it again in the background when typing pauses; the view
/// follows the caret, and a part that the user picks moves the caret to it.
public final class OutlineViewModel {

    private final ObservableValue<EditorTab> selected;
    private final ObservableValue<OutlineIndex> outline;
    private final StringProperty filter = new SimpleStringProperty(this, "filter", "");
    private final ReadOnlyObjectWrapper<List<OutlineIndex.Node>> shown =
            new ReadOnlyObjectWrapper<>(this, "shown", List.of());
    private final ReadOnlyObjectWrapper<Optional<OutlineIndex.Node>> atCaret =
            new ReadOnlyObjectWrapper<>(this, "atCaret", Optional.empty());
    private final ObservableValue<String> placeholder;
    private final ObservableValue<Boolean> incomplete;
    // which parts the user opened or closed, by their paths, for each document; a closed document is forgotten
    private final Map<EditorTab, Map<String, Boolean>> expanded = new WeakHashMap<>();

    /// Creates the view model.
    ///
    /// @param selected the document whose tab is selected; `null` while no document is open
    public OutlineViewModel(final ObservableValue<EditorTab> selected) {
        this.selected = selected;
        this.outline = selected.flatMap(EditorTab::outlineProperty).orElse(OutlineIndex.EMPTY);
        this.outline.subscribe(_ -> narrow());
        this.filter.subscribe(_ -> narrow());
        final ObservableValue<TextPos> caret = selected.flatMap(tab -> tab.editor().area().caretPositionProperty());
        // a change of the value, not only its invalidation: nothing else asks for the caret here
        caret.subscribe(_ -> findCaret());
        this.outline.subscribe(_ -> findCaret());
        this.placeholder = selected.map(_ -> "").orElse(Messages.get("outline.noDocument"))
                .flatMap(text -> this.outline.map(index -> placeholder(text, index)));
        this.incomplete = this.outline.map(index -> index.available() && !index.complete());
    }

    private String placeholder(final String noDocument, final OutlineIndex index) {
        if (!noDocument.isEmpty()) {
            return noDocument;
        }
        if (!index.available()) {
            return Messages.get("outline.none");
        }
        if (index.pending()) {
            return Messages.get("outline.pending");
        }
        return index.nodes().isEmpty() ? Messages.get("outline.empty") : "";
    }

    /// Returns the text that narrows the parts to those whose names hold it, whatever the case of its letters.
    ///
    /// @return the property; empty for every part
    public StringProperty filterProperty() {
        return this.filter;
    }

    /// Returns the parts to show: every part without a filter; with one, the parts whose names hold it and the
    /// parts around them.
    ///
    /// @return the property, ordered by their start
    public ReadOnlyObjectProperty<List<OutlineIndex.Node>> shownProperty() {
        return this.shown.getReadOnlyProperty();
    }

    /// Returns the innermost part that holds the caret of the selected document.
    ///
    /// @return the property; empty if no part holds it
    public ReadOnlyObjectProperty<Optional<OutlineIndex.Node>> atCaretProperty() {
        return this.atCaret.getReadOnlyProperty();
    }

    /// Returns what the view says instead of the parts.
    ///
    /// @return the property; empty while there are parts to show
    public ObservableValue<String> placeholderProperty() {
        return this.placeholder;
    }

    /// Tells whether parts are missing, since the text has an error or too many parts.
    ///
    /// @return the property
    public ObservableValue<Boolean> incompleteProperty() {
        return this.incomplete;
    }

    /// Returns the part to go to when the user confirms the filter: the first part, in the order of the text, whose
    /// name holds the filter, or the first part of all without a filter.
    ///
    /// @return the part; empty if no part is shown
    public Optional<OutlineIndex.Node> first() {
        final var query = query();
        return first(this.shown.get(), query);
    }

    private static Optional<OutlineIndex.Node> first(final List<OutlineIndex.Node> nodes, final String query) {
        for (final var node : nodes) {
            if (query.isEmpty() || node.symbol().name().toLowerCase(Locale.ROOT).contains(query)) {
                return Optional.of(node);
            }
            final var inside = first(node.children(), query);
            if (inside.isPresent()) {
                return inside;
            }
        }
        return Optional.empty();
    }

    /// Tells whether the user left a part open or closed in the selected document.
    ///
    /// @param node the part
    /// @return what the user chose, or what holds without a choice: open only for the parts at the top
    public boolean expanded(final OutlineIndex.Node node) {
        final var tab = this.selected.getValue();
        final var chosen = tab == null ? null : this.expanded.getOrDefault(tab, Map.of()).get(node.path());
        return chosen == null ? node.depth() == 0 : chosen;
    }

    /// Remembers for the selected document that the user opened or closed a part, so it stays so when the structure
    /// is found again; each document has its own.
    ///
    /// @param node the part
    /// @param open whether it is open
    public void expanded(final OutlineIndex.Node node, final boolean open) {
        final var tab = this.selected.getValue();
        if (tab != null) {
            this.expanded.computeIfAbsent(tab, _ -> new HashMap<>()).put(node.path(), open);
        }
    }

    /// Moves the caret of the selected document to a part and gives the editor the focus.
    ///
    /// @param node the part
    public void go(final OutlineIndex.Node node) {
        final var tab = this.selected.getValue();
        if (tab != null) {
            tab.editor().moveTo(node.line(), node.column());
        }
    }

    private void narrow() {
        final var query = query();
        final var roots = this.outline.getValue().roots();
        this.shown.set(query.isEmpty() ? roots : matching(roots, query));
    }

    private String query() {
        return this.filter.get().strip().toLowerCase(Locale.ROOT);
    }

    // the parts whose names hold the query, with the parts around them; a part that holds it keeps all its parts
    private static List<OutlineIndex.Node> matching(final List<OutlineIndex.Node> nodes, final String query) {
        final var result = new ArrayList<OutlineIndex.Node>();
        for (final var node : nodes) {
            if (node.symbol().name().toLowerCase(Locale.ROOT).contains(query)) {
                result.add(node);
            } else {
                final var children = matching(node.children(), query);
                if (!children.isEmpty()) {
                    result.add(new OutlineIndex.Node(node.symbol(), node.path(), node.line(), node.column(),
                            node.depth(), children));
                }
            }
        }
        return List.copyOf(result);
    }

    private void findCaret() {
        final var tab = this.selected.getValue();
        if (tab == null) {
            this.atCaret.set(Optional.empty());
            return;
        }
        final var caret = tab.editor().area().getCaretPosition();
        final var chain = caret == null ? List.<OutlineIndex.Node>of()
                : this.outline.getValue().chainAt(caret.index(), caret.offset());
        this.atCaret.set(chain.isEmpty() ? Optional.empty() : Optional.of(chain.getLast()));
    }
}
