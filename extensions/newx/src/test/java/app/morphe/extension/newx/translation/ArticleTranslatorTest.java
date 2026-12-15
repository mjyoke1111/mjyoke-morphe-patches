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
}
