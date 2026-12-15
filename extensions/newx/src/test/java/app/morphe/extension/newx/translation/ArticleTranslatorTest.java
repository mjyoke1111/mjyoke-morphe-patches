package app.morphe.extension.newx.translation;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

public final class ArticleTranslatorTest {
    @Test
    public void buildBatchesIsolatesParagraphBreaksAndSkipsAlreadyTranslated() {
        List<String> texts = Arrays.asList(
                "Title",
                "Short para 1",
                "Short para 2",
                "Multi\n\nparagraph block",
                "Short para 3"
        );
        String[] already = new String[texts.size()];
        already[0] = "Translated Title";

        List<List<Integer>> batches = ArticleTranslator.buildBatches(texts, already);
        assertEquals(3, batches.size());
        assertEquals(Arrays.asList(1, 2), batches.get(0));
        assertEquals(Collections.singletonList(3), batches.get(1));
        assertEquals(Collections.singletonList(4), batches.get(2));
    }

    @Test
    public void translateBatchUsesSingleCallWhenParagraphCountMatches() throws Exception {
        List<String> texts = Arrays.asList("Hola", "Mundo", "Adios");
        String[] output = new String[3];
        AtomicInteger batchCalls = new AtomicInteger();
        AtomicInteger singleCalls = new AtomicInteger();
        Map<String, String> cached = new HashMap<>();

        ArticleTranslator.translateBatchInto(
                Arrays.asList(0, 1, 2),
                texts,
                output,
                joined -> {
                    batchCalls.incrementAndGet();
                    return new TranslationResult("Hello\n\nWorld\n\nGoodbye", "es");
                },
                single -> {
                    singleCalls.incrementAndGet();
                    return new TranslationResult("single:" + single, "es");
                },
                (orig, res) -> cached.put(orig, res.text)
        );

        assertEquals(1, batchCalls.get());
        assertEquals(0, singleCalls.get());
        assertEquals("Hello", output[0]);
        assertEquals("World", output[1]);
        assertEquals("Goodbye", output[2]);
        assertEquals("World", cached.get("Mundo"));
    }

    @Test
    public void translateBatchFallsBackToSingleCallsWhenProviderMergesParagraphs() throws Exception {
        List<String> texts = Arrays.asList("Hola", "Mundo");
        String[] output = new String[2];
        AtomicInteger singleCalls = new AtomicInteger();

        ArticleTranslator.translateBatchInto(
                Arrays.asList(0, 1),
                texts,
                output,
                joined -> new TranslationResult("Hello World (merged)", "es"),
                single -> {
                    singleCalls.incrementAndGet();
                    return new TranslationResult("T:" + single, "es");
                },
                null
        );

        assertEquals(2, singleCalls.get());
        assertEquals("T:Hola", output[0]);
        assertEquals("T:Mundo", output[1]);
    }

    @Test
    public void normalizedEqualsIgnoresCaseAndWhitespace() {
        assertTrue(ArticleTranslator.normalizedEquals("  Hello   World ", "hello world"));
        assertFalse(ArticleTranslator.normalizedEquals("Bonjour", "Hello"));
        assertFalse(ArticleTranslator.normalizedEquals(null, "Hello"));
    }

    @Test
    public void buildBatchesIsolatesCrLfBlankLinesWhitespaceLinesAndCodeFences() {
        List<String> texts = Arrays.asList(
                "Short 1",
                "Line A\r\n\r\nLine B",
                "Line C\n   \nLine D",
                "Intro\n```java\nint x = 1;\n```",
                "Short 2"
        );
        String[] already = new String[texts.size()];

        List<List<Integer>> batches = ArticleTranslator.buildBatches(texts, already);
        assertEquals(5, batches.size());
        assertEquals(Collections.singletonList(0), batches.get(0));
        assertEquals(Collections.singletonList(1), batches.get(1));
        assertEquals(Collections.singletonList(2), batches.get(2));
        assertEquals(Collections.singletonList(3), batches.get(3));
        assertEquals(Collections.singletonList(4), batches.get(4));
    }

