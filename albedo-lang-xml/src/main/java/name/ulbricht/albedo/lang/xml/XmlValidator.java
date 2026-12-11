package name.ulbricht.albedo.lang.xml;

import java.util.List;

import name.ulbricht.albedo.spi.Diagnostic;
import name.ulbricht.albedo.spi.Severity;
import name.ulbricht.albedo.spi.Validator;

/// Reports the first error that makes a text not well-formed, as the XML parser of the JDK finds it. An empty text
/// is not yet wrong.
final class XmlValidator implements Validator {

    @Override
    public List<Diagnostic> validate(final String text) {
        if (Markup.isBlank(text)) {
            return List.of();
        }
        return Wellformedness.check(text)
                .map(error -> List.of(new Diagnostic(error.offset(), error.offset() < text.length() ? 1 : 0,
                        Severity.ERROR, error.message())))
                .orElse(List.of());
    }
}
