/// The contract between Albedo and its language modules.
///
/// A language module implements [name.ulbricht.albedo.spi.Language] and provides it as a service. It
/// requires this module only, so it cannot reach into the rest of the IDE.
module name.ulbricht.albedo.spi {
    exports name.ulbricht.albedo.spi;
}
