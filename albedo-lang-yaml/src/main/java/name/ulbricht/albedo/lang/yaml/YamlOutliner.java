package name.ulbricht.albedo.lang.yaml;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

import name.ulbricht.albedo.spi.Outline;
import name.ulbricht.albedo.spi.Outliner;
import name.ulbricht.albedo.spi.Symbol;
import name.ulbricht.albedo.spi.SymbolKind;

/// Finds the keys and items of a YAML text.
///
/// A key with a mapping is an object, a key with a sequence an array, and any other key a property with a preview of
/// its value as the detail: the value of a scalar on one line, `*name` for an alias, and an anchor as `&name`. An item
/// of a sequence is named by its index in brackets, such as `[2]`. A text with several documents shows each document
/// as a part with its keys or items; one document shows them at the top. The outline is not complete if the parser had
/// to skip parts of the text or it has more than [Outline#MAX_SYMBOLS] parts.
final class YamlOutliner implements Outliner {

    private static final int PREVIEW = 40;
    private static final Pattern INDEX = Pattern.compile("\\[\\d+\\]");

    @Override
    public Outline outline(final String text) {
        final var result = Parser.parse(text);
        final var search = new Search(text);
        final var documents = result.documents();
        final var roots = new ArrayList<Symbol>();
        if (documents.size() == 1) {
            roots.addAll(search.children(documents.getFirst().root()));
        } else {
            for (var index = 0; index < documents.size(); index++) {
                final var document = documents.get(index);
                final var children = search.children(document.root());
                roots.add(new Symbol(Texts.format("outline.document", String.valueOf(index + 1)), "",
                        SymbolKind.OTHER, document.start(), Math.max(document.end(), end(children)),
                        document.start(), children));
            }
        }
        return new Outline(roots, result.complete() && search.left >= 0);
    }

    /// Writes the path of a part as [YamlPath] does, such as `.jobs.build.steps[2]`; a document is left out. A part
    /// of an array is an index; at the top, where no part is above, a name such as `[2]` is taken for one.
    @Override
    public String path(final List<Symbol> chain) {
        final var symbols = chain.stream().filter(symbol -> symbol.kind() != SymbolKind.OTHER).toList();
        final var steps = new ArrayList<YamlPath.Step>();
        for (var at = 0; at < symbols.size(); at++) {
            final var name = symbols.get(at).name();
            final var index = at > 0 ? symbols.get(at - 1).kind() == SymbolKind.ARRAY
                    : INDEX.matcher(name).matches();
            steps.add(index ? new YamlPath.Step(name.substring(1, name.length() - 1), true)
                    : new YamlPath.Step(name, false));
        }
        return YamlPath.write(steps);
    }

    private static int end(final List<Symbol> symbols) {
        return symbols.isEmpty() ? 0 : symbols.getLast().end();
    }

    /// One search through a text, which counts the parts.
    private static final class Search {

        private final String text;
        private int left = Outline.MAX_SYMBOLS;

        Search(final String text) {
            this.text = text;
        }

        List<Symbol> children(final Node node) {
            final var children = new ArrayList<Symbol>();
            switch (node) {
                case Node.Mapping mapping -> {
                    for (final var entry : mapping.entries()) {
                        if (--this.left < 0) {
                            break;
                        }
                        final var value = entry.value();
                        final var nested = children(value);
                        children.add(new Symbol(YamlPath.name(this.text, entry.key()), detail(value), kind(value),
                                entry.start(), Math.max(entry.end(), end(nested)), entry.start(), nested));
                    }
                }
                case Node.Sequence sequence -> {
                    final var items = sequence.items();
                    for (var index = 0; index < items.size(); index++) {
                        if (--this.left < 0) {
                            break;
                        }
                        final var item = items.get(index);
                        final var value = item.value();
                        final var nested = children(value);
                        children.add(new Symbol("[" + index + "]", detail(value), kind(value), item.start(),
                                Math.max(item.end(), end(nested)), value != null ? value.start() : item.start(),
                                nested));
                    }
                }
                case null, default -> {
                    // a scalar or an alias has no parts
                }
            }
            return children;
        }

        private static SymbolKind kind(final Node value) {
            return switch (value) {
                case Node.Mapping _ -> SymbolKind.OBJECT;
                case Node.Sequence _ -> SymbolKind.ARRAY;
                case null, default -> SymbolKind.PROPERTY;
            };
        }

        private static String detail(final Node value) {
            final var detail = switch (value) {
                case Node.Scalar scalar -> anchored(scalar.anchor(),
                        scalar.value().replaceAll("[\\s\\p{Cntrl}]+", " ").strip());
                case Node.Alias alias -> "*" + alias.name();
                case Node.Mapping mapping -> anchored(mapping.anchor(), "");
                case Node.Sequence sequence -> anchored(sequence.anchor(), "");
                case null -> "";
            };
            return detail.length() <= PREVIEW ? detail : detail.substring(0, PREVIEW - 1) + "…";
        }

        private static String anchored(final String anchor, final String value) {
            if (anchor.isEmpty()) {
                return value;
            }
            return value.isEmpty() ? "&" + anchor : "&" + anchor + " " + value;
        }
    }
}
