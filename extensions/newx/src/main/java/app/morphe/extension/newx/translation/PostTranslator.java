package app.morphe.extension.newx.translation;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.widget.LinearLayout;
import android.widget.TextView;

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
import app.morphe.extension.crimera.settings.SettingsUi;
import app.morphe.extension.crimera.theme.PikoTheme;
import app.morphe.extension.crimera.ui.ButtonView;
import app.morphe.extension.crimera.ui.TrayView;
import app.morphe.extension.newx.misc.NewXPostOptionActions;
import app.morphe.extension.newx.misc.NewXPostOptions;
import app.morphe.extension.newx.settings.NewXLogger;
import app.morphe.extension.newx.utils.NewXUtils;
import app.morphe.extension.shared.StringRef;
import app.morphe.extension.shared.Utils;

/**
 * Runs the selected translation provider for NewX's "Translate" post-menu option, inline translate
 * button, and automatic post/reply translation across timelines, stacked comment lists, and
 * focused post details.
 */
public final class PostTranslator {
    public static final String MENU_SETTING = "newx.translation.menu_option";
    public static final String FORCE_BUTTON_SETTING = "newx.translation.force_button";
    public static final String INLINE_SETTING = "newx.translation.inline";
    public static final String AUTO_SETTING = "newx.translation.auto";
    private static final String OPTION_NAME = NewXPostOptionActions.TRANSLATE_ACTION;
    private static final String URT_POST_CLASS = "com.x.models.timelines.items.UrtTimelinePost";
    private static final int MAX_POLL_CHOICES = 4;
    private static volatile Handler mainHandler;
    private static final AtomicLong NEXT_GENERATION = new AtomicLong();
    private static final Map<Object, Long> LATEST_GENERATION =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final Set<Object> AUTO_TRANSLATION_STARTED =
            Collections.synchronizedSet(Collections.newSetFromMap(new WeakHashMap<>()));
    private static final LinkedHashMap<String, Object> TIMELINE_STATES =
            new LinkedHashMap<String, Object>(64, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, Object> eldest) {
                    return size() > 256;
                }
            };
    private static final Set<String> TIMELINE_IN_FLIGHT = ConcurrentHashMap.newKeySet();
    private static final Object TIMELINE_FAILED = new Object();
    private static final ThreadPoolExecutor EXECUTOR = new ThreadPoolExecutor(
            3,
            3,
            30L,
            TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(128),
            new TranslationThreadFactory(),
            new ThreadPoolExecutor.AbortPolicy()
    );

    static {
        EXECUTOR.allowCoreThreadTimeOut(true);
        TranslationCache.addClearListener(PostTranslator::clearTimelineStates);
    }

    private PostTranslator() {
    }

    private static Handler mainHandler() {
        Handler current = mainHandler;
        if (current == null) {
            current = new Handler(Looper.getMainLooper());
            mainHandler = current;
        }
        return current;
    }

    static void clearTimelineStates() {
        synchronized (TIMELINE_STATES) {
            TIMELINE_STATES.clear();
        }
        TIMELINE_IN_FLIGHT.clear();
        AUTO_TRANSLATION_STARTED.clear();
    }

    public static List<?> addOption(List<?> groups) {
        return NewXPostOptions.addOption(groups, OPTION_NAME, menuEnabled());
    }

    public static String labelFor(Object action, Object originalLabel) {
        if (isTranslateAction(action)) {
            return strOrFallback("piko_newx_translation_menu_action", "Translate");
        }
        return originalLabel instanceof String ? (String) originalLabel : null;
    }

    public static boolean usesIcon(Object action) {
        return isTranslateAction(action);
    }

    public static boolean handleOptionAction(Object presenter, Object action) {
        if (!isTranslateAction(action)) return false;

        try {
            NewXUtils.PresenterData presenterData = NewXUtils.findPresenterData(presenter, URT_POST_CLASS);
            Context context = presenterData.getContext();
            Object post = presenterData.getValue();
            if (context == null || post == null) {
                Utils.showToastShort(strOrFallback(
                        "piko_newx_translation_error_no_post",
                        "Could not find the selected post"
                ));
                return true;
            }

            Activity activity = NewXUtils.findUsableActivity(context);
            if (activity == null) {
                Utils.showToastShort(strOrFallback(
                        "piko_newx_translation_error_no_screen",
                        "Could not find the active screen"
                ));
                return true;
            }

            Object canonicalPost = readCanonicalPostOrNull(post);
            String text = visibleText(canonicalPost, readPostTextOrNull(post));
            if (text == null || text.trim().isEmpty()) {
                Utils.showToastShort(strOrFallback(
                        "piko_newx_translation_error_no_text",
                        "This post has no text to translate"
                ));
                return true;
            }
            String postId = NewXUtils.identifierToString(readPostIdOrNull(post));
            String sourceLanguage = canonicalPost == null
                    ? null
                    : normalizeLanguage(readModelSourceLanguageOrNull(canonicalPost));

            NewXUtils.runOnUiThread(() -> showSheet(activity, text, postId, sourceLanguage));
            return true;
        } catch (IllegalAccessException | RuntimeException exception) {
            NewXLogger.printException(() -> "Failed to open NewX translation", exception);
            Utils.showToastShort(strOrFallback(
                    "piko_newx_translation_error_generic",
                    "Could not translate this post"
            ));
            return true;
        }
    }

    /** Returns true when this request was accepted in place of NewX's original Grok request. */
    public static boolean translate(Object presenter, Object callback) {
        if (!inlineEnabled()) return false;
        // A malformed caller should not silently route the action back to Grok.
        if (presenter == null || callback == null) return true;
        long generation = NEXT_GENERATION.incrementAndGet();
        LATEST_GENERATION.put(presenter, generation);
        try {
            publishLoading(callback);

            String text = visibleText(readPostModel(presenter), readText(presenter));
            String sourceLanguage = normalizeLanguage(readSourceLanguage(presenter));
            List<String> pollChoices = snapshotPollChoices(readPollChoices(presenter));
            if ((text == null || text.trim().isEmpty()) && pollChoices.isEmpty()) {
                throw new IOException("No translatable post text or poll choices");
            }

            final TranslationProvider provider = inlineTextProvider();
            final String postText = text == null ? "" : text;
            final String target = resolveTargetLanguage();
            final String source = sourceLanguage;
            final List<String> choices = pollChoices;
            EXECUTOR.execute(() -> translateRequest(
                    presenter,
                    callback,
                    generation,
                    provider,
                    postText,
                    choices,
                    target,
                    source
            ));
        } catch (Exception exception) {
            finishWithError(presenter, callback, generation, exception);
        }
        return true;
    }

    /** Keeps NewX's native eligibility result unless the force-show preference is enabled. */
    public static boolean shouldShowButton(boolean original) {
        return original || forceButtonEnabled();
    }

    /** Keeps NewX's Grok UI enabled when its original flag is set or a forced or inline translation is active. */
    public static boolean shouldEnableFeature(boolean original) {
        return original || forceButtonEnabled() || inlineEnabled();
    }

    /** Keeps NewX's poll translation enabled when its original flag is set or inline translation is active. */
    public static boolean shouldEnablePollTranslation(boolean original) {
        return original || inlineEnabled();
    }

    /**
     * Keeps NewX's automatic post translation enabled when the auto-translate preference is on, and
     * hides the remote Grok translation settings while the inline translator replaces them.
     */
    public static boolean useOriginalSettings(boolean original) {
        if (autoTranslateEnabled()) return true;
        return original && !inlineEnabled();
    }

    /** Hides X's remote Grok auto-translate settings gear on timeline/comment cards when replaced. */
    public static boolean useTimelineOriginalSettings(boolean original) {
        return original && !inlineEnabled();
    }

    /** True when the user asked for every non-target-language post to be translated automatically. */
    public static boolean autoTranslateEnabled() {
        return SettingsRegistry.getBooleanOrDefault(AUTO_SETTING, false);
    }

    /**
     * Resolves provider-backed automatic translation for X's timeline and stacked comment-list
     * presenter. When auto-translate is enabled and the post language differs from the target,
     * subscribes the composable to a per-post Compose MutableState and returns a synthesized
     * Available translation model as soon as the selected provider completes (or synchronously on
     * cache hit). While a request is in flight, returns null so the presenter does not freeze an
     * untranslated or Grok-supplied payload in its unkeyed remember slot.
     */
    public static Object resolveTimelineTranslation(Object timelinePresenter, Object originalTranslation) {
        if (!autoTranslateEnabled() || timelinePresenter == null) return originalTranslation;
        try {
            Object post = readTimelinePostModel(timelinePresenter);
            if (post == null) return originalTranslation;

            String source = normalizeLanguage(readModelSourceLanguageOrNull(post));
            String target = resolveTargetLanguage();
            if (source == null || TranslatorConfig.sameTranslationLanguage(source, target)) {
                return originalTranslation;
            }

            String text = visibleText(post, readModelTextOrNull(post));
            List<String> pollChoices = snapshotPollChoices(readModelPollChoicesOrNull(post));
            if ((text == null || text.trim().isEmpty()) && pollChoices.isEmpty()) {
                return originalTranslation;
            }

            TranslationProvider provider = inlineTextProvider();
            String postText = text == null ? "" : text;
            String postId = NewXUtils.identifierToString(readModelIdOrNull(post));
            String stateKey = timelineStateKey(provider, target, postId, postText);
            Object stateHolder = getOrCreateTimelineState(stateKey);
            Object current = readComposeState(stateHolder);
            if (current == TIMELINE_FAILED) {
                return originalTranslation;
            }
            if (current != null) {
                return current;
            }

            Object cachedAvailable = buildCachedTimelineAvailable(provider, postText, pollChoices, source, target);
            if (cachedAvailable != null) {
                return cachedAvailable;
            }

            if (TIMELINE_IN_FLIGHT.add(stateKey)) {
                try {
                    EXECUTOR.execute(() -> runTimelineTranslation(
                            stateKey,
                            stateHolder,
                            provider,
                            postText,
                            pollChoices,
                            source,
                            target
                    ));
                } catch (RejectedExecutionException exception) {
                    TIMELINE_IN_FLIGHT.remove(stateKey);
                }
            }
            return null;
        } catch (RuntimeException exception) {
            NewXLogger.printException(() -> "NewX timeline auto-translation failed", exception);
            return originalTranslation;
        }
    }

    /** Appends the active provider name to timeline/comment translation attribution labels. */
    public static String formatTimelineSourceLabel(String localizedLanguage) {
        if (!inlineEnabled()) return localizedLanguage;
        String providerName = inlineTextProvider().displayName();
        if (localizedLanguage == null || localizedLanguage.isEmpty()) return providerName;
        String suffix = " · " + providerName;
        if (localizedLanguage.endsWith(suffix)) return localizedLanguage;
        return localizedLanguage + suffix;
    }

    private static String timelineStateKey(
            TranslationProvider provider,
            String targetLanguage,
            String postId,
            String postText
    ) {
        String identity = (postId != null && !postId.isEmpty()) ? postId : Integer.toHexString(postText.hashCode());
        return provider.id() + "|" + provider.displayName() + "|" + targetLanguage + "|" + identity;
    }

    private static Object getOrCreateTimelineState(String stateKey) {
        synchronized (TIMELINE_STATES) {
            Object existing = TIMELINE_STATES.get(stateKey);
            if (existing != null) return existing;
            Object created = createComposeState(null);
            TIMELINE_STATES.put(stateKey, created);
            return created;
        }
    }

    private static Object buildCachedTimelineAvailable(
            TranslationProvider provider,
            String text,
            List<String> pollChoices,
            String sourceLanguage,
            String targetLanguage
    ) {
        String translatedText = "";
        String detectedSource = sourceLanguage;
        if (!text.trim().isEmpty()) {
            TranslationResult cachedText = TranslationCache.get(provider, sourceLanguage, targetLanguage, text);
            if (cachedText == null) return null;
            translatedText = cachedText.text;
            if (detectedSource == null) detectedSource = cachedText.sourceLanguage;
        }
        List<String> translatedPolls = new ArrayList<>(pollChoices.size());
        for (String choice : pollChoices) {
            TranslationResult cachedPoll = TranslationCache.get(provider, detectedSource, targetLanguage, choice);
            if (cachedPoll == null) return null;
            translatedPolls.add(cachedPoll.text);
        }
        return createAvailableTranslation(translatedText, translatedPolls);
    }

    private static void runTimelineTranslation(
            String stateKey,
            Object stateHolder,
            TranslationProvider provider,
            String text,
            List<String> pollChoices,
            String sourceLanguage,
            String targetLanguage
    ) {
        try {
            TranslationResult postResult = text.trim().isEmpty()
                    ? new TranslationResult("", null)
                    : translateTextCached(provider, text, sourceLanguage, targetLanguage);
            String translatedText = postResult.text;
            List<String> translatedPolls = new ArrayList<>(pollChoices.size());
            String detectedSource = postResult.sourceLanguage;
            for (String choice : pollChoices) {
                String sourceHint = sourceLanguage == null ? detectedSource : sourceLanguage;
                TranslationResult pollResult = translateTextCached(provider, choice, sourceHint, targetLanguage);
                translatedPolls.add(pollResult.text);
                if (detectedSource == null) detectedSource = pollResult.sourceLanguage;
            }
            Object available = createAvailableTranslation(translatedText, translatedPolls);
            mainHandler().post(() -> {
                try {
                    writeComposeState(stateHolder, available);
                } catch (RuntimeException exception) {
                    NewXLogger.printException(() -> "Failed to publish NewX timeline translation", exception);
                }
            });
        } catch (Exception exception) {
            NewXLogger.printException(() -> "NewX timeline translation request failed", exception);
            mainHandler().post(() -> {
                try {
                    writeComposeState(stateHolder, TIMELINE_FAILED);
                } catch (RuntimeException ignored) {
                }
            });
        } finally {
            TIMELINE_IN_FLIGHT.remove(stateKey);
        }
    }

    /**
     * Starts a translation for an idle focused post whenever auto-translate is on and the post
     * language differs from the target. The request is posted so Compose state is not mutated
     * during composition.
     */
    public static void maybeAutoTranslate(Object presenter, Object state) {
        if (!autoTranslateEnabled() || presenter == null || state == null) return;
        try {
            if (!isIdleAutoState(readAutoTranslateState(state))) return;
            String source = normalizeLanguage(readSourceLanguage(presenter));
            String target = normalizeLanguage(resolveTargetLanguage());
            if (source == null || TranslatorConfig.sameTranslationLanguage(source, target)) return;
            Object handler = readAutoEventHandler(state);
            if (handler == null || !AUTO_TRANSLATION_STARTED.add(handler)) return;
            mainHandler().post(() -> {
                try {
                    Object event = autoTranslationRequestEvent(state);
                    handler.getClass().getMethod("invoke", Object.class).invoke(handler, event);
                } catch (Throwable exception) {
                    AUTO_TRANSLATION_STARTED.remove(handler);
                    NewXLogger.printException(() -> "NewX automatic translation could not start", exception);
                }
            });
        } catch (Exception exception) {
            NewXLogger.printException(() -> "NewX automatic translation state was unreadable", exception);
        }
    }

    // Replaced at patch time with typed reads from X's translation state holder.
    private static Object readAutoTranslateState(Object state) {
        throw new IllegalStateException("Unpatched auto-translation bridge");
    }

    private static Object readAutoEventHandler(Object state) {
        throw new IllegalStateException("Unpatched auto-translation bridge");
    }

    private static Object autoTranslationRequestEvent(Object state) {
        throw new IllegalStateException("Unpatched auto-translation bridge");
    }

    private static boolean isIdleAutoState(Object translationState) {
        throw new IllegalStateException("Unpatched auto-translation bridge");
    }

    // Replaced at patch time with X's Compose MutableState (ParcelableSnapshotMutableState) calls.
    static Object createComposeState(Object initialValue) {
        throw new IllegalStateException("Unpatched Compose state bridge");
    }

    static Object readComposeState(Object stateHolder) {
        throw new IllegalStateException("Unpatched Compose state bridge");
    }

    static void writeComposeState(Object stateHolder, Object newValue) {
        throw new IllegalStateException("Unpatched Compose state bridge");
    }

    // Replaced at patch time for timeline/comment-card presenter (grok/c) and Available model (l3).
    private static Object readTimelinePostModel(Object timelinePresenter) {
        throw new IllegalStateException("Unpatched timeline translation bridge");
    }

    private static String readModelText(Object postModel) {
        throw new IllegalStateException("Unpatched timeline translation bridge");
    }

    private static String readModelSourceLanguage(Object postModel) {
        throw new IllegalStateException("Unpatched timeline translation bridge");
    }

    private static List<String> readModelPollChoices(Object postModel) {
        throw new IllegalStateException("Unpatched timeline translation bridge");
    }

    private static Object readModelId(Object postModel) {
        throw new IllegalStateException("Unpatched timeline translation bridge");
    }

    private static Object createAvailableTranslation(String translatedText, List<String> translatedPolls) {
        throw new IllegalStateException("Unpatched timeline translation bridge");
    }

    private static String readModelTextOrNull(Object postModel) {
        try {
            return readModelText(postModel);
        } catch (ClassCastException exception) {
            return null;
        }
    }

    private static String readModelSourceLanguageOrNull(Object postModel) {
        try {
            return readModelSourceLanguage(postModel);
        } catch (ClassCastException exception) {
            return null;
        }
    }

    private static List<String> readModelPollChoicesOrNull(Object postModel) {
        try {
            return readModelPollChoices(postModel);
        } catch (ClassCastException exception) {
            return Collections.emptyList();
        }
    }

    private static Object readModelIdOrNull(Object postModel) {
        try {
            return readModelId(postModel);
        } catch (ClassCastException exception) {
            return null;
        }
    }

    /** Resolves ordered poll labels from NewX's stable card-binding map through patch-time accessors. */
    public static List<String> pollChoicesFromBindings(Map<?, ?> bindings) {
        if (bindings == null) return Collections.emptyList();

        String firstLabel = bindings.containsKey("choice1_label")
                ? readBindingString(bindings.get("choice1_label"))
                : null;
        if (firstLabel == null || firstLabel.trim().isEmpty()) {
            if (hasPollLabelAfter(bindings, 1)) {
                throw new IllegalArgumentException("NewX poll choices do not start with choice1_label");
            }
            return Collections.emptyList();
        }

        List<String> choices = new ArrayList<>(MAX_POLL_CHOICES);
        choices.add(firstLabel);
        boolean missingChoice = false;
        for (int index = 2; index <= MAX_POLL_CHOICES; index++) {
            String key = "choice" + index + "_label";
            if (!bindings.containsKey(key)) {
                missingChoice = true;
                continue;
            }
            if (missingChoice) {
                throw new IllegalArgumentException("NewX poll choice labels are not contiguous");
            }
            String label = readBindingString(bindings.get(key));
            if (label == null || label.trim().isEmpty()) {
                throw new IllegalArgumentException("NewX poll contains an empty choice label");
            }
            choices.add(label);
        }
        if (bindings.containsKey("choice5_label")) {
            throw new IllegalArgumentException("NewX poll has more than four choice labels");
        }
        if (choices.size() < 2) {
            throw new IllegalArgumentException("NewX poll has fewer than two choice labels");
        }
        return Collections.unmodifiableList(choices);
    }

    static TranslationResult translateTextCached(
            TranslationProvider provider,
            String text,
            String sourceLanguage,
            String targetLanguage
    ) throws IOException {
        return TranslationCache.getOrLoadText(provider, sourceLanguage, targetLanguage, text);
    }

    private static void translateRequest(
            Object presenter,
            Object callback,
            long generation,
            TranslationProvider provider,
            String text,
            List<String> pollChoices,
            String targetLanguage,
            String sourceLanguage
    ) {
        try {
            // A one-word post gives Google nothing to detect from, so pass the language X already
            // knows for this post; without it short text is echoed back untranslated.
            TranslationResult postResult = text.trim().isEmpty()
                    ? new TranslationResult("", null)
                    : translateTextCached(provider, text, sourceLanguage, targetLanguage);
            String translatedText = postResult.text;
            List<String> translatedPolls = new ArrayList<>(pollChoices.size());
            String detectedSource = postResult.sourceLanguage;
            for (String choice : pollChoices) {
                String sourceHint = sourceLanguage == null ? detectedSource : sourceLanguage;
                TranslationResult pollResult = translateTextCached(provider, choice, sourceHint, targetLanguage);
                translatedPolls.add(pollResult.text);
                if (detectedSource == null) detectedSource = pollResult.sourceLanguage;
            }

            String localizedSource = localizeSourceLanguage(
                    sourceLanguage == null ? detectedSource : sourceLanguage,
                    targetLanguage,
                    provider.displayName()
            );
            postIfCurrent(presenter, generation, () -> {
                publishCompleted(callback, translatedText, translatedPolls, localizedSource);
            });
        } catch (Exception exception) {
            finishWithError(presenter, callback, generation, exception);
        }
    }

    private static List<String> snapshotPollChoices(List<String> choices) {
        if (choices == null || choices.isEmpty()) return Collections.emptyList();
        if (choices.size() > MAX_POLL_CHOICES) {
            throw new IllegalArgumentException("NewX poll has more than four choices");
        }
        List<String> snapshot = new ArrayList<>(choices.size());
        for (String choice : choices) {
            if (choice == null || choice.trim().isEmpty()) {
                throw new IllegalArgumentException("NewX poll contains an empty choice");
            }
            snapshot.add(choice);
        }
        return Collections.unmodifiableList(snapshot);
    }

    private static boolean hasPollLabelAfter(Map<?, ?> bindings, int index) {
        for (int choice = index + 1; choice <= MAX_POLL_CHOICES; choice++) {
            if (bindings.containsKey("choice" + choice + "_label")) return true;
        }
        return bindings.containsKey("choice5_label");
    }

    static String normalizeLanguage(String language) {
        return TranslatorConfig.normalizeLanguage(language);
    }

    private static String localizeSourceLanguage(
            String sourceLanguage,
            String targetLanguage,
            String providerName
    ) {
        String language = sourceLanguage == null ? targetLanguage : sourceLanguage;
        Locale source = Locale.forLanguageTag(language);
        Locale display = Locale.getDefault();
        String localized = source.getDisplayLanguage(display);
        if (localized == null || localized.isEmpty()) localized = language;
        if (localized == null || localized.isEmpty()) return providerName;
        return localized + " · " + providerName;
    }

    private static void finishWithError(
            Object presenter,
            Object callback,
            long generation,
            Exception exception
    ) {
        NewXLogger.printException(() -> "NewX translation request failed", exception);
        postIfCurrent(presenter, generation, () -> publishError(callback));
    }

    private static void postIfCurrent(Object presenter, long generation, Runnable action) {
        boolean posted = mainHandler().post(() -> {
            Long current = LATEST_GENERATION.get(presenter);
            if (current == null || current != generation) return;
            try {
                action.run();
            } catch (RuntimeException exception) {
                NewXLogger.printException(() -> "Failed to publish NewX translation state", exception);
            } finally {
                clearGeneration(presenter, generation);
            }
        });
        if (!posted) clearGeneration(presenter, generation);
    }

    private static void clearGeneration(Object presenter, long generation) {
        Long current = LATEST_GENERATION.get(presenter);
        if (current != null && current == generation) LATEST_GENERATION.remove(presenter);
    }

    /** Uses the selected provider when it can translate arbitrary text, otherwise Google. */
    static TranslationProvider inlineTextProvider() {
        TranslationProvider selected = TranslatorConfig.shared().selected();
        if (selected.supportsText()) return selected;
        return googleProvider();
    }

    private static TranslationProvider googleProvider() {
        for (TranslationProvider provider : TranslatorConfig.shared().providers()) {
            if (TranslatorConfig.GOOGLE_ID.equals(provider.id())) return provider;
        }
        throw new IllegalStateException("Google translation provider is not registered");
    }

    static String resolveTargetLanguage() {
        String target = normalizeLanguage(TranslatorConfig.shared().resolvedTargetLanguage());
        return target == null ? Locale.getDefault().toLanguageTag() : target;
    }

    private static boolean menuEnabled() {
        return SettingsRegistry.getBooleanOrDefault(MENU_SETTING, true);
    }

    private static boolean forceButtonEnabled() {
        return SettingsRegistry.getBooleanOrDefault(FORCE_BUTTON_SETTING, false);
    }

    private static boolean inlineEnabled() {
        // Auto-translation is driven through the same request hook, so it implies the inline
        // translator even when that switch on its own is off.
        return SettingsRegistry.getBooleanOrDefault(INLINE_SETTING, false) || autoTranslateEnabled();
    }

    private static String subtitleFor(String providerName, String sourceLanguage, String targetLanguage) {
        if (sourceLanguage == null) {
            return strOrFallback("piko_newx_translation_sheet_by", "Translated by %1$s", providerName);
        }
        if (TranslatorConfig.sameTranslationLanguage(sourceLanguage, targetLanguage)) {
            return strOrFallback(
                    "piko_newx_translation_sheet_already_in",
                    "Already in %1$s · %2$s",
                    displayLanguage(targetLanguage),
                    providerName
            );
        }
        return displayLanguage(sourceLanguage) + " → " + displayLanguage(targetLanguage) + " · " + providerName;
    }

    private static String displayLanguage(String languageTag) {
        String displayName = Locale.forLanguageTag(languageTag).getDisplayLanguage(Locale.getDefault());
        return displayName == null || displayName.isEmpty() ? languageTag : displayName;
    }

    private static void showSheet(Activity activity, String text, String postId, String sourceLanguage) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) return;

        TranslationProvider provider = TranslatorConfig.shared().selected();
        String providerName = provider.displayName();
        String target = resolveTargetLanguage();

        TrayView sheet = new TrayView(activity);
        sheet.setTitle(strOrFallback("piko_newx_translation_sheet_title", "Translation"));
        sheet.setSubtitle(strOrFallback("piko_newx_translation_sheet_translating", "Translating…"));

        // The original text stays visible until the provider answers.
        TextView body = SettingsUi.titleText(activity);
        body.setText(text);
        body.setTextIsSelectable(true);
        // Align with the tray header's 24dp inset.
        int inset = PikoTheme.dpToPx(activity, 24f);
        body.setPadding(inset, PikoTheme.dpToPx(activity, 12f), inset, 0);
        // Measure selectable text at its full content height rather than letting it
        // consume the ScrollView's viewport hint and scroll internally.
        LinearLayout content = new LinearLayout(activity);
        content.setOrientation(LinearLayout.VERTICAL);
        content.addView(body, new LinearLayout.LayoutParams(-1, -2));
        sheet.setScrollableBodyView(content);

        // Only read and written on the UI thread.
        String[] translatedText = new String[1];
        ButtonView copy = SettingsUi.sheetButton(
                activity,
                strOrFallback("piko_newx_translation_sheet_copy", "Copy translation")
        );
        copy.setEnabled(false);
        copy.setOnClickListener(ignored -> {
            String value = translatedText[0];
            if (value == null) return;
            ClipboardManager clipboard =
                    (ClipboardManager) activity.getSystemService(Context.CLIPBOARD_SERVICE);
            if (clipboard == null) return;
            clipboard.setPrimaryClip(ClipData.newPlainText(
                    strOrFallback("piko_newx_translation_sheet_title", "Translation"),
                    value
            ));
            Utils.showToastShort(strOrFallback("piko_newx_translation_sheet_copied", "Copied translation"));
        });
        sheet.addButton(copy);
        sheet.show();

        try {
            EXECUTOR.execute(() -> {
                try {
                    TranslationResult result = provider.supportsText()
                            ? translateTextCached(provider, text, sourceLanguage, target)
                            : TranslationCache.getOrLoadPost(provider, postId, text, target);
                    String resolvedSource = result.sourceLanguage != null ? result.sourceLanguage : sourceLanguage;
                    NewXUtils.runOnUiThread(() -> {
                        if (!sheet.isShowing()) return;
                        translatedText[0] = result.text;
                        body.setText(result.text);
                        sheet.setSubtitle(subtitleFor(providerName, resolvedSource, target));
                        copy.setEnabled(true);
                    });
                } catch (Exception exception) {
                    showTranslationFailure(sheet, exception);
                }
            });
        } catch (RejectedExecutionException exception) {
            showTranslationFailure(sheet, exception);
        }
    }

    private static void showTranslationFailure(TrayView sheet, Exception exception) {
        NewXLogger.printException(() -> "NewX translation request failed", exception);
        NewXUtils.runOnUiThread(() -> {
            if (sheet.isShowing()) {
                sheet.setSubtitle(strOrFallback(
                        "piko_newx_translation_sheet_failed",
                        "Could not translate this post. Check your connection and try again."
                ));
            }
        });
    }

    private static String strOrFallback(String key, String fallback, Object... args) {
        try {
            String value = args.length == 0 ? StringRef.str(key) : StringRef.str(key, args);
            if (value != null && !value.isEmpty() && !value.equals(key)) return value;
        } catch (RuntimeException ignored) {
        }
        return args.length == 0 ? fallback : String.format(Locale.getDefault(), fallback, args);
    }

    private static boolean isTranslateAction(Object action) {
        return NewXPostOptions.isAction(action, OPTION_NAME);
    }

    private static String readPostTextOrNull(Object post) {
        try {
            return readPostText(post);
        } catch (ClassCastException exception) {
            return null;
        }
    }

    private static Object readCanonicalPostOrNull(Object post) {
        try {
            return readCanonicalPost(post);
        } catch (ClassCastException exception) {
            return null;
        }
    }

    /** Uses the complete note body when available, otherwise the post's displayed text range. */
    static String visibleText(Object post, String text) {
        if (post == null) return text;
        try {
            String noteText = readNoteText(post);
            boolean hasNoteText = noteText != null && !noteText.trim().isEmpty();
            int start = 0;
            int end = text == null ? 0 : text.codePointCount(0, text.length());
            Object entityList;
            if (hasNoteText) {
                entityList = readNoteEntityList(post);
            } else {
                if (text == null || text.isEmpty()) return text;
                Object range = readDisplayTextRange(post);
                if (range != null) {
                    start = readRangeStart(range);
                    end = readRangeEnd(range);
                }
                entityList = readEntityList(post);
            }

            String visible = selectVisibleText(text, noteText, start, end);
            List<?> urls = entityList == null ? null : readUrlEntities(entityList);
            if (urls != null) {
                for (Object entity : urls) {
                    String url = readUrlEntityUrl(entity);
                    String displayUrl = readUrlEntityDisplayUrl(entity);
                    if (url != null && !url.isEmpty() && displayUrl != null && !displayUrl.isEmpty()) {
                        visible = visible.replace(url, displayUrl);
                    }
                }
            }
            return visible.trim();
        } catch (RuntimeException exception) {
            NewXLogger.printException(() -> "Failed to read the visible NewX post text", exception);
            return text;
        }
    }

    /** Uses a note's full body; ordinary posts continue to honor X's code-point display range. */
    static String selectVisibleText(String text, String noteText, int start, int end) {
        if (noteText != null && !noteText.trim().isEmpty()) return noteText.trim();
        if (text == null || text.isEmpty()) return text;

        int count = text.codePointCount(0, text.length());
        start = Math.max(0, Math.min(start, count));
        end = Math.max(start, Math.min(end, count));
        if (end > start) {
            return text.substring(text.offsetByCodePoints(0, start), text.offsetByCodePoints(0, end)).trim();
        }
        return text.trim();
    }

    private static Object readPostIdOrNull(Object post) {
        try {
            return readPostId(post);
        } catch (ClassCastException exception) {
            return null;
        }
    }

    // Replaced at patch time with a typed read of the timeline post's text getter.
    private static String readPostText(Object post) {
        throw new IllegalStateException("Unpatched translation bridge");
    }

    // Replaced at patch time with a typed read of the timeline post's id getter.
    private static Object readPostId(Object post) {
        throw new IllegalStateException("Unpatched translation bridge");
    }

    // Display-text bridges, replaced at patch time with typed post-model reads.
    private static Object readCanonicalPost(Object timelinePost) {
        throw new IllegalStateException("Unpatched translation bridge");
    }

    private static Object readPostModel(Object presenter) {
        throw new IllegalStateException("Unpatched translation bridge");
    }

    private static String readNoteText(Object post) {
        throw new IllegalStateException("Unpatched translation bridge");
    }

    private static Object readNoteEntityList(Object post) {
        throw new IllegalStateException("Unpatched translation bridge");
    }

    private static Object readDisplayTextRange(Object post) {
        throw new IllegalStateException("Unpatched translation bridge");
    }

    private static int readRangeStart(Object range) {
        throw new IllegalStateException("Unpatched translation bridge");
    }

    private static int readRangeEnd(Object range) {
        throw new IllegalStateException("Unpatched translation bridge");
    }

    private static Object readEntityList(Object post) {
        throw new IllegalStateException("Unpatched translation bridge");
    }

    private static List<?> readUrlEntities(Object entityList) {
        throw new IllegalStateException("Unpatched translation bridge");
    }

    private static String readUrlEntityUrl(Object entity) {
        throw new IllegalStateException("Unpatched translation bridge");
    }

    private static String readUrlEntityDisplayUrl(Object entity) {
        throw new IllegalStateException("Unpatched translation bridge");
    }

    private static String readText(Object presenter) {
        throw new IllegalStateException("Unpatched translation bridge");
    }

    private static String readSourceLanguage(Object presenter) {
        throw new IllegalStateException("Unpatched translation bridge");
    }

    private static List<String> readPollChoices(Object presenter) {
        throw new IllegalStateException("Unpatched translation bridge");
    }

    private static String readBindingString(Object value) {
        throw new IllegalStateException("Unpatched translation bridge");
    }

    private static void publishLoading(Object callback) {
        throw new IllegalStateException("Unpatched translation bridge");
    }

    private static void publishCompleted(
            Object callback,
            String translatedText,
            List<String> translatedPolls,
            String localizedSourceLanguage
    ) {
        throw new IllegalStateException("Unpatched translation bridge");
    }

    private static void publishError(Object callback) {
        throw new IllegalStateException("Unpatched translation bridge");
    }

    private static final class TranslationThreadFactory implements ThreadFactory {
        private final AtomicLong nextId = new AtomicLong();

        @Override
        public Thread newThread(Runnable runnable) {
            Thread thread = new Thread(runnable, "Piko-Translate-" + nextId.incrementAndGet());
            thread.setDaemon(true);
            return thread;
        }
    }
}
