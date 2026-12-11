/// Documents, languages, files and background work of Albedo, without user interface.
///
/// The core knows file formats only through [name.ulbricht.albedo.spi.Language]; it finds the
/// language modules with [java.util.ServiceLoader].
module name.ulbricht.albedo.core {
    requires transitive name.ulbricht.albedo.spi;
    requires transitive java.prefs;

    exports name.ulbricht.albedo.core.language;
    exports name.ulbricht.albedo.core.settings;

    uses name.ulbricht.albedo.spi.Language;
}
