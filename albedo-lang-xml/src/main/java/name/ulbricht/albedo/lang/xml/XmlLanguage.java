package name.ulbricht.albedo.lang.xml;

import java.util.Set;

import name.ulbricht.albedo.spi.Language;

/// XML files.
public final class XmlLanguage implements Language {

    /// Created by [java.util.ServiceLoader].
    public XmlLanguage() {
    }

    @Override
    public String id() {
        return "xml";
    }

    @Override
    public String displayName() {
        return "XML";
    }

    @Override
    public Set<String> extensions() {
        return Set.of("xml", "xsd", "xsl", "xslt", "svg", "pom");
    }
}
