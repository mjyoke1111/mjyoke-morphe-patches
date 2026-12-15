package app.morphe.extension.newx.postfilter;

import androidx.annotation.Nullable;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import app.morphe.extension.newx.settings.NewXLogger;
import app.morphe.extension.shared.settings.BooleanSetting;
import app.morphe.extension.shared.settings.StringSetting;

public final class PostFilterRuleStore {
    static final String ENABLED_KEY = "newx.content.post_filtering.enabled";
    static final String STRUCTURED_RULES_KEY = "newx.content.post_filtering.rules";
    private static final int SCHEMA_VERSION = 1;

    public enum ValidationError {
        BLANK_PHRASE,
        NO_SCOPE,
        DUPLICATE_PHRASE,
        INVALID_REGEX,
        REGEX_TOO_LONG,
    }

    public static final class BulkAddResult {
        private final int added;
        private final int skipped;

        public BulkAddResult(int added, int skipped) {
            this.added = added;
            this.skipped = skipped;
        }

        public int getAdded() {
            return added;
        }

        public int getSkipped() {
            return skipped;
        }
    }

    public static final class ValidationException extends IllegalArgumentException {
        private final ValidationError error;

        ValidationException(ValidationError error) {
            super(error.name());
            this.error = error;
        }

        public ValidationError getError() {
            return error;
        }
    }

    public static final class Snapshot {
        private static final Snapshot EMPTY = new Snapshot(Collections.emptyList());
        private final List<PostFilterRule> rules;
        private final List<String> contentPhrases;
        private final List<String> usernamePhrases;
        private final List<String> displayNamePhrases;
        private final List<String> urlPhrases;
        private final List<PostFilterRule> advancedContentRules;
        private final List<PostFilterRule> advancedUsernameRules;
        private final List<PostFilterRule> advancedDisplayNameRules;
        private final List<PostFilterRule> advancedUrlRules;
        // Built once on first filter pass; snapshots are cached, so the
        // automaton cost amortizes across all timeline loads until rules change.
        private volatile PhraseMatcher contentMatcher;
        private volatile PhraseMatcher usernameMatcher;
        private volatile PhraseMatcher displayNameMatcher;
        private volatile PhraseMatcher urlMatcher;

        private Snapshot(List<PostFilterRule> source) {
            rules = Collections.unmodifiableList(new ArrayList<>(source));
            List<String> content = new ArrayList<>();
            List<String> usernames = new ArrayList<>();
            List<String> displayNames = new ArrayList<>();
            List<String> urls = new ArrayList<>();
            List<PostFilterRule> advContent = new ArrayList<>();
            List<PostFilterRule> advUsernames = new ArrayList<>();
            List<PostFilterRule> advDisplayNames = new ArrayList<>();
            List<PostFilterRule> advUrls = new ArrayList<>();
            for (PostFilterRule rule : rules) {
                if (!rule.isEnabled()) continue;
                boolean fastPath = rule.isFastPathSubstring();
                if (rule.matchesContent()) {
                    if (fastPath) content.add(rule.getNormalizedPhrase());
                    else advContent.add(rule);
                }
                if (rule.matchesUsernames()) {
                    if (fastPath) {
                        String u = rule.getNormalizedUsernamePhrase();
                        if (!u.isEmpty()) usernames.add(u);
                    } else {
                        advUsernames.add(rule);
                    }
                }
                if (rule.matchesDisplayNames()) {
                    if (fastPath) displayNames.add(rule.getNormalizedPhrase());
                    else advDisplayNames.add(rule);
                }
                if (rule.matchesUrls()) {
                    if (fastPath) urls.add(rule.getNormalizedPhrase());
                    else advUrls.add(rule);
                }
            }
            contentPhrases = Collections.unmodifiableList(content);
            usernamePhrases = Collections.unmodifiableList(usernames);
            displayNamePhrases = Collections.unmodifiableList(displayNames);
            urlPhrases = Collections.unmodifiableList(urls);
            advancedContentRules = Collections.unmodifiableList(advContent);
            advancedUsernameRules = Collections.unmodifiableList(advUsernames);
            advancedDisplayNameRules = Collections.unmodifiableList(advDisplayNames);
            advancedUrlRules = Collections.unmodifiableList(advUrls);
        }

        public List<PostFilterRule> getRules() {
            return rules;
        }

        List<String> contentPhrases() {
            return contentPhrases;
        }

        List<String> usernamePhrases() {
            return usernamePhrases;
        }

