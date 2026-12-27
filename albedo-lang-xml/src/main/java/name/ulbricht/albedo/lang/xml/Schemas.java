package name.ulbricht.albedo.lang.xml;

import java.io.InputStream;
import java.io.Reader;
import java.io.StringReader;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;

import javax.xml.XMLConstants;
import javax.xml.transform.Source;
import javax.xml.transform.stream.StreamSource;
import javax.xml.validation.Schema;
import javax.xml.validation.SchemaFactory;

import org.w3c.dom.ls.LSInput;
import org.w3c.dom.ls.LSResourceResolver;
import org.xml.sax.ErrorHandler;
import org.xml.sax.SAXException;
import org.xml.sax.SAXParseException;

import name.ulbricht.albedo.spi.ValidationContext;

/// Compiles the schemas of a text from files in its folder, read through the [ValidationContext], so that the text
/// is checked again when one of them changes. Schemas that the schemas include or import come from the folder too;
/// nothing is loaded from anywhere else, neither schemas nor document types.
///
/// Compiled schemas are kept for the next check, as long as the texts of their files stay the same; this class is
/// thread-safe.
final class Schemas {

    // the base of the system identifiers of the schemas, against which a relative location resolves to a file name
    private static final String BASE = "albedo:/schema/";
    // how many compiled schemas are kept
    private static final int KEPT = 8;
    // a schema without anything in it, for one that is left out
    private static final String EMPTY = "<xs:schema xmlns:xs=\"http://www.w3.org/2001/XMLSchema\"/>";
    // how the message of the factory starts, in every language, for a name that no schema declares
    private static final String UNKNOWN_NAME = "src-resolve:";

    private static final Map<List<String>, Compiled> CACHE = new LinkedHashMap<>(KEPT, 0.75f, true) {

        private static final long serialVersionUID = 1L;

        @Override
        protected boolean removeEldestEntry(final Map.Entry<List<String>, Compiled> eldest) {
            return size() > KEPT;
        }
    };

    private Schemas() {
    }

    /// What is wrong with the schemas.
    ///
    /// @param file the name of the file the problem is in
    /// @param message the description, with the name of the file
    record Problem(String file, String message) {
    }

    /// A schema compiled from files, or why it could not be compiled.
    ///
    /// @param files the texts of the files read for it, by their names
    /// @param missing the names of the files in the folder that it asked for but are missing
    /// @param schema the schema; empty if it could not be compiled
    /// @param problem what is wrong, also with a schema that could be compiled without a file it imports; empty
    ///     without a schema if a name is unknown, perhaps since it is declared in a schema that was left out
    record Compiled(Map<String, String> files, Set<String> missing, Optional<Schema> schema,
            Optional<Problem> problem) {
    }

    /// Compiles the schema of files in the folder of a text, or takes the one compiled before if no file it read
    /// changed.
    ///
    /// @param files the texts of the schemas the text names, by their names, in the order they are named
    /// @param context the folder, for the schemas they include or import
    /// @return the schema, or why it cannot be used
    static Compiled compile(final Map<String, String> files, final ValidationContext context) {
        final var key = files.entrySet().stream().flatMap(entry -> Stream.of(entry.getKey(),
                entry.getValue())).toList();
        final Compiled kept;
        synchronized (CACHE) {
            kept = CACHE.get(key);
        }
        // every file read for it counts, also those it includes, and those still missing: reading them again tells
        // the context of them
        if (kept != null && kept.files().entrySet().stream()
                .allMatch(entry -> files.containsKey(entry.getKey())
                        || context.read(entry.getKey()).filter(entry.getValue()::equals).isPresent())
                && kept.missing().stream().allMatch(name -> context.read(name).isEmpty())) {
            return kept;
        }
        final var compiled = compileNow(files, context);
        synchronized (CACHE) {
            CACHE.put(key, compiled);
        }
        return compiled;
    }

