package app.morphe.extension.newx.translation;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

/** Guards post text selection, bilingual formatting, auto-translate rules, poll degradation, and provider attribution. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29, manifest = Config.NONE)
public final class PostTranslatorTest {
    @Before
    public void resetCache() {
        TranslationCache.clear();
    }

    @Test
    public void noteTextIsNotClippedToTheCanonicalDisplayRange() {
        String note = "This is the complete note body, including every paragraph and its ending.";

        assertEquals(note, PostTranslator.selectVisibleText("This is the preview", note, 0, 20));
        assertEquals(note, PostTranslator.selectVisibleText(null, note, 0, 0));
    }

    @Test
    public void ordinaryPostKeepsItsCodePointRangeWhenNoteIsMissingOrBlank() {
        String text = "😀hello world";

        assertEquals("hello", PostTranslator.selectVisibleText(text, null, 1, 6));
        assertEquals("hello", PostTranslator.selectVisibleText(text, "   ", 1, 6));
    }

    @Test
    public void formatBilingualCombinesAndDeduplicatesCleanly() {
        assertEquals("Hello", PostTranslator.formatBilingual("Hello", "こんにちは", false));
        assertEquals("Hello\n\nこんにちは", PostTranslator.formatBilingual("Hello", "こんにちは", true));
        assertEquals("Hello world", PostTranslator.formatBilingual("Hello world", "  hello   world ", true));
        assertEquals("Original", PostTranslator.formatBilingual("", "Original", true));
    }

    @Test
    public void formatSheetContentIncludesPollsWhenPresent() {
        assertEquals("Post body", PostTranslator.formatSheetContent("Post body", Collections.emptyList()));
        assertEquals(
                "Post body\n\n• Option A\n• Option B",
                PostTranslator.formatSheetContent("Post body", Arrays.asList("Option A", "Option B"))
        );
        assertEquals(
                "• Yes\n• No",
                PostTranslator.formatSheetContent("", Arrays.asList("Yes", "No"))
        );
    }

    @Test
    public void shouldAutoTranslateChecksExcludedLanguagesAndUnicodeScriptFallback() {
        assertFalse(PostTranslator.shouldAutoTranslate("en", "Hello", Collections.emptyList(), "en-US", Collections.emptySet()));
        assertFalse(PostTranslator.shouldAutoTranslate("ja", "こんにちは", Collections.emptyList(), "en", Collections.singleton("ja")));
        assertTrue(PostTranslator.shouldAutoTranslate("ja", "こんにちは", Collections.emptyList(), "en", Collections.singleton("fr")));
        assertTrue(PostTranslator.shouldAutoTranslate("zh-CN", "你好", Collections.emptyList(), "zh-TW", Collections.emptySet()));

        // When X reports missing/und source language, fall back to Unicode script detection.
        assertTrue(PostTranslator.shouldAutoTranslate(null, "こんにちは世界", Collections.emptyList(), "en", Collections.emptySet()));
        assertFalse(PostTranslator.shouldAutoTranslate(null, "Hello world", Collections.emptyList(), "en", Collections.emptySet()));
        assertFalse(PostTranslator.shouldAutoTranslate(null, "こんにちは世界", Collections.emptyList(), "en", Collections.singleton("ja")));
        assertTrue(PostTranslator.shouldAutoTranslate(null, "", Arrays.asList("はい", "いいえ"), "en", Collections.emptySet()));
    }

    @Test
    public void formatTimelineSourceLabelOnlyTagsPikoSynthesizedInstances() {
        Object serverGrokAvailable = new String("same-value");
        Object pikoAvailable = new String("same-value");
        PostTranslator.trackAvailable(pikoAvailable, "DeepL");

        // Native server Grok instance (even with value-equal content) must stay untouched.
        assertEquals("Japanese", PostTranslator.formatTimelineSourceLabel("Japanese", serverGrokAvailable));
        assertEquals("Japanese · DeepL", PostTranslator.formatTimelineSourceLabel("Japanese", pikoAvailable));
        // Does not double-append.
        assertEquals("Japanese · DeepL", PostTranslator.formatTimelineSourceLabel("Japanese · DeepL", pikoAvailable));
    }

    @Test
    public void safeSnapshotPollChoicesDegradesGracefullyOnMalformedOrFiveOptionPolls() {
        assertEquals(
                Arrays.asList("A", "B", "C", "D"),
                PostTranslator.safeSnapshotPollChoices(Arrays.asList("A", "B", "C", "D"))
        );
        assertTrue(PostTranslator.safeSnapshotPollChoices(Arrays.asList("1", "2", "3", "4", "5")).isEmpty());
        assertTrue(PostTranslator.safeSnapshotPollChoices(Arrays.asList("A", "   ")).isEmpty());
    }

    @Test
    public void translatePostAndPollsUsesSingleNativeBatchRequestWhenSupported() throws Exception {
        AtomicInteger batchCalls = new AtomicInteger();
        AtomicInteger textCalls = new AtomicInteger();
        TranslationProvider batchProvider = new TranslationProvider() {
            @Override
            public String id() {
                return "deepl-stub";
            }

            @Override
            public String displayName() {
                return "DeepL";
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
            public TranslationResult translateText(String text, String sourceHint, String targetLanguage) {
                textCalls.incrementAndGet();
                return new TranslationResult("SINGLE:" + text, "ja");
            }

            @Override
            public List<TranslationResult> translateBatch(List<String> texts, String sourceHint, String targetLanguage) {
                batchCalls.incrementAndGet();
                List<TranslationResult> results = new ArrayList<>(texts.size());
                for (String item : texts) {
                    results.add(new TranslationResult("BATCH:" + item, "ja"));
                }
                return results;
            }

            @Override
            public TranslationResult translatePost(String postId, String postText, String targetLanguage) {
                return translateText(postText, null, targetLanguage);
            }
        };

        PostTranslator.PostTranslationOutput output = PostTranslator.translatePostAndPolls(
                batchProvider,
                "どちらが好き？",
                Arrays.asList("猫", "犬"),
                "ja",
                "en"
        );

        assertEquals(1, batchCalls.get());
        assertEquals(0, textCalls.get());
        assertEquals("BATCH:どちらが好き？", output.translatedText);
        assertEquals(Arrays.asList("BATCH:猫", "BATCH:犬"), output.translatedPolls);
        assertEquals("DeepL", output.providerName);
    }
}