        List<PostFilterRule> advancedContentRules() {
            return advancedContentRules;
        }

        List<PostFilterRule> advancedUsernameRules() {
            return advancedUsernameRules;
        }

        List<PostFilterRule> advancedDisplayNameRules() {
            return advancedDisplayNameRules;
        }

        List<PostFilterRule> advancedUrlRules() {
            return advancedUrlRules;
        }

        PhraseMatcher contentMatcher() {
            PhraseMatcher matcher = contentMatcher;
            if (matcher != null) return matcher;
            matcher = PhraseMatcher.of(contentPhrases);
            contentMatcher = matcher;
            return matcher;
        }

        PhraseMatcher usernameMatcher() {
            PhraseMatcher matcher = usernameMatcher;
            if (matcher != null) return matcher;
            matcher = PhraseMatcher.of(usernamePhrases);
            usernameMatcher = matcher;
            return matcher;
        }

        PhraseMatcher displayNameMatcher() {
            PhraseMatcher matcher = displayNameMatcher;
            if (matcher != null) return matcher;
            matcher = PhraseMatcher.of(displayNamePhrases);
            displayNameMatcher = matcher;
            return matcher;
        }

        PhraseMatcher urlMatcher() {
            PhraseMatcher matcher = urlMatcher;
            if (matcher != null) return matcher;
            matcher = PhraseMatcher.of(urlPhrases);
            urlMatcher = matcher;
            return matcher;
        }

        public boolean hasEnabledRules() {
            return hasContentRules() || hasUsernameRules() || hasDisplayNameRules() || hasUrlRules();
        }

        public boolean hasContentRules() {
            return !contentPhrases.isEmpty() || !advancedContentRules.isEmpty();
        }

        public boolean hasUsernameRules() {
            return !usernamePhrases.isEmpty() || !advancedUsernameRules.isEmpty();
        }

        public boolean hasDisplayNameRules() {
            return !displayNamePhrases.isEmpty() || !advancedDisplayNameRules.isEmpty();
        }

        public boolean hasUrlRules() {
            return !urlPhrases.isEmpty() || !advancedUrlRules.isEmpty();
        }
    }

    interface Persistence {
        @Nullable String readStructuredRules();
        boolean readEnabled();
        void writeStructuredRules(String value);
        void writeEnabled(boolean enabled);
    }

    private final Object lock = new Object();
    private final Persistence persistence;
    private volatile Snapshot cachedSnapshot;
    private volatile boolean cachedEnabled;
    private volatile boolean loaded;
    private volatile boolean loadCorrupted;

    PostFilterRuleStore(Persistence persistence) {
        this.persistence = persistence;
    }

    public static PostFilterRuleStore shared() {
        return Holder.INSTANCE;
    }

    public static Snapshot snapshotOf(List<PostFilterRule> rules) {
        return rules.isEmpty() ? Snapshot.EMPTY : new Snapshot(rules);
    }

    public Snapshot snapshot() {
        ensureLoaded();
        return cachedSnapshot;
    }

    public boolean isEnabled() {
        ensureLoaded();
        return cachedEnabled;
    }

    public boolean isCorrupted() {
        ensureLoaded();
        return loadCorrupted;
    }

    public void resetCorrupted() {
        ensureLoaded();
        synchronized (lock) {
            loadCorrupted = false;
            publish(Collections.emptyList());
        }
    }

    public void setEnabled(boolean enabled) {
        ensureLoaded();
        synchronized (lock) {
            if (cachedEnabled == enabled) return;
            persistence.writeEnabled(enabled);
            cachedEnabled = enabled;
        }
    }

    public PostFilterRule add(String phrase, boolean matchContent, boolean matchUsernames) {
        return save(null, phrase, matchContent, matchUsernames, false, false,
                PostFilterRule.MatchMode.SUBSTRING, false);
    }

    public PostFilterRule add(
            String phrase,
            boolean matchContent,
            boolean matchUsernames,
            boolean matchDisplayNames,
            boolean matchUrls,
            PostFilterRule.MatchMode matchMode,
            boolean caseSensitive
    ) {
        return save(null, phrase, matchContent, matchUsernames, matchDisplayNames, matchUrls,
                matchMode, caseSensitive);
    }

    public PostFilterRule update(
            String id,
            String phrase,
            boolean matchContent,
            boolean matchUsernames
    ) {
        return save(id, phrase, matchContent, matchUsernames, false, false,
                PostFilterRule.MatchMode.SUBSTRING, false);
    }

