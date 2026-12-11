/// Properties files in Albedo.
module name.ulbricht.albedo.lang.properties {
    requires name.ulbricht.albedo.spi;

    provides name.ulbricht.albedo.spi.Language with name.ulbricht.albedo.lang.properties.PropertiesLanguage;
}
