package name.ulbricht.albedo.status;

/// An entry of the menu of a field of the status bar: the view model describes it, the controller makes a menu
/// item of it.
///
/// @param kind what kind of item it is
/// @param text the text, empty for a separator
/// @param selected whether a check or radio item is selected
/// @param disabled whether the item cannot be chosen
/// @param styleClass a style class of the item, empty for none
/// @param literal whether an underscore in the text is shown as it is instead of marking a mnemonic
/// @param action what choosing the item does
record MenuEntry(Kind kind, String text, boolean selected, boolean disabled, String styleClass, boolean literal,
        Runnable action) {

    /// The kinds of items.
    enum Kind {

        /// A plain item.
        PLAIN,

        /// An item with a check mark.
        CHECK,

        /// One of a group of items of which one is selected.
        RADIO,

        /// A line between items.
        SEPARATOR
    }

    /// Returns a plain item.
    ///
    /// @param text the text
    /// @param action what choosing it does
    /// @return the entry
    static MenuEntry plain(final String text, final Runnable action) {
        return new MenuEntry(Kind.PLAIN, text, false, false, "", false, action);
    }

    /// Returns an item with a check mark.
    ///
    /// @param text the text
    /// @param selected whether it is checked
    /// @param action what choosing it does
    /// @return the entry
    static MenuEntry check(final String text, final boolean selected, final Runnable action) {
        return new MenuEntry(Kind.CHECK, text, selected, false, "", false, action);
    }

    /// Returns one of a group of items of which one is selected.
    ///
    /// @param text the text
    /// @param selected whether it is the selected one
    /// @param action what choosing it does
    /// @return the entry
    static MenuEntry radio(final String text, final boolean selected, final Runnable action) {
        return new MenuEntry(Kind.RADIO, text, selected, false, "", false, action);
    }

    /// Returns a line between items.
    ///
    /// @return the entry
    static MenuEntry separator() {
        return new MenuEntry(Kind.SEPARATOR, "", false, false, "", false, () -> { });
    }

    /// Returns this entry, disabled or not.
    ///
    /// @param disable whether it cannot be chosen
    /// @return the entry
    MenuEntry disabled(final boolean disable) {
        return new MenuEntry(this.kind, this.text, this.selected, disable, this.styleClass, this.literal, this.action);
    }

    /// Returns this entry with a style class.
    ///
    /// @param style the style class
    /// @return the entry
    MenuEntry styled(final String style) {
        return new MenuEntry(this.kind, this.text, this.selected, this.disabled, style, this.literal, this.action);
    }

    /// Returns this entry with a text that is shown as it is, for text from a file or a plugin.
    ///
    /// @return the entry
    MenuEntry verbatim() {
        return new MenuEntry(this.kind, this.text, this.selected, this.disabled, this.styleClass, true, this.action);
    }
}
