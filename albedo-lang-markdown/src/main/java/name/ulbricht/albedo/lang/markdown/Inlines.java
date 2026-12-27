package name.ulbricht.albedo.lang.markdown;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

import name.ulbricht.albedo.spi.Token;
import name.ulbricht.albedo.spi.TokenType;

/// Finds the inline parts of a piece of one line: code spans, escapes, entities, autolinks and bare links, HTML
/// tags and comments, links and images, emphasis, strong emphasis and strikethrough. The rules are those of
/// CommonMark and GitHub, limited to one line: what runs over a line break stays plain.
final class Inlines {

    private static final Pattern ENTITY = Pattern.compile(
            "&(?:#[0-9]{1,7}|#[xX][0-9a-fA-F]{1,6}|[A-Za-z][A-Za-z0-9]{1,31});");

    private static final Pattern AUTOLINK = Pattern.compile(
            "<(?:[A-Za-z][A-Za-z0-9+.-]{1,31}:[^\\s<>]*|[A-Za-z0-9.!#$%&'*+/=?^_`{|}~-]+@[A-Za-z0-9](?:[A-Za-z0-9.-]*"
                    + "[A-Za-z0-9])?)>");

    private static final Pattern HTML = Pattern.compile(
            "<!--.*?-->|</?[A-Za-z][A-Za-z0-9-]*(?:\\s+[A-Za-z_:][\\w.:-]*+(?:\\s*=\\s*(?:\"[^\"]*\"|'[^']*'"
                    + "|[^\\s\"'=<>`]+))?+)*+\\s*/?>");

    private static final Pattern BARE = Pattern.compile("(?:https?://|www\\.)[^\\s<]*[^\\s<?!.,:*_~)'\"]");

    /// The characters of the named entities that are common in titles.
    private static final Map<String, String> ENTITIES = Map.ofEntries(Map.entry("amp", "&"), Map.entry("lt", "<"),
            Map.entry("gt", ">"), Map.entry("quot", "\""), Map.entry("apos", "'"), Map.entry("nbsp", "\u00A0"),
            Map.entry("copy", "\u00A9"), Map.entry("reg", "\u00AE"), Map.entry("trade", "\u2122"),
            Map.entry("hellip", "\u2026"), Map.entry("ndash", "\u2013"), Map.entry("mdash", "\u2014"),
            Map.entry("auml", "\u00E4"), Map.entry("ouml", "\u00F6"), Map.entry("uuml", "\u00FC"),
            Map.entry("Auml", "\u00C4"), Map.entry("Ouml", "\u00D6"), Map.entry("Uuml", "\u00DC"),
            Map.entry("szlig", "\u00DF"));

    private static final String PUNCTUATION = "!\"#$%&'()*+,-./:;<=>?@[\\]^_`{|}~";

    private Inlines() {
    }

    /// Finds the inline parts of a piece of a line.
    ///
    /// @param line the whole line
    /// @param from the index of the first character of the piece
    /// @param to the index after the piece
    /// @param base the type of the text that is nothing else, such as [TokenType#HEADING]; `null` to leave it plain
    /// @return the tokens and the links of the piece
    static Result scan(final String line, final int from, final int to, final TokenType base) {
        final var scan = new Scan(line, from, to);
        scan.run();
        return new Result(scan.tokens(base), List.copyOf(scan.links));
    }

    /// Returns the text of a piece of Markdown as it is shown: links become their text, escapes and entities their
    /// characters, and the markup of code, emphasis and HTML goes.
    ///
    /// @param text the text as written, on one line
    /// @return the shown text, without white space at its start and end
    static String plain(final String text) {
        final var scan = new Scan(text, 0, text.length());
        scan.run();
        return scan.plain().strip();
    }

    /// Tells whether a character is ASCII punctuation, which a backslash escapes.
    ///
    /// @param character the character
    /// @return `true` if it is
    static boolean punctuation(final char character) {
        return PUNCTUATION.indexOf(character) >= 0;
    }