    @Test
    public void selectProbeIndexPrefersLongestNonMarkdownBodyOverEnglishTitle() {
        List<ArticleTranslator.SlotKind> kinds = Arrays.asList(
                ArticleTranslator.SlotKind.TITLE,
                ArticleTranslator.SlotKind.MARKDOWN_BLOCK,
                ArticleTranslator.SlotKind.TEXT_BLOCK,
                ArticleTranslator.SlotKind.TEXT_BLOCK
        );
        List<String> texts = Arrays.asList(
                "Release Notes 2026",
                "```python\nprint('very very long markdown block with lots of code')\n```",
                "短い段落",
                "これは記事本文の中で最も長い日本語の段落であり、タイトルが英語でも誤ってスキップされないようにプローブ対象になります。"
        );
        assertEquals(3, ArticleTranslator.selectProbeIndex(kinds, texts));

        // Falls back cleanly when no body text blocks exist.
        assertEquals(
                1,
                ArticleTranslator.selectProbeIndex(
                        Arrays.asList(ArticleTranslator.SlotKind.TITLE, ArticleTranslator.SlotKind.CONTENT_SUMMARY),
                        Arrays.asList("English Title", "Resumen del articulo en espanol")
                )
        );
        assertEquals(
                1,
                ArticleTranslator.selectProbeIndex(
                        Arrays.asList(ArticleTranslator.SlotKind.TITLE, ArticleTranslator.SlotKind.MARKDOWN_BLOCK),
                        Arrays.asList("English Title", "Markdown paragraph in French")
                )
        );
    }

    @Test
    public void shouldSkipDraftSkipsDraftArticlesAndEmptyIds() {
        assertTrue(ArticleTranslator.shouldSkipDraft(true, "article-123"));
        assertTrue(ArticleTranslator.shouldSkipDraft(false, ""));
        assertTrue(ArticleTranslator.shouldSkipDraft(false, null));
        assertFalse(ArticleTranslator.shouldSkipDraft(false, "article-123"));
    }

    @Test
    public void isTranslatableUsesCodePointsForSupplementaryLetters() {
        // U+20000 (CJK Unified Ideographs Extension B) requires surrogate pair handling.
        assertTrue(ArticleTranslator.isTranslatable("\uD840\uDC00"));
        assertTrue(ArticleTranslator.isTranslatable("123 abc"));
        assertFalse(ArticleTranslator.isTranslatable("1234567890"));
        assertFalse(ArticleTranslator.isTranslatable("\uD83D\uDE80\uD83D\uDD25 !!!"));
        assertFalse(ArticleTranslator.isTranslatable("   "));
        assertFalse(ArticleTranslator.isTranslatable(null));
    }

    @Test
    public void translateMarkdownPreservingCodeFencesKeepsCodeBlocksVerbatim() throws Exception {
        String markdown = "最初の説明文です。\n\n```java\nString greeting = \"こんにちは\";\nSystem.out.println(greeting);\n```\n\n次の段落です。";
        AtomicInteger calls = new AtomicInteger();

        String translated = ArticleTranslator.translateMarkdownPreservingCodeFences(
                markdown,
                prose -> {
                    calls.incrementAndGet();
                    return new TranslationResult("[TR:" + prose + "]", "ja");
                }
        );

        assertEquals(2, calls.get());
        assertEquals(
                "[TR:最初の説明文です。]\n\n```java\nString greeting = \"こんにちは\";\nSystem.out.println(greeting);\n```\n\n[TR:次の段落です。]",
                translated
        );

        // Pure fenced code block must not call the translator at all.
        AtomicInteger codeOnlyCalls = new AtomicInteger();
        String codeOnly = "```python\nprint('hello')\n```";
        assertEquals(
                codeOnly,
                ArticleTranslator.translateMarkdownPreservingCodeFences(
                        codeOnly,
                        prose -> {
                            codeOnlyCalls.incrementAndGet();
                            return new TranslationResult("BAD", "en");
                        }
                )
        );
        assertEquals(0, codeOnlyCalls.get());
    }
}
