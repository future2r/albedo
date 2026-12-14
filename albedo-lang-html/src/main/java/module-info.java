/// HTML files in Albedo.
module name.ulbricht.albedo.lang.html {
    requires name.ulbricht.albedo.spi;

    provides name.ulbricht.albedo.spi.Language with name.ulbricht.albedo.lang.html.HtmlLanguage;
}
