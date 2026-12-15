package app.morphe.extension.newx.translation;

import android.os.Handler;
import android.os.Looper;

import androidx.annotation.Nullable;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

import app.morphe.extension.crimera.settings.SettingsRegistry;
import app.morphe.extension.newx.settings.NewXLogger;

/**
 * Automatically translates X Articles (title, summary, intro post text, body text blocks, markdown
 * blocks, and media captions) using the selected translation provider. Subscribes the native
 * Compose article screen to a per-article MutableState so translated batches render progressively
 * without mutating X's immutable models.
 */
public final class ArticleTranslator {
    public static final String ARTICLE_AUTO_SETTING = "newx.translation.article_auto";

    static final int MAX_BATCH_CODE_POINTS = 1_200;
    static final int MAX_BATCH_SEGMENTS = 8;

    private static volatile Handler mainHandler;
    private static final LinkedHashMap<String, Object> ARTICLE_STATES =
            new LinkedHashMap<String, Object>(32, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, Object> eldest) {
                    return size() > 32;
                }
            };
    private static final Set<String> IN_FLIGHT = ConcurrentHashMap.newKeySet();
    private static final Map<Object, Object> ORIGINAL_CONTENTS =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<Object, Object> ORIGINAL_SUMMARIES =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final Object ARTICLE_SKIPPED = new Object();

    private static final ThreadPoolExecutor EXECUTOR = new ThreadPoolExecutor(
            2,
            2,
            30L,
            TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(32),
            new ArticleThreadFactory(),
            new ThreadPoolExecutor.AbortPolicy()
    );

    static {
        EXECUTOR.allowCoreThreadTimeOut(true);
        TranslationCache.addClearListener(ArticleTranslator::clearStates);
    }

    private ArticleTranslator() {
    }

    private static Handler mainHandler() {
        Handler current = mainHandler;
        if (current == null) {
            current = new Handler(Looper.getMainLooper());
            mainHandler = current;
        }
        return current;
    }

    static void clearStates() {
        synchronized (ARTICLE_STATES) {
            ARTICLE_STATES.clear();
        }
        IN_FLIGHT.clear();
    }

    public static boolean articleAutoTranslateEnabled() {
        return SettingsRegistry.getBooleanOrDefault(ARTICLE_AUTO_SETTING, false);
    }

    /**
     * Hooked inside X's native article content composable right after startRestartGroup. Reads a
     * per-article Compose MutableState so recomposition triggers automatically as translated
     * batches arrive, and returns an immutable translated ArticleContent copy once ready.
     */
    public static Object translateArticleContent(Object content) {
        if (content == null) return null;
        try {
            Object original = unwrapOriginalContent(content);
            if (!articleAutoTranslateEnabled()) return original;

            String articleId = readArticleId(original);
            if (articleId == null || articleId.isEmpty()) return original;

            TranslationProvider provider = PostTranslator.inlineTextProvider();
            String target = PostTranslator.resolveTargetLanguage();
            String stateKey = stateKey(provider, target, articleId);
            Object stateHolder = getOrCreateState(stateKey);
            Object current = PostTranslator.readComposeState(stateHolder);
            if (current == ARTICLE_SKIPPED) return original;
            if (current instanceof ArticleSnapshot snapshot && snapshot.translatedContent != null) {
                return snapshot.translatedContent;
            }

            startTranslationIfNeeded(stateKey, stateHolder, original, null, provider, target);
            return original;
        } catch (RuntimeException exception) {
            NewXLogger.printException(() -> "NewX article auto-translation failed", exception);
            return content;
        }
    }

    /**
     * Hooked alongside {@link #translateArticleContent(Object)} to keep X's expanded Grok article
     * summary aligned with the translated article content.
     */
    public static Object translateArticleSummary(Object content, Object summary) {
        if (summary == null) return null;
        try {
            Object originalSummary = unwrapOriginalSummary(summary);
            if (content == null || !articleAutoTranslateEnabled()) return originalSummary;

            Object originalContent = unwrapOriginalContent(content);
            String articleId = readArticleId(originalContent);
            if (articleId == null || articleId.isEmpty()) return originalSummary;

            TranslationProvider provider = PostTranslator.inlineTextProvider();
            String target = PostTranslator.resolveTargetLanguage();
            String stateKey = stateKey(provider, target, articleId);
            Object stateHolder = getOrCreateState(stateKey);
            Object current = PostTranslator.readComposeState(stateHolder);
            if (current == ARTICLE_SKIPPED) return originalSummary;
            if (current instanceof ArticleSnapshot snapshot && snapshot.translatedSummaryText != null) {
                Object translatedSummary = copyArticleSummary(originalSummary, snapshot.translatedSummaryText);
                ORIGINAL_SUMMARIES.put(translatedSummary, originalSummary);
                return translatedSummary;
            }

            startTranslationIfNeeded(stateKey, stateHolder, originalContent, originalSummary, provider, target);
            return originalSummary;
        } catch (RuntimeException exception) {
            NewXLogger.printException(() -> "NewX article summary auto-translation failed", exception);
            return summary;
        }
    }

    private static Object unwrapOriginalContent(Object content) {
        Object original = ORIGINAL_CONTENTS.get(content);
        return original != null ? original : content;
    }

    private static Object unwrapOriginalSummary(Object summary) {
        Object original = ORIGINAL_SUMMARIES.get(summary);
        return original != null ? original : summary;
    }

    private static String stateKey(TranslationProvider provider, String target, String articleId) {
        return provider.id() + "|" + provider.displayName() + "|" + target + "|" + articleId;
    }

    private static Object getOrCreateState(String stateKey) {
        synchronized (ARTICLE_STATES) {
            Object existing = ARTICLE_STATES.get(stateKey);
            if (existing != null) return existing;
            Object created = PostTranslator.createComposeState(null);
            ARTICLE_STATES.put(stateKey, created);
            return created;
        }
    }

    private static void startTranslationIfNeeded(
            String stateKey,
            Object stateHolder,
            Object originalContent,
            @Nullable Object originalSummary,
            TranslationProvider provider,
            String targetLanguage
    ) {
        if (!IN_FLIGHT.add(stateKey)) return;
        try {
            EXECUTOR.execute(() -> translateArticleAsync(
                    stateKey,
                    stateHolder,
                    originalContent,
                    originalSummary,
                    provider,
                    targetLanguage
            ));
        } catch (RejectedExecutionException exception) {
            IN_FLIGHT.remove(stateKey);
        }
    }

    private static void translateArticleAsync(
            String stateKey,
            Object stateHolder,
            Object originalContent,
            @Nullable Object originalSummary,
            TranslationProvider provider,
            String targetLanguage
    ) {
        try {
            String origTitle = readArticleTitle(originalContent);
            String origContentSummary = readArticleSummary(originalContent);
            String origSummaryCardText = originalSummary == null ? null : readSummaryText(originalSummary);
            Object origPostText = readArticlePostText(originalContent);
            String origPostTextStr = origPostText == null ? null : readTextBlockString(origPostText);
            ArrayList<?> origBlocks = readArticleBlocks(originalContent);

            List<SegmentSlot> slots = new ArrayList<>();
            if (isTranslatable(origTitle)) {
                slots.add(new SegmentSlot(SlotKind.TITLE, -1, origTitle));
            }
            if (isTranslatable(origContentSummary)) {
                slots.add(new SegmentSlot(SlotKind.CONTENT_SUMMARY, -1, origContentSummary));
            }
            if (isTranslatable(origSummaryCardText) && !origSummaryCardText.equals(origContentSummary)) {
                slots.add(new SegmentSlot(SlotKind.SUMMARY_CARD, -1, origSummaryCardText));
            }
            if (isTranslatable(origPostTextStr)) {
                slots.add(new SegmentSlot(SlotKind.POST_TEXT, -1, origPostTextStr));
            }
            if (origBlocks != null) {
                for (int i = 0; i < origBlocks.size(); i++) {
                    Object block = origBlocks.get(i);
                    if (block == null) continue;
                    if (isTextBlock(block)) {
                        String text = readTextBlockString(block);
                        if (isTranslatable(text)) {
                            slots.add(new SegmentSlot(SlotKind.TEXT_BLOCK, i, text));
                        }
                    } else if (isMarkdownBlock(block)) {
                        String markdown = readMarkdownText(block);
                        if (isTranslatable(markdown)) {
                            slots.add(new SegmentSlot(SlotKind.MARKDOWN_BLOCK, i, markdown));
                        }
                    } else if (isMediaBlock(block)) {
                        String caption = readMediaCaption(block);
                        if (isTranslatable(caption)) {
                            slots.add(new SegmentSlot(SlotKind.MEDIA_CAPTION, i, caption));
                        }
                    }
                }
            }

            if (slots.isEmpty()) {
                publishState(stateHolder, ARTICLE_SKIPPED);
                return;
            }

            String[] translated = new String[slots.size()];
            List<String> texts = new ArrayList<>(slots.size());
            for (SegmentSlot slot : slots) texts.add(slot.originalText);

            // Probe the first segment (and second if the title is a short proper noun) to skip
            // articles that are already written in the user's target language.
            TranslationResult firstProbe =
                    TranslationCache.getOrLoadText(provider, null, targetLanguage, texts.get(0));
            String detectedSource = firstProbe.sourceLanguage;
            if (detectedSource != null && TranslatorConfig.sameTranslationLanguage(detectedSource, targetLanguage)) {
                publishState(stateHolder, ARTICLE_SKIPPED);
                return;
            }
            if (detectedSource == null && normalizedEquals(texts.get(0), firstProbe.text)) {
                if (texts.size() == 1) {
                    publishState(stateHolder, ARTICLE_SKIPPED);
                    return;
                }
                TranslationResult secondProbe =
                        TranslationCache.getOrLoadText(provider, null, targetLanguage, texts.get(1));
                if (secondProbe.sourceLanguage != null
                        && TranslatorConfig.sameTranslationLanguage(secondProbe.sourceLanguage, targetLanguage)) {
                    publishState(stateHolder, ARTICLE_SKIPPED);
                    return;
                }
                if (secondProbe.sourceLanguage == null && normalizedEquals(texts.get(1), secondProbe.text)) {
                    publishState(stateHolder, ARTICLE_SKIPPED);
                    return;
                }
                detectedSource = secondProbe.sourceLanguage;
                translated[0] = firstProbe.text;
                translated[1] = secondProbe.text;
            } else {
                translated[0] = firstProbe.text;
            }

            final String sourceHint = detectedSource;
            List<List<Integer>> batches = buildBatches(texts, translated);
            if (batches.isEmpty()) {
                publishTranslatedSnapshot(
                        stateHolder,
                        originalContent,
                        origTitle,
                        origContentSummary,
                        origSummaryCardText,
                        origPostText,
                        origBlocks,
                        slots,
                        translated
                );
                return;
            }

            // Publish the title/opening probe immediately if there are multiple batches to go.
            if (batches.size() > 1) {
                publishTranslatedSnapshot(
                        stateHolder,
                        originalContent,
                        origTitle,
                        origContentSummary,
                        origSummaryCardText,
                        origPostText,
                        origBlocks,
                        slots,
                        translated
                );
            }

            for (List<Integer> batch : batches) {
                translateBatchInto(
                        batch,
                        texts,
                        translated,
                        joined -> TranslationCache.getOrLoadText(provider, sourceHint, targetLanguage, joined),
                        single -> TranslationCache.getOrLoadText(provider, sourceHint, targetLanguage, single),
                        (text, result) -> TranslationCache.put(provider, sourceHint, targetLanguage, text, result)
                );
                publishTranslatedSnapshot(
                        stateHolder,
                        originalContent,
                        origTitle,
                        origContentSummary,
                        origSummaryCardText,
                        origPostText,
                        origBlocks,
                        slots,
                        translated
                );
            }
        } catch (Exception exception) {
            NewXLogger.printException(() -> "NewX article translation request failed", exception);
            publishState(stateHolder, ARTICLE_SKIPPED);
        } finally {
            IN_FLIGHT.remove(stateKey);
        }
    }

    @FunctionalInterface
    interface SegmentTranslator {
        TranslationResult translate(String text) throws IOException;
    }

    @FunctionalInterface
    interface SegmentCacher {
        void cache(String originalText, TranslationResult result);
    }

    /**
     * Groups remaining untranslated segments into compact batches separated by double newlines.
     * Any segment that already contains a double newline stays in its own single-item batch so
     * paragraph splitting after translation is unambiguous.
     */
    static List<List<Integer>> buildBatches(List<String> texts, String[] alreadyTranslated) {
        List<List<Integer>> batches = new ArrayList<>();
        List<Integer> current = new ArrayList<>();
        int currentCodePoints = 0;

        for (int index = 0; index < texts.size(); index++) {
            if (alreadyTranslated[index] != null) continue;
            String text = texts.get(index);
            int codePoints = text.codePointCount(0, text.length());
            boolean containsParagraphBreak = text.contains("\n\n");

            if (containsParagraphBreak || codePoints >= MAX_BATCH_CODE_POINTS) {
                if (!current.isEmpty()) {
                    batches.add(current);
                    current = new ArrayList<>();
                    currentCodePoints = 0;
                }
                batches.add(Collections.singletonList(index));
                continue;
            }

            if (!current.isEmpty()
                    && (current.size() >= MAX_BATCH_SEGMENTS
                    || currentCodePoints + codePoints + 2 > MAX_BATCH_CODE_POINTS)) {
                batches.add(current);
                current = new ArrayList<>();
                currentCodePoints = 0;
            }

            current.add(index);
            currentCodePoints += codePoints + 2;
        }
        if (!current.isEmpty()) batches.add(current);
        return batches;
    }

    /**
     * Translates one batch of segments. If a multi-segment batch comes back with the exact same
     * paragraph count after splitting on {@code \n\n}, uses the single call and caches each
     * segment; otherwise falls back to translating each segment individually.
     */
    static void translateBatchInto(
            List<Integer> batchIndices,
            List<String> texts,
            String[] output,
            SegmentTranslator batchTranslator,
            SegmentTranslator singleTranslator,
            @Nullable SegmentCacher cacher
    ) throws IOException {
        if (batchIndices.isEmpty()) return;
        if (batchIndices.size() == 1) {
            int idx = batchIndices.get(0);
            output[idx] = singleTranslator.translate(texts.get(idx)).text;
            return;
        }

        StringBuilder joined = new StringBuilder();
        for (int i = 0; i < batchIndices.size(); i++) {
            if (i > 0) joined.append("\n\n");
            joined.append(texts.get(batchIndices.get(i)));
        }

        TranslationResult batchResult = batchTranslator.translate(joined.toString());
        List<String> split = splitTranslatedParagraphs(batchResult.text);
        if (split.size() == batchIndices.size()) {
            for (int i = 0; i < batchIndices.size(); i++) {
                int idx = batchIndices.get(i);
                String piece = split.get(i);
                output[idx] = piece;
                if (cacher != null) {
                    cacher.cache(texts.get(idx), new TranslationResult(piece, batchResult.sourceLanguage));
                }
            }
            return;
        }

        for (int idx : batchIndices) {
            output[idx] = singleTranslator.translate(texts.get(idx)).text;
        }
    }

    static List<String> splitTranslatedParagraphs(String text) {
        if (text == null) return Collections.emptyList();
        String normalized = text.replace("\r\n", "\n").trim();
        if (normalized.isEmpty()) return Collections.emptyList();
        String[] rawParts = normalized.split("\\n\\s*\\n+");
        List<String> parts = new ArrayList<>(rawParts.length);
        for (String part : rawParts) {
            String trimmed = part.trim();
            if (!trimmed.isEmpty()) parts.add(trimmed);
        }
        return parts;
    }

    private static void publishTranslatedSnapshot(
            Object stateHolder,
            Object originalContent,
            @Nullable String origTitle,
            @Nullable String origContentSummary,
            @Nullable String origSummaryCardText,
            @Nullable Object origPostText,
            @Nullable ArrayList<?> origBlocks,
            List<SegmentSlot> slots,
            String[] translated
    ) {
        String newTitle = origTitle;
        String newContentSummary = origContentSummary;
        String newSummaryCardText = origSummaryCardText;
        Object newPostText = origPostText;
        ArrayList<Object> newBlocks = origBlocks == null ? new ArrayList<>() : new ArrayList<>(origBlocks);

        for (int i = 0; i < slots.size(); i++) {
            String value = translated[i];
            if (value == null) continue;
            SegmentSlot slot = slots.get(i);
            switch (slot.kind) {
                case TITLE:
                    newTitle = value;
                    break;
                case CONTENT_SUMMARY:
                    newContentSummary = value;
                    if (origSummaryCardText != null && origSummaryCardText.equals(origContentSummary)) {
                        newSummaryCardText = value;
                    }
                    break;
                case SUMMARY_CARD:
                    newSummaryCardText = value;
                    break;
                case POST_TEXT:
                    if (origPostText != null) {
                        newPostText = copyTextBlock(origPostText, value);
                    }
                    break;
                case TEXT_BLOCK:
                    if (slot.blockIndex >= 0 && slot.blockIndex < newBlocks.size()) {
                        newBlocks.set(slot.blockIndex, copyTextBlock(newBlocks.get(slot.blockIndex), value));
                    }
                    break;
                case MARKDOWN_BLOCK:
                    if (slot.blockIndex >= 0 && slot.blockIndex < newBlocks.size()) {
                        newBlocks.set(slot.blockIndex, createMarkdownBlock(value));
                    }
                    break;
                case MEDIA_CAPTION:
                    if (slot.blockIndex >= 0 && slot.blockIndex < newBlocks.size()) {
                        newBlocks.set(slot.blockIndex, copyMediaBlock(newBlocks.get(slot.blockIndex), value));
                    }
                    break;
            }
        }

        Object translatedContent = copyArticleContent(
                originalContent,
                newTitle,
                newContentSummary,
                newPostText,
                newBlocks
        );
        ORIGINAL_CONTENTS.put(translatedContent, originalContent);
        String summaryForCard = newSummaryCardText != null ? newSummaryCardText : newContentSummary;
        publishState(stateHolder, new ArticleSnapshot(translatedContent, summaryForCard));
    }

    private static void publishState(Object stateHolder, Object value) {
        mainHandler().post(() -> {
            try {
                PostTranslator.writeComposeState(stateHolder, value);
            } catch (RuntimeException exception) {
                NewXLogger.printException(() -> "Failed to publish NewX article translation", exception);
            }
        });
    }

    private static boolean isTranslatable(@Nullable String text) {
        if (text == null) return false;
        String trimmed = text.trim();
        if (trimmed.isEmpty()) return false;
        for (int i = 0; i < trimmed.length(); i++) {
            if (Character.isLetter(trimmed.charAt(i))) return true;
        }
        return false;
    }

    static boolean normalizedEquals(@Nullable String left, @Nullable String right) {
        if (left == null || right == null) return false;
        String a = left.trim().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
        String b = right.trim().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
        return a.equals(b);
    }

    // Patch-time bridges replaced with typed field reads and model constructors.
    private static String readArticleId(Object content) {
        throw new IllegalStateException("Unpatched article translation bridge");
    }

    private static String readArticleTitle(Object content) {
        throw new IllegalStateException("Unpatched article translation bridge");
    }

    private static String readArticleSummary(Object content) {
        throw new IllegalStateException("Unpatched article translation bridge");
    }

    private static Object readArticlePostText(Object content) {
        throw new IllegalStateException("Unpatched article translation bridge");
    }

    private static ArrayList<?> readArticleBlocks(Object content) {
        throw new IllegalStateException("Unpatched article translation bridge");
    }

    private static Object copyArticleContent(
            Object original,
            String title,
            String summary,
            Object postText,
            ArrayList<?> blocks
    ) {
        throw new IllegalStateException("Unpatched article translation bridge");
    }

    private static String readSummaryText(Object summary) {
        throw new IllegalStateException("Unpatched article translation bridge");
    }

    private static Object copyArticleSummary(Object original, String text) {
        throw new IllegalStateException("Unpatched article translation bridge");
    }

    private static boolean isTextBlock(Object block) {
        throw new IllegalStateException("Unpatched article translation bridge");
    }

    private static String readTextBlockString(Object block) {
        throw new IllegalStateException("Unpatched article translation bridge");
    }

    private static Object copyTextBlock(Object original, String text) {
        throw new IllegalStateException("Unpatched article translation bridge");
    }

    private static boolean isMarkdownBlock(Object block) {
        throw new IllegalStateException("Unpatched article translation bridge");
    }

    private static String readMarkdownText(Object block) {
        throw new IllegalStateException("Unpatched article translation bridge");
    }

    private static Object createMarkdownBlock(String text) {
        throw new IllegalStateException("Unpatched article translation bridge");
    }

    private static boolean isMediaBlock(Object block) {
        throw new IllegalStateException("Unpatched article translation bridge");
    }

    private static String readMediaCaption(Object block) {
        throw new IllegalStateException("Unpatched article translation bridge");
    }

    private static Object copyMediaBlock(Object original, String caption) {
        throw new IllegalStateException("Unpatched article translation bridge");
    }

    private enum SlotKind {
        TITLE,
        CONTENT_SUMMARY,
        SUMMARY_CARD,
        POST_TEXT,
        TEXT_BLOCK,
        MARKDOWN_BLOCK,
        MEDIA_CAPTION,
    }

    private static final class SegmentSlot {
        final SlotKind kind;
        final int blockIndex;
        final String originalText;

        SegmentSlot(SlotKind kind, int blockIndex, String originalText) {
            this.kind = kind;
            this.blockIndex = blockIndex;
            this.originalText = originalText;
        }
    }

    private static final class ArticleSnapshot {
        final Object translatedContent;
        @Nullable final String translatedSummaryText;

        ArticleSnapshot(Object translatedContent, @Nullable String translatedSummaryText) {
            this.translatedContent = translatedContent;
            this.translatedSummaryText = translatedSummaryText;
        }
    }

    private static final class ArticleThreadFactory implements ThreadFactory {
        private final AtomicLong nextId = new AtomicLong();

        @Override
        public Thread newThread(Runnable runnable) {
            Thread thread = new Thread(runnable, "Piko-ArticleTranslate-" + nextId.incrementAndGet());
            thread.setDaemon(true);
            return thread;
        }
    }
}
