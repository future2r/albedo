package name.ulbricht.albedo.dialog;

import static name.ulbricht.albedo.FxTesting.onFx;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.OptionalInt;

import javafx.scene.control.DialogPane;
import javafx.scene.control.ListView;
import javafx.scene.control.Spinner;
import javafx.scene.control.TabPane;
import javafx.scene.layout.GridPane;

import name.ulbricht.albedo.Views;
import name.ulbricht.albedo.core.settings.EditorSettings;
import name.ulbricht.albedo.core.settings.IndentChoice;
import name.ulbricht.albedo.core.testing.TestLanguage;
import name.ulbricht.albedo.core.text.LineSeparator;
import name.ulbricht.albedo.dialog.FormatOptionsViewModel.Numeric;
import name.ulbricht.albedo.dialog.SettingsDialog.LanguagePage;
import name.ulbricht.albedo.dialog.SettingsDialog.Values;
import name.ulbricht.albedo.dialog.SettingsViewModel.IndentKind;
import name.ulbricht.albedo.spi.FormatSettings;
import name.ulbricht.albedo.theme.Theme;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

final class SettingsViewModelTest {

    private static final LanguagePage ALPHA = new LanguagePage("alpha", "Alpha",
            List.of(TestLanguage.UPPER, TestLanguage.WIDTH), FormatSettings.defaults(), false);
    private static final LanguagePage BETA = new LanguagePage("beta", "Beta", List.of(TestLanguage.WIDTH),
            FormatSettings.defaults().with(TestLanguage.WIDTH, 120), true);
    private static final String FAMILY = "Monospaced";
    private static final double SIZE = 12;
    private static final int TAB_WIDTH = 8;

    private Locale locale;

    @BeforeEach
    void english() {
        this.locale = Locale.getDefault();
        Locale.setDefault(Locale.ROOT);
    }

    @AfterEach
    void restore() {
        Locale.setDefault(this.locale);
    }

    @Test
    void theDefaultsAreShownAsTheValuesOfTheEditor() {
        final var model = model(defaults());
        assertEquals(FAMILY, model.fontFamilyProperty().get());
        assertEquals(SIZE, model.fontSizeProperty().get());
        assertEquals(TAB_WIDTH, model.tabWidthProperty().get());
        assertEquals(IndentKind.LANGUAGE, model.indentProperty().get());
        assertEquals(Optional.empty(), model.separatorProperty().get());
        assertEquals(Theme.SYSTEM, model.themeProperty().get());
        assertFalse(model.dirtyProperty().get());
        assertFalse(model.spacesProperty().getValue());
        assertFalse(model.indentPrescribedProperty().getValue());
        assertEquals(defaults(), model.values(), "values that equal the defaults stay empty");
    }

    @Test
    void chosenValuesAreShownAndKept() {
        final var chosen = new Values(new EditorSettings(Optional.of(LineSeparator.CRLF), OptionalInt.of(4),
                IndentChoice.spaces(2), Optional.of("Consolas"), OptionalDouble.of(14), false, true), Theme.DARK, true,
                true, Map.of("alpha", ALPHA.current(), "beta", BETA.current()));
        final var model = model(chosen);
        assertEquals("Consolas", model.fontFamilyProperty().get());
        assertEquals(14.0, model.fontSizeProperty().get());
        assertEquals(4, model.tabWidthProperty().get());
        assertEquals(IndentKind.SPACES, model.indentProperty().get());
        assertEquals(2, model.indentSizeProperty().get());
        assertEquals(List.of(false, true, true, true), List.of(model.autoCloseProperty().get(),
                model.formatOnSaveProperty().get(), model.wrapProperty().get(), model.whitespaceProperty().get()));
        assertEquals(Optional.of(LineSeparator.CRLF), model.separatorProperty().get());
        assertEquals(chosen, model.values());
        assertFalse(model.dirtyProperty().get());
    }

