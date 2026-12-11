/// JSON files in Albedo.
module name.ulbricht.albedo.lang.json {
    requires name.ulbricht.albedo.spi;

    provides name.ulbricht.albedo.spi.Language with name.ulbricht.albedo.lang.json.JsonLanguage,
            name.ulbricht.albedo.lang.json.JsoncLanguage;
}
