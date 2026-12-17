package name.ulbricht.albedo.lang.xml;

import java.io.IOException;
import java.io.StringReader;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import javax.xml.XMLConstants;
import javax.xml.parsers.ParserConfigurationException;
import javax.xml.parsers.SAXParserFactory;
import javax.xml.validation.Schema;

import org.xml.sax.Attributes;
import org.xml.sax.InputSource;
import org.xml.sax.Locator;
import org.xml.sax.SAXException;
import org.xml.sax.SAXParseException;
import org.xml.sax.ext.DefaultHandler2;

/// Checks with the XML parser of the JDK whether a text is well-formed. Nothing is loaded from outside: neither an
/// external document type nor external entities, and the limits of secure processing apply, except those on the depth
/// of elements and the number of their attributes, which a large but harmless document would break. With a schema, the
/// same parser also reports the errors of validity.
final class Wellformedness {

    // the system identifier of the text, which tells its positions from those in the replacement text of an entity
    private static final String TEXT = "albedo:text";

    /// How many errors of validity are reported at most.
    static final int MAX_INVALID = 100;

    private Wellformedness() {
    }

    /// The first error in a text.
    ///
    /// @param offset the index of the character where the parser stopped
    /// @param message the parser's description, for the default locale
    record Error(int offset, String message) {
    }

    /// Checks a text.
    ///
    /// @param text the text; lines are separated by `\n`
    /// @return the first error, empty if the text is well-formed
    static Optional<Error> check(final String text) {
        return parse(text, Optional.empty(), new Tracker(text, Optional.empty()));
    }

    /// Checks a well-formed text against a schema.
    ///
    /// @param text the text; lines are separated by `\n`
    /// @param schema the schema
    /// @return the errors of validity, at most [#MAX_INVALID], and the error that stopped the parser, if one did;
    ///     ordered as the parser found them
    static List<Error> validate(final String text, final Schema schema) {
        final var invalid = new ArrayList<Error>();
        parse(text, Optional.of(schema), new Tracker(text, Optional.of(invalid))).ifPresent(invalid::add);
        return List.copyOf(invalid);
    }

    private static Optional<Error> parse(final String text, final Optional<Schema> schema, final Tracker tracker) {
        try {
            final var factory = SAXParserFactory.newInstance();
            factory.setNamespaceAware(true);
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            factory.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false);
            factory.setFeature("http://xml.org/sax/features/external-general-entities", false);
            factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
            schema.ifPresent(factory::setSchema);
            final var parser = factory.newSAXParser();
            // no limits; those on the expansion of entities stay
            parser.setProperty("jdk.xml.maxElementDepth", "0");
            parser.setProperty("jdk.xml.elementAttributeLimit", "0");
            if (schema.isPresent()) {
                // the schema is given: the hints in the text load nothing more, neither schemas nor document types
                parser.setProperty(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
                parser.setProperty(XMLConstants.ACCESS_EXTERNAL_DTD, "");
            }
            final var reader = parser.getXMLReader();
            reader.setEntityResolver((_, _) -> new InputSource(new StringReader("")));
            reader.setContentHandler(tracker);
            reader.setProperty("http://xml.org/sax/properties/lexical-handler", tracker);
            reader.setErrorHandler(tracker);
            final var source = new InputSource(new StringReader(text));
            source.setSystemId(TEXT);
            reader.parse(source);
            return Optional.empty();
        } catch (final SAXParseException problem) {
            return Optional.of(new Error(tracker.offset(text, problem), message(problem)));
        } catch (final SAXException | ParserConfigurationException | IOException problem) {
            return Optional.of(new Error(0, message(problem)));
        }
    }

    /// Returns the message of the parser in the form of the other messages, without the full stop at its end.
    ///
    /// @param problem what the parser reports
    /// @return its message
    static String message(final Exception problem) {
        final var message = String.valueOf(problem.getMessage()).strip();
        return message.endsWith(".") ? message.substring(0, message.length() - 1) : message;
    }