    public PostFilterRule update(
            String id,
            String phrase,
            boolean matchContent,
            boolean matchUsernames,
            boolean matchDisplayNames,
            boolean matchUrls,
            PostFilterRule.MatchMode matchMode,
            boolean caseSensitive
    ) {
        return save(id, phrase, matchContent, matchUsernames, matchDisplayNames, matchUrls,
                matchMode, caseSensitive);
    }

    public BulkAddResult bulkAdd(
            String multiLineInput,
            boolean matchContent,
            boolean matchUsernames,
            boolean matchDisplayNames,
            boolean matchUrls,
            PostFilterRule.MatchMode matchMode,
            boolean caseSensitive
    ) {
        ensureLoaded();
        if (!matchContent && !matchUsernames && !matchDisplayNames && !matchUrls) {
            throw new ValidationException(ValidationError.NO_SCOPE);
        }
        synchronized (lock) {
            requireNotCorruptedLocked();
            List<PostFilterRule> updated = new ArrayList<>(cachedSnapshot.rules);
            Set<String> seenKeys = new LinkedHashSet<>();
            for (PostFilterRule existing : updated) {
                seenKeys.add(dedupKey(existing));
            }
            int added = 0;
            int skipped = 0;
            if (multiLineInput != null) {
                for (String rawLine : multiLineInput.split("\r?\n")) {
                    String trimmed = rawLine.trim();
                    if (trimmed.isEmpty()) continue;
                    try {
                        PostFilterRule candidate = buildValidatedRule(
                                UUID.randomUUID().toString(),
                                trimmed,
                                matchContent,
                                matchUsernames,
                                matchDisplayNames,
                                matchUrls,
                                matchMode,
                                caseSensitive,
                                true
                        );
                        String key = dedupKey(candidate);
                        if (seenKeys.add(key)) {
                            updated.add(candidate);
                            added++;
                        } else {
                            skipped++;
                        }
                    } catch (IllegalArgumentException ignored) {
                        skipped++;
                    }
                }
            }
            if (added > 0) {
                publish(updated);
            }
            return new BulkAddResult(added, skipped);
        }
    }

    public String exportJson() {
        ensureLoaded();
        synchronized (lock) {
            try {
                return new JSONObject(serialize(cachedSnapshot.rules)).toString(2);
            } catch (JSONException exception) {
                throw new IllegalStateException("Could not export post-filter rules", exception);
            }
        }
    }

    public int importJson(String serialized, boolean replaceExisting) throws JSONException {
        ensureLoaded();
        List<PostFilterRule> incoming = deserialize(serialized);
        synchronized (lock) {
            List<PostFilterRule> updated = replaceExisting
                    ? new ArrayList<>()
                    : new ArrayList<>(cachedSnapshot.rules);
            Set<String> seenKeys = new LinkedHashSet<>();
            for (PostFilterRule existing : updated) {
                seenKeys.add(dedupKey(existing));
            }
            int added = 0;
            for (PostFilterRule rule : incoming) {
                if (seenKeys.add(dedupKey(rule))) {
                    updated.add(rule);
                    added++;
                }
            }
            loadCorrupted = false;
            publish(updated);
            return added;
        }
    }

    public void remove(String id) {
        ensureLoaded();
        synchronized (lock) {
            requireNotCorruptedLocked();
            List<PostFilterRule> updated = new ArrayList<>(cachedSnapshot.rules);
            if (!updated.removeIf(rule -> rule.getId().equals(id))) return;
            publish(updated);
        }
    }

    public void setRuleEnabled(String id, boolean enabled) {
        ensureLoaded();
        synchronized (lock) {
            requireNotCorruptedLocked();
            List<PostFilterRule> updated = new ArrayList<>(cachedSnapshot.rules);
            for (int index = 0; index < updated.size(); index++) {
                PostFilterRule rule = updated.get(index);
                if (!rule.getId().equals(id)) continue;
                if (rule.isEnabled() == enabled) return;
                updated.set(index, rule.withEnabled(enabled));
                publish(updated);
                return;
            }
        }
    }

