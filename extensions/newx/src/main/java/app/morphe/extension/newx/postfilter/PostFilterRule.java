package app.morphe.extension.newx.postfilter;

import androidx.annotation.Nullable;

import java.text.Normalizer;
import java.util.Locale;
import java.util.Objects;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

public final class PostFilterRule {
    public static final int MAX_REGEX_LENGTH = 256;

    public enum MatchMode {
        SUBSTRING,
        WHOLE_WORD,
        REGEX;

        public static MatchMode parse(@Nullable String raw) {
            if (raw == null || raw.isEmpty()) return SUBSTRING;
            for (MatchMode mode : values()) {
                if (mode.name().equalsIgnoreCase(raw)) return mode;
            }
            return SUBSTRING;
        }
    }

    private final String id;
    private final String phrase;
    private final String normalizedPhrase;
    private final String normalizedUsernamePhrase;
    private final boolean matchContent;
    private final boolean matchUsernames;
    private final boolean matchDisplayNames;
    private final boolean matchUrls;
    private final MatchMode matchMode;
    private final boolean caseSensitive;
    private final boolean enabled;
    @Nullable private final Pattern compiledRegex;

    public PostFilterRule(
            String id,
            String phrase,
            boolean matchContent,
            boolean matchUsernames,
            boolean enabled
    ) {
        this(id, phrase, matchContent, matchUsernames, false, false, MatchMode.SUBSTRING, false, enabled);
    }

    public PostFilterRule(
            String id,
            String phrase,
            boolean matchContent,
            boolean matchUsernames,
            boolean matchDisplayNames,
            boolean matchUrls,
            MatchMode matchMode,
            boolean caseSensitive,
            boolean enabled
    ) {
        this.id = Objects.requireNonNull(id);
        this.phrase = Objects.requireNonNull(phrase);
        this.matchContent = matchContent;
        this.matchUsernames = matchUsernames;
        this.matchDisplayNames = matchDisplayNames;
        this.matchUrls = matchUrls;
        this.matchMode = matchMode == null ? MatchMode.SUBSTRING : matchMode;
        this.caseSensitive = caseSensitive;
        this.enabled = enabled;

        boolean usernameOnly = matchUsernames && !matchContent && !matchDisplayNames && !matchUrls;
        if (this.matchMode == MatchMode.REGEX) {
            this.normalizedPhrase = this.phrase.trim();
            this.normalizedUsernamePhrase = this.normalizedPhrase;
            this.compiledRegex = compileRegex(this.normalizedPhrase, this.caseSensitive);
        } else {
            this.normalizedUsernamePhrase = normalizeUsername(this.phrase);
            this.normalizedPhrase = usernameOnly ? this.normalizedUsernamePhrase : normalize(this.phrase);
            this.compiledRegex = null;
        }
    }

    public String getId() {
        return id;
    }

    public String getPhrase() {
        return phrase;
    }

    public String getNormalizedPhrase() {
        return normalizedPhrase;
    }

    public String getNormalizedUsernamePhrase() {
        return normalizedUsernamePhrase;
    }

    public boolean matchesContent() {
        return matchContent;
    }

    public boolean matchesUsernames() {
        return matchUsernames;
    }

    public boolean matchesDisplayNames() {
        return matchDisplayNames;
    }

    public boolean matchesUrls() {
        return matchUrls;
    }

    public boolean hasAnyScope() {
        return matchContent || matchUsernames || matchDisplayNames || matchUrls;
    }

    public MatchMode getMatchMode() {
        return matchMode;
    }

    public boolean isCaseSensitive() {
        return caseSensitive;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public boolean isFastPathSubstring() {
        return matchMode == MatchMode.SUBSTRING && !caseSensitive;
    }

    public PostFilterRule withEnabled(boolean newEnabled) {
        return new PostFilterRule(
                id,
                phrase,
                matchContent,
                matchUsernames,
                matchDisplayNames,
                matchUrls,
                matchMode,
                caseSensitive,
                newEnabled
        );
    }

    /** Matches this rule against a raw candidate string (used for whole-word, regex, and case-sensitive rules). */
    boolean matchesCandidate(@Nullable String rawCandidate, boolean isUsernameTarget) {
        if (rawCandidate == null || rawCandidate.isEmpty()) return false;
        String candidate = isUsernameTarget ? stripLeadingAt(rawCandidate) : rawCandidate;
        if (candidate.isEmpty()) return false;

        if (matchMode == MatchMode.REGEX) {
            return compiledRegex != null && compiledRegex.matcher(candidate).find();
        }

        String needle;
        String haystack;
        if (caseSensitive) {
            String trimmed = phrase.trim();
            needle = isUsernameTarget ? stripLeadingAt(trimmed) : trimmed;
            haystack = isAscii(candidate) ? candidate : Normalizer.normalize(candidate, Normalizer.Form.NFKC);
            if (!isAscii(needle)) {
                needle = Normalizer.normalize(needle, Normalizer.Form.NFKC);
            }
        } else {
            needle = isUsernameTarget ? normalizedUsernamePhrase : normalizedPhrase;
            haystack = normalize(candidate);
        }
        if (needle.isEmpty()) return false;

        if (matchMode == MatchMode.WHOLE_WORD) {
            return containsWholeWord(haystack, needle);
        }
        return haystack.contains(needle);
    }

    private static boolean containsWholeWord(String haystack, String needle) {
        int needleLen = needle.length();
        int from = 0;
        while (from <= haystack.length() - needleLen) {
            int idx = haystack.indexOf(needle, from);
            if (idx < 0) return false;
            boolean startOk = idx == 0 || !isWordChar(haystack.charAt(idx - 1));
            int end = idx + needleLen;
            boolean endOk = end == haystack.length() || !isWordChar(haystack.charAt(end));
            if (startOk && endOk) return true;
            from = idx + 1;
        }
        return false;
    }

    private static boolean isWordChar(char c) {
        return Character.isLetterOrDigit(c) || c == '_';
    }

    static Pattern compileRegex(String patternText, boolean caseSensitive) {
        if (patternText == null || patternText.isEmpty()) {
            throw new IllegalArgumentException("Regex pattern must not be empty");
        }
        if (patternText.length() > MAX_REGEX_LENGTH) {
            throw new IllegalArgumentException("Regex pattern exceeds max length " + MAX_REGEX_LENGTH);
        }
        int flags = Pattern.UNICODE_CASE;
        if (!caseSensitive) {
            flags |= Pattern.CASE_INSENSITIVE;
        }
        try {
            return Pattern.compile(patternText, flags);
        } catch (PatternSyntaxException exception) {
            throw new IllegalArgumentException("Invalid regex pattern: " + exception.getDescription(), exception);
        }
    }

    static String normalize(String value) {
        if (value == null) return "";
        // NFKC is the identity on pure-ASCII input, so skip the Normalizer there.
        if (isAscii(value)) return value.trim().toLowerCase(Locale.ROOT);
        return Normalizer.normalize(value, Normalizer.Form.NFKC)
                .trim()
                .toLowerCase(Locale.ROOT);
    }

    static String normalizeUsername(String value) {
        if (value == null) return "";
        return stripLeadingAt(normalize(value));
    }

    static String stripLeadingAt(String value) {
        if (value == null) return "";
        String trimmed = value.trim();
        int start = 0;
        while (start < trimmed.length() && trimmed.charAt(start) == '@') {
            start++;
        }
        return start == 0 ? trimmed : trimmed.substring(start).trim();
    }

    private static boolean isAscii(String value) {
        for (int index = 0; index < value.length(); index++) {
            if (value.charAt(index) > 127) return false;
        }
        return true;
    }
}
