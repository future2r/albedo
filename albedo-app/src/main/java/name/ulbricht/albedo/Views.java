package name.ulbricht.albedo;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Objects;

import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;

/// Loads the views of Albedo from FXML.
///
/// Every view is the FXML file `<View>.fxml` next to the class of the view, in the same package. It takes its texts
/// from [Messages] with `%key` and names its controller in `fx:controller`; the view creates the controller with
/// what it needs, usually its view model, and the loader uses that instance.
public final class Views {

    private Views() {
    }

    /// Loads a view.
    ///
    /// @param <R> the type of the root of the view
    /// @param view the class of the view; its FXML file has the simple name of the class
    /// @param controller the controller of the view, of the class the FXML file names
    /// @return the root of the view
    /// @throws UncheckedIOException if the FXML file cannot be read
    /// @throws IllegalArgumentException if the FXML file names a controller of another class
    public static <R extends Parent> R load(final Class<?> view, final Object controller) {
        final var name = view.getSimpleName() + ".fxml";
        final var loader = new FXMLLoader(Objects.requireNonNull(view.getResource(name), name), Messages.bundle());
        loader.setControllerFactory(type -> {
            if (!type.isInstance(controller)) {
                throw new IllegalArgumentException(name + " needs a controller of " + type.getName());
            }
            return controller;
        });
        try {
            return loader.load();
        } catch (final IOException e) {
            throw new UncheckedIOException("Could not load " + name, e);
        }
    }
}
