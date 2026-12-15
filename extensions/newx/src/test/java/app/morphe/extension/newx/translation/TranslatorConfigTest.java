package app.morphe.extension.newx.translation;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public final class TranslatorConfigTest {
    @Test
    public void sameLanguageHandlesRegionalVariantsAndChineseScripts() {
        assertTrue(TranslatorConfig.sameTranslationLanguage("en", "en-AU"));
        assertTrue(TranslatorConfig.sameTranslationLanguage("pt", "pt-BR"));
        assertTrue(TranslatorConfig.sameTranslationLanguage("zh-CN", "zh-Hans"));
        assertTrue(TranslatorConfig.sameTranslationLanguage("zh-TW", "zh-HK"));
        assertFalse(TranslatorConfig.sameTranslationLanguage("zh-Hans", "zh-Hant"));
        assertFalse(TranslatorConfig.sameTranslationLanguage("en", "fr"));
        assertFalse(TranslatorConfig.sameTranslationLanguage(null, "en"));
    }
}
