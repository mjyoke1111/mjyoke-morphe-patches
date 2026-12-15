package app.morphe.extension.newx.translation;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

import org.junit.Test;

public final class TranslatorConfigTest {
    @Test
    public void sameLanguageHandlesRegionalVariantsAndChineseScripts() {
        assertTrue(TranslatorConfig.sameTranslationLanguage("en", "en-AU"));
        assertTrue(TranslatorConfig.sameTranslationLanguage("pt", "pt-BR"));
        assertTrue(TranslatorConfig.sameTranslationLanguage("zh-CN", "zh-Hans"));
        assertTrue(TranslatorConfig.sameTranslationLanguage("zh-TW", "zh-HK"));
        assertFalse(TranslatorConfig.sameTranslationLanguage("zh-CN", "zh-TW"));
        assertFalse(TranslatorConfig.sameTranslationLanguage("zh-Hans", "zh-Hant"));
        assertFalse(TranslatorConfig.sameTranslationLanguage("zh", "zh-TW"));
        assertTrue(TranslatorConfig.sameTranslationLanguage("zh", "zh-CN"));
        assertTrue(TranslatorConfig.sameTranslationLanguage("zh", "zh"));
        assertFalse(TranslatorConfig.sameTranslationLanguage("en", "fr"));
        assertFalse(TranslatorConfig.sameTranslationLanguage(null, "en"));
    }

