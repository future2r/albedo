package name.ulbricht.albedo.spi;

/// What a token is, independent of the language: the themes colour every language the same way by this type.
///
/// The types of the columns of a table colour neighbouring columns differently; a table with more columns than
/// colours starts again with the first colour, see [#column(int)] and [#header(int)].
public enum TokenType {

    /// A word with a fixed meaning in the language.
    KEYWORD,

    /// The name of something, for example a key or a tag.
    NAME,

    /// The name of an attribute or a property of something.
    ATTRIBUTE,

    /// A quoted string or a value text.
    STRING,

    /// A number.
    NUMBER,

    /// A literal value such as `true` or `null`.
    LITERAL,

    /// A comment.
    COMMENT,

    /// An escape sequence inside a string.
    ESCAPE,

    /// An operator or a separator between a name and its value.
    OPERATOR,

    /// Brackets, commas and other punctuation.
    PUNCTUATION,

    /// The title of a section.
    HEADING,

    /// Text that is stressed, usually shown in italics.
    EMPHASIS,

    /// Text that is stressed strongly, usually shown in bold.
    STRONG,

    /// Code or another literal text within running text, and blocks of it.
    CODE,

    /// The target of a link or a reference to one.
    LINK,

    /// Text the language does not allow at this place, or text that reports an error, such as a severity.
    ERROR,

    /// Text that reports a warning, such as a severity.
    WARNING,

    /// A value in the first, seventh, … column of a table.
    COLUMN_1,

    /// A value in the second, eighth, … column of a table.
    COLUMN_2,

    /// A value in the third, ninth, … column of a table.
    COLUMN_3,

    /// A value in the fourth, tenth, … column of a table.
    COLUMN_4,

    /// A value in the fifth, eleventh, … column of a table.
    COLUMN_5,

    /// A value in the sixth, twelfth, … column of a table.
    COLUMN_6,

    /// The name of the first, seventh, … column of a table, in its heading.
    HEADER_1,

    /// The name of the second, eighth, … column of a table, in its heading.
    HEADER_2,

    /// The name of the third, ninth, … column of a table, in its heading.
    HEADER_3,

    /// The name of the fourth, tenth, … column of a table, in its heading.
    HEADER_4,

    /// The name of the fifth, eleventh, … column of a table, in its heading.
    HEADER_5,

    /// The name of the sixth, twelfth, … column of a table, in its heading.
    HEADER_6;

    /// How many columns of a table get a colour of their own before the colours repeat.
    public static final int COLUMN_COLOURS = 6;

    // all types, without copying them for every token
    private static final TokenType[] TYPES = values();

    /// Returns the type of a value in a column of a table.
    ///
    /// @param index the index of the column, from 0
    /// @return the type; the same for columns [#COLUMN_COLOURS] apart
    /// @throws IllegalArgumentException if the index is negative
    public static TokenType column(final int index) {
        return TYPES[COLUMN_1.ordinal() + colour(index)];
    }

    /// Returns the type of the name of a column of a table, in its heading.
    ///
    /// @param index the index of the column, from 0
    /// @return the type; the same for columns [#COLUMN_COLOURS] apart
    /// @throws IllegalArgumentException if the index is negative
    public static TokenType header(final int index) {
        return TYPES[HEADER_1.ordinal() + colour(index)];
    }

    private static int colour(final int index) {
        if (index < 0) {
            throw new IllegalArgumentException("Invalid column: " + index);
        }
        return index % COLUMN_COLOURS;
    }
}