    /// Returns the character of an entity such as `&amp;` or `&#65;`; a name that is not one of the common ones stays
    /// as it is.
    private static String entity(final String entity) {
        if (entity.charAt(1) != '#') {
            return ENTITIES.getOrDefault(entity.substring(1, entity.length() - 1), entity);
        }
        final var hexadecimal = Character.toLowerCase(entity.charAt(2)) == 'x';
        final var codePoint = Integer.parseInt(entity, hexadecimal ? 3 : 2, entity.length() - 1,
                hexadecimal ? 16 : 10);
        final var valid = codePoint != 0 && Character.isValidCodePoint(codePoint)
                && Character.getType(codePoint) != Character.SURROGATE;
        return valid ? Character.toString(codePoint) : "\uFFFD";
    }

    /// The tokens and the links of a piece of a line.
    ///
    /// @param tokens the tokens, ordered and without overlaps
    /// @param links the links and images, in their order
    record Result(List<Token> tokens, List<Link> links) {
    }

    /// A link or an image.
    ///
    /// @param textStart the index after the opening bracket
    /// @param textEnd the index of the closing bracket
    /// @param targetStart the index of the first character of the destination or the label it refers to
    /// @param targetEnd the index after it
    /// @param kind what its target is
    record Link(int textStart, int textEnd, int targetStart, int targetEnd, Kind kind) {

        /// What the target of a link is.
        enum Kind {

            /// A destination, such as a file or an address with its scheme.
            DESTINATION,

            /// The label of a link reference definition.
            REFERENCE,

            /// An address that stands in the text itself, which never leads to a file: `<https://example.org>`,
            /// `<name@example.org>` or `www.example.org`.
            ADDRESS
        }

        /// Returns the destination or the label.
        ///
        /// @param line the line
        /// @return the text between the target's start and end
        String target(final String line) {
            return line.substring(this.targetStart, this.targetEnd);
        }
    }

    /// The work on one piece: a type per character, and which characters belong to a part that nothing else may
    /// split, such as a code span.
    private static final class Scan {

        private final String line;

        private final int from;

        private final int to;

        private final TokenType[] types;

        private final boolean[] atomic;

        /// The characters of markup that are not shown.
        private final boolean[] hidden;

        private final boolean[] emphasis;

        private final boolean[] strong;

        private final TokenType[] bases;

        private final List<Link> links = new ArrayList<>();

        Scan(final String line, final int from, final int to) {
            this.line = line;
            this.from = from;
            this.to = to;
            this.types = new TokenType[line.length()];
            this.atomic = new boolean[line.length()];
            this.hidden = new boolean[line.length()];
            this.emphasis = new boolean[line.length()];
            this.strong = new boolean[line.length()];
            this.bases = new TokenType[line.length()];
        }

        /// Finds all parts; the order matters, since a part leaves alone what was marked before.
        void run() {
            atoms();
            links();
            bare();
            emphasis();
        }

        /// Marks escapes, entities, code spans, autolinks and HTML, which nothing else may split.
        private void atoms() {
            // a comment that starts after the last end of one is none
            final var commentEnd = this.line.lastIndexOf("-->", this.to - 3);
            var at = this.from;
            while (at < this.to) {
                at = atom(at, commentEnd);
            }
        }

        /// Marks the atom that starts at an index, if there is one; returns the index to go on at.
        private int atom(final int at, final int commentEnd) {
            return switch (this.line.charAt(at)) {
                case '\\' -> escape(at);
                case '`' -> codeSpan(at);
                case '&' -> matchAt(ENTITY, at) ? markMatch(ENTITY, at, TokenType.ESCAPE) : at + 1;
                case '<' -> angle(at, commentEnd);
                default -> at + 1;
            };
        }

        private int escape(final int at) {
            if (at + 1 < this.to && punctuation(this.line.charAt(at + 1))) {
                mark(at, at + 2, TokenType.ESCAPE);
                return at + 2;
            }
            return at + 1;
        }

        /// Marks an autolink, an HTML tag or a comment that starts at a `<`.
        private int angle(final int at, final int commentEnd) {
            if (matchAt(AUTOLINK, at)) {
                final var end = markMatch(AUTOLINK, at, TokenType.LINK);
                this.links.add(new Link(at + 1, at + 1, at + 1, end - 1, Link.Kind.ADDRESS));
                hide(at, at + 1);
                hide(end - 1, end);
                return end;
            }
            final var comment = this.line.startsWith("<!--", at);
            if ((!comment || at + 4 <= commentEnd) && matchAt(HTML, at)) {
                final var end = markMatch(HTML, at, comment ? TokenType.COMMENT : TokenType.KEYWORD);
                hide(at, end);
                return end;
            }
            return at + 1;
        }

