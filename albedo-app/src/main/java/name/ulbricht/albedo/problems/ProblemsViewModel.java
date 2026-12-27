package name.ulbricht.albedo.problems;

import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.WeakHashMap;

import javafx.application.Platform;
import javafx.beans.property.ReadOnlyObjectProperty;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.beans.property.ReadOnlyStringProperty;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.collections.ListChangeListener;
import javafx.scene.control.Tab;
import javafx.util.Subscription;

import name.ulbricht.albedo.Messages;
import name.ulbricht.albedo.core.edit.LinePosition;
import name.ulbricht.albedo.editor.Mark;
import name.ulbricht.albedo.spi.Severity;
import name.ulbricht.albedo.tabs.EditorTab;
import name.ulbricht.albedo.tabs.EditorTabs;

/// The view model of the problem list: the problems marked in every open document, by document, and how many there
/// are.
///
/// The editors mark the problems; the list follows them on the next pulse, so many changes at once update it once.
public final class ProblemsViewModel {

    private final EditorTabs tabs;
    private final ReadOnlyObjectWrapper<List<FileProblems>> files =
            new ReadOnlyObjectWrapper<>(this, "files", List.of());
    private final ReadOnlyStringWrapper summary = new ReadOnlyStringWrapper(this, "summary", "");
    private final ReadOnlyStringWrapper placeholder = new ReadOnlyStringWrapper(this, "placeholder", "");
    private final Map<EditorTab, Subscription> followed = new HashMap<>();
    // the documents whose problems the user folded away; a closed document is forgotten
    private final Set<EditorTab> collapsed = Collections.newSetFromMap(new WeakHashMap<>());
    private boolean updating;

    /// Creates the view model.
    ///
    /// @param tabs the open documents
    public ProblemsViewModel(final EditorTabs tabs) {
        this.tabs = tabs;
        tabs.pane().getTabs().addListener((ListChangeListener<Tab>) _ -> follow());
        follow();
        update();
    }

    /// Returns the documents with problems, in the order of their tabs.
    ///
    /// @return the property
    public ReadOnlyObjectProperty<List<FileProblems>> filesProperty() {
        return this.files.getReadOnlyProperty();
    }

    /// Returns the numbers of errors and warnings in every open document.
    ///
    /// @return the property; empty while there are no problems
    public ReadOnlyStringProperty summaryProperty() {
        return this.summary.getReadOnlyProperty();
    }

    /// Returns what the view says instead of the problems.
    ///
    /// @return the property; empty while there are problems
    public ReadOnlyStringProperty placeholderProperty() {
        return this.placeholder.getReadOnlyProperty();
    }

    /// Tells whether the problems of a document are listed below it.
    ///
    /// @param tab the document
    /// @return `true` unless the user folded them away
    public boolean expanded(final EditorTab tab) {
        return !this.collapsed.contains(tab);
    }

    /// Remembers whether the problems of a document are listed below it.
    ///
    /// @param tab the document
    /// @param open whether they are listed
    public void expanded(final EditorTab tab, final boolean open) {
        if (open) {
            this.collapsed.remove(tab);
        } else {
            this.collapsed.add(tab);
        }
    }

    /// Selects a document and gives its editor the focus.
    ///
    /// @param file the document
    public void go(final FileProblems file) {
        this.tabs.show(file.tab(), Optional.empty());
    }

    /// Selects a document, moves its caret to a problem and gives its editor the focus.
    ///
    /// @param file the document
    /// @param mark the problem
    public void go(final FileProblems file, final Mark mark) {
        this.tabs.show(file.tab(), Optional.of(new LinePosition(mark.line() + 1, mark.start() + 1)));
    }

    /// Listens to the open documents and to no closed one.
    private void follow() {
        final var open = this.tabs.tabs();
        this.followed.entrySet().removeIf(entry -> {
            if (open.contains(entry.getKey())) {
                return false;
            }
            entry.getValue().unsubscribe();
            return true;
        });
        for (final var tab : open) {
            this.followed.computeIfAbsent(tab, _ -> Subscription.combine(
                    tab.editor().marksProperty().subscribe((_, _) -> updateLater()),
                    tab.nameProperty().subscribe((_, _) -> updateLater()),
                    tab.pathProperty().subscribe((_, _) -> updateLater())));
        }
        updateLater();
    }

    private void updateLater() {
        if (!this.updating) {
            this.updating = true;
            Platform.runLater(() -> {
                this.updating = false;
                update();
            });
        }
    }

    private void update() {
        final var open = this.tabs.tabs();
        final var found = open.stream().map(tab -> new FileProblems(tab, tab.name(), tab.pathProperty().get(),
                Mark.problems(tab.editor().marksProperty().get()))).filter(file -> !file.marks().isEmpty()).toList();
        this.files.set(found);
        if (found.isEmpty()) {
            this.summary.set("");
            this.placeholder.set(Messages.get(open.isEmpty() ? "problems.noDocument" : "problems.none"));
        } else {
            this.summary.set(Messages.format("status.marks", count(found, Severity.ERROR),
                    count(found, Severity.WARNING)));
            this.placeholder.set("");
        }
    }

    private static long count(final List<FileProblems> files, final Severity severity) {
        return files.stream().flatMap(file -> file.marks().stream()).filter(mark -> mark.severity() == severity)
                .count();
    }
}
