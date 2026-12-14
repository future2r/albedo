package name.ulbricht.albedo.lang.html;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.IntFunction;

/// What this module knows about the elements of HTML: which have no content, whose content is text only, which may
/// leave out their end tag and which elements end them, and which are laid out as blocks.
final class Elements {

    /// Elements without content and without an end tag, such as `<br>`.
    static final Set<String> VOID = Set.of("area", "base", "br", "col", "embed", "hr", "img", "input", "link", "meta",
            "param", "source", "track", "wbr");

    /// Elements whose content is text up to their end tag, without references, such as a script.
    static final Set<String> RAW_TEXT = Set.of("script", "style");

    /// Elements whose content is text up to their end tag, with references, such as a title.
    static final Set<String> ESCAPABLE_RAW_TEXT = Set.of("textarea", "title");

    /// Elements of other vocabularies, in which `/>` ends an element, as in XML.
    static final Set<String> FOREIGN = Set.of("svg", "math");

    /// Elements that may leave out their end tag; they end with the element around them or with an element that
    /// cannot stand in them.
    static final Set<String> OPTIONAL_END = Set.of("html", "head", "body", "p", "li", "dt", "dd", "option",
            "optgroup", "tr", "td", "th", "thead", "tbody", "tfoot", "colgroup", "caption", "rb", "rt", "rtc", "rp");

    /// Elements that are laid out as blocks: the formatter puts them on lines of their own.
    static final Set<String> BLOCK = Set.of("html", "head", "body", "address", "article", "aside", "blockquote",
            "details", "dialog", "dd", "div", "dl", "dt", "fieldset", "figcaption", "figure", "footer", "form", "h1",
            "h2", "h3", "h4", "h5", "h6", "header", "hgroup", "hr", "legend", "li", "main", "menu", "nav", "ol", "p",
            "pre", "search", "section", "summary", "table", "caption", "colgroup", "col", "thead", "tbody", "tfoot",
            "tr", "td", "th", "ul", "title", "meta", "link", "base", "script", "style", "noscript", "template");

    /// Elements whose content the formatter keeps as it is, since its white space counts or is code.
    static final Set<String> PRESERVED = Set.of("pre", "textarea", "script", "style");

    // the elements that a start tag closes, and the elements beyond which it does not look
    private static final Map<String, Closing> CLOSING;

    // where a start tag that closes a paragraph stops looking for it
    private static final Set<String> SCOPE = Set.of("html", "body", "table", "td", "th", "caption", "template",
            "button", "object", "applet", "marquee", "svg", "math");

    static {
        final var paragraph = new Closing(Set.of("p"), SCOPE);
        final var closing = new HashMap<String, Closing>();
        for (final var name : List.of("address", "article", "aside", "blockquote", "details", "dialog", "div", "dl",
                "fieldset", "figcaption", "figure", "footer", "form", "h1", "h2", "h3", "h4", "h5", "h6", "header",
                "hgroup", "hr", "main", "menu", "nav", "ol", "p", "pre", "search", "section", "summary", "table",
                "ul")) {
            closing.put(name, paragraph);
        }
        closing.put("li", new Closing(Set.of("li"), Set.of("ul", "ol", "menu")));
        final var definition = new Closing(Set.of("dt", "dd"), Set.of("dl"));
        closing.put("dt", definition);
        closing.put("dd", definition);
        closing.put("tr", new Closing(Set.of("tr", "caption", "colgroup"), Set.of("table", "thead", "tbody",
                "tfoot")));
        final var cell = new Closing(Set.of("td", "th"), Set.of("tr", "table"));
        closing.put("td", cell);
        closing.put("th", cell);
        final var group = new Closing(Set.of("thead", "tbody", "tfoot", "caption", "colgroup"), Set.of("table"));
        closing.put("thead", group);
        closing.put("tbody", group);
        closing.put("tfoot", group);
        closing.put("option", new Closing(Set.of("option"), Set.of("select", "datalist", "optgroup")));
        closing.put("optgroup", new Closing(Set.of("option", "optgroup"), Set.of("select")));
        final var ruby = new Closing(Set.of("rb", "rt", "rp"), Set.of("ruby", "rtc"));
        closing.put("rb", ruby);
        closing.put("rt", ruby);
        closing.put("rp", ruby);
        closing.put("rtc", new Closing(Set.of("rb", "rt", "rtc", "rp"), Set.of("ruby")));
        closing.put("body", new Closing(Set.of("head"), Set.of("html")));
        CLOSING = Map.copyOf(closing);
    }

    private Elements() {
    }

    /// The elements a start tag closes, and those it does not look beyond.
    ///
    /// @param closes the elements it closes
    /// @param scope the elements beyond which it does not look
    private record Closing(Set<String> closes, Set<String> scope) {
    }

    /// Returns the key of a name: HTML does not tell upper and lower case apart.
    ///
    /// @param name the name as written
    /// @return the name in lower case
    static String key(final String name) {
        return name.toLowerCase(Locale.ROOT);
    }

    /// Finds the element that a start tag ends without an end tag of its own, such as the open `li` that the next
    /// `li` ends. It looks from the innermost element outwards and only past elements that may leave out their end
    /// tag, so it never ends an element that needs one.
    ///
    /// @param count how many elements are open
    /// @param open the name of the open element at an index, the innermost at `count - 1`
    /// @param name the name of the new element, in lower case
    /// @return the index of the element it ends together with everything in it; -1 if it ends none
    static int closedBy(final int count, final IntFunction<String> open, final String name) {
        final var closing = CLOSING.get(name);
        if (closing == null) {
            return -1;
        }
        for (var i = count - 1; i >= 0; i--) {
            final var element = open.apply(i);
            if (closing.closes().contains(element)) {
                return i;
            }
            if (closing.scope().contains(element) || !OPTIONAL_END.contains(element)) {
                return -1;
            }
        }
        return -1;
    }
}