    // the parser counts lines and columns from 1 and stops after the character it could not take
    private static int offset(final String text, final int line, final int column) {
        var start = 0;
        for (var current = 1; current < line; current++) {
            final var next = text.indexOf('\n', start);
            if (next < 0) {
                return text.length();
            }
            start = next + 1;
        }
        final var end = text.indexOf('\n', start);
        final var length = (end < 0 ? text.length() : end) - start;
        return start + Math.clamp(column - 2L, 0, Math.max(length - 1, 0));
    }

    /// Follows the parser through the text, so that an error in the replacement text of an entity, whose line and
    /// column the parser counts in that replacement text, is placed at the reference in the text.
    private static final class Tracker extends DefaultHandler2 {

        private final String text;
        // where the errors of validity go; there are none without a schema
        private final Optional<List<Error>> invalid;
        private Locator locator;
        private int line = 1;
        private int column = 1;
        private final List<String> entered = new ArrayList<>();
        private int depth;

        Tracker(final String text, final Optional<List<Error>> invalid) {
            this.text = text;
            this.invalid = invalid;
        }

        @Override
        public void setDocumentLocator(final Locator locator) {
            this.locator = locator;
        }

        @Override
        public void error(final SAXParseException exception) {
            // errors of validity, which only a schema brings
            this.invalid.filter(errors -> errors.size() < MAX_INVALID).ifPresent(errors ->
                    errors.add(new Error(offset(this.text, exception), message(exception))));
        }

        @Override
        public void startElement(final String uri, final String localName, final String qName,
                final Attributes attributes) {
            seen();
        }

        @Override
        public void endElement(final String uri, final String localName, final String qName) {
            seen();
        }

        @Override
        public void characters(final char[] ch, final int start, final int length) {
            seen();
        }

        @Override
        public void ignorableWhitespace(final char[] ch, final int start, final int length) {
            seen();
        }

        @Override
        public void processingInstruction(final String target, final String data) {
            seen();
        }

        @Override
        public void comment(final char[] ch, final int start, final int length) {
            seen();
        }

        @Override
        public void startCDATA() {
            seen();
        }

        @Override
        public void endCDATA() {
            seen();
        }

        @Override
        public void startDTD(final String name, final String publicId, final String systemId) {
            seen();
        }

        @Override
        public void endDTD() {
            seen();
        }

        @Override
        public void startEntity(final String name) {
            if (name.startsWith("[")) {
                // the external subset, which is never loaded
                return;
            }
            if (this.depth == 0) {
                this.entered.add(name);
            }
            this.depth++;
        }

        @Override
        public void endEntity(final String name) {
            if (!name.startsWith("[") && this.depth > 0) {
                this.depth--;
            }
        }

        // the parser is at a place in the text itself, not in the replacement text of an entity
        private void seen() {
            if (this.locator != null && TEXT.equals(this.locator.getSystemId())) {
                this.line = this.locator.getLineNumber();
                this.column = this.locator.getColumnNumber();
                this.entered.clear();
            }
        }

        // where an error goes in the text: where the parser stopped, or at the reference to the entity it stopped in
        int offset(final String text, final SAXParseException problem) {
            if (TEXT.equals(problem.getSystemId())) {
                return Wellformedness.offset(text, problem.getLineNumber(), problem.getColumnNumber());
            }
            // the references the parser entered since the last place it reported in the text follow that place
            var from = Wellformedness.offset(text, this.line, this.column);
            var found = from;
            for (final var name : this.entered) {
                found = text.indexOf(name.startsWith("%") ? name + ";" : "&" + name + ";", from);
                if (found < 0) {
                    return from;
                }
                from = found + 1;
            }
            if (this.depth > 0) {
                return found;
            }
            // an entity in an attribute value, which the parser does not report: the next reference to an entity
            for (var i = text.indexOf('&', from); i >= 0; i = text.indexOf('&', i + 1)) {
                if (i + 1 < text.length() && text.charAt(i + 1) != '#' && Names.referenceLength(text, i) > 0
                        && !predefined(text, i)) {
                    return i;
                }
            }
            return from;
        }

        private static boolean predefined(final String text, final int index) {
            for (final var name : new String[] {"&amp;", "&lt;", "&gt;", "&quot;", "&apos;"}) {
                if (text.startsWith(name, index)) {
                    return true;
                }
            }
            return false;
        }
    }
}
