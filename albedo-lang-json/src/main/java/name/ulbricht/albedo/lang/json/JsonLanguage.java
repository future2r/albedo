package name.ulbricht.albedo.lang.json;

import java.util.Set;

import name.ulbricht.albedo.spi.Language;

/// JSON files.
public final class JsonLanguage implements Language {

    /// Created by [java.util.ServiceLoader].
    public JsonLanguage() {
    }

    @Override
    public String id() {
        return "json";
    }

    @Override
    public String displayName() {
        return "JSON";
    }

    @Override
    public Set<String> extensions() {
        return Set.of("json", "jsonc");
    }
}
