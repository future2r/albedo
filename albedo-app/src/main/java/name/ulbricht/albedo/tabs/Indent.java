package name.ulbricht.albedo.tabs;

import java.util.Objects;

/// How the lines of a document are indented, and who decided it.
///
/// @param unit the text of one level, such as a tab or four spaces
/// @param tabWidth the columns of a tab in the editor
/// @param source who decided the unit
public record Indent(String unit, int tabWidth, Source source) {

    /// Checks the components.
    ///
    /// @param unit the text of one level
    /// @param tabWidth the columns of a tab, at least 1
    /// @param source who decided the unit
    public Indent {
        Objects.requireNonNull(unit, "unit");
        Objects.requireNonNull(source, "source");
        if (tabWidth < 1) {
            throw new IllegalArgumentException("tabWidth < 1: " + tabWidth);
        }
    }

    /// Tells whether one level is a tab.
    ///
    /// @return `true` for tabs, `false` for spaces
    public boolean tabs() {
        return this.unit.contains("\t");
    }

    /// Who decided how a document is indented.
    public enum Source {

        /// The language of the document.
        LANGUAGE,

        /// An EditorConfig file.
        EDITOR_CONFIG,

        /// The settings of the user for every editor.
        SETTINGS,

        /// The user, for this document.
        USER
    }
}
