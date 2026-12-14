package name.ulbricht.albedo.spi;

/// What a token is, independent of the language: the themes colour every language the same way by this type.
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

    /// Text the language does not allow at this place, or text that reports an error, such as a severity.
    ERROR,

    /// Text that reports a warning, such as a severity.
    WARNING
}
