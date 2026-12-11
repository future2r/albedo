package name.ulbricht.albedo.lang.xml;

import java.io.IOException;
import java.io.StringReader;
import java.util.Optional;

import javax.xml.XMLConstants;
import javax.xml.parsers.ParserConfigurationException;
import javax.xml.parsers.SAXParserFactory;

import org.xml.sax.InputSource;
import org.xml.sax.SAXException;
import org.xml.sax.SAXParseException;
import org.xml.sax.helpers.DefaultHandler;

/// Checks with the XML parser of the JDK whether a text is well-formed. Nothing is loaded from outside: neither an
/// external document type nor external entities, and the limits of secure processing apply.
final class Wellformedness {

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
        try {
            final var factory = SAXParserFactory.newInstance();
            factory.setNamespaceAware(true);
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            factory.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false);
            factory.setFeature("http://xml.org/sax/features/external-general-entities", false);
            factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
            final var reader = factory.newSAXParser().getXMLReader();
            reader.setEntityResolver((_, _) -> new InputSource(new StringReader("")));
            reader.setErrorHandler(new DefaultHandler() {
                @Override
                public void error(final SAXParseException exception) {
                    // errors of validity: this is no validating parser
                }
            });
            reader.parse(new InputSource(new StringReader(text)));
            return Optional.empty();
        } catch (final SAXParseException problem) {
            return Optional.of(new Error(offset(text, problem.getLineNumber(), problem.getColumnNumber()),
                    String.valueOf(problem.getMessage())));
        } catch (final SAXException | ParserConfigurationException | IOException problem) {
            return Optional.of(new Error(0, String.valueOf(problem.getMessage())));
        }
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
}
