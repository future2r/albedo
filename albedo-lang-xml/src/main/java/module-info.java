/// XML files in Albedo.
module name.ulbricht.albedo.lang.xml {
    requires java.xml;
    requires name.ulbricht.albedo.spi;

    provides name.ulbricht.albedo.spi.Language with name.ulbricht.albedo.lang.xml.XmlLanguage;
}
