/// The end-to-end tests of Albedo.
///
/// It is a named module so that the application runs on the module path, as it does for the user: a language plugin
/// finds the SPI only in the boot layer.
module name.ulbricht.albedo.e2e {
    requires name.ulbricht.albedo;
    requires name.ulbricht.albedo.core;
    requires javafx.controls;
    requires java.desktop;
    requires jfx.incubator.richtext;
}
