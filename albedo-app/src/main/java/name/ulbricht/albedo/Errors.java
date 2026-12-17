package name.ulbricht.albedo;

import java.io.UnsupportedEncodingException;
import java.nio.file.AccessDeniedException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.NoSuchFileException;
import java.util.concurrent.CompletionException;

import name.ulbricht.albedo.core.io.BinaryFileException;

/// Describes the errors of work in the background for the user.
public final class Errors {

    private Errors() {
    }

    /// Returns the error itself, without the [CompletionException] that a future puts around it.
    ///
    /// @param error the error of a future
    /// @return its cause if it is a [CompletionException] with one, otherwise the error
    public static Throwable cause(final Throwable error) {
        return error instanceof CompletionException && error.getCause() != null ? error.getCause() : error;
    }

    /// Returns what went wrong, as a text for the user: an error of a file that is known has a text of its own, since
    /// its message is only the path.
    ///
    /// @param error the error, as it is or of a future
    /// @return the text
    public static String details(final Throwable error) {
        final var cause = cause(error);
        return switch (cause) {
            case BinaryFileException _ -> Messages.get("error.binary");
            case FileAlreadyExistsException _ -> Messages.get("error.exists");
            case NoSuchFileException _ -> Messages.get("error.missing");
            case AccessDeniedException _ -> Messages.get("error.denied");
            case UnsupportedEncodingException _ -> Messages.format("error.encoding", cause.getMessage());
            default -> String.valueOf(cause.getLocalizedMessage());
        };
    }
}
