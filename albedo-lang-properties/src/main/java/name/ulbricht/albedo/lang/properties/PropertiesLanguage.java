package name.ulbricht.albedo.lang.properties;

import java.util.Set;

import name.ulbricht.albedo.spi.Language;

/// Properties files.
public final class PropertiesLanguage implements Language {

    /// Created by [java.util.ServiceLoader].
    public PropertiesLanguage() {
    }

    @Override
    public String id() {
        return "properties";
    }

    @Override
    public String displayName() {
        return "Properties";
    }

    @Override
    public Set<String> extensions() {
        return Set.of("properties");
    }
}
