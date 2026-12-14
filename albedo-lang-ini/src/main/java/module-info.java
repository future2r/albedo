/// INI and EditorConfig files in Albedo.
module name.ulbricht.albedo.lang.ini {
    requires name.ulbricht.albedo.spi;

    provides name.ulbricht.albedo.spi.Language with name.ulbricht.albedo.lang.ini.IniLanguage,
            name.ulbricht.albedo.lang.ini.EditorConfigLanguage;
}
