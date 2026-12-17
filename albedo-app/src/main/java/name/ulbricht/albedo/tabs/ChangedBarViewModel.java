package name.ulbricht.albedo.tabs;

import java.util.Optional;

import javafx.beans.property.ReadOnlyBooleanProperty;
import javafx.beans.property.ReadOnlyBooleanWrapper;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.beans.property.ReadOnlyStringProperty;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.beans.value.ObservableValue;

import name.ulbricht.albedo.Messages;
import name.ulbricht.albedo.compare.CompareView;

/// The state of the bar above an editor: it tells that the file of the document was changed on the disk while the
/// document has unsaved changes, or that the document is compared with its file. It offers to read the file again,
/// to keep the changes, to compare, and while comparing to move between the blocks and take one over.
final class ChangedBarViewModel {

    /// What the buttons of the bar do with the document.
    ///
    /// @param reload reads the file again and discards the unsaved changes
    /// @param keep keeps the unsaved changes; saving overwrites the file
    /// @param compare shows the document next to its file
    /// @param close ends the comparison
    record Actions(Runnable reload, Runnable keep, Runnable compare, Runnable close) {
    }

    private final ReadOnlyStringWrapper message = new ReadOnlyStringWrapper(this, "message");
    private final ReadOnlyBooleanWrapper changedOnDisk = new ReadOnlyBooleanWrapper(this, "changedOnDisk");
    private final ReadOnlyObjectWrapper<CompareView> comparison = new ReadOnlyObjectWrapper<>(this, "comparison");
    private String name;
    private Actions actions;

    /// Creates the state of the bar.
    ///
    /// @param name the name of the document
    /// @param changedOnDisk `true` if the file was changed on the disk, which the user may keep or not
    /// @param actions what the buttons do
    ChangedBarViewModel(final String name, final boolean changedOnDisk, final Actions actions) {
        this.changedOnDisk.set(changedOnDisk);
        this.actions = actions;
        name(name);
    }

    /// Tells that the file was changed on the disk, also while the document is compared with it.
    ///
    /// @param newActions what the buttons do now
    void changedOnDisk(final Actions newActions) {
        this.changedOnDisk.set(true);
        this.actions = newActions;
        name(this.name);
    }

    /// Takes the name of the document into what the bar tells.
    ///
    /// @param newName the name, which changes when the file is renamed
    void name(final String newName) {
        this.name = newName;
        this.message.set(Messages.format(this.changedOnDisk.get() ? "changed.text" : "compare.text", newName));
    }

    /// Shows or ends a comparison in the bar.
    ///
    /// @param view the comparison, or empty when it ended
    void comparison(final Optional<CompareView> view) {
        this.comparison.set(view.orElse(null));
    }

    /// Returns what the bar tells.
    ///
    /// @return the property
    ReadOnlyStringProperty messageProperty() {
        return this.message.getReadOnlyProperty();
    }

    /// Tells whether the file was changed on the disk.
    ///
    /// @return the property
    ReadOnlyBooleanProperty changedOnDiskProperty() {
        return this.changedOnDisk.getReadOnlyProperty();
    }

    /// Tells whether the document is compared with its file.
    ///
    /// @return the property
    ObservableValue<Boolean> comparingProperty() {
        return this.comparison.map(_ -> true).orElse(false);
    }

    /// Returns how many blocks differ while the document is compared.
    ///
    /// @return the property, empty while not comparing
    ObservableValue<String> statusProperty() {
        return this.comparison.flatMap(CompareView::statusProperty).orElse("");
    }

    /// Tells whether no block can be taken over, because none is selected.
    ///
    /// @return the property
    ObservableValue<Boolean> adoptDisabledProperty() {
        return this.comparison.flatMap(CompareView::noCurrentProperty).orElse(true);
    }

    /// Reads the file again.
    void reload() {
        this.actions.reload().run();
    }

    /// Keeps the unsaved changes.
    void keep() {
        this.actions.keep().run();
    }

    /// Shows the document next to its file.
    void compare() {
        this.actions.compare().run();
    }

    /// Ends the comparison.
    void close() {
        this.actions.close().run();
    }

    /// Moves to the next or the previous block of the comparison.
    ///
    /// @param forward `true` for the next block
    void next(final boolean forward) {
        Optional.ofNullable(this.comparison.get()).ifPresent(view -> view.next(forward));
    }

    /// Takes the current block of the comparison over into the document.
    void adopt() {
        Optional.ofNullable(this.comparison.get()).ifPresent(CompareView::adopt);
    }
}
