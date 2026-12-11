package name.ulbricht.albedo.spi;

/// How sure a language is that a text belongs to it, after looking at its first characters.
public enum Match {

    /// The text does not look like the language.
    NONE,

    /// The text could be the language, but other languages look alike.
    POSSIBLE,

    /// The text very probably is the language.
    LIKELY,

    /// The text says itself that it is the language.
    CERTAIN
}
