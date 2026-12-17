package name.ulbricht.albedo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.io.UnsupportedEncodingException;
import java.nio.file.AccessDeniedException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.concurrent.CompletionException;

import org.junit.jupiter.api.Test;

import name.ulbricht.albedo.core.io.BinaryFileException;

class ErrorsTest {

    @Test
    void unwrapsOnlyTheErrorOfAFuture() {
        final var error = new IOException("broken");
        final var other = new UncheckedIOException("other", error);
        final var empty = new CompletionException("empty", null);
        assertSame(error, Errors.cause(error));
        assertSame(error, Errors.cause(new CompletionException(error)));
        assertSame(other, Errors.cause(other));
        assertSame(empty, Errors.cause(empty));
    }

    @Test
    void describesKnownErrorsOfFiles() {
        assertEquals(Messages.get("error.missing"), Errors.details(new NoSuchFileException("a.txt")));
        assertEquals(Messages.get("error.denied"), Errors.details(new AccessDeniedException("a.txt")));
        assertEquals(Messages.get("error.exists"), Errors.details(new FileAlreadyExistsException("a.txt")));
        assertEquals(Messages.get("error.binary"), Errors.details(new BinaryFileException(Path.of("a.txt"))));
        assertEquals(Messages.get("error.missing"),
                Errors.details(new CompletionException(new NoSuchFileException("a.txt"))));
    }

    @Test
    void namesTheEncodingThatCannotBeWritten() {
        assertEquals(Messages.format("error.encoding", "ISO-2022-CN"),
                Errors.details(new UnsupportedEncodingException("ISO-2022-CN")));
    }

    @Test
    void showsTheMessageOfOtherErrors() {
        assertEquals("broken", Errors.details(new CompletionException(new IOException("broken"))));
        assertEquals("null", Errors.details(new IOException()));
    }
}
