package app.morphe.extension.newx.postfilter;

import androidx.annotation.Nullable;

import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class PostFilterMatcher {
    private static final Pattern INLINE_URL_PATTERN =
            Pattern.compile("(?i)\\bhttps?://[^\\s<>\"'\\)\\]]+");

    private PostFilterMatcher() {
    }

    public static String findMatchReason(
            @Nullable String postText,
            @Nullable String authorScreenName,
            @Nullable PostFilterRuleStore.Snapshot snapshot
    ) {
        return findMatchReason(postText, authorScreenName, null, null, snapshot);
    }

    public static String findMatchReason(
            @Nullable String postText,
            @Nullable String authorScreenName,
            @Nullable String authorDisplayName,
            @Nullable List<String> urls,
            @Nullable PostFilterRuleStore.Snapshot snapshot
    ) {
        if (snapshot == null || !snapshot.hasEnabledRules()) return null;

        if (snapshot.hasContentRules() && postText != null && !postText.isEmpty()) {
            PhraseMatcher content = snapshot.contentMatcher();
            if (!content.isEmpty() && content.matches(PostFilterRule.normalize(postText))) {
                return "KEYWORD_MAIN_TEXT";
            }
            for (PostFilterRule rule : snapshot.advancedContentRules()) {
                if (rule.matchesCandidate(postText, false)) {
                    return "KEYWORD_MAIN_TEXT";
                }
            }
        }

        if (snapshot.hasUsernameRules() && authorScreenName != null && !authorScreenName.isEmpty()) {
            PhraseMatcher usernames = snapshot.usernameMatcher();
            if (!usernames.isEmpty() && usernames.matches(PostFilterRule.normalizeUsername(authorScreenName))) {
                return "KEYWORD_USERNAME";
            }
            for (PostFilterRule rule : snapshot.advancedUsernameRules()) {
                if (rule.matchesCandidate(authorScreenName, true)) {
                    return "KEYWORD_USERNAME";
                }
            }
        }

        if (snapshot.hasDisplayNameRules() && authorDisplayName != null && !authorDisplayName.isEmpty()) {
            PhraseMatcher displayNames = snapshot.displayNameMatcher();
            if (!displayNames.isEmpty() && displayNames.matches(PostFilterRule.normalize(authorDisplayName))) {
                return "KEYWORD_DISPLAY_NAME";
            }
            for (PostFilterRule rule : snapshot.advancedDisplayNameRules()) {
                if (rule.matchesCandidate(authorDisplayName, false)) {
                    return "KEYWORD_DISPLAY_NAME";
                }
            }
        }

        if (snapshot.hasUrlRules()) {
            List<String> candidates = collectUrlCandidates(urls, postText);
            if (!candidates.isEmpty()) {
                PhraseMatcher urlMatcher = snapshot.urlMatcher();
                boolean hasFastUrls = !urlMatcher.isEmpty();
                List<PostFilterRule> advUrls = snapshot.advancedUrlRules();
                for (String candidate : candidates) {
                    if (hasFastUrls && urlMatcher.matches(PostFilterRule.normalize(candidate))) {
                        return "KEYWORD_URL";
                    }
                    for (PostFilterRule rule : advUrls) {
                        if (rule.matchesCandidate(candidate, false)) {
                            return "KEYWORD_URL";
                        }
                    }
                }
            }
        }

        return null;
    }

    public static String findMatchReason(
            @Nullable String postText,
            @Nullable PostFilterRuleStore.Snapshot snapshot
    ) {
        return findMatchReason(postText, null, null, null, snapshot);
    }

    public static String normalize(String value) {
        return PostFilterRule.normalize(value);
    }

    private static List<String> collectUrlCandidates(@Nullable List<String> explicitUrls, @Nullable String postText) {
        List<String> result = new ArrayList<>();
        if (explicitUrls != null) {
            for (String url : explicitUrls) {
                addUrlAndHost(result, url);
            }
        }
        if (postText != null && !postText.isEmpty() && postText.indexOf("://") >= 0) {
            Matcher matcher = INLINE_URL_PATTERN.matcher(postText);
            while (matcher.find()) {
                addUrlAndHost(result, matcher.group());
            }
        }
        return result;
    }

    private static void addUrlAndHost(List<String> out, @Nullable String rawUrl) {
        if (rawUrl == null) return;
        String trimmed = rawUrl.trim();
        if (trimmed.isEmpty()) return;
        out.add(trimmed);
        try {
            URI uri = new URI(trimmed.contains("://") ? trimmed : "https://" + trimmed);
            String host = uri.getHost();
            if (host != null && !host.isEmpty()) {
                out.add(host);
                if (host.regionMatches(true, 0, "www.", 0, 4) && host.length() > 4) {
                    out.add(host.substring(4));
                }
            }
        } catch (Exception ignored) {
        }
    }
}