        /// Marks a code span that starts at a run of backticks; returns the index after it or after the run.
        private int codeSpan(final int start) {
            var run = start;
            while (run < this.to && this.line.charAt(run) == '`') {
                run++;
            }
            final var length = run - start;
            var at = run;
            while (at < this.to) {
                if (this.line.charAt(at) != '`') {
                    at++;
                    continue;
                }
                var end = at;
                while (end < this.to && this.line.charAt(end) == '`') {
                    end++;
                }
                if (end - at == length) {
                    mark(start, end, TokenType.CODE);
                    final var code = this.line.substring(run, at);
                    final var padding = code.startsWith(" ") && code.endsWith(" ") && !code.isBlank() ? 1 : 0;
                    hide(start, run + padding);
                    hide(at - padding, end);
                    return end;
                }
                at = end;
            }
            return run;
        }

        /// Marks links and images: `[text](destination "title")`, `[text][label]` and `[label][]`. The text of a link
        /// or an image may hold images, but no links.
        private void links() {
            // the end of the text of the link or image around the current character
            var textEnd = this.from;
            for (var at = this.from; at < this.to; at++) {
                if (this.line.charAt(at) == '[' && !this.atomic[at]) {
                    textEnd = Math.max(textEnd, link(at, textEnd));
                }
            }
        }

        /// Marks the link or image whose text starts at a bracket.
        ///
        /// @param open the index of the bracket
        /// @param outerEnd the end of the text of the link or image around it, if it stands before that
        /// @return the index of the bracket that closes its text, or -1 if there is no link
        private int link(final int open, final int outerEnd) {
            final var image = open > this.from && this.line.charAt(open - 1) == '!' && !this.atomic[open - 1];
            final var nested = open < outerEnd;
            if (nested && !image) {
                return -1;
            }
            final var limit = nested ? outerEnd : this.to;
            final var close = closing(open, limit, '[', ']');
            final var target = close + 1;
            if (close < 0 || target >= limit) {
                return -1;
            }
            final var inline = this.line.charAt(target) == '(';
            final var end = switch (this.line.charAt(target)) {
                case '(' -> closing(target, limit, '(', ')');
                case '[' -> closing(target, limit, '[', ']');
                default -> -1;
            };
            if (end < 0 || !inline && this.line.substring(target + 1, end).indexOf('[') >= 0) {
                return -1;
            }
            final var start = image ? open - 1 : open;
            hide(start, open + 1);
            hide(close, end + 1);
            mark(start, open + 1, TokenType.PUNCTUATION);
            mark(close, target + 1, TokenType.PUNCTUATION);
            mark(end, end + 1, TokenType.PUNCTUATION);
            base(open + 1, close, TokenType.NAME);
            this.links.add(inline ? destination(open, close, end) : reference(open, close, end));
            return close;
        }

        /// Marks the label a link refers to; a link with an empty one refers to its own text.
        private Link reference(final int open, final int close, final int end) {
            final var label = close + 2;
            mark(label, end, TokenType.LINK);
            return label == end ? new Link(open + 1, close, open + 1, close, Link.Kind.REFERENCE)
                    : new Link(open + 1, close, label, end, Link.Kind.REFERENCE);
        }

        /// Marks the destination and the title of an inline link, up to its closing parenthesis.
        private Link destination(final int open, final int close, final int end) {
            final var start = skipSpaces(close + 2, end);
            final var angle = start < end && this.line.charAt(start) == '<';
            final var stop = destinationEnd(start, end, angle);
            mark(start, stop, TokenType.LINK);
            final var title = skipSpaces(stop, end);
            var titleEnd = end;
            while (titleEnd > title && this.line.charAt(titleEnd - 1) == ' ') {
                titleEnd--;
            }
            mark(title, titleEnd, TokenType.STRING);
            return angle ? new Link(open + 1, close, start + 1, Math.max(start + 1, stop - 1), Link.Kind.DESTINATION)
                    : new Link(open + 1, close, start, stop, Link.Kind.DESTINATION);
        }

