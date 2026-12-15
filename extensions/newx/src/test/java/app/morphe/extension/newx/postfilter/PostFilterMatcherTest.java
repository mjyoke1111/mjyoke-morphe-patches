package app.morphe.extension.newx.postfilter;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;

public class PostFilterMatcherTest {
    @Test
    public void normalizeUsesNfkcAndLocaleRoot() {
        Locale original = Locale.getDefault();
        Locale.setDefault(Locale.forLanguageTag("tr-TR"));
        try {
            assertEquals("fullwidth", PostFilterMatcher.normalize("ＦＵＬＬＷＩＤＴＨ"));
            assertEquals("i", PostFilterMatcher.normalize("I"));
            assertEquals(
                    PostFilterMatcher.normalize("é"),
                    PostFilterMatcher.normalize("e\u0301")
            );
        } finally {
            Locale.setDefault(original);
        }
    }

    @Test
    public void matchesNormalizedMainText() {
        assertEquals("KEYWORD_MAIN_TEXT", reason("Contains ＢＬＯＣＫＥＤ phrase", contentRule("blocked")));
    }

    @Test
    public void doesNotMatchUnrelatedMainText() {
        assertNull(reason("safe post", contentRule("blocked")));
    }

    @Test
    public void disabledRuleDoesNotMatch() {
        PostFilterRule disabled = new PostFilterRule("1", "blocked", true, false, false);
        assertNull(reason("blocked", disabled));
    }

    @Test
    public void usernameOnlyRuleDoesNotMatchMainText() {
        PostFilterRule username = new PostFilterRule("1", "blocked", false, true, true);
        assertNull(reason("blocked", username));
    }

    @Test
    public void nullTextOrSnapshotDoesNotMatch() {
        assertNull(PostFilterMatcher.findMatchReason(null, snapshot(contentRule("blocked"))));
        assertNull(PostFilterMatcher.findMatchReason("blocked", null));
    }

    @Test
    public void matchesUsernameScopeAuthorScreenName() {
        assertEquals(
                "KEYWORD_USERNAME",
                reason("clean body", "@rezero", usernameRule("rezero"))
        );
    }

    @Test
    public void contentScopeDoesNotMatchAuthorScreenName() {
        assertNull(reason("clean body", "@rezero", contentRule("rezero")));
    }

    @Test
    public void usernameScopeDoesNotMatchCleanBody() {
        assertNull(reason("clean body", "@someone", usernameRule("rezero")));
    }

    @Test
    public void matchesMainTextWhenAuthorDoesNotMatch() {
        assertEquals(
                "KEYWORD_MAIN_TEXT",
                reason("rezero is blocked", "@someone", contentRule("rezero"))
        );
    }

    @Test
    public void nullAuthorWithUsernameRuleDoesNotMatch() {
        assertNull(reason("clean body", null, usernameRule("rezero")));
    }

    @Test
    public void legacyOverloadIgnoresUsernameScope() {
        assertNull(PostFilterMatcher.findMatchReason("rezero", snapshot(usernameRule("rezero"))));
        assertEquals(
                "KEYWORD_MAIN_TEXT",
                PostFilterMatcher.findMatchReason("has rezero", snapshot(contentRule("rezero")))
        );
    }

    @Test
    public void usernameRuleStripsLeadingAtSign() {
        PostFilterRule rule = new PostFilterRule("u1", "@SpAmBoT", false, true, true);
        assertEquals("spambot", rule.getNormalizedPhrase());
        assertEquals("spambot", rule.getNormalizedUsernamePhrase());
        assertEquals("KEYWORD_USERNAME", reason("clean", "spambot", rule));
        assertEquals("KEYWORD_USERNAME", reason("clean", "@spambot", rule));
        assertNull(reason("clean", "otherbot", rule));
    }

    @Test
    public void wholeWordAndCaseSensitiveMatchingWorkAccurately() {
        PostFilterRule wholeWord = new PostFilterRule(
                "w1", "cat", true, false, false, false,
                PostFilterRule.MatchMode.WHOLE_WORD, false, true
        );
        assertEquals("KEYWORD_MAIN_TEXT", reason("A cat sat here", wholeWord));
        assertNull(reason("A caterpillar walked by", wholeWord));

        PostFilterRule caseSensitive = new PostFilterRule(
                "c1", "BTC", true, false, false, false,
                PostFilterRule.MatchMode.SUBSTRING, true, true
        );
        assertEquals("KEYWORD_MAIN_TEXT", reason("Buy BTC now", caseSensitive));
        assertNull(reason("Buy btc now", caseSensitive));
    }