    @Test
    void changesCountUntilTheyAreApplied() {
        final var model = model(defaults());
        model.fontSizeProperty().set(16.0);
        model.themeProperty().set(Theme.LIGHT);
        assertTrue(model.dirtyProperty().get());
        final var applied = model.apply();
        assertEquals(OptionalDouble.of(16), applied.editor().fontSize());
        assertEquals(Theme.LIGHT, applied.theme());
        assertFalse(model.dirtyProperty().get());

        model.fontSizeProperty().set(SIZE);
        assertTrue(model.dirtyProperty().get());
        assertEquals(OptionalDouble.empty(), model.values().editor().fontSize(), "the default again");
    }

    @Test
    void theSwitchesCountUntilTheyAreApplied() {
        final var model = model(defaults());
        for (final var property : List.of(model.autoCloseProperty(), model.formatOnSaveProperty(),
                model.wrapProperty(), model.whitespaceProperty())) {
            property.set(!property.get());
            assertTrue(model.dirtyProperty().get(), property.getName());
            model.apply();
            assertFalse(model.dirtyProperty().get(), property.getName());
        }
        final var applied = model.values();
        assertEquals(List.of(false, true, true, true), List.of(applied.editor().autoClose(),
                applied.editor().formatOnSave(), applied.wrap(), applied.whitespace()));
    }

    @Test
    void theIndentationIsTabsOrANumberOfSpaces() {
        final var model = model(defaults());
        model.indentProperty().set(IndentKind.SPACES);
        model.indentSizeProperty().set(6);
        assertTrue(model.spacesProperty().getValue());
        assertTrue(model.indentPrescribedProperty().getValue());
        assertEquals(IndentChoice.spaces(6), model.values().editor().indent());
        model.indentProperty().set(IndentKind.TABS);
        assertFalse(model.spacesProperty().getValue());
        assertEquals(IndentChoice.TABS, model.values().editor().indent());
        assertEquals(IndentKind.SPACES, IndentKind.of(IndentChoice.spaces(3)));
    }

    @Test
    void theIndentationIsNotedForTheLanguageOfTheDocument() {
        final var model = model(defaults());
        assertFalse(model.indentNotedProperty(ALPHA).getValue());
        assertTrue(model.indentNotedProperty(BETA).getValue(), "the selected document prescribes it");
        assertFalse(model.indentNotedProperty(null).getValue());
        model.indentProperty().set(IndentKind.TABS);
        assertTrue(model.indentNotedProperty(ALPHA).getValue(), "the settings prescribe it");
    }

    @Test
    void aSizeRoundedByTheFieldIsStillTheDefault() {
        final var model = new SettingsViewModel(defaults(), List.of(), FAMILY, 13.333_333, TAB_WIDTH);
        model.fontSizeProperty().set(13.33);
        assertEquals(OptionalDouble.empty(), model.values().editor().fontSize());
        model.fontSizeProperty().set(13.5);
        assertEquals(OptionalDouble.of(13.5), model.values().editor().fontSize());
    }

    @Test
    void eachLanguageHasItsOwnOptions() {
        final var model = model(defaults());
        final var width = (Numeric) model.formatOptions("beta").fields().getFirst();
        assertEquals(120, width.value().get());
        width.value().set(150);
        assertTrue(model.dirtyProperty().get());
        assertEquals(FormatSettings.defaults().with(TestLanguage.WIDTH, 150), model.values().formats().get("beta"));
        assertEquals(ALPHA.current(), model.values().formats().get("alpha"));
        assertThrows(IllegalArgumentException.class, () -> model.formatOptions("gamma"));
    }

    @Test
    void theFontsKeepTheChosenOne() {
        final var model = model(defaults());
        assertEquals(List.of(FAMILY), model.fonts());
        model.fonts(List.of("Zeta Mono", "alpha mono"));
        assertEquals(List.of("alpha mono", FAMILY, "Zeta Mono"), model.fonts());
        assertEquals(FAMILY, model.fontFamilyProperty().get());
    }

