package app.morphe.extension.newx.translation;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class GoogleProvider implements TranslationProvider {
    private static final String TRANSLATE_ENDPOINT =
            "https://translate.googleapis.com/translate_a/single";
    // Same request headers as the legacy Twitter GTranslate provider.
    private static final String USER_AGENT =
            "Mozilla/5.0 (X11; Ubuntu; Linux i686; rv:56.0) Gecko/20100101 Firefox/56.0";
    private static final String ACCEPT =
            "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8";
    private static final int MAX_TRANSLATION_CHUNK_CODE_POINTS = 1_500;

    @Override
    public String id() {
        return TranslatorConfig.GOOGLE_ID;
    }

    @Override
    public String displayName() {
        return "Google";
    }

    @Override
    public boolean supportsText() {
        return true;
    }

    @Override
    public TranslationResult translateText(
            String text,
            String sourceHint,
            String targetLanguage
    ) throws IOException {
        SegmentedText segmented = splitIntoChunks(text);
        StringBuilder translated = new StringBuilder();
        String detectedSource = null;
        translated.append(segmented.prefix);
        for (TranslationChunk chunk : segmented.chunks) {
            if (chunk.text.trim().isEmpty()) {
                translated.append(chunk.text).append(chunk.separator);
                continue;
            }
            TranslationResult result = translateChunk(chunk.text, targetLanguage, sourceHint);
            translated.append(result.text);
            translated.append(chunk.separator);
            if (detectedSource == null && result.sourceLanguage != null) {
                detectedSource = result.sourceLanguage;
            }
        }
        translated.append(segmented.suffix);
        return new TranslationResult(translated.toString(), detectedSource);
    }

    @Override
    public TranslationResult translatePost(String postId, String postText, String targetLanguage) throws IOException {
        return translateText(postText, null, targetLanguage);
    }

    private static TranslationResult translateChunk(
            String text,
            String targetLanguage,
            String sourceLanguageHint
    ) throws IOException {
        String sourceLanguage = sourceLanguageHint == null ? "auto" : sourceLanguageHint;
        return requestChunk(text, targetLanguage, sourceLanguage);
    }

    static String buildEndpointUrl(String sourceLanguage, String targetLanguage) throws IOException {
        String encodedTarget = URLEncoder.encode(targetLanguage, StandardCharsets.UTF_8.name());
        String encodedSource = URLEncoder.encode(sourceLanguage, StandardCharsets.UTF_8.name());
        return TRANSLATE_ENDPOINT
                + "?client=gtx&sl=" + encodedSource
                + "&tl=" + encodedTarget
                + "&dj=1&dt=t&source=popup5";
    }

    private static TranslationResult requestChunk(
            String text,
            String targetLanguage,
            String sourceLanguage
    ) throws IOException {
        String url = buildEndpointUrl(sourceLanguage, targetLanguage);
        Map<String, String> headers = new LinkedHashMap<>();
        headers.put("User-Agent", USER_AGENT);
        headers.put("Accept", ACCEPT);
        String response = TranslationHttp.postForm(
                url,
                headers,
                Collections.singletonMap("q", text)
        );
        return parseResponse(response);
    }

    static TranslationResult parseResponse(String response) throws IOException {
        try {
            JSONObject json = new JSONObject(response);
            JSONArray sentences = json.optJSONArray("sentences");
            if (sentences == null) throw new IOException("Google Translate response has no sentences");

            StringBuilder translated = new StringBuilder();
            for (int index = 0; index < sentences.length(); index++) {
                JSONObject sentence = sentences.optJSONObject(index);
                if (sentence != null) {
                    translated.append(TranslationHttp.optNonNullString(sentence, "trans", ""));
                }
            }
            if (translated.length() == 0) throw new IOException("Google Translate returned empty text");

            String source = TranslationHttp.optNonNullString(json, "src");
            return new TranslationResult(translated.toString(), TranslatorConfig.normalizeLanguage(source));
        } catch (IOException exception) {
            throw exception;
        } catch (Exception exception) {
            throw new IOException("Malformed Google Translate response", exception);
        }
    }

    static List<String> splitChunkTextsForTest(String text) {
        SegmentedText segmented = splitIntoChunks(text);
        List<String> result = new ArrayList<>(segmented.chunks.size());
        for (TranslationChunk chunk : segmented.chunks) {
            result.add(chunk.text);
        }
        return result;
    }

    private static SegmentedText splitIntoChunks(String text) {
        int contentStart = 0;
        while (contentStart < text.length()) {
            int codePoint = text.codePointAt(contentStart);
            if (!Character.isWhitespace(codePoint)) break;
            contentStart += Character.charCount(codePoint);
        }

        int contentEnd = text.length();
        while (contentEnd > contentStart) {
            int codePoint = text.codePointBefore(contentEnd);
            if (!Character.isWhitespace(codePoint)) break;
            contentEnd -= Character.charCount(codePoint);
        }

        String prefix = text.substring(0, contentStart);
        String suffix = text.substring(contentEnd);
        List<TranslationChunk> chunks = new ArrayList<>();
        int start = contentStart;
        while (start < contentEnd) {
            int remainingCodePoints = text.codePointCount(start, contentEnd);
            if (remainingCodePoints <= MAX_TRANSLATION_CHUNK_CODE_POINTS) {
                chunks.add(new TranslationChunk(text.substring(start, contentEnd), ""));
                break;
            }

            int limit = text.offsetByCodePoints(start, MAX_TRANSLATION_CHUNK_CODE_POINTS);
            if (limit > contentEnd) limit = contentEnd;
            int split = findSentenceBoundary(text, start, limit);
            if (split <= start) split = findWhitespaceBoundary(text, start, limit);
            if (split <= start) split = limit;

            int separatorEnd = split;
            while (separatorEnd < contentEnd && Character.isWhitespace(text.charAt(separatorEnd))) {
                separatorEnd++;
            }
            chunks.add(new TranslationChunk(
                    text.substring(start, split),
                    text.substring(split, separatorEnd)
            ));
            start = separatorEnd;
        }
        return new SegmentedText(prefix, chunks, suffix);
    }

    static int findSentenceBoundary(String text, int start, int limit) {
        for (int index = limit - 1; index > start; index--) {
            char character = text.charAt(index);
            if (character == '\u3002' || character == '\uFF01' || character == '\uFF1F') {
                return index + 1;
            }
            if (character == '\n') {
                return index;
            }
            if ((character == '.' || character == '!' || character == '?') &&
                    index + 1 < text.length() && Character.isWhitespace(text.charAt(index + 1))) {
                return index + 1;
            }
        }
        return -1;
    }

    private static int findWhitespaceBoundary(String text, int start, int limit) {
        for (int index = limit - 1; index > start; index--) {
            if (Character.isWhitespace(text.charAt(index))) return index;
        }
        return -1;
    }

    private static final class SegmentedText {
        final String prefix;
        final List<TranslationChunk> chunks;
        final String suffix;

        SegmentedText(String prefix, List<TranslationChunk> chunks, String suffix) {
            this.prefix = prefix;
            this.chunks = chunks;
            this.suffix = suffix;
        }
    }

    private static final class TranslationChunk {
        final String text;
        final String separator;

        TranslationChunk(String text, String separator) {
            this.text = text;
            this.separator = separator;
        }
    }
}
