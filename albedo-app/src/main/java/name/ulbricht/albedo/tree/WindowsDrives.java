package name.ulbricht.albedo.tree;

import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.SymbolLookup;
import java.lang.foreign.ValueLayout;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Locale;

/// Asks Windows about its drives, which Java does not tell: the letter of a drive does not show that the drive is on
/// another computer.
final class WindowsDrives {

    // DRIVE_REMOTE of the Windows API
    private static final int REMOTE = 4;

    private WindowsDrives() {
    }

    /// Tells whether a drive is on the network.
    ///
    /// @param drive the root folder of a drive or a share
    /// @return `true` if it is, also if Windows cannot be asked; `false` on another system
    @SuppressWarnings("restricted")
    static boolean isRemote(final Path drive) {
        if (!System.getProperty("os.name", "").toLowerCase(Locale.ROOT).startsWith("windows")) {
            return false;
        }
        try (var arena = Arena.ofConfined()) {
            final var function = SymbolLookup.libraryLookup("kernel32", arena).findOrThrow("GetDriveTypeW");
            final var type = Linker.nativeLinker().downcallHandle(function,
                    FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS));
            return (int) type.invokeExact(arena.allocateFrom(drive.toString(), StandardCharsets.UTF_16LE)) == REMOTE;
        } catch (Throwable _) {
            // better to ask before deleting for good than to promise a trash there may not be
            return true;
        }
    }
}
