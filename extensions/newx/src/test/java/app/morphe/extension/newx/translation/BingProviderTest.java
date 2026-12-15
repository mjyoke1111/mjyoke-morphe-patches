package app.morphe.extension.newx.translation;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import org.json.JSONArray;
import org.junit.Test;

import java.io.IOException;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

public final class BingProviderTest {
    @Test
    public void mapsBcp47CodesBuildsNativeBatchPayloadAndParsesBatchResponse() throws Exception {
        assertEquals("zh-Hans", BingProvider.bingLanguage("zh-CN"));
        assertEquals("zh-Hans", BingProvider.bingLanguage("zh-Hans"));
        assertEquals("zh-Hant", BingProvider.bingLanguage("zh-TW"));
        assertEquals("zh-Hant", BingProvider.bingLanguage("zh-HK"));
        assertEquals("zh-Hant", BingProvider.bingLanguage("zh-Hant"));
        assertEquals("nb", BingProvider.bingLanguage("no"));
        assertEquals("nb", BingProvider.bingLanguage("nb"));
        assertEquals("pt", BingProvider.bingLanguage("pt-BR"));
        assertEquals("pt-pt", BingProvider.bingLanguage("pt-PT"));
        assertEquals("fil", BingProvider.bingLanguage("tl"));
        assertEquals("fr-ca", BingProvider.bingLanguage("fr-CA"));
        assertEquals("sr-Latn", BingProvider.bingLanguage("sr-Latn"));
        assertEquals("sr-Cyrl", BingProvider.bingLanguage("sr"));
        assertEquals("id", BingProvider.bingLanguage("in-ID"));
        assertEquals("he", BingProvider.bingLanguage("iw"));
        assertNull(BingProvider.bingSource(null));

        assertEquals(
                "https://api-edge.cognitive.microsofttranslator.com/translate?api-version=3.0&to=zh-Hans",
                BingProvider.buildEndpointUrl(null, "zh-Hans")
        );
        assertEquals(
                "https://api-edge.cognitive.microsofttranslator.com/translate?api-version=3.0&to=en&from=ja",
                BingProvider.buildEndpointUrl("ja", "en")
        );

        JSONArray payload = BingProvider.buildRequestBody(Arrays.asList("こんにちは", "世界"));
        assertEquals(2, payload.length());
        assertEquals("こんにちは", payload.getJSONObject(0).getString("Text"));
        assertEquals("世界", payload.getJSONObject(1).getString("Text"));

        List<TranslationResult> results = BingProvider.parseBatchResponse(
                "[{\"detectedLanguage\":{\"language\":\"ja\",\"score\":1.0},\"translations\":[{\"text\":\"Hello\",\"to\":\"en\"}]},"
                        + "{\"detectedLanguage\":{\"language\":null},\"translations\":[{\"text\":\"World\",\"to\":\"en\"}]}]",
                2
        );
        assertEquals(2, results.size());
        assertEquals("Hello", results.get(0).text);
        assertEquals("ja", results.get(0).sourceLanguage);
        assertEquals("World", results.get(1).text);
        assertNull(results.get(1).sourceLanguage);

        assertThrows(IOException.class, () -> BingProvider.parseBatchResponse("<html>err</html>", 1));
        assertThrows(IOException.class, () -> BingProvider.parseBatchResponse("[]", 1));
        assertThrows(IOException.class, () -> BingProvider.parseBatchResponse("[{\"translations\":[{\"text\":null}]}]", 1));
    }

    @Test
    public void cachesJwtWithinTtlRefreshesAfterExpiryAndRetriesOnceOn401() throws Exception {
        AtomicInteger authCalls = new AtomicInteger();
        AtomicInteger postCalls = new AtomicInteger();
        AtomicLong nowMs = new AtomicLong(1_000L);

        BingProvider provider = new BingProvider(
                (url, headers) -> "jwt-token-" + authCalls.incrementAndGet(),
                (url, headers, body) -> {
                    int attempt = postCalls.incrementAndGet();
                    if (attempt == 3) {
                        throw new TranslationHttp.HttpStatusException(401, -1L, "expired");
                    }
                    assertEquals("Bearer jwt-token-" + authCalls.get(), headers.get("Authorization"));
                    return "[{\"detectedLanguage\":{\"language\":\"ja\"},\"translations\":[{\"text\":\"OK-" + attempt + "\"}]}]";
                },
                nowMs::get
        );

        assertEquals(TranslatorConfig.BING_ID, provider.id());
        assertEquals("Bing", provider.displayName());
        assertTrue(provider.supportsText());
        assertTrue(provider.supportsNativeBatch());

        // First call fetches token-1.
        assertEquals("OK-1", provider.translateText("テスト", null, "en").text);
        assertEquals(1, authCalls.get());

        // Second call within 8-minute TTL reuses token-1.
        nowMs.addAndGet(60_000L);
        assertEquals("OK-2", provider.translateText("テスト2", null, "en").text);
        assertEquals(1, authCalls.get());

        // Third call gets 401 -> refreshes to token-2 and retries once.
        assertEquals("OK-4", provider.translateText("テスト3", null, "en").text);
        assertEquals(2, authCalls.get());
        assertEquals(4, postCalls.get());

        // Advancing past 8-minute TTL refreshes to token-3.
        nowMs.addAndGet(BingProvider.TOKEN_TTL_MS + 1L);
        assertEquals("OK-5", provider.translateText("テスト4", null, "en").text);
        assertEquals(3, authCalls.get());
    }
}
