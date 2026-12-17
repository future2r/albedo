package name.ulbricht.albedo.lang.properties;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;

final class BundlesTest {

    @Test
    void theLocaleIsCutOffTheBaseName() {
        assertEquals(Optional.of("messages"), Bundles.baseName("messages.properties"));
        assertEquals(Optional.of("messages"), Bundles.baseName("messages_de.properties"));
        assertEquals(Optional.of("messages"), Bundles.baseName("messages_de_CH.properties"));
        assertEquals(Optional.of("messages"), Bundles.baseName("messages_zh_Hant_TW.properties"));
        assertEquals(Optional.of("messages"), Bundles.baseName("messages_es_419.properties"));
        assertEquals(Optional.of("x"), Bundles.baseName("x_de_DE_POSIX.properties"));
        assertEquals(Optional.of("x"), Bundles.baseName("x_de__POSIX.properties"));
        assertEquals(Optional.of("my_texts"), Bundles.baseName("my_texts_fr.properties"));
        assertEquals(Optional.of("messages"), Bundles.baseName("messages_fil.properties"), "three letters");
        assertEquals(Optional.of("messages"), Bundles.baseName("messages_yue_HK.properties"));
    }

    @Test
    void whatIsNoLocaleStaysInTheBaseName() {
        assertEquals(Optional.of("app_config"), Bundles.baseName("app_config.properties"));
        assertEquals(Optional.of("my_de_file"), Bundles.baseName("my_de_file.properties"));
        assertEquals(Optional.of("de"), Bundles.baseName("de.properties"));
        assertEquals(Optional.of("app_log"), Bundles.baseName("app_log.properties"), "three letters, but no language");
        assertEquals(Optional.of("x_de_"), Bundles.baseName("x_de_.properties"));
        assertEquals(Optional.empty(), Bundles.baseName("messages.txt"));
        assertEquals(Optional.empty(), Bundles.baseName(".properties"));
    }

    @Test
    void theFileOfTheLanguageIsFoundForACountry() {
        final var files = List.of("m.properties", "m_de.properties", "m_zh_Hant.properties", "m_fr_FR.properties");
        assertTrue(Bundles.hasLanguageFile("m_de_CH.properties", files));
        assertTrue(Bundles.hasLanguageFile("m_de__POSIX.properties", files));
        assertTrue(Bundles.hasLanguageFile("m_zh_Hant_TW.properties", files));
        assertFalse(Bundles.hasLanguageFile("m_zh_Hant.properties", files), "no country");
        assertFalse(Bundles.hasLanguageFile("m_de.properties", files), "the file of the language itself");
        assertFalse(Bundles.hasLanguageFile("m.properties", files));
        assertFalse(Bundles.hasLanguageFile("m_fr_FR.properties", files), "no file for French");
    }

    @Test
    void theOtherFilesOfABundleShareItsBaseName() {
        final var siblings = List.of("app_config.properties", "messages.properties", "messages_de.properties",
                "messages_en.txt", "messages_fr.properties", "other_de.properties");
        assertEquals(List.of("messages.properties", "messages_fr.properties"),
                Bundles.others("messages_de.properties", siblings));
        assertEquals(List.of(), Bundles.others("app_config.properties", siblings), "alone");
        assertEquals(List.of(), Bundles.others("notes.txt", siblings), "no Properties file");
    }
}
