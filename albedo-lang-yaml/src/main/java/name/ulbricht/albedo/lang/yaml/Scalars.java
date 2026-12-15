package name.ulbricht.albedo.lang.yaml;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.Locale;
import java.util.regex.Pattern;

/// What plain scalars mean in the core schema of YAML 1.2, and the values of scalars on one line.
final class Scalars {

    private static final Pattern NULL = Pattern.compile("null|Null|NULL|~");
    private static final Pattern BOOLEAN = Pattern.compile("true|True|TRUE|false|False|FALSE");
    private static final Pattern NUMBER = Pattern.compile("[-+]?[0-9]+|0o[0-7]+|0x[0-9a-fA-F]+"
            + "|[-+]?(?:\\.[0-9]+|[0-9]+(?:\\.[0-9]*)?)(?:[eE][-+]?[0-9]+)?"
            + "|[-+]?\\.(?:inf|Inf|INF)|\\.(?:nan|NaN|NAN)");

    private Scalars() {
    }

    /// What a plain scalar stands for.
    enum Type {
        /// No value: `null`, `~` or nothing.
        NULL,
        /// `true` or `false`.
        BOOLEAN,
        /// An integer or a floating point number.
        NUMBER,
        /// Any other text.
        STRING
    }

    /// Resolves a plain scalar as the core schema does.
    ///
    /// @param value the scalar as written
    /// @return its type
    static Type type(final String value) {
        if (value.isEmpty() || NULL.matcher(value).matches()) {
            return Type.NULL;
        }
        if (BOOLEAN.matcher(value).matches()) {
            return Type.BOOLEAN;
        }
        return NUMBER.matcher(value).matches() ? Type.NUMBER : Type.STRING;
    }

    /// Returns what a plain scalar stands for, so that two scalars that stand for the same value are equal: `True`
    /// and `true`, `~` and `null`, `0x10` and `16`, `1e3` and `1000.0`. A string stands for itself.
    ///
    /// @param value the scalar as written
    /// @return its type and its value in one form
    static String canonical(final String value) {
        return switch (type(value)) {
            case NULL -> "null";
            case BOOLEAN -> "bool:" + value.toLowerCase(Locale.ROOT);
            case NUMBER -> number(value);
            case STRING -> "s:" + value;
        };
    }

    private static String number(final String value) {
        final var lower = value.toLowerCase(Locale.ROOT);
        if (lower.endsWith(".inf")) {
            return "float:" + (lower.startsWith("-") ? "-inf" : "inf");
        }
        if (lower.equals(".nan")) {
            return "float:nan";
        }
        if (lower.startsWith("0o")) {
            return "int:" + new BigInteger(value.substring(2), 8);
        }
        if (lower.startsWith("0x")) {
            return "int:" + new BigInteger(value.substring(2), 16);
        }
        if (lower.matches("[-+]?[0-9]+")) {
            return "int:" + new BigInteger(value);
        }
        try {
            final var decimal = new BigDecimal(value).stripTrailingZeros();
            // not written out: an exponent may stand for more digits than fit into the memory
            return "float:" + (decimal.signum() == 0 ? "0" : decimal.unscaledValue() + "e" + -(long) decimal.scale());
        } catch (ArithmeticException | NumberFormatException _) {
            // an exponent beyond every number: it stands for what is written
            return "float:" + lower;
        }
    }

    /// Returns the value of a scalar on one line: a plain one as written, a quoted one without its quotes and with
    /// its escapes replaced.
    ///
    /// @param text the text
    /// @param lexeme the scalar
    /// @return the value
    static String value(final String text, final Lexeme lexeme) {
        final var end = lexeme.open() ? lexeme.end() : lexeme.end() - 1;
        return switch (lexeme.kind()) {
            case SINGLE -> text.substring(lexeme.start() + 1, Math.max(end, lexeme.start() + 1)).replace("''", "'");
            case DOUBLE -> Escapes.decode(text, lexeme.start() + 1, Math.max(end, lexeme.start() + 1));
            default -> text.substring(lexeme.start(), lexeme.end());
        };
    }

    /// Writes a text as a scalar in single quotes, in which only the quote itself is doubled.
    ///
    /// @param value the text
    /// @return the scalar
    static String singleQuoted(final String value) {
        return "'" + value.replace("'", "''") + "'";
    }
}
