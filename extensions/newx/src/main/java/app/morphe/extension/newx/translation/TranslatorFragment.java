package app.morphe.extension.newx.translation;

import android.app.Activity;
import android.content.Context;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.Nullable;

import java.util.EnumMap;
import java.util.Map;

import app.morphe.extension.crimera.settings.CustomScreenFragment;
import app.morphe.extension.crimera.settings.SettingsUi;
import app.morphe.extension.crimera.ui.ButtonView;
import app.morphe.extension.crimera.ui.ChoiceRow;
import app.morphe.extension.crimera.ui.DialogView;
import app.morphe.extension.crimera.ui.TrayView;
import app.morphe.extension.newx.settings.NewXSettingsActivity;
import app.morphe.extension.newx.ui.Theme;
import app.morphe.extension.shared.StringRef;
import app.morphe.extension.shared.Utils;

/** Settings screen that picks the post translator and the language it translates to. */
@SuppressWarnings("deprecation")
public final class TranslatorFragment extends CustomScreenFragment {
    private final TranslatorConfig config = TranslatorConfig.shared();
    private LinearLayout providerRows;
    private TextView languageValue;

    @Override
    public View onCreateView(
            LayoutInflater inflater,
            @Nullable ViewGroup container,
            @Nullable Bundle savedInstanceState
    ) {
        Context context = requireContext();
        FrameLayout root = new FrameLayout(context);
        root.setBackgroundColor(SettingsUi.backgroundColor(context));

        LinearLayout content = new LinearLayout(context);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(0, 0, 0, Theme.dpToPx(context, 24f));
        ScrollView scroll = new ScrollView(context);
        scroll.addView(content, new FrameLayout.LayoutParams(-1, -2));
        root.addView(scroll, matchParent());

        content.addView(
                Theme.sectionHeader(context, StringRef.str("piko_newx_translator_section_provider")),
                new LinearLayout.LayoutParams(-1, -2)
        );
        providerRows = new LinearLayout(context);
        providerRows.setOrientation(LinearLayout.VERTICAL);
        content.addView(providerRows, new LinearLayout.LayoutParams(-1, -2));

        ButtonView addButton = SettingsUi.dialogButton(
                context,
                StringRef.str("piko_newx_translator_add_custom")
        );
        addButton.setMinimumHeight(Theme.dpToPx(context, 48f));
        addButton.setOnClickListener(ignored -> showProviderTray(null));
        LinearLayout.LayoutParams addParams = new LinearLayout.LayoutParams(-1, -2);
        addParams.setMargins(Theme.dpToPx(context, 12f), Theme.dpToPx(context, 4f), Theme.dpToPx(context, 12f), Theme.dpToPx(context, 8f));
        content.addView(addButton, addParams);

        content.addView(SettingsUi.divider(context));
        content.addView(
                Theme.sectionHeader(context, StringRef.str("piko_newx_translator_section_target")),
                new LinearLayout.LayoutParams(-1, -2)
        );
        content.addView(languageRow(context), new LinearLayout.LayoutParams(-1, -2));

        refresh();
        return root;
    }

    @Override
    public void onResume() {
        super.onResume();
        Activity activity = getActivity();
        if (activity instanceof NewXSettingsActivity settingsActivity) {
            settingsActivity.setPageTitle(StringRef.str("piko_newx_translation_translator_title"));
        }
        refresh();
    }

    private void refresh() {
        if (providerRows == null || languageValue == null) return;
        Context context = requireContext();
        providerRows.removeAllViews();
        String selectedId = config.selectedId();
        for (TranslationProvider provider : config.providers()) {
            TranslatorConfig.CustomProvider custom = config.customProvider(provider.id());
            ChoiceRow row = SettingsUi.choiceRow(
                    context,
                    rowTitle(context, provider.displayName(), summaryFor(provider.id(), custom)),
                    provider.id().equals(selectedId),
                    false
            );
            row.setOnCheckedChangeListener(checked -> {
                config.select(provider.id());
                refresh();
            });
            if (custom != null) {
                row.setOnLongClickListener(ignored -> {
                    showProviderTray(custom);
                    return true;
                });
                LinearLayout wrapper = new LinearLayout(context);
                wrapper.setOrientation(LinearLayout.HORIZONTAL);
                wrapper.setGravity(Gravity.CENTER_VERTICAL);
                wrapper.addView(row, new LinearLayout.LayoutParams(0, -2, 1f));

                ButtonView editButton = SettingsUi.dialogButton(
                        context,
                        StringRef.str("piko_newx_post_option_edit")
                );
                editButton.setMinimumHeight(Theme.dpToPx(context, 48f));
                editButton.setContentDescription(
                        StringRef.str("piko_newx_translator_edit_action", custom.name)
                );
                editButton.setOnClickListener(ignored -> showProviderTray(custom));
                LinearLayout.LayoutParams editParams = new LinearLayout.LayoutParams(-2, -2);
                editParams.setMarginEnd(Theme.dpToPx(context, 12f));
                wrapper.addView(editButton, editParams);

                providerRows.addView(wrapper, new LinearLayout.LayoutParams(-1, -2));
            } else {
                providerRows.addView(row, new LinearLayout.LayoutParams(-1, -2));
            }
        }
        languageValue.setText(TranslatorConfig.displayLanguageName(config.targetLanguageSetting()));
    }