        private int destinationEnd(final int start, final int end, final boolean angle) {
            if (angle) {
                final var closing = this.line.indexOf('>', start, end);
                return closing >= 0 ? closing + 1 : end;
            }
            final var space = this.line.indexOf(' ', start, end);
            return space >= 0 ? space : end;
        }

        private int skipSpaces(final int start, final int end) {
            var at = start;
            while (at < end && this.line.charAt(at) == ' ') {
                at++;
            }
            return at;
        }

        /// Returns the index of the bracket before a limit that closes the one at an index, or -1.
        private int closing(final int start, final int limit, final char open, final char close) {
            var depth = 0;
            for (var at = start; at < limit; at++) {
                if (this.atomic[at] && at != start) {
                    continue;
                }
                final var character = this.line.charAt(at);
                if (character == open) {
                    depth++;
                } else if (character == close && --depth == 0) {
                    return at;
                }
            }
            return -1;
        }

        /// Marks bare links of GitHub, such as `https://example.org`.
        private void bare() {
            final var matcher = BARE.matcher(this.line).region(this.from, this.to);
            while (matcher.find()) {
                final var start = matcher.start();
                final var free = start == this.from || !Character.isLetterOrDigit(this.line.charAt(start - 1));
                if (free && none(start, matcher.end())) {
                    mark(start, matcher.end(), TokenType.LINK);
                    this.links.add(new Link(start, start, start, matcher.end(), Link.Kind.ADDRESS));
                }
            }
        }

        /// Finds emphasis, strong emphasis and strikethrough with the delimiter runs of CommonMark.
        private void emphasis() {
            final var runs = runs();
            for (var index = 0; index < runs.size(); index++) {
                final var closer = runs.get(index);
                while (closer.close && closer.remaining > 0) {
                    final var opener = opener(runs, index, closer);
                    if (opener < 0) {
                        break;
                    }
                    pair(runs, opener, closer);
                }
            }
        }

        private List<Run> runs() {
            final var runs = new ArrayList<Run>();
            var at = this.from;
            while (at < this.to) {
                final var character = this.line.charAt(at);
                if ((character == '*' || character == '_' || character == '~') && !this.atomic[at]
                        && this.types[at] == null) {
                    var end = at;
                    while (end < this.to && this.line.charAt(end) == character && !this.atomic[end]) {
                        end++;
                    }
                    runs.add(run(character, at, end));
                    at = end;
                } else {
                    at++;
                }
            }
            return runs;
        }

        private Run run(final char character, final int start, final int end) {
            final var before = start == this.from ? ' ' : this.line.charAt(start - 1);
            final var after = end == this.to ? ' ' : this.line.charAt(end);
            final var left = !Character.isWhitespace(after)
                    && (!punctuation(after) || Character.isWhitespace(before) || punctuation(before));
            final var right = !Character.isWhitespace(before)
                    && (!punctuation(before) || Character.isWhitespace(after) || punctuation(after));
            final var open = character == '_' ? left && (!right || punctuation(before)) : left;
            final var close = character == '_' ? right && (!left || punctuation(after)) : right;
            return new Run(character, start, end - start, open, close);
        }

        /// Returns the index of the nearest run before a closing one that opens what it closes, or -1.
        private static int opener(final List<Run> runs, final int index, final Run closer) {
            for (var back = index - 1; back >= 0; back--) {
                if (opens(runs.get(back), closer)) {
                    return back;
                }
            }
            return -1;
        }

        private static boolean opens(final Run opener, final Run closer) {
            if (opener.character != closer.character || !opener.open || opener.remaining == 0) {
                return false;
            }
            if (closer.character == '~') {
                return opener.remaining == closer.remaining && closer.remaining <= 2;
            }
            // the "rule of three" of CommonMark, for runs that may both open and close emphasis
            final var both = opener.close || closer.open;
            return !both || (opener.length + closer.length) % 3 != 0
                    || opener.length % 3 == 0 && closer.length % 3 == 0;
        }

