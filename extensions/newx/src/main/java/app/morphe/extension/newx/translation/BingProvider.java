package app.morphe.extension.newx.translation;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class BingProvider implements TranslationProvider {
    static final String AUTH_ENDPOINT = "https://edge.microsoft.com/translate/auth";
    static final String TRANSLATE_ENDPOINT =
            "https://api-edge.cognitive.microsofttranslator.com/translate";
    static final long TOKEN_TTL_MS = 8L * 60L * 1000L;
    private static final String USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 "
                    + "(KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36 Edg/131.0.0.0";

    @FunctionalInterface
    interface TokenFetcher {
        String fetch(String url, Map<String, String> headers) throws IOException;
    }

    @FunctionalInterface
    interface BatchPoster {
        String post(String url, Map<String, String> headers, JSONArray body) throws IOException;
    }

    @FunctionalInterface
    interface Clock {
        long nowMs();
    }

    private final TokenFetcher tokenFetcher;
    private final BatchPoster batchPoster;
    private final Clock clock;
    private final Object tokenLock = new Object();
    private String cachedToken;
    private long tokenExpiresAtMs;

    public BingProvider() {
        this(TranslationHttp::get, TranslationHttp::postJsonArray, System::currentTimeMillis);
    }

    BingProvider(TokenFetcher tokenFetcher, BatchPoster batchPoster, Clock clock) {
        this.tokenFetcher = tokenFetcher;
        this.batchPoster = batchPoster;
        this.clock = clock;
    }

    @Override
    public String id() {
        return TranslatorConfig.BING_ID;
    }

    @Override
    public String displayName() {
        return "Bing";
    }

    @Override
    public boolean supportsText() {
        return true;
    }

    @Override
    public boolean supportsNativeBatch() {
        return true;
    }

    @Override
    public TranslationResult translateText(
            String text,
            String sourceHint,
            String targetLanguage
    ) throws IOException {
        List<TranslationResult> results = translateBatch(
                Collections.singletonList(text),
                sourceHint,
                targetLanguage
        );
        if (results.isEmpty()) throw new IOException("Bing returned no translation");
        return results.get(0);
    }

    @Override
    public List<TranslationResult> translateBatch(
            List<String> texts,
            String sourceHint,
            String targetLanguage
    ) throws IOException {
        if (texts == null || texts.isEmpty()) return Collections.emptyList();
        String target = bingLanguage(targetLanguage);
        if (target.isEmpty()) {
            throw new IOException("Unsupported Bing target language: " + targetLanguage);
        }
        String source = bingSource(sourceHint);
        JSONArray body;
        try {
            body = buildRequestBody(texts);
        } catch (JSONException exception) {
            throw new IOException("Could not build the Bing request", exception);
        }

        String response = executeRequest(source, target, body, false);
        return parseBatchResponse(response, texts.size());
    }

    @Override
    public TranslationResult translatePost(String postId, String postText, String targetLanguage) throws IOException {
        return translateText(postText, null, targetLanguage);
    }

    private String executeRequest(
            String source,
            String target,
            JSONArray body,
            boolean retriedAuth
    ) throws IOException {
        String token = getAuthToken(retriedAuth);
        String url = buildEndpointUrl(source, target);
        Map<String, String> headers = buildHeaders(token);
        try {
            return batchPoster.post(url, headers, body);
        } catch (TranslationHttp.HttpStatusException exception) {
            if (exception.statusCode == 401 && !retriedAuth) {
                return executeRequest(source, target, body, true);
            }
            if (exception.statusCode == 400 && source != null) {
                return executeRequest(null, target, body, retriedAuth);
            }
            throw exception;
        }
    }

    String getAuthToken(boolean forceRefresh) throws IOException {
        synchronized (tokenLock) {
            long now = clock.nowMs();
            if (!forceRefresh
                    && cachedToken != null
                    && !cachedToken.isEmpty()
                    && now < tokenExpiresAtMs) {
                return cachedToken;
            }
            String raw = tokenFetcher.fetch(
                    AUTH_ENDPOINT,
                    Collections.singletonMap("User-Agent", USER_AGENT)
            );
            String token = raw == null ? "" : raw.trim();
            if (token.isEmpty() || token.startsWith("<")) {
                throw new IOException("Bing Translator auth returned invalid token");
            }
            cachedToken = token;
            tokenExpiresAtMs = clock.nowMs() + TOKEN_TTL_MS;
            return token;
        }
    }

    private static Map<String, String> buildHeaders(String token) {
        Map<String, String> headers = new LinkedHashMap<>();
        headers.put("Authorization", "Bearer " + token);
        headers.put("User-Agent", USER_AGENT);
        return headers;
    }

    static String bingLanguage(String languageTag) {
        if (languageTag == null || languageTag.trim().isEmpty()) return "";
        String primary = TranslatorConfig.primaryLanguage(languageTag);
        if (primary.isEmpty()) return "";
        Locale locale = Locale.forLanguageTag(languageTag.trim().replace('_', '-'));
        String country = locale.getCountry();
        String script = locale.getScript();
        if ("zh".equals(primary)) {
            boolean traditional = "Hant".equalsIgnoreCase(script)
                    || (script.isEmpty() && ("TW".equalsIgnoreCase(country)
                    || "HK".equalsIgnoreCase(country)
                    || "MO".equalsIgnoreCase(country)));
            return traditional ? "zh-Hant" : "zh-Hans";
        }
        if ("pt".equals(primary)) {
            return "PT".equalsIgnoreCase(country) ? "pt-pt" : "pt";
        }
        if ("no".equals(primary) || "nb".equals(primary)) {
            return "nb";
        }
        if ("tl".equals(primary) || "fil".equals(primary)) {
            return "fil";
        }
        if ("fr".equals(primary) && "CA".equalsIgnoreCase(country)) {
            return "fr-ca";
        }
        if ("sr".equals(primary)) {
            return "Latn".equalsIgnoreCase(script) ? "sr-Latn" : "sr-Cyrl";
        }
        return primary;
    }

    static String bingSource(String sourceHint) {
        if (sourceHint == null || sourceHint.trim().isEmpty()) return null;
        String mapped = bingLanguage(sourceHint);
        return mapped.isEmpty() ? null : mapped;
    }

    static String buildEndpointUrl(String sourceCode, String targetCode) throws IOException {
        StringBuilder url = new StringBuilder(TRANSLATE_ENDPOINT)
                .append("?api-version=3.0&to=")
                .append(URLEncoder.encode(targetCode, StandardCharsets.UTF_8.name()));
        if (sourceCode != null && !sourceCode.isEmpty()) {
            url.append("&from=").append(URLEncoder.encode(sourceCode, StandardCharsets.UTF_8.name()));
        }
        return url.toString();
    }

    static JSONArray buildRequestBody(List<String> texts) throws JSONException {
        JSONArray array = new JSONArray();
        for (String item : texts) {
            array.put(new JSONObject().put("Text", item == null ? "" : item));
        }
        return array;
    }

    static List<TranslationResult> parseBatchResponse(String response, int expectedCount) throws IOException {
        if (response == null || !response.trim().startsWith("[")) {
            throw new IOException("Malformed Bing response");
        }
        try {
            JSONArray items = new JSONArray(response);
            if (items.length() < expectedCount) {
                throw new IOException("Bing returned no translation");
            }
            List<TranslationResult> results = new ArrayList<>(expectedCount);
            for (int index = 0; index < expectedCount; index++) {
                JSONObject item = items.optJSONObject(index);
                if (item == null) {
                    throw new IOException("Bing returned no translation");
                }
                JSONArray translations = item.optJSONArray("translations");
                JSONObject first = translations == null ? null : translations.optJSONObject(0);
                String translatedText = TranslationHttp.optNonNullString(first, "text", "");
                if (translatedText.isEmpty()) {
                    throw new IOException("Bing returned no translation");
                }
                JSONObject detected = item.optJSONObject("detectedLanguage");
                String detectedLanguage = TranslationHttp.optNonNullString(detected, "language");
                results.add(new TranslationResult(
                        translatedText,
                        TranslatorConfig.normalizeLanguage(detectedLanguage)
                ));
            }
            return results;
        } catch (JSONException exception) {
            throw new IOException("Malformed Bing response", exception);
        }
    }
}
