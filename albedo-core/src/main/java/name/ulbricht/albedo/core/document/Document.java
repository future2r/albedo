package name.ulbricht.albedo.core.document;

import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.Collection;
import java.util.Objects;
import java.util.Optional;

import name.ulbricht.albedo.core.editorconfig.EditorConfig;
import name.ulbricht.albedo.core.io.TextFile;
import name.ulbricht.albedo.core.language.LanguageChoice;
import name.ulbricht.albedo.core.text.Encoding;
import name.ulbricht.albedo.core.text.LineSeparator;

/// A text document: a file, or a new file that exists only in memory until it is saved.
///
/// The document knows where it is stored, how, and in which language; its text lives in the editor. It is not
/// thread-safe and is used on the thread of the user interface.
public final class Document {

    private Path path;
    private int untitled;
    private Encoding encoding;
    private LineSeparator lineSeparator;
    private boolean mixedSeparators;
    private boolean replacedBytes;
    private FileTime modifiedTime;
    private LanguageChoice language = new LanguageChoice.Fallback();
    private EditorConfig editorConfig = EditorConfig.NONE;
    private String indentOverride;

    private Document(final Path path, final int untitled, final Encoding encoding,
            final LineSeparator lineSeparator, final boolean mixedSeparators, final boolean replacedBytes) {
        this.path = path;
        this.untitled = untitled;
        this.encoding = Objects.requireNonNull(encoding, "encoding");
        this.lineSeparator = Objects.requireNonNull(lineSeparator, "lineSeparator");
        this.mixedSeparators = mixedSeparators;
        this.replacedBytes = replacedBytes;
    }

    /// Creates the document of a file that was read.
    ///
    /// @param path the file
    /// @param content what was read from the file
    /// @return the document
    public static Document of(final Path path, final TextFile content) {
        return new Document(path.toAbsolutePath().normalize(), 0, content.encoding(), content.lineSeparator(),
                content.mixedSeparators(), content.replacedBytes());
    }

    /// Creates a new document without a file, identified by a number.
    ///
    /// @param number the number in the name, at least 1
    /// @param encoding the encoding to save it with
    /// @param lineSeparator the line separator to save it with
    /// @return the document
    public static Document untitled(final int number, final Encoding encoding, final LineSeparator lineSeparator) {
        if (number < 1) {
            throw new IllegalArgumentException("number < 1: " + number);
        }
        return new Document(null, number, encoding, lineSeparator, false, false);
    }

    /// Returns the lowest number that none of the given documents without a file uses.
    ///
    /// @param documents the open documents
    /// @return the number for the next new document
    public static int nextUntitled(final Collection<Document> documents) {
        var number = 1;
        while (isTaken(documents, number)) {
            number++;
        }
        return number;
    }

    private static boolean isTaken(final Collection<Document> documents, final int number) {
        return documents.stream().anyMatch(document -> document.untitled == number);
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

    /// Returns the encoding the document is saved with.
    ///
    /// @return the encoding
    public Encoding encoding() {
        return this.encoding;
    }

    /// Changes the encoding the document is saved with.
    ///
    /// @param newEncoding the encoding
    public void encoding(final Encoding newEncoding) {
        this.encoding = Objects.requireNonNull(newEncoding, "encoding");
    }

    /// Returns the line separator the document is saved with.
    ///
    /// @return the line separator
    public LineSeparator lineSeparator() {
        return this.lineSeparator;
    }

    /// Changes the line separator the document is saved with; the separators are no longer mixed.
    ///
    /// @param newSeparator the line separator
    public void lineSeparator(final LineSeparator newSeparator) {
        this.lineSeparator = Objects.requireNonNull(newSeparator, "lineSeparator");
        this.mixedSeparators = false;
    }

    /// Tells whether the file has more than one kind of line separator; saving writes only [#lineSeparator()].
    ///
    /// @return `true` if the separators of the file are mixed
    public boolean mixedSeparators() {
        return this.mixedSeparators;
    }

    /// Tells whether bytes of the file were invalid in its charset and were read as U+FFFD; saving writes U+FFFD
    /// instead of the original bytes.
    ///
    /// @return `true` if bytes were replaced when the file was read
    public boolean replacedBytes() {
        return this.replacedBytes;
    }

    /// Returns when the file was last modified as Albedo knows it, from reading or writing it; a later time on the
    /// disk means that someone else changed the file.
    ///
    /// @return the time, or empty if it is not known
    public Optional<FileTime> modifiedTime() {
        return Optional.ofNullable(this.modifiedTime);
    }

    /// Returns the language of the document and where the choice came from.
    ///
    /// @return the choice; plain text until something else is decided
    public LanguageChoice language() {
        return this.language;
    }

    /// Changes the language of the document.
    ///
    /// @param choice the new choice
    public void language(final LanguageChoice choice) {
        this.language = Objects.requireNonNull(choice, "choice");
    }

    /// Returns the EditorConfig properties that apply to the file of the document.
    ///
    /// @return the properties; [EditorConfig#NONE] until they are known
    public EditorConfig editorConfig() {
        return this.editorConfig;
    }

    /// Changes the EditorConfig properties of the document, when its file was read or got another name.
    ///
    /// @param config the properties
    public void editorConfig(final EditorConfig config) {
        this.editorConfig = Objects.requireNonNull(config, "config");
    }

    /// Returns the indentation the user chose for this document; it comes before the EditorConfig files and the
    /// language.
    ///
    /// @return the text of one level, such as a tab or four spaces; empty if the user chose none
    public Optional<String> indentOverride() {
        return Optional.ofNullable(this.indentOverride);
    }

    /// Changes the indentation the user chose for this document.
    ///
    /// @param unit the text of one level, or empty to follow the EditorConfig files and the language again
    public void indentOverride(final Optional<String> unit) {
        this.indentOverride = unit.orElse(null);
    }

    /// Records when the file was last modified, after it was read or written.
    ///
    /// @param time the time of the last modification
    public void modifiedTime(final FileTime time) {
        this.modifiedTime = time;
    }

    /// Records that the document was saved to a file, possibly a new one: its separators are no longer mixed, and
    /// the file holds no replaced bytes.
    ///
    /// @param file the file
    public void savedAs(final Path file) {
        this.path = file.toAbsolutePath().normalize();
        this.untitled = 0;
        this.mixedSeparators = false;
        this.replacedBytes = false;
    }

    /// Records that the file of the document was moved or renamed; nothing else changes.
    ///
    /// @param file the file under its new name
    public void moved(final Path file) {
        this.path = file.toAbsolutePath().normalize();
    }

    /// Records what was read when the file was read again.
    ///
    /// @param content what was read
    public void reloaded(final TextFile content) {
        this.encoding = content.encoding();
        this.lineSeparator = content.lineSeparator();
        this.mixedSeparators = content.mixedSeparators();
        this.replacedBytes = content.replacedBytes();
    }

    /// Tells whether this document is stored in the given file.
    ///
    /// @param file the file
    /// @return `true` if the document's file is the given one
    public boolean isFile(final Path file) {
        return this.path != null && this.path.equals(file.toAbsolutePath().normalize());
    }
}
