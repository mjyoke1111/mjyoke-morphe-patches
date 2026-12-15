package app.morphe.extension.newx.translation;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import java.io.IOException;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import app.morphe.extension.newx.translation.TranslatorConfig.CustomProvider;
import app.morphe.extension.newx.translation.TranslatorConfig.CustomType;

public final class ProviderHelpersTest {
    @Test
    public void deeplMapsNorwegianLegacyCodesAndBuildsBatchJson() throws Exception {
        assertEquals("NB", DeepLProvider.deeplTarget("no"));
        assertEquals("NB", DeepLProvider.deeplTarget("nb"));
        assertEquals("ID", DeepLProvider.deeplTarget("in"));
        assertEquals("HE", DeepLProvider.deeplTarget("iw"));
        assertEquals("EN-US", DeepLProvider.deeplTarget("en"));
        assertEquals("EN-GB", DeepLProvider.deeplTarget("en-GB"));
        assertEquals("PT-BR", DeepLProvider.deeplTarget("pt"));
        assertEquals("PT-PT", DeepLProvider.deeplTarget("pt-PT"));
        assertEquals("ZH-HANS", DeepLProvider.deeplTarget("zh-CN"));
        assertEquals("ZH-HANT", DeepLProvider.deeplTarget("zh-TW"));
        assertEquals("ZH-HANT", DeepLProvider.deeplTarget("zh-HK"));

        assertEquals("NB", DeepLProvider.deeplSource("no"));
        assertEquals("ID", DeepLProvider.deeplSource("in-ID"));
        assertEquals("JA", DeepLProvider.deeplSource("ja"));
        assertNull(DeepLProvider.deeplSource("hi"));
        assertNull(DeepLProvider.deeplSource("tl"));
        assertNull(DeepLProvider.deeplSource("und"));
        assertNull(DeepLProvider.deeplSource(null));

        JSONObject body = DeepLProvider.buildRequestBody(Arrays.asList("Hola", "Mundo"), "ES", "en-GB");
        JSONArray texts = body.getJSONArray("text");
        assertEquals(2, texts.length());
        assertEquals("Hola", texts.getString(0));
        assertEquals("Mundo", texts.getString(1));
        assertEquals("EN-GB", body.getString("target_lang"));
        assertEquals("ES", body.getString("source_lang"));

        JSONObject autoSourceBody = DeepLProvider.buildRequestBody(Collections.singletonList("Hi"), null, "no");
        assertFalse(autoSourceBody.has("source_lang"));
        assertEquals("NB", autoSourceBody.getString("target_lang"));

        DeepLProvider provider = new DeepLProvider(
                new CustomProvider("d1", CustomType.DEEPL, "DeepL", "", "", "key:fx")
        );
        assertTrue(provider.supportsNativeBatch());
        List<TranslationResult> parsed = provider.parseBatchResponse(
                "{\"translations\":[{\"text\":\"Hello\",\"detected_source_language\":\"ES\"},"
                        + "{\"text\":\"World\",\"detected_source_language\":null}]}",
                2
        );
        assertEquals(2, parsed.size());
        assertEquals("Hello", parsed.get(0).text);
        assertEquals("es", parsed.get(0).sourceLanguage);
        assertEquals("World", parsed.get(1).text);
        assertNull(parsed.get(1).sourceLanguage);
    }

    @Test
    public void openAiOmitsTemperatureForReasoningModelsAndStripsThinkTags() throws Exception {
        assertTrue(OpenAiCompatibleProvider.isReasoningModel("o1"));
        assertTrue(OpenAiCompatibleProvider.isReasoningModel("o1-mini"));
        assertTrue(OpenAiCompatibleProvider.isReasoningModel("o3"));
        assertTrue(OpenAiCompatibleProvider.isReasoningModel("o3-mini"));
        assertTrue(OpenAiCompatibleProvider.isReasoningModel("o4-mini"));
        assertTrue(OpenAiCompatibleProvider.isReasoningModel("gpt-5"));
        assertTrue(OpenAiCompatibleProvider.isReasoningModel("gpt-5-mini"));
        assertTrue(OpenAiCompatibleProvider.isReasoningModel("openai/o3-mini"));
        assertTrue(OpenAiCompatibleProvider.isReasoningModel("openai/gpt-5"));

        assertFalse(OpenAiCompatibleProvider.isReasoningModel("gpt-4o-mini"));
        assertFalse(OpenAiCompatibleProvider.isReasoningModel("deepseek-chat"));
        assertFalse(OpenAiCompatibleProvider.isReasoningModel("qwen2.5:7b"));
        assertFalse(OpenAiCompatibleProvider.isReasoningModel("o100-custom"));

        OpenAiCompatibleProvider reasoning = new OpenAiCompatibleProvider(new CustomProvider(
                "r1",
                CustomType.OPENAI,
                "Reasoning",
                "https://api.openai.com/v1",
                "o3-mini",
                "sk-test",
                "Translate cleanly from {source} into {target}."
        ));
        JSONObject reasoningBody = reasoning.buildRequestBody("こんにちは", "ja", "en");
        assertFalse(reasoningBody.has("temperature"));
        String systemContent = reasoningBody.getJSONArray("messages").getJSONObject(0).getString("content");
        assertEquals("Translate cleanly from Japanese into English.", systemContent);

        OpenAiCompatibleProvider standard = new OpenAiCompatibleProvider(new CustomProvider(
                "s1",
                CustomType.OPENAI,
                "Standard",
                "https://api.openai.com/v1",
                "gpt-4o-mini",
                "sk-test"
        ));
        JSONObject standardBody = standard.buildRequestBody("こんにちは", "ja", "en");
        assertTrue(standardBody.has("temperature"));
        assertEquals(0, standardBody.getInt("temperature"));

        assertEquals(
                "Hello world",
                OpenAiCompatibleProvider.stripReasoningTags("<think>\nstep 1\nstep 2\n</think>\n\nHello world")
        );
        assertEquals(
                "Final answer",
                OpenAiCompatibleProvider.stripReasoningTags("<think>a</think> <think>b</think> Final answer")
        );

        TranslationResult parsed = standard.parseResponse(
                "{\"choices\":[{\"message\":{\"content\":\"<think>thinking</think>\\nHello!\"}}]}"
        );
        assertEquals("Hello!", parsed.text);

        assertThrows(IOException.class, () -> standard.parseResponse(
                "{\"choices\":[{\"message\":{\"content\":null}}]}"
        ));
    }

