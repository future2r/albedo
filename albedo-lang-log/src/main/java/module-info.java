/// Log files in Albedo.
module name.ulbricht.albedo.lang.log {
    requires name.ulbricht.albedo.spi;

    provides name.ulbricht.albedo.spi.Language with name.ulbricht.albedo.lang.log.LogLanguage;
}
