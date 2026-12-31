package md.dankert.dankertcraft.config;

import org.junit.Test;

import java.util.Locale;

import static org.junit.Assert.assertEquals;

public class ConfigManagerLanguageTest {

    @Test
    public void detectsRussianSystemLanguage() {
        assertEquals(ConfigManager.LANGUAGE_RUSSIAN,
                ConfigManager.detectSystemLanguage(Locale.forLanguageTag(ConfigManager.LANGUAGE_RUSSIAN)));
    }

    @Test
    public void detectsEnglishSystemLanguage() {
        assertEquals(ConfigManager.LANGUAGE_ENGLISH,
                ConfigManager.detectSystemLanguage(Locale.forLanguageTag(ConfigManager.LANGUAGE_ENGLISH)));
    }

    @Test
    public void fallsBackToEnglishForOtherSystemLanguages() {
        assertEquals(ConfigManager.LANGUAGE_ENGLISH,
                ConfigManager.detectSystemLanguage(Locale.GERMAN));
    }

    @Test
    public void fallsBackToEnglishForMissingSystemLocale() {
        assertEquals(ConfigManager.LANGUAGE_ENGLISH,
                ConfigManager.detectSystemLanguage(null));
    }
}