    private LinearLayout languageRow(Context context) {
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setMinimumHeight(Theme.dpToPx(context, 56f));
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(
                Theme.dpToPx(context, 24f),
                Theme.dpToPx(context, 12f),
                Theme.dpToPx(context, 24f),
                Theme.dpToPx(context, 16f)
        );
        SettingsUi.applyRippleBackground(row);
        row.setClickable(true);
        row.setFocusable(true);
        row.setOnClickListener(ignored -> showLanguageTray());

        languageValue = SettingsUi.titleText(context);
        row.addView(languageValue, new LinearLayout.LayoutParams(-1, -2));
        return row;
    }

    private void showLanguageTray() {
        Context context = requireContext();
        String current = config.targetLanguageSetting();
        LinearLayout options = new LinearLayout(context);
        options.setOrientation(LinearLayout.VERTICAL);

        TrayView tray = new TrayView(context)
                .setTitle(StringRef.str("piko_newx_translator_section_target"))
                .setScrollableBodyView(options);
        for (String[] choice : TranslatorConfig.targetLanguageChoices()) {
            ChoiceRow row = SettingsUi.choiceRow(context, choice[1], choice[0].equalsIgnoreCase(current), false);
            row.setOnCheckedChangeListener(checked -> {
                if (!checked) return;
                config.setTargetLanguage(choice[0]);
                tray.dismiss();
                refresh();
            });
            options.addView(row, new LinearLayout.LayoutParams(-1, -2));
        }
        ButtonView custom = SettingsUi.sheetButton(
                context,
                StringRef.str("piko_newx_translator_custom_language_action")
        );
        custom.setOnClickListener(ignored -> {
            tray.dismiss();
            showCustomLanguageDialog();
        });
        tray.addButton(custom);
        tray.show();
    }