    @Test
    public void googleUsesPostEndpointCjkSentenceBoundariesAndNullSafeJson() throws Exception {
        String url = GoogleProvider.buildEndpointUrl("auto", "en");
        assertTrue(url.contains("dt=t"));
        assertFalse(url.contains("dt=bd"));
        assertFalse(url.contains("q="));

        String cjk = "これは最初の文です。これは二番目の文です！質問ですか？";
        int firstSplit = GoogleProvider.findSentenceBoundary(cjk, 0, 12);
        assertEquals(10, firstSplit);
        assertEquals("これは最初の文です。", cjk.substring(0, firstSplit));

        String multiline = "First line\nSecond line";
        int newlineSplit = GoogleProvider.findSentenceBoundary(multiline, 0, 14);
        assertEquals(10, newlineSplit);

        TranslationResult parsed = GoogleProvider.parseResponse(
                "{\"sentences\":[{\"trans\":\"Hello \"},{\"trans\":\"world\"}],\"src\":null}"
        );
        assertEquals("Hello world", parsed.text);
        assertNull(parsed.sourceLanguage);
    }

    @Test
    public void libreTranslateAndFxTwitterAvoidLiteralNullStrings() throws Exception {
        LibreTranslateProvider libre = new LibreTranslateProvider(new CustomProvider(
                "l1", CustomType.LIBRETRANSLATE, "Libre", "http://localhost:5000", "", ""
        ));
        TranslationResult libreResult = libre.parseResponse(
                "{\"translatedText\":\"Hello\",\"detectedLanguage\":{\"language\":null}}"
        );
        assertEquals("Hello", libreResult.text);
        assertNull(libreResult.sourceLanguage);

        TranslationResult fxResult = FxTwitterProvider.parseResponse(
                "{\"tweet\":{\"translation\":{\"text\":\"Hello\",\"source_lang\":null}}}"
        );
        assertEquals("Hello", fxResult.text);
        assertNull(fxResult.sourceLanguage);
    }

    @Test
    public void translationHttpHandlesNullJsonRedactionAndRetryMetadata() throws Exception {
        JSONObject json = new JSONObject("{\"a\":null,\"b\":\"ok\"}");
        assertNull(TranslationHttp.optNonNullString(json, "a"));
        assertEquals("fallback", TranslationHttp.optNonNullString(json, "a", "fallback"));
        assertEquals("ok", TranslationHttp.optNonNullString(json, "b"));

        String redacted = TranslationHttp.redactCredentials(
                "bad auth secret-bearer and api_key=lt-secret-key",
                Collections.singletonMap("Authorization", "Bearer secret-bearer"),
                "lt-secret-key"
        );
        assertFalse(redacted.contains("secret-bearer"));
        assertFalse(redacted.contains("lt-secret-key"));
        assertTrue(redacted.contains("[redacted]"));

        assertEquals(2000L, TranslationHttp.parseRetryAfterMs("2"));
        assertEquals(TranslationHttp.MAX_RETRY_DELAY_MS, TranslationHttp.parseRetryAfterMs("120"));
        assertEquals(-1L, TranslationHttp.parseRetryAfterMs("not-a-number"));
        assertEquals(-1L, TranslationHttp.parseRetryAfterMs(null));

        assertTrue(TranslationHttp.isRetryableStatus(429));
        assertTrue(TranslationHttp.isRetryableStatus(502));
        assertTrue(TranslationHttp.isRetryableStatus(503));
        assertTrue(TranslationHttp.isRetryableStatus(504));
        assertFalse(TranslationHttp.isRetryableStatus(400));
        assertFalse(TranslationHttp.isRetryableStatus(401));
        assertFalse(TranslationHttp.isRetryableStatus(500));
    }
}
