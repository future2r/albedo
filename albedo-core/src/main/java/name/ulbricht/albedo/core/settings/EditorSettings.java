package name.ulbricht.albedo.core.settings;

import java.util.Objects;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.OptionalInt;

import name.ulbricht.albedo.core.text.LineSeparator;

/// What the user chose for every editor: the line separator of new files, the width of a tab, the indentation, the
/// font and whether brackets and quotes are closed as they are typed. A value that is empty is the default of the
/// editor or of the system; EditorConfig files and a choice for one document come before these values.
///
/// @param newFileSeparator the line separator of a new file; empty for the one of the system
/// @param tabWidth the columns of a tab, from [#MIN_TAB_WIDTH] to [#MAX_TAB_WIDTH]; empty for the default of the
///     editor
/// @param indent how lines are indented
/// @param fontFamily the family of the font; empty for the default of the editor
/// @param fontSize the size of the font in points, from [#MIN_FONT_SIZE] to [#MAX_FONT_SIZE]; empty for the
///     default of the editor
/// @param autoClose whether brackets and quotes are closed as they are typed
public record EditorSettings(Optional<LineSeparator> newFileSeparator, OptionalInt tabWidth, IndentChoice indent,
        Optional<String> fontFamily, OptionalDouble fontSize, boolean autoClose) {

    /// The smallest width of a tab.
    public static final int MIN_TAB_WIDTH = 1;

    /// The largest width of a tab.
    public static final int MAX_TAB_WIDTH = 32;

    /// The smallest size of the font.
    public static final double MIN_FONT_SIZE = 6;

    /// The largest size of the font.
    public static final double MAX_FONT_SIZE = 72;

    /// Nothing chosen: every value is the default of the editor or of the system, and lines are indented as the
    /// language does; brackets and quotes are closed.
    public static final EditorSettings DEFAULTS = new EditorSettings(Optional.empty(), OptionalInt.empty(),
            IndentChoice.LANGUAGE, Optional.empty(), OptionalDouble.empty(), true);

    /// Checks the values.
    ///
    /// @param newFileSeparator the line separator of a new file
    /// @param tabWidth the columns of a tab
    /// @param indent how lines are indented
    /// @param fontFamily the family of the font, not blank
    /// @param fontSize the size of the font
    /// @param autoClose whether brackets and quotes are closed
    /// @throws IllegalArgumentException if a value is out of range
    public EditorSettings {
        Objects.requireNonNull(newFileSeparator, "newFileSeparator");
        Objects.requireNonNull(tabWidth, "tabWidth");
        Objects.requireNonNull(indent, "indent");
        Objects.requireNonNull(fontFamily, "fontFamily");
        Objects.requireNonNull(fontSize, "fontSize");
        if (tabWidth.isPresent() && !validTabWidth(tabWidth.getAsInt())) {
            throw new IllegalArgumentException("Tab width out of range: " + tabWidth.getAsInt());
        }
        if (fontFamily.isPresent() && fontFamily.get().isBlank()) {
            throw new IllegalArgumentException("Blank font family");
        }
        if (fontSize.isPresent() && !validFontSize(fontSize.getAsDouble())) {
            throw new IllegalArgumentException("Font size out of range: " + fontSize.getAsDouble());
        }
    }

    /// Creates settings that close brackets and quotes as they are typed.
    ///
    /// @param newFileSeparator the line separator of a new file
    /// @param tabWidth the columns of a tab
    /// @param indent how lines are indented
    /// @param fontFamily the family of the font, not blank
    /// @param fontSize the size of the font
    /// @throws IllegalArgumentException if a value is out of range
    public EditorSettings(final Optional<LineSeparator> newFileSeparator, final OptionalInt tabWidth,
            final IndentChoice indent, final Optional<String> fontFamily, final OptionalDouble fontSize) {
        this(newFileSeparator, tabWidth, indent, fontFamily, fontSize, true);
    }

    /// Returns the settings with brackets and quotes closed or not.
    ///
    /// @param closing whether they are closed as they are typed
    /// @return the new settings
    public EditorSettings withAutoClose(final boolean closing) {
        return new EditorSettings(this.newFileSeparator, this.tabWidth, this.indent, this.fontFamily, this.fontSize,
                closing);
    }

    /// Tells whether a width of a tab is in range.
    ///
    /// @param columns the columns
    /// @return `true` from [#MIN_TAB_WIDTH] to [#MAX_TAB_WIDTH]
    public static boolean validTabWidth(final int columns) {
        return columns >= MIN_TAB_WIDTH && columns <= MAX_TAB_WIDTH;
    }

    /// Tells whether a size of the font is in range.
    ///
    /// @param size the size in points
    /// @return `true` from [#MIN_FONT_SIZE] to [#MAX_FONT_SIZE]
    public static boolean validFontSize(final double size) {
        return size >= MIN_FONT_SIZE && size <= MAX_FONT_SIZE;
    }

    /// Returns the line separator a new file gets when no EditorConfig file names one.
    ///
    /// @return the chosen separator, or the one of the system
    public LineSeparator separatorOfNewFiles() {
        return this.newFileSeparator.orElseGet(LineSeparator::system);
    }
}