    private void showCustomLanguageDialog() {
        Context context = requireContext();
        LinearLayout form = new LinearLayout(context);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(
                Theme.dpToPx(context, 24f),
                Theme.dpToPx(context, 8f),
                Theme.dpToPx(context, 24f),
                0
        );

        EditText input = SettingsUi.textInput(
                context,
                StringRef.str("piko_newx_translator_custom_language_hint"),
                InputType.TYPE_CLASS_TEXT
        );
        input.setSingleLine(true);
        String current = config.targetLanguageSetting();
        if (!TextUtils.isEmpty(current)) {
            input.setText(current);
            input.setSelection(current.length());
        }
        form.addView(input, new LinearLayout.LayoutParams(-1, -2));

        TextView feedback = SettingsUi.summaryText(context);
        feedback.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        feedback.setPadding(0, Theme.dpToPx(context, 8f), 0, 0);
        form.addView(feedback, new LinearLayout.LayoutParams(-1, -2));

        DialogView dialog = new DialogView(context)
                .setTitle(StringRef.str("piko_newx_translator_custom_language_title"))
                .setScrollableBodyView(form);
        dialog.getDialog().setCanceledOnTouchOutside(true);

        ButtonView cancel = SettingsUi.dialogButton(
                context,
                StringRef.str("piko_newx_settings_cancel")
        );
        cancel.setOnClickListener(ignored -> dialog.dismiss());

        ButtonView save = SettingsUi.dialogButton(
                context,
                StringRef.str("piko_newx_translator_save")
        );

        Runnable updateState = () -> {
            String raw = input.getText() == null ? "" : input.getText().toString().trim();
            if (raw.isEmpty()) {
                feedback.setVisibility(View.GONE);
                save.setEnabled(false);
                return;
            }
            String normalized = TranslatorConfig.normalizeLanguage(raw);
            if (normalized == null) {
                feedback.setText(StringRef.str("piko_newx_translator_custom_language_invalid"));
                feedback.setTextColor(Theme.error(context));
                feedback.setVisibility(View.VISIBLE);
                save.setEnabled(false);
            } else {
                feedback.setText(TranslatorConfig.displayLanguageName(normalized));
                feedback.setTextColor(Theme.secondaryText(context));
                feedback.setVisibility(View.VISIBLE);
                save.setEnabled(true);
            }
        };
        input.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                updateState.run();
            }
        });
        updateState.run();

        save.setOnClickListener(ignored -> {
            String normalized = TranslatorConfig.normalizeLanguage(input.getText().toString());
            if (normalized == null) {
                feedback.setText(StringRef.str("piko_newx_translator_custom_language_invalid"));
                feedback.setTextColor(Theme.error(context));
                feedback.setVisibility(View.VISIBLE);
                return;
            }
            config.setTargetLanguage(normalized);
            dialog.dismiss();
            refresh();
        });

        dialog.addButton(cancel).addButton(save).show();
    }

    private void showProviderTray(@Nullable TranslatorConfig.CustomProvider editing) {
        Context context = requireContext();
        ProviderForm form = new ProviderForm(context, editing);
        TrayView tray = new TrayView(context)
                .setTitle(StringRef.str(editing == null
                        ? "piko_newx_translator_add_title"
                        : "piko_newx_translator_edit_title"))
                .setScrollableBodyView(form.body);

        ButtonView save = SettingsUi.sheetButton(context, StringRef.str("piko_newx_translator_save"));
        save.setOnClickListener(ignored -> {
            TranslatorConfig.CustomProvider draft = form.draft();
            try {
                TranslatorConfig.CustomProvider saved = config.saveCustom(
                        draft.id,
                        draft.type,
                        draft.name,
                        draft.url,
                        draft.model,
                        draft.apiKey
                );
                if (editing == null) config.select(saved.id);
                tray.dismiss();
                refresh();
            } catch (IllegalArgumentException exception) {
                form.showStatus(context, errorMessage(exception), true);
            }
        });
        tray.addButton(save);

        ButtonView test = new ButtonView(
                context,
                ButtonView.ButtonStyle.TONAL,
                StringRef.str("piko_newx_translator_test")
        );
        test.setPill(true);
        test.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        test.setOnClickListener(ignored -> runTest(context, form, test));
        tray.addButton(test);

        if (editing != null) {
            ButtonView delete = SettingsUi.dialogButton(
                    context,
                    StringRef.str("piko_newx_translator_delete")
            );
            delete.setTextColor(Theme.error(context));
            delete.setMinimumHeight(Theme.dpToPx(context, 48f));
            delete.setOnClickListener(ignored -> confirmDeleteProvider(context, editing, tray));
            tray.addButton(delete);
        }
        tray.show();
    }

    private void confirmDeleteProvider(
            Context context,
            TranslatorConfig.CustomProvider provider,
            TrayView parentTray
    ) {
        DialogView confirm = new DialogView(context)
                .setTitle(StringRef.str("piko_newx_translator_delete_title", provider.name))
                .setSubtitle(StringRef.str("piko_newx_translator_delete_message"));
        confirm.getDialog().setCanceledOnTouchOutside(true);

        ButtonView cancel = SettingsUi.dialogButton(context, StringRef.str("piko_newx_settings_cancel"));
        cancel.setOnClickListener(ignored -> confirm.dismiss());

        ButtonView delete = SettingsUi.dialogButton(context, StringRef.str("piko_newx_translator_delete"));
        delete.setTextColor(Theme.error(context));
        delete.setOnClickListener(ignored -> {
            config.removeCustom(provider.id);
            confirm.dismiss();
            parentTray.dismiss();
            refresh();
        });
        confirm.addButton(cancel).addButton(delete).show();
    }

    /** Validates and translates a fixed phrase with the draft settings off the UI thread. */
    private void runTest(Context context, ProviderForm form, ButtonView testButton) {
        TranslatorConfig.CustomProvider rawDraft = form.draft();
        TranslatorConfig.CustomProvider validated;
        try {
            validated = TranslatorConfig.validateCustom(
                    rawDraft.id,
                    rawDraft.type,
                    rawDraft.name,
                    rawDraft.url,
                    rawDraft.model,
                    rawDraft.apiKey
            );
        } catch (IllegalArgumentException exception) {
            form.showStatus(context, errorMessage(exception), true);
            return;
        }

        testButton.setEnabled(false);
        testButton.setText(StringRef.str("piko_newx_translator_testing"));
        form.clearStatus();

        Utils.runOnBackgroundThread(() -> {
            try {
                TranslationResult result = TranslatorConfig.providerFor(validated)
                        .translateText("Hola mundo", null, "en");
                Utils.runOnMainThread(() -> {
                    testButton.setEnabled(true);
                    testButton.setText(StringRef.str("piko_newx_translator_test"));
                    form.showStatus(
                            context,
                            StringRef.str("piko_newx_translator_test_ok", result.text),
                            false
                    );
                });
            } catch (Exception exception) {
                Utils.runOnMainThread(() -> {
                    testButton.setEnabled(true);
                    testButton.setText(StringRef.str("piko_newx_translator_test"));
                    form.showStatus(
                            context,
                            StringRef.str("piko_newx_translator_test_failed", errorMessage(exception)),
                            true
                    );
                });
            }
        });
    }

    /** Provider name with its summary on a second, smaller line in the secondary color. */
    private static CharSequence rowTitle(Context context, String name, @Nullable String summary) {
        if (TextUtils.isEmpty(summary)) return name;
        SpannableStringBuilder title = new SpannableStringBuilder(name).append("\n");
        int start = title.length();
        title.append(summary);
        title.setSpan(new RelativeSizeSpan(0.875f), start, title.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        title.setSpan(
                new ForegroundColorSpan(Theme.secondaryText(context)),
                start,
                title.length(),
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
        );
        return title;
    }

    @Nullable
    private static String summaryFor(String id, @Nullable TranslatorConfig.CustomProvider custom) {
        if (custom != null) return customSummary(custom);
        if (TranslatorConfig.GOOGLE_ID.equals(id)) {
            return StringRef.str("piko_newx_translator_google_summary");
        }
        if (TranslatorConfig.FXTWITTER_ID.equals(id)) {
            return StringRef.str("piko_newx_translator_fxtwitter_summary");
        }
        return null;
    }

    private static String customSummary(TranslatorConfig.CustomProvider custom) {
        StringBuilder summary = new StringBuilder(custom.type.label);
        if (!TextUtils.isEmpty(custom.url)) summary.append(" · ").append(custom.url);
        if (!TextUtils.isEmpty(custom.model)) summary.append(" · ").append(custom.model);
        return summary.toString();
    }

    private static String errorMessage(Exception exception) {
        return TextUtils.isEmpty(exception.getMessage())
                ? exception.getClass().getSimpleName()
                : exception.getMessage();
    }

    private static LinearLayout.LayoutParams fieldParams(Context context) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = Theme.dpToPx(context, 12f);
        return params;
    }

    private Context requireContext() {
        Context context = getActivity();
        if (context == null) throw new IllegalStateException("Translator activity is missing");
        return context;
    }

    private static FrameLayout.LayoutParams matchParent() {
        return new FrameLayout.LayoutParams(-1, -1);
    }

    /** Body of the add/edit tray: the type selector plus the fields the selected type uses. */
    private static final class ProviderForm {
        private static final String OPENAI_URL = "https://api.openai.com/v1";
        private static final String LIBRETRANSLATE_URL = "https://libretranslate.com";

        final LinearLayout body;
        @Nullable private final String id;
        private final Map<TranslatorConfig.CustomType, ChoiceRow> typeRows =
                new EnumMap<>(TranslatorConfig.CustomType.class);
        private final EditText name;
        private final EditText url;
        private final TextView urlHint;
        private final EditText model;
        private final EditText apiKey;
        private final TextView status;
        private TranslatorConfig.CustomType type;

        ProviderForm(Context context, @Nullable TranslatorConfig.CustomProvider editing) {
            id = editing == null ? null : editing.id;
            type = editing == null ? TranslatorConfig.CustomType.OPENAI : editing.type;

            body = new LinearLayout(context);
            body.setOrientation(LinearLayout.VERTICAL);
            body.setPadding(
                    Theme.dpToPx(context, 24f),
                    Theme.dpToPx(context, 8f),
                    Theme.dpToPx(context, 24f),
                    0
            );

            for (TranslatorConfig.CustomType option : TranslatorConfig.CustomType.values()) {
                ChoiceRow row = SettingsUi.choiceRow(context, option.label, false, false);
                row.setOnCheckedChangeListener(checked -> select(option));
                typeRows.put(option, row);
                body.addView(row, new LinearLayout.LayoutParams(-1, -2));
            }

            name = SettingsUi.textInput(
                    context,
                    StringRef.str("piko_newx_translator_field_name"),
                    InputType.TYPE_CLASS_TEXT
            );
            name.setText(editing == null ? "" : editing.name);
            body.addView(name, fieldParams(context));

            url = SettingsUi.textInput(
                    context,
                    StringRef.str("piko_newx_translator_field_url"),
                    InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI
            );
            url.setText(editing == null ? "" : editing.url);
            body.addView(url, fieldParams(context));

            urlHint = SettingsUi.summaryText(context);
            body.addView(urlHint, fieldParams(context));

            model = SettingsUi.textInput(
                    context,
                    StringRef.str("piko_newx_translator_field_model"),
                    InputType.TYPE_CLASS_TEXT
            );
            model.setText(editing == null ? "" : editing.model);
            body.addView(model, fieldParams(context));

            apiKey = SettingsUi.textInput(
                    context,
                    StringRef.str("piko_newx_translator_field_api_key"),
                    InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD
            );
            apiKey.setText(editing == null ? "" : editing.apiKey);
            body.addView(apiKey, fieldParams(context));

            status = SettingsUi.summaryText(context);
            status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
            status.setVisibility(View.GONE);
            body.addView(status, fieldParams(context));

            applyType();
        }

        void showStatus(Context context, CharSequence message, boolean isError) {
            status.setText(message);
            status.setTextColor(isError ? Theme.error(context) : Theme.primaryAccent(context));
            status.setVisibility(View.VISIBLE);
        }

        void clearStatus() {
            status.setText("");
            status.setVisibility(View.GONE);
        }

        /** Builds the save/test input. Fields the selected type does not use are blanked. */
        TranslatorConfig.CustomProvider draft() {
            return new TranslatorConfig.CustomProvider(
                    id,
                    type,
                    name.getText().toString(),
                    type == TranslatorConfig.CustomType.DEEPL ? "" : url.getText().toString(),
                    type == TranslatorConfig.CustomType.OPENAI ? model.getText().toString() : "",
                    apiKey.getText().toString()
            );
        }

        private void select(TranslatorConfig.CustomType option) {
            type = option;
            applyType();
        }

        private void applyType() {
            for (Map.Entry<TranslatorConfig.CustomType, ChoiceRow> entry : typeRows.entrySet()) {
                entry.getValue().setChecked(entry.getKey() == type);
            }

            // Replace an empty URL or an untouched default from any type; keep a user-edited URL.
            String defaultUrl = defaultUrl(type);
            String currentUrl = url.getText().toString();
            if (defaultUrl != null && (currentUrl.isEmpty()
                    || currentUrl.equals(OPENAI_URL)
                    || currentUrl.equals(LIBRETRANSLATE_URL))) {
                url.setText(defaultUrl);
            }
            url.setVisibility(type == TranslatorConfig.CustomType.DEEPL ? View.GONE : View.VISIBLE);

            CharSequence hint = hint(type);
            urlHint.setVisibility(hint == null ? View.GONE : View.VISIBLE);
            if (hint != null) urlHint.setText(hint);

            model.setVisibility(type == TranslatorConfig.CustomType.OPENAI ? View.VISIBLE : View.GONE);
            apiKey.setHint(StringRef.str(type == TranslatorConfig.CustomType.LIBRETRANSLATE
                    ? "piko_newx_translator_field_api_key_optional"
                    : "piko_newx_translator_field_api_key"));
        }

        @Nullable
        private static String defaultUrl(TranslatorConfig.CustomType type) {
            return switch (type) {
                case OPENAI -> OPENAI_URL;
                case LIBRETRANSLATE -> LIBRETRANSLATE_URL;
                case DEEPL -> null;
            };
        }

        @Nullable
        private static CharSequence hint(TranslatorConfig.CustomType type) {
            return switch (type) {
                case OPENAI -> StringRef.str("piko_newx_translator_openai_hint");
                case DEEPL -> StringRef.str("piko_newx_translator_deepl_hint");
                case LIBRETRANSLATE -> null;
            };
        }
    }
}
