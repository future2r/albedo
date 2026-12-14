package name.ulbricht.albedo.core.io;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.Optional;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import name.ulbricht.albedo.core.editorconfig.EditorConfig;
import name.ulbricht.albedo.core.language.PluginCalls;
import name.ulbricht.albedo.core.task.Blocking;
import name.ulbricht.albedo.core.task.TaskService;
import name.ulbricht.albedo.core.text.Bom;
import name.ulbricht.albedo.core.text.Encoding;
import name.ulbricht.albedo.core.text.LineSeparator;
import name.ulbricht.albedo.core.text.LineSeparators;
import name.ulbricht.albedo.spi.Language;

/// Reads text files.
///
/// The charset is found in this order: a byte order mark, then a charset the language finds declared in the file,
/// then UTF-8 if the bytes are valid UTF-8, then the charset of the EditorConfig files (see [#with(EditorConfig)]),
/// then the fallback charset of the language, then the fallback charset of the reader (by default the charset of the
/// operating system, `native.encoding`). Files without a byte order mark of UTF-16 or UTF-32 that have a NUL byte in
/// their first 8 KB are refused as binary. The line separator found most often becomes the separator of the file;
/// files with a single line get the one of the EditorConfig files, otherwise the default.
public final class DocumentReader {

    /// How many bytes at the start of a file are checked for NUL bytes.
    static final int BINARY_CHECK = 8192;

    /// How many bytes at the start of a file a language reads to find a declared charset.
    static final int DECLARATION_CHECK = 4096;

    private static final int CHUNK = 1 << 20;
    // the text of a larger file does not fit into a string
    private static final long MAX_SIZE = Integer.MAX_VALUE / 2;

    private final Charset fallback;
    private final LineSeparator defaultSeparator;
    // the charset of the EditorConfig files, before the fallback of the language
    private final Optional<Charset> configured;

    /// Creates a reader.
    ///
    /// @param fallback the charset for files without a byte order mark that are not valid UTF-8
    /// @param defaultSeparator the separator of files that have only one line
    public DocumentReader(final Charset fallback, final LineSeparator defaultSeparator) {
        this(fallback, defaultSeparator, Optional.empty());
    }

    private DocumentReader(final Charset fallback, final LineSeparator defaultSeparator,
            final Optional<Charset> configured) {
        this.fallback = fallback;
        this.defaultSeparator = defaultSeparator;
        this.configured = configured;
    }

    /// Returns a reader that follows the EditorConfig files of the file to read: their charset is taken for bytes
    /// that are not valid UTF-8, before the fallback of the language (UTF-8 itself is no help then), and their line
    /// separator for a file with a single line. What the file says itself, its byte order mark, a declaration or
    /// valid UTF-8, still comes first.
    ///
    /// @param config the EditorConfig properties of the file
    /// @return the reader
    public DocumentReader with(final EditorConfig config) {
        return new DocumentReader(this.fallback, config.endOfLine().orElse(this.defaultSeparator),
                config.charset().map(Encoding::charset).filter(charset -> !charset.equals(StandardCharsets.UTF_8)));
    }

    /// Creates a reader with the charset and the line separator of the operating system.
    ///
    /// @return the reader
    public static DocumentReader system() {
        return new DocumentReader(nativeCharset(), LineSeparator.system());
    }

    /// Reads a file and finds its charset.
    ///
    /// @param file the file
    /// @return the text, encoding and line separator of the file
    /// @throws BinaryFileException if the file is not a text file
    /// @throws IOException if the file cannot be read
    public TextFile read(final Path file) throws IOException {
        return read(file, Optional.empty());
    }

    /// Reads a file and finds its charset, also with the rules of its language.
    ///
    /// @param file the file
    /// @param language the language of the file, found from its name
    /// @return the text, encoding and line separator of the file
    /// @throws BinaryFileException if the file is not a text file
    /// @throws IOException if the file cannot be read
    public TextFile read(final Path file, final Optional<Language> language) throws IOException {
        final var bytes = readBytes(file);
        // how long decoding takes is not known; it cannot be cancelled, so it is checked right after
        TaskService.progress(0, 0);
        final var content = decode(file, bytes, language);
        TaskService.checkCancelled();
        return content;
    }

    /// Reads a file in a charset the user chose; bytes that are invalid in it become replacement characters, and
    /// [TextFile#replacedBytes()] tells about it.
    ///
    /// @param file the file
    /// @param charset the charset
    /// @return the text, encoding and line separator of the file
    /// @throws IOException if the file cannot be read
    public TextFile read(final Path file, final Charset charset) throws IOException {
        final var bytes = readBytes(file);
        TaskService.progress(0, 0);
        final var content = decode(bytes, charset);
        TaskService.checkCancelled();
        return content;
    }