    private static Compiled compileNow(final Map<String, String> files, final ValidationContext context) {
        final var read = new LinkedHashMap<>(files);
        final var resolver = new Resolver(context, files, read);
        final var first = files.keySet().iterator().next();
        try {
            final var factory = factory(resolver);
            final var sources = files.entrySet().stream()
                    .map(entry -> (Source) new StreamSource(new StringReader(entry.getValue()), id(entry.getKey())))
                    .toArray(Source[]::new);
            final var schema = factory.newSchema(sources);
            // an import that is missing is only a warning of the factory, but the schema lacks it
            return new Compiled(Map.copyOf(read), resolver.missing(), Optional.of(schema),
                    resolver.missing().stream().findFirst().map(name -> missing(name, first)));
        } catch (final SAXException exception) {
            return new Compiled(Map.copyOf(read), resolver.missing(), Optional.empty(),
                    problem(exception, resolver, first));
        }
    }

    // a factory that loads nothing itself and stops at the first error
    private static SchemaFactory factory(final LSResourceResolver resolver) throws SAXException {
        final var factory = SchemaFactory.newDefaultInstance();
        factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
        factory.setProperty(XMLConstants.ACCESS_EXTERNAL_DTD, "");
        factory.setProperty(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
        factory.setErrorHandler(new ErrorHandler() {
            @Override
            public void warning(final SAXParseException exception) {
                // such as a schema that is imported but not found; what it lacks shows as an error
            }

            @Override
            public void error(final SAXParseException exception) throws SAXException {
                throw exception;
            }

            @Override
            public void fatalError(final SAXParseException exception) throws SAXException {
                throw exception;
            }
        });
        factory.setResourceResolver(resolver);
        return factory;
    }

    // why the schemas could not be compiled; empty for a name that may be declared in a schema that was left out
    private static Optional<Problem> problem(final SAXException exception, final Resolver resolver,
            final String first) {
        var file = first;
        if (exception instanceof final SAXParseException located) {
            final var missing = resolver.missing().stream().findFirst();
            if (missing.isPresent()) {
                return Optional.of(missing(missing.get(), first));
            }
            if (resolver.unresolved > 0 && located.getMessage().startsWith(UNKNOWN_NAME)) {
                return Optional.empty();
            }
            file = Optional.ofNullable(located.getSystemId()).filter(id -> id.startsWith(BASE))
                    .flatMap(id -> SchemaHints.fileName(id.substring(BASE.length()))).orElse(first);
        }
        return Optional.of(
                new Problem(file, Texts.format("schema.invalid", file, Wellformedness.message(exception))));
    }

    // the system identifier of a file; as a URI it has no blanks and nothing but ASCII
    private static String id(final String name) {
        return BASE + URLEncoder.encode(name, StandardCharsets.UTF_8).replace("+", "%20");
    }

    // a schema the others include or import is missing; the one named first is blamed, since it is not known which
    // one asked for it
    private static Problem missing(final String name, final String first) {
        return new Problem(first, Texts.format("schema.missing", name));
    }

    /// Finds the schemas that a schema includes or imports in the folder. For one elsewhere or without a location the
    /// schema of its namespace that the text names takes its place; if there is none, it is left out, and the factory
    /// may not load it itself. Document types and entities that a schema refers to are never loaded: they are empty.
    private static final class Resolver implements LSResourceResolver {

        private final ValidationContext context;
        // the schemas the text names
        private final Map<String, String> named;
        private final Map<String, String> read;
        private final Set<String> missing = new LinkedHashSet<>();
        // how many schemas were left out, which tells their stand-ins apart
        private int unresolved;

        Resolver(final ValidationContext context, final Map<String, String> named, final Map<String, String> read) {
            this.context = context;
            this.named = named;
            this.read = read;
        }

        /// Returns the schemas in the folder that were asked for but are missing.
        ///
        /// @return their names, in the order they were asked for
        Set<String> missing() {
            return Collections.unmodifiableSet(new LinkedHashSet<>(this.missing));
        }

        @Override
        public LSInput resolveResource(final String type, final String namespaceURI, final String publicId,
                final String systemId, final String baseURI) {
            if (!XMLConstants.W3C_XML_SCHEMA_NS_URI.equals(type)) {
                // a document type or an entity, which stays empty: a space, since the factory takes an empty string
                // for no text and loads the file itself
                return new Input(publicId, systemId, " ");
            }
            final var location = Objects.requireNonNullElse(systemId, "");
            final var name = SchemaHints.fileName(
                    location.startsWith(BASE) ? location.substring(BASE.length()) : location)
                    .or(() -> named(namespaceURI));
            if (name.isEmpty()) {
                // a schema elsewhere, such as on the web, is left out: an empty one of its namespace stands for it
                this.unresolved++;
                return new Input(publicId, "albedo:/unresolved/" + this.unresolved, empty(namespaceURI));
            }
            final var text = text(name.get());
            if (text.isEmpty()) {
                // an empty text makes the factory fail for an include, and the name tells why
                this.missing.add(name.get());
                return new Input(publicId, id(name.get()), "");
            }
            this.read.put(name.get(), text.get());
            return new Input(publicId, id(name.get()), text.get());
        }

        // a schema without anything in it, of a namespace or, if that is null, of none
        private static String empty(final String namespace) {
            if (namespace == null) {
                return EMPTY;
            }
            final var escaped = namespace.replace("&", "&amp;").replace("\"", "&quot;").replace("<", "&lt;");
            return EMPTY.replace("/>", " targetNamespace=\"" + escaped + "\"/>");
        }

        // the text of a file, which is read only once
        private Optional<String> text(final String name) {
            if (this.missing.contains(name)) {
                return Optional.empty();
            }
            return Optional.ofNullable(this.read.get(name)).or(() -> this.context.read(name));
        }

        // the first schema the text names that declares a namespace, or none if the namespace is null
        private Optional<String> named(final String namespace) {
            return this.named.entrySet().stream()
                    .filter(entry -> targetNamespace(entry.getValue()).equals(Optional.ofNullable(namespace)))
                    .map(Map.Entry::getKey).findFirst();
        }

        private static Optional<String> targetNamespace(final String schema) {
            return Markup.items(schema).stream()
                    .filter(item -> item.kind() == Markup.Kind.START || item.kind() == Markup.Kind.EMPTY).findFirst()
                    .flatMap(root -> Markup.attributes(schema, root).stream()
                            .filter(attribute -> attribute.name().equals("targetNamespace")).findFirst())
                    .map(Markup.Attribute::value);
        }
    }

    /// The text of a schema for the factory.
    private static final class Input implements LSInput {

        private String publicId;
        private String systemId;
        private String stringData;

        Input(final String publicId, final String systemId, final String stringData) {
            this.publicId = publicId;
            this.systemId = systemId;
            this.stringData = stringData;
        }

        @Override
        public Reader getCharacterStream() {
            return null;
        }

        @Override
        public void setCharacterStream(final Reader characterStream) {
            // the text is given as a string
        }

        @Override
        public InputStream getByteStream() {
            return null;
        }

        @Override
        public void setByteStream(final InputStream byteStream) {
            // the text is given as a string
        }

        @Override
        public String getStringData() {
            return this.stringData;
        }

        @Override
        public void setStringData(final String stringData) {
            this.stringData = stringData;
        }

        @Override
        public String getSystemId() {
            return this.systemId;
        }

        @Override
        public void setSystemId(final String systemId) {
            this.systemId = systemId;
        }

        @Override
        public String getPublicId() {
            return this.publicId;
        }

        @Override
        public void setPublicId(final String publicId) {
            this.publicId = publicId;
        }

        @Override
        public String getBaseURI() {
            return this.systemId;
        }

        @Override
        public void setBaseURI(final String baseURI) {
            // the base is the system identifier
        }

        @Override
        public String getEncoding() {
            return null;
        }

        @Override
        public void setEncoding(final String encoding) {
            // a string has no encoding
        }

        @Override
        public boolean getCertifiedText() {
            return false;
        }

        @Override
        public void setCertifiedText(final boolean certifiedText) {
            // not used
        }
    }
}
