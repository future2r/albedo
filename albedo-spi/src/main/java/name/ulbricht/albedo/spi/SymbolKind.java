package name.ulbricht.albedo.spi;

/// What a [Symbol] is, in words that fit any format; the structure view shows it as an icon.
public enum SymbolKind {

    /// A group of named parts, such as a block of settings.
    OBJECT,

    /// An ordered list of parts.
    ARRAY,

    /// A name with a simple value.
    PROPERTY,

    /// A named part that may hold further parts, such as a tag with its content.
    ELEMENT,

    /// An entry of a flat list, such as a key with its value.
    ENTRY,

    /// Anything else.
    OTHER
}