    @Test
    void choicesHaveReadableNames() {
        assertEquals("Light", SettingsViewModel.label(Theme.LIGHT));
        assertEquals("CRLF – Windows", SettingsViewModel.label(Optional.of(LineSeparator.CRLF)));
        assertEquals("Like the system (" + LineSeparator.system().name() + ")",
                SettingsViewModel.label(Optional.empty()));
        assertEquals("As the language", IndentKind.LANGUAGE.label());
    }

    @Test
    void theDialogOpensOnThePageAskedFor() throws Exception {
        final var states = onFx(() -> {
            final var model = model(defaults());
            final DialogPane pane = Views.load(SettingsDialog.class,
                    new SettingsController(model, Optional.of("beta")));
            final var pages = (TabPane) pane.getContent();
            final var languages = pages.getTabs().get(2).getContent();
            final var list = (ListView<?>) languages.lookup(".settings-language-list");
            final var fields = (GridPane) languages.lookup(".format-options");
            final var note = languages.lookup(".indent-note");
            final var spaces = pages.getTabs().get(0).getContent().lookup(".settings-row .spinner");
            final var before = List.<Object>of(pages.getSelectionModel().getSelectedIndex(),
                    list.getSelectionModel().getSelectedItem(), fields.getChildren().size(), note.isVisible(),
                    spaces.isDisabled());
            list.getSelectionModel().select(0);
            final var other = List.<Object>of(fields.getChildren().size(), note.isVisible());
            model.indentProperty().set(IndentKind.SPACES);
            return List.of(before, other, List.<Object>of(note.isVisible(), spaces.isDisabled()));
        });
        assertEquals(List.of(2, BETA, 2, true, true), states.get(0), "the selected document prescribes it");
        assertEquals(List.of(3, false), states.get(1), "the options of the other language");
        assertEquals(List.of(true, false), states.get(2), "the settings prescribe it");
    }

    @Test
    void withoutAPageTheEditorComesFirst() throws Exception {
        final var states = onFx(() -> {
            final DialogPane pane = Views.load(SettingsDialog.class,
                    new SettingsController(model(defaults()), Optional.empty()));
            final var pages = (TabPane) pane.getContent();
            final var list = (ListView<?>) pages.getTabs().get(2).getContent().lookup(".settings-language-list");
            return List.of(pages.getSelectionModel().getSelectedIndex(), list.getSelectionModel().getSelectedItem());
        });
        assertEquals(List.of(0, ALPHA), states);
    }

    @Test
    void aNumberCountsAsTypedUntilItsFieldTakesIt() throws Exception {
        final var states = onFx(() -> {
            final var model = model(defaults());
            final var controller = new SettingsController(model, Optional.empty());
            final DialogPane pane = Views.load(SettingsDialog.class, controller);
            final var pages = (TabPane) pane.getContent();
            final var spinner = (Spinner<?>) pages.getTabs().get(0).getContent().lookup(".spinner");
            final var before = model.typedProperty().get();
            spinner.getEditor().setText("16");
            final var typed = List.of(model.typedProperty().get(), model.dirtyProperty().get());
            controller.commit();
            return List.of(List.of(before), typed, List.of(model.typedProperty().get(), model.dirtyProperty().get()));
        });
        assertEquals(List.of(List.of(false), List.of(true, false), List.of(false, true)), states);
    }

    private static SettingsViewModel model(final Values current) {
        return new SettingsViewModel(current, List.of(ALPHA, BETA), FAMILY, SIZE, TAB_WIDTH);
    }

    private static Values defaults() {
        return new Values(EditorSettings.DEFAULTS, Theme.SYSTEM, false, false, Map.of("alpha", ALPHA.current(),
                "beta", BETA.current()));
    }
}
