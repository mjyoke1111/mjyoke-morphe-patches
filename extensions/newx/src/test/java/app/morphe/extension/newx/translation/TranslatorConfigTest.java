package app.morphe.extension.newx.translation;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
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

    @Test
    public void normalizeLanguageFiltersNonLinguisticXCodes() {
        assertNull(TranslatorConfig.normalizeLanguage("und"));
        assertNull(TranslatorConfig.normalizeLanguage("zxx"));
        assertNull(TranslatorConfig.normalizeLanguage("qme"));
        assertNull(TranslatorConfig.normalizeLanguage("qam"));
        assertNull(TranslatorConfig.normalizeLanguage("qht"));
        assertNull(TranslatorConfig.normalizeLanguage("qst"));
        assertNull(TranslatorConfig.normalizeLanguage("art"));
        assertNull(TranslatorConfig.normalizeLanguage("   "));
        assertEquals("pt-BR", TranslatorConfig.normalizeLanguage("pt_BR"));
        assertEquals("bn", TranslatorConfig.normalizeLanguage("bn"));
    }

    @Test
    public void validateCustomEnforcesPerTypeRequirements() {
        TranslatorConfig.CustomProvider openai = TranslatorConfig.validateCustom(
                "id-1",
                TranslatorConfig.CustomType.OPENAI,
                " DeepSeek ",
                "https://api.deepseek.com///",
                " deepseek-chat ",
                " sk-123 "
        );
        assertEquals("DeepSeek", openai.name);
        assertEquals("https://api.deepseek.com", openai.url);
        assertEquals("deepseek-chat", openai.model);
        assertEquals("sk-123", openai.apiKey);

        TranslatorConfig.CustomProvider deepl = TranslatorConfig.validateCustom(
                null,
                TranslatorConfig.CustomType.DEEPL,
                "DeepL Free",
                "ignored",
                "ignored",
                "abc:fx"
        );
        assertNotNull(deepl.id);
        assertEquals("", deepl.url);
        assertEquals("", deepl.model);

        TranslatorConfig.CustomProvider libre = TranslatorConfig.validateCustom(
                null,
                TranslatorConfig.CustomType.LIBRETRANSLATE,
                "Self-hosted",
                "http://127.0.0.1:5000/",
                "",
                ""
        );
        assertEquals("http://127.0.0.1:5000", libre.url);

        assertThrows(IllegalArgumentException.class, () -> TranslatorConfig.validateCustom(
                null, TranslatorConfig.CustomType.OPENAI, "", "https://example.com", "m", "k"));
        assertThrows(IllegalArgumentException.class, () -> TranslatorConfig.validateCustom(
                null, TranslatorConfig.CustomType.OPENAI, "N", "ftp://bad", "m", "k"));
        assertThrows(IllegalArgumentException.class, () -> TranslatorConfig.validateCustom(
                null, TranslatorConfig.CustomType.OPENAI, "N", "https://example.com", "", "k"));
        assertThrows(IllegalArgumentException.class, () -> TranslatorConfig.validateCustom(
                null, TranslatorConfig.CustomType.DEEPL, "N", "", "", ""));
    }

    @Test
    public void displayLanguageNameFormatsPresetsAndCustomTags() {
        assertEquals("Device language", TranslatorConfig.displayLanguageName(""));
        assertEquals("Japanese", TranslatorConfig.displayLanguageName("ja"));
        String bengali = TranslatorConfig.displayLanguageName("bn");
        assertTrue(bengali.contains("bn"));
    }
}
