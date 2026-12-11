package name.ulbricht.albedo.status;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import javafx.scene.control.CheckMenuItem;
import javafx.scene.control.MenuItem;
import javafx.scene.control.SeparatorMenuItem;
import javafx.scene.control.Tooltip;

import name.ulbricht.albedo.Messages;
import name.ulbricht.albedo.core.language.LanguageChoice;
import name.ulbricht.albedo.spi.Language;
import name.ulbricht.albedo.tabs.EditorTab;
import name.ulbricht.albedo.tabs.EditorTabs;

/// The language of the selected document; its menu makes another language, or plain text, the user's choice.
///
/// A language that was only detected from the content is shown in italics with a tooltip; choosing it in the
/// menu makes it the user's choice.
final class LanguageField extends MenuField {

    /// The style class of a language that was detected from the content.
    static final String DETECTED = "detected";

    private final Tooltip detected = new Tooltip(Messages.get("status.language.detected"));

    LanguageField(final EditorTabs tabs) {
        super(() -> items(tabs));
        final var selected = tabs.selectedProperty();
        visibleProperty().bind(selected.isNotNull());
        managedProperty().bind(visibleProperty());
        final var language = selected.flatMap(EditorTab::languageProperty);
        textProperty().bind(language.map(LanguageField::text).orElse(""));
        language.subscribe(choice -> {
            final var guess = choice instanceof LanguageChoice.ByContent;
            if (guess && !getStyleClass().contains(DETECTED)) {
                getStyleClass().add(DETECTED);
            } else if (!guess) {
                getStyleClass().remove(DETECTED);
            }
            setTooltip(guess ? this.detected : null);
        });
    }

    /// Returns the text of the field: the name of the language, or plain text.
    ///
    /// @param choice the language of the document
    /// @return the text
    static String text(final LanguageChoice choice) {
        return choice.language().map(Language::displayName).orElseGet(() -> Messages.get("status.language.plain"));
    }

    /// Returns the menu: plain text and every language, the current one checked.
    ///
    /// @param tabs the open documents
    /// @return the items
    static List<MenuItem> items(final EditorTabs tabs) {
        final var tab = tabs.selectedProperty().get();
        if (tab == null) {
            return List.of();
        }
        final var current = tab.document().language().language();
        final var items = new ArrayList<MenuItem>();
        items.add(item(tabs, tab, Optional.empty(), current));
        if (!tabs.languages().isEmpty()) {
            items.add(new SeparatorMenuItem());
        }
        for (final var language : tabs.languages()) {
            items.add(item(tabs, tab, Optional.of(language), current));
        }
        return items;
    }

    private static MenuItem item(final EditorTabs tabs, final EditorTab tab, final Optional<Language> language,
            final Optional<Language> current) {
        final var item = new CheckMenuItem(language.map(Language::displayName)
                .orElseGet(() -> Messages.get("status.language.plain")));
        item.setSelected(language.equals(current));
        item.setOnAction(_ -> tabs.chooseLanguage(tab, language));
        return item;
    }
}