    private PostFilterRule save(
            @Nullable String id,
            String phrase,
            boolean matchContent,
            boolean matchUsernames,
            boolean matchDisplayNames,
            boolean matchUrls,
            PostFilterRule.MatchMode matchMode,
            boolean caseSensitive
    ) {
        ensureLoaded();
        String trimmedPhrase = phrase == null ? "" : phrase.trim();
        synchronized (lock) {
            requireNotCorruptedLocked();
            List<PostFilterRule> updated = new ArrayList<>(cachedSnapshot.rules);
            int existingIndex = id == null ? -1 : indexOf(updated, id);
            if (id != null && existingIndex < 0) {
                throw new IllegalArgumentException("Unknown post-filter rule: " + id);
            }
            boolean enabled = existingIndex < 0 || updated.get(existingIndex).isEnabled();
            PostFilterRule saved = buildValidatedRule(
                    id == null ? UUID.randomUUID().toString() : id,
                    trimmedPhrase,
                    matchContent,
                    matchUsernames,
                    matchDisplayNames,
                    matchUrls,
                    matchMode,
                    caseSensitive,
                    enabled
            );
            String candidateKey = dedupKey(saved);
            for (PostFilterRule existing : cachedSnapshot.rules) {
                if (existing.getId().equals(id)) continue;
                if (dedupKey(existing).equals(candidateKey)) {
                    throw new ValidationException(ValidationError.DUPLICATE_PHRASE);
                }
            }
            if (existingIndex < 0) {
                updated.add(saved);
            } else {
                updated.set(existingIndex, saved);
            }
            publish(updated);
            return saved;
        }
    }

    private static PostFilterRule buildValidatedRule(
            String id,
            String trimmedPhrase,
            boolean matchContent,
            boolean matchUsernames,
            boolean matchDisplayNames,
            boolean matchUrls,
            PostFilterRule.MatchMode matchMode,
            boolean caseSensitive,
            boolean enabled
    ) {
        if (!matchContent && !matchUsernames && !matchDisplayNames && !matchUrls) {
            throw new ValidationException(ValidationError.NO_SCOPE);
        }
        PostFilterRule.MatchMode resolvedMode =
                matchMode == null ? PostFilterRule.MatchMode.SUBSTRING : matchMode;
        if (resolvedMode == PostFilterRule.MatchMode.REGEX) {
            if (trimmedPhrase.isEmpty()) {
                throw new ValidationException(ValidationError.BLANK_PHRASE);
            }
            if (trimmedPhrase.length() > PostFilterRule.MAX_REGEX_LENGTH) {
                throw new ValidationException(ValidationError.REGEX_TOO_LONG);
            }
            try {
                PostFilterRule.compileRegex(trimmedPhrase, caseSensitive);
            } catch (IllegalArgumentException exception) {
                throw new ValidationException(ValidationError.INVALID_REGEX);
            }
        } else {
            boolean usernameOnly = matchUsernames && !matchContent && !matchDisplayNames && !matchUrls;
            String normalized = usernameOnly
                    ? PostFilterRule.normalizeUsername(trimmedPhrase)
                    : PostFilterRule.normalize(trimmedPhrase);
            if (normalized.isEmpty()) {
                throw new ValidationException(ValidationError.BLANK_PHRASE);
            }
        }
        return new PostFilterRule(
                id,
                trimmedPhrase,
                matchContent,
                matchUsernames,
                matchDisplayNames,
                matchUrls,
                resolvedMode,
                caseSensitive,
                enabled
        );
    }

    private static String dedupKey(PostFilterRule rule) {
        if (rule.getMatchMode() == PostFilterRule.MatchMode.SUBSTRING && !rule.isCaseSensitive()) {
            return rule.getNormalizedPhrase();
        }
        return rule.getMatchMode().name()
                + "|" + rule.isCaseSensitive()
                + "|" + rule.getNormalizedPhrase();
    }

    private void requireNotCorruptedLocked() {
        if (loadCorrupted) {
            throw new IllegalStateException(
                    "Post-filter rules storage is corrupted; import or reset before mutating"
            );
        }
    }

    private void ensureLoaded() {
        if (loaded) return;
        synchronized (lock) {
            if (loaded) return;
            cachedEnabled = persistence.readEnabled();
            cachedSnapshot = loadRules();
            loaded = true;
        }
    }

    private Snapshot loadRules() {
        String structured = persistence.readStructuredRules();
        if (structured != null && !structured.isEmpty()) {
            try {
                loadCorrupted = false;
                return new Snapshot(deserialize(structured));
            } catch (JSONException | IllegalArgumentException exception) {
                loadCorrupted = true;
                NewXLogger.printException(() -> "Failed to read NewX post-filter rules", exception);
                return Snapshot.EMPTY;
            }
        }

        loadCorrupted = false;
        return Snapshot.EMPTY;
    }

