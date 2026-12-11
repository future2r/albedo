package name.ulbricht.albedo.dialog;

import javafx.beans.binding.Bindings;
import javafx.beans.binding.BooleanBinding;
import javafx.beans.property.SimpleStringProperty;
import javafx.beans.property.StringProperty;

import name.ulbricht.albedo.core.workspace.FileOperations;

/// The view model of the dialog that asks for the name of a file or folder: the name, and whether a file can have
/// it.
final class NameViewModel {

    private final String initial;
    private final StringProperty name;
    private final BooleanBinding invalid;

    /// Creates the view model.
    ///
    /// @param initial the name to start with, empty for none; the answer must differ from it
    NameViewModel(final String initial) {
        this.initial = initial;
        this.name = new SimpleStringProperty(this, "name", initial);
        this.invalid = Bindings.createBooleanBinding(() -> !FileOperations.isValidName(this.name.get()), this.name);
    }

    /// The name the user typed.
    ///
    /// @return the property
    StringProperty nameProperty() {
        return this.name;
    }

    /// Whether the hint that a file cannot have the name is shown: not for an empty name.
    ///
    /// @return `true` for a name a file cannot have
    BooleanBinding hintProperty() {
        return this.invalid.and(this.name.isNotEmpty());
    }

    /// Whether the name can be taken: a file can have it and it differs from the name to start with.
    ///
    /// @return `true` for a name that can be taken
    BooleanBinding acceptableProperty() {
        return this.invalid.not().and(this.name.isNotEqualTo(this.initial));
    }

    /// Returns the length of the name to start with, without its extension: the part the dialog selects first.
    ///
    /// @return the number of characters
    int stem() {
        return stem(this.initial);
    }

    /// Returns the length of a name without its extension; a name that starts with its only dot has none.
    ///
    /// @param name the name
    /// @return the number of characters
    static int stem(final String name) {
        final var dot = name.lastIndexOf('.');
        return dot > 0 ? dot : name.length();
    }
}
