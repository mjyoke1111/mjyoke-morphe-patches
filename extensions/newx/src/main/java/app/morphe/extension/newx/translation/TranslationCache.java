package app.morphe.extension.newx.translation;

import android.util.LruCache;

import java.util.Locale;

/** Small shared in-memory cache so repeated post/reply/poll translations reuse provider answers. */
final class TranslationCache {
    private static final LruCache<String, TranslationResult> CACHE = new LruCache<>(256);

    private TranslationCache() {
    }

    private static String key(TranslationProvider provider, String source, String target, String text) {
        String providerKey = provider == null ? "" : provider.id() + "|" + provider.displayName();
        String sourceKey = source == null ? "" : source.toLowerCase(Locale.ROOT);
        String targetKey = target == null ? "" : target.toLowerCase(Locale.ROOT);
        return providerKey + "\u0000" + sourceKey + "\u0000" + targetKey + "\u0000" + text;
    }

    static TranslationResult get(TranslationProvider provider, String source, String target, String text) {
        if (text == null || text.isEmpty()) return null;
        return CACHE.get(key(provider, source, target, text));
    }

    static void put(TranslationProvider provider, String source, String target, String text, TranslationResult result) {
        if (text == null || text.isEmpty() || result == null) return;
        CACHE.put(key(provider, source, target, text), result);
    }

    static void clear() {
        CACHE.evictAll();
    }
}
