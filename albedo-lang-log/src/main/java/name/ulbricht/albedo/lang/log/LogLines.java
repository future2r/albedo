package name.ulbricht.albedo.lang.log;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

import name.ulbricht.albedo.spi.Token;
import name.ulbricht.albedo.spi.TokenType;

/// Reads single lines of a log. A line that starts an entry is a header: it starts with a time stamp, or with a
/// level such as `[INFO]` or `SEVERE:`. Its prefix follows: the level, threads in brackets, process numbers, the
/// logger and separators such as `-`, up to the message. Every other line continues the entry above it, such as the
/// lines of a stack trace.
///
/// The prefix is found by rules, not by the pattern of one library: it covers the default layouts of Logback, Log4j,
/// Spring Boot, `java.util.logging`, syslog and nginx, and of Python's `logging` the default `LEVEL:logger:message` and
/// the usual layout with a time stamp, `time - logger - level - message`. Where the rules are unsure, only the time
/// stamp and the level count as prefix, so that no word of a message is taken for a name.
final class LogLines {

    /// How many words after the time stamp may belong to the prefix.
    static final int MAX_WORDS = 10;

    private static final Pattern TIMESTAMP = Pattern.compile(
            // ISO 8601, Log4j and nginx: 2026-12-14T10:15:30.123+01:00, 2026-12-14 10:15:30,123, 2026/12/14 10:15:30
            "\\d{4}[-/]\\d{2}[-/]\\d{2}[T ]\\d{2}:\\d{2}(?::\\d{2}(?:[.,]\\d{1,9})?)?(?:Z|[+-]\\d{2}:?\\d{2})?"
                    // the time alone, as Logback writes it by default: 10:15:30.123
                    + "|\\d{2}:\\d{2}:\\d{2}(?:[.,]\\d{1,9})?"
                    // java.util.logging: Dec 14, 2026 10:15:30 AM; the marker only if a space follows, not "com."
                    + "|(?<jul>\\p{L}{3,4}\\.? \\d{1,2}, \\d{4} \\d{1,2}:\\d{2}:\\d{2}(?: \\p{L}{2,4}\\.?(?=\\s|$))?)"
                    // syslog: Dec 14 10:15:30
                    + "|\\p{L}{3}\\.? [ \\d]\\d \\d{2}:\\d{2}:\\d{2}");

    private static final Pattern NUMBER = Pattern.compile("\\d+");

    private static final Pattern NAME = Pattern.compile("([\\p{L}_$][\\w$.\\-/@]*)(?:\\[([^\\]]*)\\])?");

    // the default layout of Python: WARNING:root:message; but no address, such as INFO:http://example.com
    private static final Pattern PYTHON = Pattern.compile(
            "(DEBUG|INFO|WARNING|ERROR|CRITICAL):([\\p{L}_$][\\w$.\\-/@]*):(?!//)");

    private static final Set<String> SEPARATORS = Set.of("-", "--", "---", "|", ":", "::", ">", "\u2014");

    private static final Pattern FRAME = Pattern.compile("\\s+(at \\S.*)");

    private static final Pattern OMITTED = Pattern.compile("\\s*(\\.\\.\\. \\d+ (?:more|common frames omitted))\\s*");

    private static final Pattern CAUSE = Pattern.compile("\\s*(Caused by|Suppressed)(:)\\s*([\\w$.]+)?.*");

    private static final Pattern THROWABLE = Pattern.compile(
            // possessive, so that a long line does not overflow the stack
            "((?:[\\w$]++\\.)*+[\\w$]*(?:Exception|Error|Throwable))(?::.*)?");

    private LogLines() {
    }

    /// Reads a line as the header of an entry.
    ///
    /// @param line the line, without its line separator
    /// @return the header; empty if the line continues an entry
    static Optional<Header> header(final String line) {
        if (line.isEmpty() || Character.isWhitespace(line.charAt(0))) {
            return Optional.empty();
        }
        final var scan = new Scan(line);
        if (scan.python()) {
            return Optional.of(scan.header());
        }
        if (!scan.timestamp() && !scan.startsWithLevel()) {
            return Optional.empty();
        }
        scan.prefix();
        return Optional.of(scan.header());
    }

    /// Splits a line into tokens: the prefix of a header and the quoted texts of its message, or the parts of a stack
    /// trace.
    ///
    /// @param line the line, without its line separator
    /// @return the tokens, ordered by their start
    static List<Token> tokens(final String line) {
        final var header = header(line);
        if (header.isPresent()) {
            final var tokens = new ArrayList<>(header.get().tokens());
            quotes(line, header.get().messageStart(), tokens);
            return tokens;
        }
        return continuation(line);
    }

    private static void quotes(final String line, final int from, final List<Token> tokens) {
        var open = line.indexOf('"', from);
        while (open >= 0) {
            final var close = line.indexOf('"', open + 1);
            if (close < 0) {
                return;
            }
            tokens.add(new Token(open, close + 1 - open, TokenType.STRING));
            open = line.indexOf('"', close + 1);
        }
    }

