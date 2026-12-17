package name.ulbricht.albedo.core.io;

import java.io.IOException;
import java.io.UnsupportedEncodingException;
import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.channels.Channels;
import java.nio.channels.FileChannel;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.file.AccessDeniedException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.AclFileAttributeView;
import java.nio.file.attribute.DosFileAttributeView;
import java.nio.file.attribute.PosixFileAttributeView;
import java.util.UUID;

import name.ulbricht.albedo.core.task.Blocking;
import name.ulbricht.albedo.core.task.TaskService;
import name.ulbricht.albedo.core.text.Bom;
import name.ulbricht.albedo.core.text.Unmappable;

/// Writes text files.
///
/// The text is first written to a temporary file next to the target and forced to the disk; the temporary file
/// then replaces the target: a failed write leaves the old file as it was. The new file keeps the permissions and
/// attributes of the old one, and a symbolic link is followed; a hard link, though, no longer shares the file. A file
/// that is protected against writing is not replaced.
/// Inside a task the writing reports its progress and can be cancelled until the temporary file replaces the
/// target.
public final class DocumentWriter {

    /// How many characters a charset cannot hold are reported at most.
    static final int UNMAPPABLE_LIMIT = 100;

    // without the name of the target, which may be as long as the file system allows
    private static final String TEMP_PREFIX = ".albedo";
    private static final String TEMP_SUFFIX = ".tmp";
    private static final int CHUNK = 1 << 20;
    private static final int MOVE_ATTEMPTS = 5;
    private static final long MOVE_PAUSE_MILLIS = 20;

    private DocumentWriter() {
    }

    /// Writes a text file.
    ///
    /// @param file the file to write
    /// @param content the text with `\n` as separator, the encoding and the line separator to write
    /// @param replaceUnmappable `true` to write characters the charset cannot hold as its replacement
    ///     (usually `?`), `false` to stop with an [UnmappableException]
    /// @return the text as the file holds it now, with `\n` as separator: with the substitutes if characters were
    ///     replaced
    /// @throws UnsupportedEncodingException if the charset can only be read, such as ISO-2022-CN; its message is the
    ///     name of the charset
    /// @throws UnmappableException if the charset cannot hold a character of the text
    /// @throws IOException if the file cannot be written
    public static String write(final Path file, final TextFile content, final boolean replaceUnmappable)
            throws IOException {
        Blocking.check("Writing " + file);
        final var encoding = content.encoding();
        if (!encoding.charset().canEncode()) {
            throw new UnsupportedEncodingException(encoding.charset().name());
        }
        final var text = content.lineSeparator().apply(content.text());
        final var action = replaceUnmappable ? CodingErrorAction.REPLACE : CodingErrorAction.REPORT;
        final var buffer = encode(text, content, action);
        final var bom = encoding.bom() ? Bom.of(encoding.charset()) : new byte[0];
        final var bytes = new byte[bom.length + buffer.remaining()];
        System.arraycopy(bom, 0, bytes, 0, bom.length);
        buffer.get(bytes, bom.length, buffer.remaining());

        final var target = target(file);
        // Windows refuses to replace such a file itself
        if (Files.exists(target) && Files.getFileAttributeView(target, PosixFileAttributeView.class) != null
                && !Files.isWritable(target)) {
            throw new AccessDeniedException(target.toString());
        }
        final var temp = temporary(target);
        try {
            try (var channel = FileChannel.open(temp, StandardOpenOption.WRITE)) {
                final var out = Channels.newOutputStream(channel);
                for (var written = 0; written < bytes.length; ) {
                    final var count = Math.min(CHUNK, bytes.length - written);
                    out.write(bytes, written, count);
                    written += count;
                    TaskService.progress(written, bytes.length);
                    TaskService.checkCancelled();
                }
                // on the disk before it replaces the target, so a crash leaves the old file or the new one
                channel.force(true);
            }
            if (Files.exists(target)) {
                copyAttributes(target, temp);
            }
            // the last moment to cancel: the file itself is still unchanged
            TaskService.checkCancelled();
            replace(temp, target);
        } finally {
            Files.deleteIfExists(temp);
        }
        return replaceUnmappable ? Unmappable.replace(content.text(), encoding.charset()) : content.text();
    }

    /// The file that is written: a symbolic link is followed, so the file it points to gets the text and the link
    /// stays a link.
    private static Path target(final Path file) throws IOException {
        final var absolute = file.toAbsolutePath();
        if (Files.exists(absolute)) {
            return absolute.toRealPath();
        }
        // a link whose file is gone
        return Files.isSymbolicLink(absolute) ? absolute.resolveSibling(Files.readSymbolicLink(absolute)) : absolute;
    }

    /// Creates the temporary file next to the target. If the target exists, only the user may read it until it gets the
    /// permissions of the target; otherwise it has the permissions that every new file gets.
    private static Path temporary(final Path target) throws IOException {
        final var directory = target.getParent();
        return Files.exists(target) ? Files.createTempFile(directory, TEMP_PREFIX, TEMP_SUFFIX)
                : Files.createFile(directory.resolve(TEMP_PREFIX + UUID.randomUUID() + TEMP_SUFFIX));
    }

    /// Gives the temporary file what the target has besides its content, as far as the file system allows: its
    /// permissions, or its access control list and its hidden and system attributes.
    private static void copyAttributes(final Path target, final Path temp) throws IOException {
        final var posix = Files.getFileAttributeView(target, PosixFileAttributeView.class);
        if (posix != null) {
            Files.setPosixFilePermissions(temp, posix.readAttributes().permissions());
        }
        final var dos = Files.getFileAttributeView(target, DosFileAttributeView.class);
        final var tempDos = Files.getFileAttributeView(temp, DosFileAttributeView.class);
        if (dos != null && tempDos != null) {
            final var attributes = dos.readAttributes();
            tempDos.setHidden(attributes.isHidden());
            tempDos.setSystem(attributes.isSystem());
        }
        final var acl = Files.getFileAttributeView(target, AclFileAttributeView.class);
        final var tempAcl = Files.getFileAttributeView(temp, AclFileAttributeView.class);
        if (acl != null && tempAcl != null) {
            final var entries = acl.getAcl();
            // only an own list is copied: a copy of the inherited entries would turn them into own ones
            if (!entries.equals(tempAcl.getAcl())) {
                tempAcl.setAcl(entries);
            }
        }
    }

    /// Replaces the target by the temporary file. Windows denies it for a moment while another program, such as a
    /// virus scanner, still reads the target, so it is tried a few times.
    private static void replace(final Path temp, final Path target) throws IOException {
        for (var attempt = 1; ; attempt++) {
            try {
                try {
                    Files.move(temp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                } catch (AtomicMoveNotSupportedException _) {
                    Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
                }
                return;
            } catch (final AccessDeniedException e) {
                if (attempt == MOVE_ATTEMPTS) {
                    throw e;
                }
                try {
                    Thread.sleep(MOVE_PAUSE_MILLIS * attempt);
                } catch (final InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    throw e;
                }
            }
        }
    }

    private static ByteBuffer encode(final String text, final TextFile content,
            final CodingErrorAction action) throws UnmappableException {
        final var charset = content.encoding().charset();
        try {
            return charset.newEncoder()
                    .onMalformedInput(action)
                    .onUnmappableCharacter(action)
                    .encode(CharBuffer.wrap(text));
        } catch (CharacterCodingException _) {
            throw new UnmappableException(charset, Unmappable.find(content.text(), charset, UNMAPPABLE_LIMIT));
        }
    }
}