    /// Decodes the bytes of a file and finds their charset.
    ///
    /// @param file the file, for the message of an exception
    /// @param bytes the bytes of the file
    /// @return the text, encoding and line separator
    /// @throws BinaryFileException if the bytes are not text
    public TextFile decode(final Path file, final byte[] bytes) throws BinaryFileException {
        return decode(file, bytes, Optional.empty());
    }

    /// Decodes the bytes of a file and finds their charset, also with the rules of its language.
    ///
    /// @param file the file, for the message of an exception
    /// @param bytes the bytes of the file
    /// @param language the language of the file, found from its name
    /// @return the text, encoding and line separator
    /// @throws BinaryFileException if the bytes are not text
    public TextFile decode(final Path file, final byte[] bytes, final Optional<Language> language)
            throws BinaryFileException {
        final var marked = Bom.detect(bytes);
        if (marked.isPresent()) {
            return decode(bytes, marked.get());
        }
        // a declared charset comes first: UTF-16 and UTF-32 without a byte order mark are full of zero bytes
        final var head = Arrays.copyOf(bytes, Math.min(bytes.length, DECLARATION_CHECK));
        final var declared = language.flatMap(known -> PluginCalls.call(known, "declaredCharset",
                () -> known.declaredCharset(head), Optional.empty()));
        if (declared.isPresent()) {
            return decode(bytes, declared.get());
        }
        for (var i = 0; i < Math.min(bytes.length, BINARY_CHECK); i++) {
            if (bytes[i] == 0) {
                throw new BinaryFileException(file);
            }
        }
        try {
            return content(strict(StandardCharsets.UTF_8, ByteBuffer.wrap(bytes)), Encoding.UTF_8, false);
        } catch (CharacterCodingException _) {
            // bytes the fallback cannot decode either are replaced, and the text tells about it
            return decode(bytes, this.configured.or(() -> language.flatMap(known -> PluginCalls.call(known,
                    "fallbackCharset", known::fallbackCharset, Optional.empty()))).orElse(this.fallback));
        }
    }

    /// Decodes the bytes of a file in a given charset; a byte order mark of that charset is skipped. Bytes that are
    /// invalid in the charset become U+FFFD, and [TextFile#replacedBytes()] tells about it.
    ///
    /// @param bytes the bytes of the file
    /// @param charset the charset
    /// @return the text, encoding and line separator
    public TextFile decode(final byte[] bytes, final Charset charset) {
        final var bom = Bom.supports(charset) && Bom.startsWith(bytes, charset);
        final var skip = bom ? Bom.of(charset).length : 0;
        final var encoding = new Encoding(charset, bom);
        try {
            return content(strict(charset, ByteBuffer.wrap(bytes, skip, bytes.length - skip)), encoding, false);
        } catch (CharacterCodingException _) {
            return content(new String(bytes, skip, bytes.length - skip, charset), encoding, true);
        }
    }

    /// Reads all bytes of a file in pieces; inside a task it reports the progress and stops when the task was
    /// cancelled.
    private static byte[] readBytes(final Path file) throws IOException {
        Blocking.check("Reading " + file);
        try (var in = Files.newInputStream(file)) {
            final var expected = Files.size(file);
            if (expected > MAX_SIZE) {
                throw new IOException("Too large: " + file);
            }
            var bytes = new byte[(int) expected];
            var read = 0;
            while (read < bytes.length) {
                final var count = in.read(bytes, read, Math.min(CHUNK, bytes.length - read));
                if (count < 0) {
                    break;
                }
                read += count;
                TaskService.progress(read, expected);
                TaskService.checkCancelled();
            }
            if (read < bytes.length) {
                return Arrays.copyOf(bytes, read);
            }
            // the file may have grown since its size was taken
            final var rest = in.readAllBytes();
            if (rest.length > 0) {
                bytes = Arrays.copyOf(bytes, read + rest.length);
                System.arraycopy(rest, 0, bytes, read, rest.length);
            }
            return bytes;
        }
    }

    private static String strict(final Charset charset, final ByteBuffer bytes) throws CharacterCodingException {
        return charset.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(bytes)
                .toString();
    }

    private TextFile content(final String text, final Encoding encoding, final boolean replaced) {
        final var separators = LineSeparators.of(text, this.defaultSeparator);
        return new TextFile(LineSeparator.normalize(text), encoding, separators.dominant(), separators.mixed(),
                replaced);
    }

    private static Charset nativeCharset() {
        try {
            return Charset.forName(System.getProperty("native.encoding"), Charset.defaultCharset());
        } catch (IllegalArgumentException _) {
            return Charset.defaultCharset();
        }
    }
}