        private void pair(final List<Run> runs, final int index, final Run closer) {
            final var opener = runs.get(index);
            final var strikethrough = closer.character == '~';
            final var used = strikethrough ? closer.remaining
                    : Math.min(2, Math.min(opener.remaining, closer.remaining));
            final var contentStart = opener.start + opener.remaining;
            final var closerStart = closer.start + closer.length - closer.remaining;
            hide(contentStart - used, contentStart);
            hide(closerStart, closerStart + used);
            mark(contentStart - used, contentStart, TokenType.PUNCTUATION);
            mark(closerStart, closerStart + used, TokenType.PUNCTUATION);
            if (!strikethrough) {
                final var flags = used == 2 ? this.strong : this.emphasis;
                for (var at = contentStart; at < closerStart; at++) {
                    flags[at] = true;
                }
            }
            opener.remaining -= used;
            closer.remaining -= used;
            for (var between = index + 1; between < runs.size() && runs.get(between) != closer; between++) {
                runs.get(between).remaining = 0;
            }
        }

        /// Returns the shown text: what is not hidden, with the characters that escapes and entities stand for.
        String plain() {
            final var plain = new StringBuilder();
            var at = this.from;
            while (at < this.to) {
                if (this.hidden[at]) {
                    at++;
                } else if (this.types[at] == TokenType.ESCAPE && this.line.charAt(at) == '\\') {
                    plain.append(this.line.charAt(at + 1));
                    at += 2;
                } else if (this.types[at] == TokenType.ESCAPE) {
                    final var end = this.line.indexOf(';', at) + 1;
                    plain.append(entity(this.line.substring(at, end)));
                    at = end;
                } else {
                    plain.append(this.line.charAt(at));
                    at++;
                }
            }
            return plain.toString();
        }

        /// Returns the tokens: every character gets its marked type, emphasis or the type of its text.
        List<Token> tokens(final TokenType base) {
            if (this.from >= this.to) {
                return List.of();
            }
            final var tokens = new ArrayList<Token>();
            var start = this.from;
            var current = typeAt(this.from, base);
            for (var at = this.from + 1; at <= this.to; at++) {
                final var type = at < this.to ? typeAt(at, base) : null;
                if (at == this.to || type != current) {
                    if (current != null && at > start) {
                        tokens.add(new Token(start, at - start, current));
                    }
                    start = at;
                    current = type;
                }
            }
            return List.copyOf(tokens);
        }

        private TokenType typeAt(final int at, final TokenType base) {
            if (this.types[at] != null) {
                return this.types[at];
            }
            if (this.strong[at]) {
                return TokenType.STRONG;
            }
            if (this.emphasis[at]) {
                return TokenType.EMPHASIS;
            }
            return this.bases[at] != null ? this.bases[at] : base;
        }

        private boolean matchAt(final Pattern pattern, final int at) {
            return pattern.matcher(this.line).region(at, this.to).lookingAt();
        }

        private int markMatch(final Pattern pattern, final int at, final TokenType type) {
            final var matcher = pattern.matcher(this.line).region(at, this.to);
            matcher.lookingAt();
            mark(at, matcher.end(), type);
            return matcher.end();
        }

        private boolean none(final int start, final int end) {
            for (var at = start; at < end; at++) {
                if (this.types[at] != null || this.atomic[at]) {
                    return false;
                }
            }
            return true;
        }

        private void mark(final int start, final int end, final TokenType type) {
            for (var at = start; at < end; at++) {
                this.types[at] = type;
                this.atomic[at] = true;
            }
        }

        private void hide(final int start, final int end) {
            for (var at = start; at < end; at++) {
                this.hidden[at] = true;
            }
        }

        private void base(final int start, final int end, final TokenType type) {
            for (var at = start; at < end; at++) {
                this.bases[at] = type;
            }
        }
    }

    /// A run of `*`, `_` or `~` that may open or close emphasis.
    private static final class Run {

        private final char character;

        private final int start;

        private final int length;

        private final boolean open;

        private final boolean close;

        private int remaining;

        Run(final char character, final int start, final int length, final boolean open, final boolean close) {
            this.character = character;
            this.start = start;
            this.length = length;
            this.open = open;
            this.close = close;
            this.remaining = length;
        }
    }
}
