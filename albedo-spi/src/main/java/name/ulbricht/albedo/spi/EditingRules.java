package name.ulbricht.albedo.spi;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Predicate;

/// How the editor helps to edit a text of a language: the comments the comment toggle writes, the brackets it
/// matches and closes, the indentation of a new line, the quotes it closes, what it completes and how Enter continues
/// a line.
///
/// @param lineComment the start of a comment that runs to the end of the line, such as `#`; empty if there is none
/// @param blockComment the comment that encloses text, such as `<!--` and `-->`; empty if there is none
/// @param brackets the pairs of brackets that the editor matches and closes and that indent the lines between them
/// @param indent how lines are indented
/// @param quotes the characters that enclose a string and that the editor closes, such as `"`, and where; none by
///     default
/// @param completions what the editor completes after the user typed a trigger
/// @param continuer what Enter asks first, to continue a line on the next one, such as the marker of a list item;
///     empty if a new line only keeps the indentation
public record EditingRules(Optional<String> lineComment, Optional<BlockComment> blockComment,
        List<BracketPair> brackets, IndentRule indent, Quotes quotes, List<Completion> completions,
        Optional<Continuer> continuer) {

    /// No comments, no brackets, a new line keeps the indentation of the line before, and Tab inserts a tab.
    public static final EditingRules NONE = new EditingRules(Optional.empty(), Optional.empty(), List.of(),
            IndentRule.keep("\t"));

    /// Checks the rules.
    ///
    /// @param lineComment the start of a line comment; not blank
    /// @param blockComment the block comment
    /// @param brackets the bracket pairs
    /// @param indent the indentation
    /// @param quotes the quotes; none of them a bracket
    /// @param completions the completions
    /// @param continuer the continuer
    public EditingRules {
        Objects.requireNonNull(lineComment);
        Objects.requireNonNull(continuer);
        Objects.requireNonNull(blockComment);
        Objects.requireNonNull(indent);
        Objects.requireNonNull(quotes);
        if (lineComment.filter(String::isBlank).isPresent()) {
            throw new IllegalArgumentException("A line comment needs a start");
        }
        brackets = List.copyOf(brackets);
        completions = List.copyOf(completions);
        for (final var quote : quotes.characters().toCharArray()) {
            if (brackets.stream().anyMatch(pair -> pair.open() == quote || pair.close() == quote)) {
                throw new IllegalArgumentException("A quote is a bracket: " + quote);
            }
        }
    }

    /// Creates rules without quotes and completions, as rules were before they had them.
    ///
    /// @param lineComment the start of a line comment; not blank
    /// @param blockComment the block comment
    /// @param brackets the bracket pairs
    /// @param indent the indentation
    public EditingRules(final Optional<String> lineComment, final Optional<BlockComment> blockComment,
            final List<BracketPair> brackets, final IndentRule indent) {
        this(lineComment, blockComment, brackets, indent, Quotes.NONE, List.of());
    }

    /// Creates rules without a continuer, as rules were before they had one.
    ///
    /// @param lineComment the start of a line comment; not blank
    /// @param blockComment the block comment
    /// @param brackets the bracket pairs
    /// @param indent the indentation
    /// @param quotes the quotes; none of them a bracket
    /// @param completions the completions
    public EditingRules(final Optional<String> lineComment, final Optional<BlockComment> blockComment,
            final List<BracketPair> brackets, final IndentRule indent, final Quotes quotes,
            final List<Completion> completions) {
        this(lineComment, blockComment, brackets, indent, quotes, completions, Optional.empty());
    }

    /// Returns the rules with a line comment.
    ///
    /// @param start the start of the comment, such as `#`
    /// @return the new rules
    public EditingRules withLineComment(final String start) {
        return new EditingRules(Optional.of(start), this.blockComment, this.brackets, this.indent, this.quotes,
                this.completions, this.continuer);
    }

    /// Returns the rules with a block comment.
    ///
    /// @param open what opens the comment, such as `<!--`
    /// @param close what closes it, such as `-->`
    /// @return the new rules
    public EditingRules withBlockComment(final String open, final String close) {
        return new EditingRules(this.lineComment, Optional.of(new BlockComment(open, close)), this.brackets,
                this.indent, this.quotes, this.completions,
                this.continuer);
    }

    /// Returns the rules with bracket pairs; the next line after a line that ends with an opening bracket is
    /// indented one level deeper.
    ///
    /// @param unit the text of one level of indentation, such as two spaces
    /// @param pairs the pairs, such as `{` and `}`
    /// @return the new rules
    public EditingRules withBrackets(final String unit, final BracketPair... pairs) {
        final var list = List.of(pairs);
        return new EditingRules(this.lineComment, this.blockComment, list, IndentRule.afterOpening(unit, list),
                this.quotes, this.completions, this.continuer);
    }

    /// Returns the rules with another indentation.
    ///
    /// @param rule the indentation
    /// @return the new rules
    public EditingRules withIndent(final IndentRule rule) {
        return new EditingRules(this.lineComment, this.blockComment, this.brackets, rule, this.quotes,
                this.completions, this.continuer);
    }

    /// Returns the rules with quotes that the editor closes wherever code goes on.
    ///
    /// @param characters the quotes, such as `"` or `"'`
    /// @return the new rules
    public EditingRules withQuotes(final String characters) {
        return withQuotes(characters, Quotes.ANYWHERE);
    }

    /// Returns the rules with quotes that the editor closes only where a test allows it, such as after the `=` of an
    /// attribute.
    ///
    /// @param characters the quotes, such as `"'`
    /// @param where tells for the line up to the caret whether a quote typed there is closed
    /// @return the new rules
    public EditingRules withQuotes(final String characters, final Predicate<String> where) {
        return new EditingRules(this.lineComment, this.blockComment, this.brackets, this.indent,
                new Quotes(characters, where), this.completions, this.continuer);
    }

    /// Returns the rules with one more completion.
    ///
    /// @param trigger what the user types that starts it, such as `</`
    /// @param completer what completes it
    /// @return the new rules
    public EditingRules withCompletion(final String trigger, final Completer completer) {
        final var list = new ArrayList<>(this.completions);
        list.add(new Completion(trigger, completer));
        return new EditingRules(this.lineComment, this.blockComment, this.brackets, this.indent, this.quotes, list,
                this.continuer);
    }

    /// Returns the rules with a continuer, which Enter asks before it keeps the indentation.
    ///
    /// @param newContinuer what continues a line on the next one
    /// @return the new rules
    public EditingRules withContinuer(final Continuer newContinuer) {
        return new EditingRules(this.lineComment, this.blockComment, this.brackets, this.indent, this.quotes,
                this.completions, Optional.of(newContinuer));
    }

    /// A comment that encloses text.
    ///
    /// @param open what opens the comment
    /// @param close what closes the comment
    public record BlockComment(String open, String close) {

        /// Checks the comment.
        ///
        /// @param open what opens the comment; not blank
        /// @param close what closes the comment; not blank
        public BlockComment {
            if (open.isBlank() || close.isBlank()) {
                throw new IllegalArgumentException("A block comment needs an opening and a closing");
            }
        }
    }

    /// The quotes the editor closes.
    ///
    /// @param characters the quotes, such as `"`
    /// @param where tells for the line up to the caret whether a quote typed there is closed
    public record Quotes(String characters, Predicate<String> where) {

        /// Closes a quote wherever code goes on.
        public static final Predicate<String> ANYWHERE = _ -> true;

        /// No quotes.
        public static final Quotes NONE = new Quotes("", ANYWHERE);

        /// Checks the quotes.
        ///
        /// @param characters the quotes; no character twice, none of them white space
        /// @param where the test
        public Quotes {
            Objects.requireNonNull(where);
            for (var index = 0; index < characters.length(); index++) {
                final var quote = characters.charAt(index);
                if (Character.isWhitespace(quote) || characters.indexOf(quote) != index) {
                    throw new IllegalArgumentException("Not a quote: " + quote);
                }
            }
        }

        /// Tells whether a character is one of the quotes.
        ///
        /// @param character the character
        /// @return `true` if it is
        public boolean contains(final char character) {
            return this.characters.indexOf(character) >= 0;
        }
    }

    /// What the editor completes after the user typed a trigger.
    ///
    /// @param trigger what the user types, such as `</`; the editor completes when its last character is typed
    /// @param completer what completes it
    public record Completion(String trigger, Completer completer) {

        /// Checks the completion.
        ///
        /// @param trigger what the user types; not empty
        /// @param completer what completes it
        public Completion {
            Objects.requireNonNull(completer);
            if (trigger.isEmpty()) {
                throw new IllegalArgumentException("A completion needs a trigger");
            }
        }
    }

    /// Two brackets that belong together.
    ///
    /// @param open the opening bracket, such as `{`
    /// @param close the closing bracket, such as `}`
    public record BracketPair(char open, char close) {

        /// Checks the pair.
        ///
        /// @param open the opening bracket
        /// @param close the closing bracket; another character than the opening one
        public BracketPair {
            if (open == close) {
                throw new IllegalArgumentException("A bracket pair needs two different brackets");
            }
        }
    }
}