    private static List<Token> continuation(final String line) {
        final var frame = FRAME.matcher(line);
        if (frame.matches()) {
            return List.of(new Token(frame.start(1), frame.end(1) - frame.start(1), TokenType.COMMENT));
        }
        final var omitted = OMITTED.matcher(line);
        if (omitted.matches()) {
            return List.of(new Token(omitted.start(1), omitted.end(1) - omitted.start(1), TokenType.COMMENT));
        }
        final var cause = CAUSE.matcher(line);
        if (cause.matches()) {
            final var tokens = new ArrayList<Token>();
            tokens.add(new Token(cause.start(1), cause.end(1) - cause.start(1), TokenType.KEYWORD));
            tokens.add(new Token(cause.start(2), 1, TokenType.PUNCTUATION));
            if (cause.group(3) != null) {
                tokens.add(new Token(cause.start(3), cause.end(3) - cause.start(3), TokenType.ERROR));
            }
            return tokens;
        }
        final var throwable = THROWABLE.matcher(line);
        if (throwable.matches()) {
            return List.of(new Token(0, throwable.end(1), TokenType.ERROR));
        }
        return List.of();
    }

    /// The start of an entry.
    ///
    /// @param tokens the tokens of the time stamp and the prefix
    /// @param timestamp the time stamp as written; empty if the line has none
    /// @param level the level; empty if the line names none
    /// @param messageStart the index of the first character of the message, or the length of the line
    /// @param jul whether the time stamp is the one of `java.util.logging`, whose level follows in the next line
    record Header(List<Token> tokens, String timestamp, Optional<Level> level, int messageStart, boolean jul) {

        /// Copies the tokens.
        ///
        /// @param tokens the tokens
        /// @param timestamp the time stamp
        /// @param level the level
        /// @param messageStart the start of the message
        /// @param jul whether the time stamp is the one of `java.util.logging`
        Header {
            tokens = List.copyOf(tokens);
        }
    }

    /// Walks over the prefix of one header.
    private static final class Scan {

        private final String line;

        private final List<Token> tokens = new ArrayList<>();

        private int pos;

        private String timestamp = "";

        private boolean jul;

        private Optional<Level> level = Optional.empty();

        private int levelTokens;

        private int levelEnd;

        private boolean nameSeen;

        Scan(final String line) {
            this.line = line;
        }

        // reads the whole prefix of the default layout of Python, if the line has it
        boolean python() {
            final var matcher = PYTHON.matcher(this.line);
            if (!matcher.lookingAt()) {
                return false;
            }
            level(0, matcher.end(1), Level.of(matcher.group(1)).orElseThrow());
            add(matcher.end(1), matcher.start(2), TokenType.PUNCTUATION);
            add(matcher.start(2), matcher.end(2), TokenType.NAME);
            add(matcher.end(2), matcher.end(), TokenType.PUNCTUATION);
            this.pos = matcher.end();
            return true;
        }

        boolean timestamp() {
            final var bracket = this.line.charAt(0) == '[';
            final var matcher = TIMESTAMP.matcher(this.line);
            matcher.region(bracket ? 1 : 0, this.line.length());
            if (!matcher.lookingAt()) {
                return false;
            }
            var end = matcher.end();
            if (bracket) {
                if (end == this.line.length() || this.line.charAt(end) != ']') {
                    return false;
                }
                end++;
            }
            if (end < this.line.length() && !Character.isWhitespace(this.line.charAt(end))) {
                return false;
            }
            if (bracket) {
                add(0, 1, TokenType.PUNCTUATION);
            }
            add(matcher.start(), matcher.end(), TokenType.NUMBER);
            if (bracket) {
                add(end - 1, end, TokenType.PUNCTUATION);
            }
            this.timestamp = this.line.substring(matcher.start(), matcher.end());
            this.jul = matcher.group("jul") != null;
            this.pos = end;
            this.levelTokens = this.tokens.size();
            this.levelEnd = end;
            return true;
        }

        boolean startsWithLevel() {
            if (this.line.charAt(0) == '[') {
                // "[WARNING] text", but neither a section "[config]" nor a link "[Info](…)"
                final var close = this.line.indexOf(']');
                return close > 1 && Level.of(this.line.substring(1, close).strip()).isPresent()
                        && close + 1 < this.line.length() && Character.isWhitespace(this.line.charAt(close + 1))
                        && !this.line.substring(close + 1).isBlank();
            }
            return Level.of(withoutColon(this.line.substring(0, wordEnd(0)))).isPresent();
        }

