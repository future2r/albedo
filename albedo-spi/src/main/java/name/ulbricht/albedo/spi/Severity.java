package name.ulbricht.albedo.spi;

/// How serious a [Diagnostic] is.
public enum Severity {

    /// The text is wrong: a program that reads it fails or reads something else than meant.
    ERROR,

    /// The text is valid but probably not what was meant.
    WARNING
}
