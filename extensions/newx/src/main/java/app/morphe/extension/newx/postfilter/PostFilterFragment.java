package app.morphe.extension.newx.postfilter;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.Spinner;
import android.widget.TextView;

import androidx.annotation.Nullable;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import app.morphe.extension.newx.settings.NewXLogger;
import app.morphe.extension.newx.utils.NewXUtils;
import app.morphe.extension.shared.StringRef;
import app.morphe.extension.shared.Utils;
import app.morphe.extension.newx.settings.NewXSettingsActivity;
import app.morphe.extension.crimera.settings.SettingsUi;
import app.morphe.extension.crimera.ui.ButtonView;
import app.morphe.extension.crimera.ui.DialogView;
import app.morphe.extension.newx.ui.Theme;
import app.morphe.extension.crimera.settings.CustomScreenFragment;

@SuppressWarnings("deprecation")
public final class PostFilterFragment extends CustomScreenFragment implements PostFilterRuleAdapter.Listener {
    private static final int REQ_EXPORT_RULES = 0x5171;
    private static final int REQ_IMPORT_RULES = 0x5172;
    private static final int MAX_IMPORT_BYTES = 1024 * 1024;
    private static final ExecutorService IO_EXECUTOR = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "piko-postfilter-io");
        t.setDaemon(true);
        return t;
    });

    private final PostFilterRuleStore store = PostFilterRuleStore.shared();
    private PostFilterRuleAdapter adapter;
    private TextView emptyState;
    private FrameLayout rulesContainer;
    private View addButton;
    private View actionsRow;
    private SettingsUi.SwitchRow masterSwitch;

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
        root.addView(content, matchParent());

        masterSwitch = SettingsUi.switchRow(
                context,
                StringRef.str("piko_newx_post_filtering_enabled_title"),
                StringRef.str("piko_newx_post_filtering_summary"),
                store.isEnabled()
        );
        masterSwitch.setOnCheckedChangeListener(this::setFilteringEnabled);
        content.addView(masterSwitch, new LinearLayout.LayoutParams(-1, -2));
        content.addView(SettingsUi.divider(context));

        actionsRow = buildActionsRow(context);
        content.addView(actionsRow, new LinearLayout.LayoutParams(-1, -2));
        content.addView(SettingsUi.divider(context));

        rulesContainer = new FrameLayout(context);
        content.addView(rulesContainer, new LinearLayout.LayoutParams(-1, 0, 1f));

        ListView list = new ListView(context);
        list.setDivider(null);
        list.setDividerHeight(0);
        list.setClipToPadding(false);
        list.setPadding(
                0,
                Theme.dpToPx(context, 4f),
                0,
                Theme.dpToPx(context, 96f)
        );
        adapter = new PostFilterRuleAdapter(context, this);
        list.setAdapter(adapter);
        rulesContainer.addView(list, matchParent());

        emptyState = new TextView(context);
        emptyState.setText(StringRef.str("piko_newx_post_filtering_empty"));
        emptyState.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        emptyState.setTextColor(Theme.secondaryText(context));
        emptyState.setGravity(Gravity.CENTER);
        int emptyPadding = Theme.dpToPx(context, 32f);
        emptyState.setPadding(emptyPadding, emptyPadding, emptyPadding, emptyPadding);
        rulesContainer.addView(emptyState, matchParent());

        addButton = SettingsUi.floatingActionButton(
                context,
                StringRef.str("piko_newx_post_filtering_add"),
                ignored -> showRuleDialog(null)
        );
        FrameLayout.LayoutParams addParams = new FrameLayout.LayoutParams(
                Theme.dpToPx(context, 56f),
                Theme.dpToPx(context, 56f)
        );
        addParams.gravity = Gravity.BOTTOM | Gravity.END;
        addParams.setMargins(
                0,
                0,
                Theme.dpToPx(context, 20f),
                Theme.dpToPx(context, 20f)
        );
        root.addView(addButton, addParams);

        refreshRules();
        return root;
    }

    private View buildActionsRow(Context context) {
        LinearLayout bar = new LinearLayout(context);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        int padH = Theme.dpToPx(context, 16f);
        int padV = Theme.dpToPx(context, 8f);
        bar.setPadding(padH, padV, padH, padV);

        ButtonView bulkBtn = new ButtonView(
                context,
                ButtonView.ButtonStyle.TONAL,
                StringRef.str("piko_newx_post_filtering_bulk_add")
        );
        bulkBtn.setOnClickListener(ignored -> showBulkAddDialog());

        ButtonView importBtn = new ButtonView(
                context,
                ButtonView.ButtonStyle.TEXT,
                StringRef.str("piko_newx_post_filtering_import")
        );
        importBtn.setOnClickListener(ignored -> launchImportPicker());

        ButtonView exportBtn = new ButtonView(
                context,
                ButtonView.ButtonStyle.TEXT,
                StringRef.str("piko_newx_post_filtering_export")
        );
        exportBtn.setOnClickListener(ignored -> launchExportPicker());

        LinearLayout.LayoutParams spacer = new LinearLayout.LayoutParams(0, -2, 1f);
        bar.addView(bulkBtn, new LinearLayout.LayoutParams(-2, -2));
        bar.addView(new View(context), spacer);
        bar.addView(importBtn, new LinearLayout.LayoutParams(-2, -2));
        bar.addView(exportBtn, new LinearLayout.LayoutParams(-2, -2));
        return bar;
    }

    private void launchExportPicker() {
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("application/json");
        intent.putExtra(Intent.EXTRA_TITLE, "piko_post_filter_rules.json");
        try {
            startActivityForResult(intent, REQ_EXPORT_RULES);
        } catch (ActivityNotFoundException exception) {
            Utils.showToastShort(StringRef.str("piko_newx_post_filtering_file_picker_unavailable"));
        }
    }

    private void launchImportPicker() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        intent.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"application/json", "text/plain"});
        try {
            startActivityForResult(intent, REQ_IMPORT_RULES);
        } catch (ActivityNotFoundException exception) {
            Utils.showToastShort(StringRef.str("piko_newx_post_filtering_file_picker_unavailable"));
        }
    }

    @Override
    public void onActivityResult(int requestCode, int resultCode, @Nullable Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQ_EXPORT_RULES && requestCode != REQ_IMPORT_RULES) return;
        if (resultCode != Activity.RESULT_OK || data == null) return;
        Uri uri = data.getData();
        if (uri == null) return;
        Activity activity = getActivity();
        if (activity == null) return;
        Context appContext = activity.getApplicationContext();

        if (requestCode == REQ_EXPORT_RULES) {
            IO_EXECUTOR.execute(() -> {
                try {
                    String json = store.exportJson();
                    try (OutputStream out = appContext.getContentResolver().openOutputStream(uri, "wt")) {
                        if (out == null) throw new IOException("Could not open export URI");
                        out.write(json.getBytes(StandardCharsets.UTF_8));
                        out.flush();
                    }
                    NewXUtils.runOnUiThread(() ->
                            Utils.showToastShort(StringRef.str("piko_newx_post_filtering_export_success")));
                } catch (Exception exception) {
                    NewXLogger.printException(() -> "Failed to export post-filter rules", exception);
                    NewXUtils.runOnUiThread(() ->
                            Utils.showToastShort(StringRef.str("piko_newx_post_filtering_export_failed")));
                }
            });
        } else {
            IO_EXECUTOR.execute(() -> {
                try {
                    String raw = readUriUtf8(appContext, uri);
                    int imported = store.importJson(raw, false);
                    NewXUtils.runOnUiThread(() -> {
                        Utils.showToastShort(StringRef.str("piko_newx_post_filtering_import_success", imported));
                        if (isAdded() && getActivity() != null) {
                            refreshRules();
                        }
                    });
                } catch (Exception exception) {
                    NewXLogger.printException(() -> "Failed to import post-filter rules", exception);
                    NewXUtils.runOnUiThread(() ->
                            Utils.showToastShort(StringRef.str("piko_newx_post_filtering_import_failed")));
                }
            });
        }
    }

    private static String readUriUtf8(Context context, Uri uri) throws IOException {
        try (InputStream input = context.getContentResolver().openInputStream(uri);
             ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            if (input == null) throw new IOException("Could not open import URI");
            byte[] buffer = new byte[4096];
            int total = 0;
            int read;
            while ((read = input.read(buffer)) != -1) {
                total += read;
                if (total > MAX_IMPORT_BYTES) {
                    throw new IOException("Post-filter import exceeds max size");
                }
                output.write(buffer, 0, read);
            }
            return new String(output.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    @Override
    public void onResume() {
        super.onResume();
        Activity activity = getActivity();
        if (activity instanceof NewXSettingsActivity settingsActivity) {
            settingsActivity.setPageTitle(StringRef.str("piko_newx_post_filtering_title"));
        }
        refreshRules();
    }

    @Override
    public void edit(PostFilterRule rule) {
        showRuleDialog(rule);
    }

    @Override
    public void setEnabled(PostFilterRule rule, boolean enabled) {
        try {
            store.setRuleEnabled(rule.getId(), enabled);
            refreshRules();
        } catch (IllegalStateException exception) {
            showCorruptedStorageDialog();
        }
    }

    private Spinner buildMatchModeSpinner(Context context, PostFilterRule.MatchMode initial) {
        Spinner spinner = new Spinner(context, Spinner.MODE_DROPDOWN);
        PostFilterRule.MatchMode[] modes = PostFilterRule.MatchMode.values();
        String[] labels = new String[modes.length];
        int initialIndex = 0;
        for (int i = 0; i < modes.length; i++) {
            labels[i] = matchModeLabel(modes[i]);
            if (modes[i] == initial) initialIndex = i;
        }
        ArrayAdapter<String> spinnerAdapter = new ArrayAdapter<String>(
                context,
                android.R.layout.simple_spinner_item,
                labels
        ) {
            @Override
            public View getView(int position, @Nullable View convertView, ViewGroup parent) {
                View view = super.getView(position, convertView, parent);
                if (view instanceof TextView text) {
                    text.setTextColor(Theme.primaryText(context));
                    text.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
                }
                return view;
            }

            @Override
            public View getDropDownView(int position, @Nullable View convertView, ViewGroup parent) {
                View view = super.getDropDownView(position, convertView, parent);
                if (view instanceof TextView text) {
                    text.setTextColor(Theme.primaryText(context));
                    text.setBackgroundColor(Theme.surfaceContainerHigh(context));
                    int pad = Theme.dpToPx(context, 14f);
                    text.setPadding(pad, pad, pad, pad);
                }
                return view;
            }
        };
        spinner.setAdapter(spinnerAdapter);
        spinner.setSelection(initialIndex);
        return spinner;
    }

    private LinearLayout buildMatchModeRow(Context context, Spinner spinner) {
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(Theme.dpToPx(context, 48f));
        row.setPadding(0, Theme.dpToPx(context, 8f), 0, Theme.dpToPx(context, 4f));

        TextView label = SettingsUi.titleText(context);
        label.setText(StringRef.str("piko_newx_post_filtering_match_mode"));
        label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        row.addView(label, new LinearLayout.LayoutParams(0, -2, 1f));
        row.addView(spinner, new LinearLayout.LayoutParams(-2, -2));
        return row;
    }

    private static PostFilterRule.MatchMode selectedMatchMode(Spinner spinner) {
        PostFilterRule.MatchMode[] modes = PostFilterRule.MatchMode.values();
        int pos = spinner.getSelectedItemPosition();
        if (pos < 0 || pos >= modes.length) return PostFilterRule.MatchMode.SUBSTRING;
        return modes[pos];
    }

    private String matchModeLabel(PostFilterRule.MatchMode mode) {
        return switch (mode) {
            case SUBSTRING -> StringRef.str("piko_newx_post_filtering_mode_substring");
            case WHOLE_WORD -> StringRef.str("piko_newx_post_filtering_mode_whole_word");
            case REGEX -> StringRef.str("piko_newx_post_filtering_mode_regex");
        };
    }

    private void showRuleDialog(@Nullable PostFilterRule editingRule) {
        if (store.isCorrupted()) {
            showCorruptedStorageDialog();
            return;
        }
        Context context = requireContext();
        LinearLayout form = new LinearLayout(context);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(
                Theme.dpToPx(context, 24f),
                Theme.dpToPx(context, 8f),
                Theme.dpToPx(context, 24f),
                0
        );

        EditText phrase = SettingsUi.textInput(
                context,
                StringRef.str("piko_newx_post_filtering_phrase_hint"),
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        );
        if (editingRule != null) phrase.setText(editingRule.getPhrase());
        form.addView(phrase, new LinearLayout.LayoutParams(-1, -2));

        Spinner modeSpinner = buildMatchModeSpinner(
                context,
                editingRule != null ? editingRule.getMatchMode() : PostFilterRule.MatchMode.SUBSTRING
        );
        form.addView(buildMatchModeRow(context, modeSpinner), new LinearLayout.LayoutParams(-1, -2));

        SettingsUi.SwitchRow caseSensitive = scopeSwitch(
                context,
                "piko_newx_post_filtering_case_sensitive",
                editingRule != null && editingRule.isCaseSensitive()
        );
        form.addView(caseSensitive, new LinearLayout.LayoutParams(-1, -2));

        SettingsUi.SwitchRow matchContent = scopeSwitch(
                context,
                "piko_newx_post_filtering_match_content",
                editingRule == null || editingRule.matchesContent()
        );
        form.addView(matchContent, new LinearLayout.LayoutParams(-1, -2));

        SettingsUi.SwitchRow matchUsernames = scopeSwitch(
                context,
                "piko_newx_post_filtering_match_usernames",
                editingRule != null && editingRule.matchesUsernames()
        );
        form.addView(matchUsernames, new LinearLayout.LayoutParams(-1, -2));

        SettingsUi.SwitchRow matchDisplayNames = scopeSwitch(
                context,
                "piko_newx_post_filtering_match_display_names",
                editingRule != null && editingRule.matchesDisplayNames()
        );
        form.addView(matchDisplayNames, new LinearLayout.LayoutParams(-1, -2));

        SettingsUi.SwitchRow matchUrls = scopeSwitch(
                context,
                "piko_newx_post_filtering_match_urls",
                editingRule != null && editingRule.matchesUrls()
        );
        form.addView(matchUrls, new LinearLayout.LayoutParams(-1, -2));

        TextView validation = SettingsUi.summaryText(context);
        validation.setTextColor(Theme.error(context));
        validation.setPadding(0, Theme.dpToPx(context, 8f), 0, 0);
        validation.setVisibility(View.GONE);
        form.addView(validation, new LinearLayout.LayoutParams(-1, -2));

        DialogView dialog = new DialogView(context)
                .setTitle(StringRef.str(editingRule == null
                        ? "piko_newx_post_filtering_add_title"
                        : "piko_newx_post_filtering_edit_title"))
                .setScrollableBodyView(form);
        dialog.getDialog().setCanceledOnTouchOutside(true);

        ButtonView cancel = new ButtonView(
                context,
                ButtonView.ButtonStyle.TEXT,
                StringRef.str("piko_newx_post_filtering_cancel")
        );
        cancel.setOnClickListener(ignored -> dialog.dismiss());

        ButtonView save = new ButtonView(
                context,
                ButtonView.ButtonStyle.TEXT,
                StringRef.str("piko_newx_post_filtering_save")
        );
        save.setOnClickListener(ignored -> {
            try {
                PostFilterRule.MatchMode mode = selectedMatchMode(modeSpinner);
                if (editingRule == null) {
                    store.add(
                            phrase.getText().toString(),
                            matchContent.isChecked(),
                            matchUsernames.isChecked(),
                            matchDisplayNames.isChecked(),
                            matchUrls.isChecked(),
                            mode,
                            caseSensitive.isChecked()
                    );
                } else {
                    store.update(
                            editingRule.getId(),
                            phrase.getText().toString(),
                            matchContent.isChecked(),
                            matchUsernames.isChecked(),
                            matchDisplayNames.isChecked(),
                            matchUrls.isChecked(),
                            mode,
                            caseSensitive.isChecked()
                    );
                }
                refreshRules();
                dialog.dismiss();
            } catch (PostFilterRuleStore.ValidationException exception) {
                validation.setText(validationMessage(exception.getError()));
                validation.setVisibility(View.VISIBLE);
            } catch (IllegalStateException exception) {
                dialog.dismiss();
                showCorruptedStorageDialog();
            }
        });

        dialog.addButton(cancel);
        if (editingRule != null) {
            ButtonView remove = new ButtonView(
                    context,
                    ButtonView.ButtonStyle.TEXT,
                    StringRef.str("piko_newx_post_filtering_remove")
            );
            remove.setTextColor(Theme.error(context));
            remove.setOnClickListener(ignored -> showDeleteConfirmDialog(editingRule, dialog));
            dialog.addButton(remove);
        }
        dialog.addButton(save).show();
    }

    private void showDeleteConfirmDialog(PostFilterRule rule, DialogView parentDialog) {
        Context context = requireContext();
        DialogView confirm = new DialogView(context)
                .setTitle(StringRef.str("piko_newx_post_filtering_remove_confirm_title"))
                .setSubtitle(StringRef.str("piko_newx_post_filtering_remove_confirm_message", rule.getPhrase()));
        confirm.getDialog().setCanceledOnTouchOutside(true);

        ButtonView cancel = new ButtonView(
                context,
                ButtonView.ButtonStyle.TEXT,
                StringRef.str("piko_newx_post_filtering_cancel")
        );
        cancel.setOnClickListener(ignored -> confirm.dismiss());

        ButtonView delete = new ButtonView(
                context,
                ButtonView.ButtonStyle.TEXT,
                StringRef.str("piko_newx_post_filtering_remove")
        );
        delete.setTextColor(Theme.error(context));
        delete.setOnClickListener(ignored -> {
            try {
                store.remove(rule.getId());
                refreshRules();
            } catch (IllegalStateException exception) {
                showCorruptedStorageDialog();
            }
            confirm.dismiss();
            parentDialog.dismiss();
        });
        confirm.addButton(cancel).addButton(delete).show();
    }

    private void showBulkAddDialog() {
        if (store.isCorrupted()) {
            showCorruptedStorageDialog();
            return;
        }
        Context context = requireContext();
        LinearLayout form = new LinearLayout(context);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(
                Theme.dpToPx(context, 24f),
                Theme.dpToPx(context, 8f),
                Theme.dpToPx(context, 24f),
                0
        );

        EditText lines = SettingsUi.textInput(
                context,
                StringRef.str("piko_newx_post_filtering_bulk_add_hint"),
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        );
        lines.setSingleLine(false);
        lines.setMinLines(4);
        lines.setMaxLines(8);
        lines.setGravity(Gravity.TOP | Gravity.START);
        form.addView(lines, new LinearLayout.LayoutParams(-1, -2));

        Spinner modeSpinner = buildMatchModeSpinner(context, PostFilterRule.MatchMode.SUBSTRING);
        form.addView(buildMatchModeRow(context, modeSpinner), new LinearLayout.LayoutParams(-1, -2));

        SettingsUi.SwitchRow caseSensitive = scopeSwitch(context, "piko_newx_post_filtering_case_sensitive", false);
        form.addView(caseSensitive, new LinearLayout.LayoutParams(-1, -2));

        SettingsUi.SwitchRow matchContent = scopeSwitch(context, "piko_newx_post_filtering_match_content", true);
        form.addView(matchContent, new LinearLayout.LayoutParams(-1, -2));

        SettingsUi.SwitchRow matchUsernames = scopeSwitch(context, "piko_newx_post_filtering_match_usernames", false);
        form.addView(matchUsernames, new LinearLayout.LayoutParams(-1, -2));

        SettingsUi.SwitchRow matchDisplayNames = scopeSwitch(context, "piko_newx_post_filtering_match_display_names", false);
        form.addView(matchDisplayNames, new LinearLayout.LayoutParams(-1, -2));

        SettingsUi.SwitchRow matchUrls = scopeSwitch(context, "piko_newx_post_filtering_match_urls", false);
        form.addView(matchUrls, new LinearLayout.LayoutParams(-1, -2));

        TextView validation = SettingsUi.summaryText(context);
        validation.setTextColor(Theme.error(context));
        validation.setPadding(0, Theme.dpToPx(context, 8f), 0, 0);
        validation.setVisibility(View.GONE);
        form.addView(validation, new LinearLayout.LayoutParams(-1, -2));

        DialogView dialog = new DialogView(context)
                .setTitle(StringRef.str("piko_newx_post_filtering_bulk_add_title"))
                .setScrollableBodyView(form);
        dialog.getDialog().setCanceledOnTouchOutside(true);

        ButtonView cancel = new ButtonView(
                context,
                ButtonView.ButtonStyle.TEXT,
                StringRef.str("piko_newx_post_filtering_cancel")
        );
        cancel.setOnClickListener(ignored -> dialog.dismiss());

        ButtonView save = new ButtonView(
                context,
                ButtonView.ButtonStyle.TEXT,
                StringRef.str("piko_newx_post_filtering_save")
        );
        save.setOnClickListener(ignored -> {
            try {
                PostFilterRuleStore.BulkAddResult result = store.bulkAdd(
                        lines.getText().toString(),
                        matchContent.isChecked(),
                        matchUsernames.isChecked(),
                        matchDisplayNames.isChecked(),
                        matchUrls.isChecked(),
                        selectedMatchMode(modeSpinner),
                        caseSensitive.isChecked()
                );
                refreshRules();
                dialog.dismiss();
                Utils.showToastShort(StringRef.str(
                        "piko_newx_post_filtering_bulk_added",
                        result.getAdded(),
                        result.getSkipped()
                ));
            } catch (PostFilterRuleStore.ValidationException exception) {
                validation.setText(validationMessage(exception.getError()));
                validation.setVisibility(View.VISIBLE);
            } catch (IllegalStateException exception) {
                dialog.dismiss();
                showCorruptedStorageDialog();
            }
        });
        dialog.addButton(cancel).addButton(save).show();
    }

    private void showCorruptedStorageDialog() {
        Context context = requireContext();
        DialogView dialog = new DialogView(context)
                .setTitle(StringRef.str("piko_newx_post_filtering_corrupted_title"))
                .setSubtitle(StringRef.str("piko_newx_post_filtering_corrupted_summary"));
        dialog.getDialog().setCanceledOnTouchOutside(true);

        ButtonView cancel = new ButtonView(
                context,
                ButtonView.ButtonStyle.TEXT,
                StringRef.str("piko_newx_post_filtering_cancel")
        );
        cancel.setOnClickListener(ignored -> dialog.dismiss());

        ButtonView reset = new ButtonView(
                context,
                ButtonView.ButtonStyle.TEXT,
                StringRef.str("piko_newx_post_filtering_reset")
        );
        reset.setTextColor(Theme.error(context));
        reset.setOnClickListener(ignored -> {
            store.resetCorrupted();
            refreshRules();
            dialog.dismiss();
        });
        dialog.addButton(cancel).addButton(reset).show();
    }

    private CharSequence validationMessage(PostFilterRuleStore.ValidationError error) {
        return switch (error) {
            case BLANK_PHRASE -> StringRef.str("piko_newx_post_filtering_error_blank");
            case NO_SCOPE -> StringRef.str("piko_newx_post_filtering_error_scope");
            case DUPLICATE_PHRASE -> StringRef.str("piko_newx_post_filtering_error_duplicate");
            case INVALID_REGEX -> StringRef.str("piko_newx_post_filtering_error_invalid_regex");
            case REGEX_TOO_LONG -> StringRef.str("piko_newx_post_filtering_error_regex_too_long");
        };
    }

    private SettingsUi.SwitchRow scopeSwitch(
            Context context,
            String textResource,
            boolean checked
    ) {
        return SettingsUi.switchRow(context, StringRef.str(textResource), null, checked);
    }

    private void refreshRules() {
        if (adapter == null || emptyState == null) return;
        java.util.List<PostFilterRule> rules = store.snapshot().getRules();
        adapter.submit(rules);
        emptyState.setVisibility(rules.isEmpty() ? View.VISIBLE : View.GONE);
        if (masterSwitch != null && masterSwitch.isChecked() != store.isEnabled()) {
            masterSwitch.setOnCheckedChangeListener(null);
            masterSwitch.setChecked(store.isEnabled(), false);
            masterSwitch.setOnCheckedChangeListener(this::setFilteringEnabled);
        }
        applyFilteringEnabled(store.isEnabled());
    }

    private void setFilteringEnabled(boolean enabled) {
        store.setEnabled(enabled);
        applyFilteringEnabled(enabled);
    }

    private void applyFilteringEnabled(boolean enabled) {
        if (rulesContainer == null || addButton == null || adapter == null) return;
        adapter.setInteractionsEnabled(enabled);
        rulesContainer.setEnabled(enabled);
        rulesContainer.setAlpha(enabled ? 1f : 0.45f);
        addButton.setEnabled(enabled);
        addButton.setAlpha(enabled ? 1f : 0.45f);
        if (actionsRow != null) {
            actionsRow.setAlpha(enabled ? 1f : 0.45f);
        }
    }

    private Context requireContext() {
        Context context = getActivity();
        if (context == null) throw new IllegalStateException("Post-filter activity is missing");
        return context;
    }

    private static FrameLayout.LayoutParams matchParent() {
        return new FrameLayout.LayoutParams(-1, -1);
    }

}
