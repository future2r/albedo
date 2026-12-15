package name.ulbricht.albedo.core.settings;

import java.util.Optional;

/// How the user wants lines to be indented in every document, unless an EditorConfig file or a choice for the
/// document says otherwise: as the language of the document does, with tabs, or with a number of spaces.
public sealed interface IndentChoice {

    /// The fewest spaces of one level.
    int MIN_SPACES = 1;

    /// The most spaces of one level.
    int MAX_SPACES = EditorSettings.MAX_TAB_WIDTH;

    /// Indent as the language of the document does.
    IndentChoice LANGUAGE = new FollowLanguage();

    /// Indent with tabs.
    IndentChoice TABS = new Tabs();

    /// Returns the choice of a number of spaces.
    ///
    /// @param count the spaces of one level, from [#MIN_SPACES] to [#MAX_SPACES]
    /// @return the choice
    /// @throws IllegalArgumentException if the number is out of range
    static IndentChoice spaces(final int count) {
        return new Spaces(count);
    }

    /// Returns the text of one level.
    ///
    /// @return the text, such as a tab or four spaces; empty to indent as the language does
    Optional<String> unit();

    /// Indent as the language of the document does.
    record FollowLanguage() implements IndentChoice {

        @Override
        public Optional<String> unit() {
            return Optional.empty();
        }
    }

    /// Indent with tabs.
    record Tabs() implements IndentChoice {

        @Override
        public Optional<String> unit() {
            return Optional.of("\t");
        }
    }

    /// Indent with spaces.
    ///
    /// @param count the spaces of one level
    record Spaces(int count) implements IndentChoice {

        /// Checks the number.
        ///
        /// @param count the spaces of one level, from [#MIN_SPACES] to [#MAX_SPACES]
        public Spaces {
            if (count < MIN_SPACES || count > MAX_SPACES) {
                throw new IllegalArgumentException("Spaces out of range: " + count);
            }
        }

        @Override
        public Optional<String> unit() {
            return Optional.of(" ".repeat(this.count));
        }
    }
}
