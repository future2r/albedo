package name.ulbricht.albedo.core.document;

import java.nio.charset.Charset;
import java.nio.file.Path;
import java.util.Collection;
import java.util.Objects;
import java.util.Optional;

import name.ulbricht.albedo.core.text.LineSeparator;

/// A text document: a file, or a new file that exists only in memory until it is saved.
///
/// The document knows where it is stored and how; its text lives in the editor. It is not thread-safe and is
/// used on the thread of the user interface.
public final class Document {

    private Path path;
    private int untitled;
    private final Charset charset;
    private final LineSeparator lineSeparator;

    private Document(final Path path, final int untitled, final Charset charset,
            final LineSeparator lineSeparator) {
        this.path = path;
        this.untitled = untitled;
        this.charset = Objects.requireNonNull(charset, "charset");
        this.lineSeparator = Objects.requireNonNull(lineSeparator, "lineSeparator");
    }

    /// Creates the document of a file.
    ///
    /// @param path the file
    /// @param charset the charset of the file
    /// @param lineSeparator the line separator of the file
    /// @return the document
    public static Document of(final Path path, final Charset charset, final LineSeparator lineSeparator) {
        return new Document(path.toAbsolutePath().normalize(), 0, charset, lineSeparator);
    }

    /// Creates a new document without a file, identified by a number.
    ///
    /// @param number the number in the name, at least 1
    /// @param charset the charset to save it with
    /// @param lineSeparator the line separator to save it with
    /// @return the document
    public static Document untitled(final int number, final Charset charset, final LineSeparator lineSeparator) {
        if (number < 1) {
            throw new IllegalArgumentException("number < 1: " + number);
        }
        return new Document(null, number, charset, lineSeparator);
    }

    /// Returns the lowest number that none of the given documents without a file uses.
    ///
    /// @param documents the open documents
    /// @return the number for the next new document
    public static int nextUntitled(final Collection<Document> documents) {
        var number = 1;
        while (number(documents, number)) {
            number++;
        }
        return number;
    }

    private static boolean number(final Collection<Document> documents, final int number) {
        return documents.stream().anyMatch(document -> document.path == null && document.untitled == number);
    }

    /// Returns the file of the document.
    ///
    /// @return the absolute, normalized file, or empty for a new document that was never saved
    public Optional<Path> path() {
        return Optional.ofNullable(this.path);
    }

    /// Returns the number of a new document that was never saved; the user interface names it with it.
    ///
    /// @return the number, at least 1, or 0 for a document that has a file
    public int untitledNumber() {
        return this.untitled;
    }

    /// Returns the charset the document is saved with.
    ///
    /// @return the charset
    public Charset charset() {
        return this.charset;
    }

    /// Returns the line separator the document is saved with.
    ///
    /// @return the line separator
    public LineSeparator lineSeparator() {
        return this.lineSeparator;
    }

    /// Records that the document was saved to a file, possibly a new one.
    ///
    /// @param file the file
    public void savedAs(final Path file) {
        this.path = file.toAbsolutePath().normalize();
        this.untitled = 0;
    }

    /// Tells whether this document is stored in the given file.
    ///
    /// @param file the file
    /// @return `true` if the document's file is the given one
    public boolean isFile(final Path file) {
        return this.path != null && this.path.equals(file.toAbsolutePath().normalize());
    }
}