        void prefix() {
            var words = 0;
            var ended = false;
            var limited = true;
            while (words < MAX_WORDS) {
                this.pos = skipSpaces(this.pos);
                if (this.pos == this.line.length()) {
                    ended = this.level.isPresent() || this.jul;
                    limited = false;
                    break;
                }
                words++;
                final var step = step();
                if (step == Step.END) {
                    ended = true;
                    limited = false;
                    break;
                }
                if (step == Step.MESSAGE) {
                    ended = this.level.isPresent();
                    limited = false;
                    break;
                }
            }
            if (limited || !ended) {
                // unsure where the message starts: only the time stamp and the level count
                this.tokens.subList(this.levelTokens, this.tokens.size()).clear();
                this.pos = skipSpaces(this.levelEnd);
            }
        }

        private Step step() {
            final var start = this.pos;
            if (this.line.charAt(start) == '[') {
                final var close = this.line.indexOf(']', start + 1);
                if (close < 0) {
                    return Step.MESSAGE;
                }
                bracket(start, close);
                this.pos = close + 1;
                return colon() ? Step.END : Step.NEXT;
            }
            final var end = wordEnd(start);
            final var word = this.line.substring(start, end);
            if (SEPARATORS.contains(word)) {
                add(start, end, TokenType.PUNCTUATION);
                this.pos = end;
                return this.level.isPresent() && this.nameSeen ? Step.END : Step.NEXT;
            }
            final var bare = withoutColon(word);
            final var colon = bare.length() < word.length();
            final var wordLevel = Level.of(bare);
            if (wordLevel.isPresent() && this.level.isEmpty()) {
                level(start, start + bare.length(), wordLevel.get());
            } else if (NUMBER.matcher(bare).matches()) {
                add(start, start + bare.length(), TokenType.NUMBER);
            } else {
                final var name = NAME.matcher(bare);
                if (!name.matches() || !isName(bare, colon, end)) {
                    return Step.MESSAGE;
                }
                add(start, start + name.end(1), TokenType.NAME);
                if (name.group(2) != null) {
                    bracket(start + name.end(1), start + bare.length() - 1);
                }
                this.nameSeen = true;
            }
            this.pos = start + bare.length();
            return colon() ? Step.END : Step.NEXT;
        }

        private boolean isName(final String word, final boolean colon, final int end) {
            if (this.level.isEmpty() || colon || word.contains(".")) {
                return true;
            }
            final var next = skipSpaces(end);
            return SEPARATORS.contains(this.line.substring(next, wordEnd(next)));
        }

        private void bracket(final int open, final int close) {
            final var content = this.line.substring(open + 1, close);
            add(open, open + 1, TokenType.PUNCTUATION);
            // a level may be padded, as in "[INFO ]"
            final var word = content.strip();
            final var contentLevel = Level.ofAnyCase(word);
            final var isLevel = contentLevel.isPresent() && this.level.isEmpty();
            if (isLevel) {
                final var start = open + 1 + content.indexOf(word);
                level(start, start + word.length(), contentLevel.get());
            } else if (!content.isEmpty()) {
                add(open + 1, close,
                        NUMBER.matcher(content).matches() ? TokenType.NUMBER : TokenType.ATTRIBUTE);
            }
            add(close, close + 1, TokenType.PUNCTUATION);
            if (isLevel) {
                // the brackets belong to the level
                this.levelTokens = this.tokens.size();
                this.levelEnd = close + 1;
            }
        }

        private void level(final int start, final int end, final Level found) {
            add(start, end, found.type());
            this.level = Optional.of(found);
            this.levelTokens = this.tokens.size();
            this.levelEnd = end;
        }

        private boolean colon() {
            if (this.pos < this.line.length() && this.line.charAt(this.pos) == ':') {
                add(this.pos, this.pos + 1, TokenType.PUNCTUATION);
                this.pos++;
                if (this.level.isPresent() && this.levelTokens == this.tokens.size() - 1) {
                    // a colon right after the level, such as "SEVERE:", belongs to it
                    this.levelTokens = this.tokens.size();
                    this.levelEnd = this.pos;
                }
                return true;
            }
            return false;
        }

        Header header() {
            return new Header(this.tokens, this.timestamp, this.level, this.pos, this.jul);
        }

        private void add(final int start, final int end, final TokenType type) {
            if (end > start) {
                this.tokens.add(new Token(start, end - start, type));
            }
        }

        private int skipSpaces(final int from) {
            var index = from;
            while (index < this.line.length() && Character.isWhitespace(this.line.charAt(index))) {
                index++;
            }
            return index;
        }

        // the name of a level counts as one word even with a space in it
        private int wordEnd(final int from) {
            var index = this.line.startsWith(Level.TWO_WORDS, from) ? from + Level.TWO_WORDS.length() : from;
            while (index < this.line.length() && !Character.isWhitespace(this.line.charAt(index))) {
                index++;
            }
            return index;
        }

        private static String withoutColon(final String word) {
            return word.length() > 1 && word.endsWith(":") ? word.substring(0, word.length() - 1) : word;
        }
    }

    /// What one word of a prefix did.
    private enum Step {

        /// The word belongs to the prefix, and more may follow.
        NEXT,

        /// The word ends the prefix, such as `Logger:` or the separator after the logger.
        END,

        /// The word starts the message.
        MESSAGE
    }
}