    private void publish(List<PostFilterRule> rules) {
        String serialized = serialize(rules);
        persistence.writeStructuredRules(serialized);
        cachedSnapshot = rules.isEmpty() ? Snapshot.EMPTY : new Snapshot(rules);
    }

    static String serialize(List<PostFilterRule> rules) {
        try {
            JSONObject root = new JSONObject();
            root.put("version", SCHEMA_VERSION);
            JSONArray serializedRules = new JSONArray();
            for (PostFilterRule rule : rules) {
                JSONObject serializedRule = new JSONObject();
                serializedRule.put("id", rule.getId());
                serializedRule.put("phrase", rule.getPhrase());
                serializedRule.put("content", rule.matchesContent());
                serializedRule.put("usernames", rule.matchesUsernames());
                if (rule.matchesDisplayNames()) {
                    serializedRule.put("displayNames", true);
                }
                if (rule.matchesUrls()) {
                    serializedRule.put("urls", true);
                }
                if (rule.getMatchMode() != PostFilterRule.MatchMode.SUBSTRING) {
                    serializedRule.put("matchMode", rule.getMatchMode().name());
                }
                if (rule.isCaseSensitive()) {
                    serializedRule.put("caseSensitive", true);
                }
                serializedRule.put("enabled", rule.isEnabled());
                serializedRules.put(serializedRule);
            }
            root.put("rules", serializedRules);
            return root.toString();
        } catch (JSONException exception) {
            throw new IllegalStateException("Could not serialize post-filter rules", exception);
        }
    }

    static List<PostFilterRule> deserialize(String serialized) throws JSONException {
        JSONObject root = new JSONObject(serialized);
        int version = root.getInt("version");
        if (version != SCHEMA_VERSION) {
            throw new IllegalArgumentException("Unsupported post-filter schema version: " + version);
        }

        JSONArray serializedRules = root.getJSONArray("rules");
        List<PostFilterRule> rules = new ArrayList<>();
        Set<String> seenKeys = new LinkedHashSet<>();
        for (int index = 0; index < serializedRules.length(); index++) {
            JSONObject value = serializedRules.getJSONObject(index);
            PostFilterRule.MatchMode matchMode =
                    PostFilterRule.MatchMode.parse(value.optString("matchMode", "SUBSTRING"));
            boolean caseSensitive = value.optBoolean("caseSensitive", false);
            PostFilterRule rule = new PostFilterRule(
                    value.getString("id"),
                    value.getString("phrase").trim(),
                    value.getBoolean("content"),
                    value.getBoolean("usernames"),
                    value.optBoolean("displayNames", false),
                    value.optBoolean("urls", false),
                    matchMode,
                    caseSensitive,
                    value.getBoolean("enabled")
            );
            if (rule.getId().isEmpty() || rule.getNormalizedPhrase().isEmpty()) {
                throw new IllegalArgumentException("Invalid post-filter rule");
            }
            if (!rule.hasAnyScope()) {
                throw new IllegalArgumentException("Post-filter rule has no scope");
            }
            if (!seenKeys.add(dedupKey(rule))) {
                throw new IllegalArgumentException("Duplicate post-filter phrase");
            }
            rules.add(rule);
        }
        return Collections.unmodifiableList(rules);
    }

    private static int indexOf(List<PostFilterRule> rules, String id) {
        for (int index = 0; index < rules.size(); index++) {
            if (rules.get(index).getId().equals(id)) return index;
        }
        return -1;
    }

    private static final class Holder {
        private static final PostFilterRuleStore INSTANCE =
                new PostFilterRuleStore(new SharedPreferencesPersistence());
    }

    private static final class SharedPreferencesPersistence implements Persistence {
        private static final BooleanSetting ENABLED_SETTING = new BooleanSetting(ENABLED_KEY, true);
        private static final StringSetting STRUCTURED_RULES_SETTING =
                new StringSetting(STRUCTURED_RULES_KEY, "");

        @Override
        public String readStructuredRules() {
            String serializedRules = STRUCTURED_RULES_SETTING.get();
            return serializedRules.isEmpty() ? null : serializedRules;
        }

        @Override
        public boolean readEnabled() {
            return ENABLED_SETTING.get();
        }

        @Override
        public void writeStructuredRules(String value) {
            STRUCTURED_RULES_SETTING.save(value);
        }

        @Override
        public void writeEnabled(boolean enabled) {
            ENABLED_SETTING.save(enabled);
        }
    }
}
