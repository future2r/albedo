package name.ulbricht.albedo.spi;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

/// How the editor helps to edit a text of a language: the comments the comment toggle writes, the brackets it
/// matches and the indentation of a new line.
///
/// @param lineComment the start of a comment that runs to the end of the line, such as `#`; empty if there is none
/// @param blockComment the comment that encloses text, such as `<!--` and `-->`; empty if there is none
/// @param brackets the pairs of brackets that the editor matches and that indent the lines between them
/// @param indent how lines are indented
public record EditingRules(Optional<String> lineComment, Optional<BlockComment> blockComment,
        List<BracketPair> brackets, IndentRule indent) {

    /// No comments, no brackets, a new line keeps the indentation of the line before, and Tab inserts a tab.
    public static final EditingRules NONE = new EditingRules(Optional.empty(), Optional.empty(), List.of(),
            IndentRule.keep("\t"));

    /// Checks the rules.
    ///
    /// @param lineComment the start of a line comment; not blank
    /// @param blockComment the block comment
    /// @param brackets the bracket pairs
    /// @param indent the indentation
    public EditingRules {
        Objects.requireNonNull(lineComment);
        Objects.requireNonNull(blockComment);
        Objects.requireNonNull(indent);
        if (lineComment.filter(String::isBlank).isPresent()) {
            throw new IllegalArgumentException("A line comment needs a start");
        }
        brackets = List.copyOf(brackets);
    }

    /// Returns the rules with a line comment.
    ///
    /// @param start the start of the comment, such as `#`
    /// @return the new rules
    public EditingRules withLineComment(final String start) {
        return new EditingRules(Optional.of(start), this.blockComment, this.brackets, this.indent);
    }

    /// Returns the rules with a block comment.
    ///
    /// @param open what opens the comment, such as `<!--`
    /// @param close what closes it, such as `-->`
    /// @return the new rules
    public EditingRules withBlockComment(final String open, final String close) {
        return new EditingRules(this.lineComment, Optional.of(new BlockComment(open, close)), this.brackets,
                this.indent);
    }

    /// Returns the rules with bracket pairs; the next line after a line that ends with an opening bracket is
    /// indented one level deeper.
    ///
    /// @param unit the text of one level of indentation, such as two spaces
    /// @param pairs the pairs, such as `{` and `}`
    /// @return the new rules
    public EditingRules withBrackets(final String unit, final BracketPair... pairs) {
        final var list = List.of(pairs);
        return new EditingRules(this.lineComment, this.blockComment, list, IndentRule.afterOpening(unit, list));
    }

    /// Returns the rules with another indentation.
    ///
    /// @param rule the indentation
    /// @return the new rules
    public EditingRules withIndent(final IndentRule rule) {
        return new EditingRules(this.lineComment, this.blockComment, this.brackets, rule);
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