    @Test
    public void legacyAndroidIso639CodesCanonicalizeCleanly() {
        assertEquals("id", TranslatorConfig.primaryLanguage("in"));
        assertEquals("id", TranslatorConfig.primaryLanguage("in-ID"));
        assertEquals("he", TranslatorConfig.primaryLanguage("iw"));
        assertEquals("he", TranslatorConfig.primaryLanguage("iw-IL"));
        assertEquals("yi", TranslatorConfig.primaryLanguage("ji"));

        assertEquals("id", TranslatorConfig.normalizeLanguage("in"));
        assertEquals("id-ID", TranslatorConfig.normalizeLanguage("in_ID"));
        assertEquals("he", TranslatorConfig.normalizeLanguage("iw"));
        assertEquals("yi", TranslatorConfig.normalizeLanguage("ji"));

        assertTrue(TranslatorConfig.sameTranslationLanguage("in", "id"));
        assertTrue(TranslatorConfig.sameTranslationLanguage("iw", "he"));
        assertTrue(TranslatorConfig.sameTranslationLanguage("ji", "yi"));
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
    public void validateCustomEnforcesPerTypeRequirementsAndAllowsKeylessOpenAi() {
        TranslatorConfig.CustomProvider openai = TranslatorConfig.validateCustom(
                "id-1",
                TranslatorConfig.CustomType.OPENAI,
                " DeepSeek ",
                "https://api.deepseek.com/v1/chat/completions///",
                " deepseek-chat ",
                " sk-123 ",
                " Translate to {target} from {source} "
        );
        assertEquals("DeepSeek", openai.name);
        assertEquals("https://api.deepseek.com/v1", openai.url);
        assertEquals("deepseek-chat", openai.model);
        assertEquals("sk-123", openai.apiKey);
        assertEquals("Translate to {target} from {source}", openai.systemPrompt);

        TranslatorConfig.CustomProvider ollama = TranslatorConfig.validateCustom(
                null,
                TranslatorConfig.CustomType.OPENAI,
                "Ollama Local",
                "http://localhost:11434/v1/chat/completions",
                "qwen2.5:7b",
                ""
        );
        assertEquals("http://localhost:11434/v1", ollama.url);
        assertEquals("", ollama.apiKey);
        assertTrue(TranslatorConfig.isLocalUrl(ollama.url));
        assertFalse(TranslatorConfig.isLocalUrl("https://api.openai.com/v1"));
        assertTrue(TranslatorConfig.isLocalUrl("http://192.168.1.50:11434/v1"));
        assertTrue(TranslatorConfig.isLocalUrl("http://172.16.0.5:8000/v1"));
        assertFalse(TranslatorConfig.isLocalUrl("http://172.32.0.5:8000/v1"));

        TranslatorConfig.CustomProvider deepl = TranslatorConfig.validateCustom(
                null,
                TranslatorConfig.CustomType.DEEPL,
                "DeepL Free",
                "ignored",
                "ignored",
                "abc:fx",
                "ignored prompt"
        );
        assertNotNull(deepl.id);
        assertEquals("", deepl.url);
        assertEquals("", deepl.model);
        assertEquals("", deepl.systemPrompt);

        TranslatorConfig.CustomProvider libre = TranslatorConfig.validateCustom(
                null,
                TranslatorConfig.CustomType.LIBRETRANSLATE,
                "Self-hosted",
                "http://127.0.0.1:5000/translate/",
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
    public void excludedLanguagesParsingAndMatchingRespectChineseScripts() {
        Set<String> excluded = TranslatorConfig.parseExcludedLanguages("en, ja , zh-TW, und, ");
        assertEquals(new HashSet<>(Arrays.asList("en", "ja", "zh-TW")), excluded);
        assertTrue(TranslatorConfig.isLanguageExcluded("en-AU", excluded));
        assertTrue(TranslatorConfig.isLanguageExcluded("ja", excluded));
        assertTrue(TranslatorConfig.isLanguageExcluded("zh-HK", excluded));
        assertFalse(TranslatorConfig.isLanguageExcluded("zh-CN", excluded));
        assertFalse(TranslatorConfig.isLanguageExcluded("fr", excluded));
        assertFalse(TranslatorConfig.isLanguageExcluded(null, excluded));
    }

    @Test
    public void unicodeScriptDetectionIdentifiesForeignScriptsAndRespectsExclusions() {
        assertTrue(TranslatorConfig.hasDistinctForeignScript("こんにちは世界", "en"));
        assertTrue(TranslatorConfig.hasDistinctForeignScript("カタカナテスト", "en"));
        assertTrue(TranslatorConfig.hasDistinctForeignScript("안녕하세요 세계", "en"));
        assertTrue(TranslatorConfig.hasDistinctForeignScript("今天天气真好", "en"));
        assertTrue(TranslatorConfig.hasDistinctForeignScript("Привет мир", "en"));
        assertTrue(TranslatorConfig.hasDistinctForeignScript("مرحبا بالعالم", "en"));
        assertTrue(TranslatorConfig.hasDistinctForeignScript("नमस्ते दुनिया", "en"));
        assertTrue(TranslatorConfig.hasDistinctForeignScript("สวัสดีชาวโลก", "en"));

        // Strip URLs and @mentions so ASCII links do not mask foreign scripts or trigger translation.
        assertTrue(TranslatorConfig.hasDistinctForeignScript("https://example.com/abc @alice こんにちは", "en"));
        assertFalse(TranslatorConfig.hasDistinctForeignScript("https://example.com/abc @alice 12345!", "en"));
        assertFalse(TranslatorConfig.hasDistinctForeignScript("Hello world from X", "en"));

        // Japanese with kana is distinct from Chinese even when Han characters are present.
        assertTrue(TranslatorConfig.hasDistinctForeignScript("今日は東京の天気が良い", "zh-CN"));
        assertFalse(TranslatorConfig.hasDistinctForeignScript(
                "今日は東京の天気が良い", "zh-CN", Collections.singleton("ja")));
        assertTrue(TranslatorConfig.hasDistinctForeignScript(
                "今日は東京の天気が良い", "en", Collections.singleton("zh-CN")));
        assertFalse(TranslatorConfig.hasDistinctForeignScript(
                "今天天气真好", "en", Collections.singleton("zh-CN")));
    }

    @Test
    public void displayLanguageNameFormatsPresetsAndCustomTags() {
        assertEquals("Device language", TranslatorConfig.displayLanguageName(""));
        assertEquals("Japanese", TranslatorConfig.displayLanguageName("ja"));
        String bengali = TranslatorConfig.displayLanguageName("bn");
        assertTrue(bengali.contains("bn"));
    }
}
