/// The JavaFX application of Albedo.
///
/// It knows file formats only through the core and its [name.ulbricht.albedo.spi.Language] objects; it
/// never depends on a language module. Its views are FXML files next to their classes.
module name.ulbricht.albedo {
    requires name.ulbricht.albedo.core;
    requires javafx.controls;
    requires javafx.fxml;
    // the trash and the file manager of the system
    requires java.desktop;
    requires jfx.incubator.richtext;

    // Only the JavaFX launcher needs access, to create the application class
    exports name.ulbricht.albedo to javafx.graphics;

    // The FXML loader injects the fields of the controllers and calls their handlers
    opens name.ulbricht.albedo.compare to javafx.fxml;
    opens name.ulbricht.albedo.dialog to javafx.fxml;
    opens name.ulbricht.albedo.editor to javafx.fxml;
    opens name.ulbricht.albedo.log to javafx.fxml;
    opens name.ulbricht.albedo.outline to javafx.fxml;
    opens name.ulbricht.albedo.problems to javafx.fxml;
    opens name.ulbricht.albedo.quickopen to javafx.fxml;
    opens name.ulbricht.albedo.search to javafx.fxml;
    opens name.ulbricht.albedo.status to javafx.fxml;
    opens name.ulbricht.albedo.tabs to javafx.fxml;
    opens name.ulbricht.albedo.tree to javafx.fxml;
    opens name.ulbricht.albedo.ui to javafx.fxml;
}