    @Test
    public void regexMatchingWorksWithCaseSensitivity() {
        PostFilterRule regexInsensitive = new PostFilterRule(
                "r1", "\\b(?:promo|giveaway)\\s+#?\\d+", true, false, false, false,
                PostFilterRule.MatchMode.REGEX, false, true
        );
        assertEquals("KEYWORD_MAIN_TEXT", reason("Huge GIVEAWAY #42 today!", regexInsensitive));
        assertNull(reason("Huge giveaway soon!", regexInsensitive));

        PostFilterRule regexSensitive = new PostFilterRule(
                "r2", "^URGENT:", true, false, false, false,
                PostFilterRule.MatchMode.REGEX, true, true
        );
        assertEquals("KEYWORD_MAIN_TEXT", reason("URGENT: read this", regexSensitive));
        assertNull(reason("urgent: read this", regexSensitive));
    }

    @Test
    public void matchesDisplayNameAndUrlDomainScopes() {
        PostFilterRule displayRule = new PostFilterRule(
                "d1", "Crypto Signals", false, false, true, false,
                PostFilterRule.MatchMode.SUBSTRING, false, true
        );
        assertEquals(
                "KEYWORD_DISPLAY_NAME",
                PostFilterMatcher.findMatchReason(
                        "clean text",
                        "cleanhandle",
                        "VIP Crypto Signals Daily",
                        null,
                        snapshot(displayRule)
                )
        );
        assertNull(PostFilterMatcher.findMatchReason(
                "Crypto Signals in body",
                "cleanhandle",
                "Normal Name",
                null,
                snapshot(displayRule)
        ));

        PostFilterRule urlRule = new PostFilterRule(
                "url1", "spamdomain.example", false, false, false, true,
                PostFilterRule.MatchMode.SUBSTRING, false, true
        );
        assertEquals(
                "KEYWORD_URL",
                PostFilterMatcher.findMatchReason(
                        "check this out",
                        "cleanhandle",
                        "Normal Name",
                        List.of("https://www.spamdomain.example/promo?x=1"),
                        snapshot(urlRule)
                )
        );
        assertEquals(
                "KEYWORD_URL",
                PostFilterMatcher.findMatchReason(
                        "visit https://spamdomain.example/deal now",
                        "cleanhandle",
                        "Normal Name",
                        null,
                        snapshot(urlRule)
                )
        );
        assertNull(PostFilterMatcher.findMatchReason(
                "no links here",
                "cleanhandle",
                "Normal Name",
                List.of("https://safe.example/article"),
                snapshot(urlRule)
        ));
    }

    @Test
    public void ahoMatcherBinarySearchHandlesManyUnsortedPhrases() {
        PhraseMatcher matcher = PhraseMatcher.of(Arrays.asList(
                "zebra", "apple", "mango", "apricot", "banana", "cherry", "alpha", "omega", "日本語"
        ));
        assertTrue(matcher.matches("contains apricot inside"));
        assertTrue(matcher.matches("prefix 日本語 suffix"));
        assertFalse(matcher.matches("unrelated words only"));
    }

    private static String reason(String text, String authorScreenName, PostFilterRule rule) {
        return PostFilterMatcher.findMatchReason(text, authorScreenName, snapshot(rule));
    }

    private static String reason(String text, PostFilterRule rule) {
        return PostFilterMatcher.findMatchReason(text, snapshot(rule));
    }

    private static PostFilterRuleStore.Snapshot snapshot(PostFilterRule rule) {
        return PostFilterRuleStore.snapshotOf(List.of(rule));
    }

    private static PostFilterRule contentRule(String phrase) {
        return new PostFilterRule("content-" + phrase, phrase, true, false, true);
    }

    private static PostFilterRule usernameRule(String phrase) {
        return new PostFilterRule("username-" + phrase, phrase, false, true, true);
    }
}
