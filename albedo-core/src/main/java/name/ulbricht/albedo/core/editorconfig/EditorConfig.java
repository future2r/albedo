package name.ulbricht.albedo.core.editorconfig;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;

import name.ulbricht.albedo.core.settings.EditorSettings;
import name.ulbricht.albedo.core.text.Encoding;
import name.ulbricht.albedo.core.text.LineSeparator;

/// The EditorConfig properties that apply to one file, as [EditorConfigLookup] finds them.
///
/// Only the properties Albedo knows are read from the values; a value Albedo does not understand counts as not
/// set, and so does a width of more than [EditorSettings#MAX_TAB_WIDTH] columns. Every value is kept, though, so the
/// user can see what applies.
///
/// @param values the properties by their keys in lower case, in the order they were set; `unset` values are left
///     out
/// @param sources the EditorConfig files that set at least one property, the one farthest away first
public record EditorConfig(Map<String, String> values, List<Path> sources) {

    /// No EditorConfig file applies.
    public static final EditorConfig NONE = new EditorConfig(Map.of(), List.of());

    // the spaces of one level in place of a tab when nothing else gives their number
    private static final int DEFAULT_SPACES = 4;

    /// Copies the components.
    ///
    /// @param values the properties
    /// @param sources the files
    public EditorConfig {
        values = Collections.unmodifiableMap(new LinkedHashMap<>(values));
        sources = List.copyOf(sources);
    }

    /// Tells whether no property applies.
    ///
    /// @return `true` if there are no properties
    public boolean isEmpty() {
        return this.values.isEmpty();
    }

    /// Returns how lines are indented: `indent_style`.
    ///
    /// @return the style; empty if it is not set or not known
    public Optional<IndentStyle> indentStyle() {
        return value("indent_style").flatMap(value -> switch (value) {
            case "space" -> Optional.of(IndentStyle.SPACE);
            case "tab" -> Optional.of(IndentStyle.TAB);
            default -> Optional.empty();
        });
    }

    /// Returns the columns of one level of indentation: `indent_size`, or `tab_width` if it is `tab`.
    ///
    /// @return the columns; empty if they are not set or not valid
    public OptionalInt indentSize() {
        final var size = value("indent_size");
        if (size.filter("tab"::equals).isPresent()) {
            return number("tab_width");
        }
        return number("indent_size");
    }

    /// Returns the columns of a tab: `tab_width`, or `indent_size` if only that is set.
    ///
    /// @return the columns; empty if they are not set or not valid
    public OptionalInt tabWidth() {
        final var width = number("tab_width");
        return width.isPresent() ? width : number("indent_size");
    }

    /// Returns the text of one level of indentation, from `indent_style` and `indent_size`. Without a style the
    /// size changes only an indentation of spaces; with spaces but without a size the unit of the language stays,
    /// if it is made of spaces.
    ///
    /// @param languageUnit the unit the language uses otherwise
    /// @return the unit; empty if the EditorConfig files say nothing about it
    public Optional<String> indentUnit(final String languageUnit) {
        return indentUnit(languageUnit, DEFAULT_SPACES);
    }

    /// Returns the text of one level of indentation like [#indentUnit(String)], with the spaces that take the place
    /// of a tab when the files name spaces but no size and set no width of a tab.
    ///
    /// @param languageUnit the unit used otherwise
    /// @param spaces the spaces of one level in place of a tab of the unit used otherwise
    /// @return the unit; empty if the EditorConfig files say nothing about it
    public Optional<String> indentUnit(final String languageUnit, final int spaces) {
        final var style = indentStyle();
        final var size = indentSize();
        if (style.isPresent() && style.get() == IndentStyle.TAB) {
            return Optional.of("\t");
        }
        if (style.isPresent()) {
            if (size.isPresent()) {
                return Optional.of(" ".repeat(size.getAsInt()));
            }
            return Optional.of(languageUnit.contains("\t") ? " ".repeat(tabWidth().orElse(spaces)) : languageUnit);
        }
        if (size.isPresent() && !languageUnit.contains("\t")) {
            return Optional.of(" ".repeat(size.getAsInt()));
        }
        return Optional.empty();
    }

    /// Returns the charset: `charset`. A file in UTF-16 starts with a byte order mark.
    ///
    /// @return the encoding; empty if it is not set or not known
    public Optional<Encoding> charset() {
        return value("charset").flatMap(value -> switch (value) {
            case "latin1" -> Optional.of(new Encoding(StandardCharsets.ISO_8859_1, false));
            case "utf-8" -> Optional.of(Encoding.UTF_8);
            case "utf-8-bom" -> Optional.of(new Encoding(StandardCharsets.UTF_8, true));
            case "utf-16be" -> Optional.of(new Encoding(StandardCharsets.UTF_16BE, true));
            case "utf-16le" -> Optional.of(new Encoding(StandardCharsets.UTF_16LE, true));
            default -> Optional.empty();
        });
    }

    /// Returns the line separator: `end_of_line`.
    ///
    /// @return the separator; empty if it is not set or not known
    public Optional<LineSeparator> endOfLine() {
        return value("end_of_line").flatMap(value -> switch (value) {
            case "lf" -> Optional.of(LineSeparator.LF);
            case "crlf" -> Optional.of(LineSeparator.CRLF);
            case "cr" -> Optional.of(LineSeparator.CR);
            default -> Optional.empty();
        });
    }

    /// Tells whether a file ends with a line separator: `insert_final_newline`.
    ///
    /// @return the flag; empty if it is not set or not known
    public Optional<Boolean> insertFinalNewline() {
        return flag("insert_final_newline");
    }

    /// Tells whether white space at the end of lines is removed: `trim_trailing_whitespace`.
    ///
    /// @return the flag; empty if it is not set or not known
    public Optional<Boolean> trimTrailingWhitespace() {
        return flag("trim_trailing_whitespace");
    }

    private Optional<String> value(final String key) {
        return Optional.ofNullable(this.values.get(key)).map(value -> value.toLowerCase(Locale.ROOT));
    }

    private Optional<Boolean> flag(final String key) {
        return value(key).flatMap(value -> switch (value) {
            case "true" -> Optional.of(true);
            case "false" -> Optional.of(false);
            default -> Optional.empty();
        });
    }

    private OptionalInt number(final String key) {
        final var value = value(key);
        if (value.isEmpty() || !value.get().matches("\\d{1,3}")) {
            return OptionalInt.empty();
        }
        final var number = Integer.parseInt(value.get());
        return EditorSettings.validTabWidth(number) ? OptionalInt.of(number) : OptionalInt.empty();
    }

    /// How lines are indented.
    public enum IndentStyle {

        /// With spaces.
        SPACE,

        /// With tabs.
        TAB
    }
}
