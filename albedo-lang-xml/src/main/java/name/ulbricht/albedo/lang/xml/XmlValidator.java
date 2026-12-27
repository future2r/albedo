package name.ulbricht.albedo.lang.xml;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Set;

import name.ulbricht.albedo.spi.Diagnostic;
import name.ulbricht.albedo.spi.Severity;
import name.ulbricht.albedo.spi.ValidationContext;
import name.ulbricht.albedo.spi.Validator;

/// Reports the first error that makes a text not well-formed, as the XML parser of the JDK finds it. An empty text
/// is not yet wrong.
///
/// A well-formed text whose root element names its schemas with `xsi:noNamespaceSchemaLocation` or
/// `xsi:schemaLocation` is also checked against them, as long as they are files in the folder of the text; schemas
/// elsewhere, such as on the web, are left out without a word, and so is a schema in the folder that uses a name
/// unknown without one of them. A schema in the folder that is missing or wrong otherwise gives a warning at its
/// location. If one of the schemas is left out or missing, the others are only checked themselves and
/// the text is not checked against them, since what the absent one declares would look like an error.
final class XmlValidator implements Validator {

    private static final Set<Markup.Kind> TAGS = EnumSet.of(Markup.Kind.START, Markup.Kind.EMPTY, Markup.Kind.END);

    @Override
    public List<Diagnostic> validate(final String text) {
        return validate(text, ValidationContext.NONE);
    }

    @Override
    public List<Diagnostic> validate(final String text, final ValidationContext context) {
        if (Markup.isBlank(text)) {
            return List.of();
        }
        final var error = Wellformedness.check(text);
        if (error.isPresent()) {
            return List.of(new Diagnostic(error.get().offset(), error.get().offset() < text.length() ? 1 : 0,
                    Severity.ERROR, error.get().message(), Repairs.at(text, error.get().offset())));
        }
        if (context.fileName().isEmpty()) {
            // a text that was never saved has no folder
            return List.of();
        }
        final var found = SchemaHints.find(text);
        final var problems = new ArrayList<Diagnostic>();
        found.unpaired().ifPresent(hint -> problems.add(warning(hint, Texts.get("schema.pairs"))));
        final var files = new LinkedHashMap<String, String>();
        // where each schema is named, for its problems
        final var hints = new HashMap<String, SchemaHints.Hint>();
        var absent = false;
        for (final var hint : found.hints()) {
            final var name = SchemaHints.fileName(hint.location());
            if (name.isEmpty()) {
                absent = true;
                continue;
            }
            if (files.containsKey(name.get())) {
                continue;
            }
            final var schema = context.read(name.get());
            if (schema.isEmpty()) {
                absent = true;
                problems.add(warning(hint, Texts.format("schema.missing", name.get())));
                continue;
            }
            files.put(name.get(), schema.get());
            hints.put(name.get(), hint);
        }
        if (!files.isEmpty()) {
            final var compiled = Schemas.compile(files, context);
            final var first = hints.get(files.firstEntry().getKey());
            compiled.problem().ifPresent(problem ->
                    problems.add(warning(hints.getOrDefault(problem.file(), first), problem.message())));
            if (!absent && compiled.schema().isPresent()) {
                final var items = Markup.items(text);
                Wellformedness.validate(text, compiled.schema().get())
                        .forEach(invalid -> problems.add(invalid(text, items, invalid)));
            }
        }
        problems.sort(Comparator.comparingInt(Diagnostic::offset));
        return List.copyOf(problems);
    }

    private static Diagnostic warning(final SchemaHints.Hint hint, final String message) {
        return new Diagnostic(hint.offset(), hint.length(), Severity.WARNING, message);
    }

    // an error of validity marks the name of the tag it is found in, or the character where it is found
    private static Diagnostic invalid(final String text, final List<Markup.Item> items,
            final Wellformedness.Error error) {
        final var offset = error.offset();
        final var tag = items.stream().filter(item -> item.start() <= offset && offset < item.end()).findFirst()
                .filter(item -> TAGS.contains(item.kind()));
        if (tag.isPresent()) {
            final var start = tag.get().start() + (tag.get().kind() == Markup.Kind.END ? 2 : 1);
            var end = start;
            while (end < tag.get().end() && " \t\r\n/>".indexOf(text.charAt(end)) < 0) {
                end++;
            }
            return new Diagnostic(start, end - start, Severity.ERROR, error.message());
        }
        return new Diagnostic(offset, offset < text.length() ? 1 : 0, Severity.ERROR, error.message());
    }
}
