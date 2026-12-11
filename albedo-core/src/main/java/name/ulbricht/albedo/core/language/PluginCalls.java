package name.ulbricht.albedo.core.language;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

/// Calls code of a language module that runs while the user works, such as detecting a language or highlighting a
/// line. A module that fails there must not break opening or showing files: its call counts as giving no result, and
/// the failure is reported once on the standard error stream.
public final class PluginCalls {

    private static final Set<String> REPORTED = ConcurrentHashMap.newKeySet();

    private PluginCalls() {
    }

    /// Calls code of a language module.
    ///
    /// @param <T> the type of the result
    /// @param module the object of the module whose code is called, to name it in the report
    /// @param what what is called, to name it in the report
    /// @param call the call
    /// @param fallback the result if the call fails or returns `null`
    /// @return the result of the call, or the fallback
    public static <T> T call(final Object module, final String what, final Supplier<T> call, final T fallback) {
        try {
            final var result = call.get();
            return result == null ? fallback : result;
        } catch (final RuntimeException | LinkageError | StackOverflowError e) {
            final var name = module.getClass().getName() + "." + what;
            if (REPORTED.add(name)) {
                System.err.println("Albedo: " + name + " failed and is ignored: " + e);
            }
            return fallback;
        }
    }
}
