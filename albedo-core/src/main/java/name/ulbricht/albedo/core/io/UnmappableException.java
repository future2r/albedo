package name.ulbricht.albedo.core.io;

import java.io.IOException;
import java.io.Serial;
import java.nio.charset.Charset;
import java.util.List;

import name.ulbricht.albedo.core.text.Unmappable;

/// Thrown when a text is to be written in a charset that cannot hold some of its characters.
public final class UnmappableException extends IOException {

    @Serial
    private static final long serialVersionUID = 1L;

    /// The charset that cannot hold the characters.
    private final transient Charset charset;

    /// The first characters the charset cannot hold.
    private final transient List<Unmappable> characters;

    /// Creates the exception.
    ///
    /// @param charset the charset
    /// @param characters the first characters the charset cannot hold
    public UnmappableException(final Charset charset, final List<Unmappable> characters) {
        super(charset + " cannot hold " + characters.size() + " or more characters");
        this.charset = charset;
        this.characters = List.copyOf(characters);
    }

    /// Returns the charset that cannot hold the characters.
    ///
    /// @return the charset
    public Charset charset() {
        return this.charset;
    }

    /// Returns the first characters the charset cannot hold.
    ///
    /// @return the characters, in the order of the text
    public List<Unmappable> characters() {
        return this.characters;
    }
}
