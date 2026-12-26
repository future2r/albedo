/// Documents, languages, files and background work of Albedo, without user interface.
///
/// The core knows file formats only through [name.ulbricht.albedo.spi.Language]; it finds the
/// language modules with [java.util.ServiceLoader], on the module path and in a plugin folder, where each plugin gets
/// a module layer of its own.
module name.ulbricht.albedo.core {
    requires transitive name.ulbricht.albedo.spi;
    requires transitive java.prefs;

    exports name.ulbricht.albedo.core.diff;
    exports name.ulbricht.albedo.core.document;
    exports name.ulbricht.albedo.core.edit;
    exports name.ulbricht.albedo.core.editorconfig;
    exports name.ulbricht.albedo.core.highlight;
    exports name.ulbricht.albedo.core.io;
    exports name.ulbricht.albedo.core.language;
    exports name.ulbricht.albedo.core.log;
    exports name.ulbricht.albedo.core.outline;
    exports name.ulbricht.albedo.core.search;
    exports name.ulbricht.albedo.core.settings;
    exports name.ulbricht.albedo.core.task;
    exports name.ulbricht.albedo.core.text;
    exports name.ulbricht.albedo.core.validation;
    exports name.ulbricht.albedo.core.workspace;

    uses name.ulbricht.albedo.spi.Language;
}
