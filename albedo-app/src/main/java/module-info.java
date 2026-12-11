/// The JavaFX application of Albedo.
///
/// It knows file formats only through the core and its [name.ulbricht.albedo.spi.Language] objects; it
/// never depends on a language module.
module name.ulbricht.albedo {
    requires name.ulbricht.albedo.core;
    requires javafx.controls;
    // the trash and the file manager of the system
    requires java.desktop;
    requires jfx.incubator.richtext;

    // Only the JavaFX launcher needs access, to create the application class
    exports name.ulbricht.albedo to javafx.graphics;
}
