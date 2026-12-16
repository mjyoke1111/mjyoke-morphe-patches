package app.morphe.extension.shared.patches;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.text.TextUtils;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.Switch;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.settings.MorpheUiPrimitives;
import app.morphe.extension.shared.settings.MorpheUiPrimitives.MaterialVectorDrawable;
import app.morphe.extension.shared.settings.MorpheUiPrimitives.Theme;

/**
 * Shared Material 3 UI layout builders, component factories, and pure-Java dp/color helpers
 * extracted from PhenotypeFlagManager and NativeToolkitDialog.
 *
 * <p>All numeric spacing and ARGB color helpers avoid Android framework statics so they can be
 * verified directly under pure-JVM unit tests, and all widget APIs respect minSdk = 23.</p>
 */
public final class ToolkitUiBuilder {

    public static final int RIPPLE_NEUTRAL = 0x22888888;
    public static final int RIPPLE_ACCENT = 0x225AE3CF;
    public static final int RIPPLE_LIGHT = 0x22FFFFFF;

    private ToolkitUiBuilder() {}

    /**
     * Listener invoked when a pill inside a segmented control is selected.
     */
    public interface IndexSelectedListener {
        void onSelected(int index);
    }

    /**
     * Holder for a dialog top bar created by {@link #createDialogHeaderBar}.
     */
    public static final class DialogHeaderBar {
        public final LinearLayout root;
        public final LinearLayout titleCol;
        public final TextView titleView;
        public final TextView subtitleView;

        DialogHeaderBar(LinearLayout root, LinearLayout titleCol, TextView titleView, TextView subtitleView) {
            this.root = root;
            this.titleCol = titleCol;
            this.titleView = titleView;
            this.subtitleView = subtitleView;
        }
    }

    /**
     * Holder for a numbered collapsible section header row.
     */
    public static final class CollapsibleSectionHeader {
        public final LinearLayout root;
        public final TextView titleView;
        public final TextView activeBadge;
        public final ImageView chevron;

        CollapsibleSectionHeader(LinearLayout root, TextView titleView, TextView activeBadge, ImageView chevron) {
            this.root = root;
            this.titleView = titleView;
            this.activeBadge = activeBadge;
            this.chevron = chevron;
        }
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Pure-Java Density, Layout Math & ARGB Color Helpers
    // ─────────────────────────────────────────────────────────────────────────

    /**
     * Converts dp to integer pixels using truncation to match existing layout spacing.
     */
    public static int dp(float dp, float density) {
        if (Float.isNaN(density) || density <= 0f || Float.isNaN(dp)) return 0;
        return (int) (dp * density);
    }

    /**
     * Converts dp to floating-point pixels (useful for corner radii).
     */
    public static float dpF(float dp, float density) {
        if (Float.isNaN(density) || density <= 0f || Float.isNaN(dp)) return 0f;
        return dp * density;
    }

    /**
     * Converts a stroke width in dp to pixels, clamping to at least 1px.
     */
    public static int strokePx(float dp, float density) {
        return Math.max(1, dp(dp, density));
    }

    /**
     * Computes a dialog width constrained by both a screen fraction and a maximum dp width.
     */
    public static int clampDialogWidth(int screenWidthPx, float fraction, float maxDp, float density) {
        if (screenWidthPx <= 0 || fraction <= 0f || Float.isNaN(fraction)) return 0;
        int fractional = (int) (screenWidthPx * fraction);
        int maxPx = dp(maxDp, density);
        return maxPx > 0 ? Math.min(fractional, maxPx) : fractional;
    }

    /**
     * Computes adaptive [widthPx, heightPx] bounds for phone vs tablet dialogs.
     */
    public static int[] computeAdaptiveDialogSize(int screenWidthPx, int screenHeightPx, float density,
                                                  boolean isLarge, boolean isLandscape) {
        if (screenWidthPx <= 0 || screenHeightPx <= 0) {
            return new int[]{0, 0};
        }
        int dialogWidth;
        int dialogHeight;
        if (isLarge) {
            if (isLandscape) {
                dialogWidth = clampDialogWidth(screenWidthPx, 0.92f, 1050f, density);
                int maxH = dp(760f, density);
                int fracH = (int) (screenHeightPx * 0.92f);
                dialogHeight = maxH > 0 ? Math.min(fracH, maxH) : fracH;
            } else {
                dialogWidth = clampDialogWidth(screenWidthPx, 0.90f, 720f, density);
                dialogHeight = (int) (screenHeightPx * 0.86f);
            }
        } else {
            dialogWidth = clampDialogWidth(screenWidthPx, 0.94f, 520f, density);
            dialogHeight = (int) (screenHeightPx * 0.88f);
        }
        return new int[]{dialogWidth, dialogHeight};
    }

    /**
     * Computes total pagination pages (minimum 1).
     */
    public static int computeTotalPages(int totalItems, int pageSize) {
        if (totalItems <= 0 || pageSize <= 0) return 1;
        return Math.max(1, (totalItems + pageSize - 1) / pageSize);
    }

    /**
     * Clamps a 0-based page index into [0, totalPages - 1].
     */
    public static int clampPageIndex(int requestedPage, int totalPages) {
        if (totalPages <= 1 || requestedPage <= 0) return 0;
        return Math.min(requestedPage, totalPages - 1);
    }

    /**
     * Computes how many empty spacer cells are needed to pad the final row of an N-column grid.
     */
    public static int computeGridSpacerCount(int itemCount, int columns) {
        if (columns <= 1 || itemCount <= 0) return 0;
        int remainder = itemCount % columns;
        return remainder == 0 ? 0 : (columns - remainder);
    }

    /**
     * Replaces the alpha channel (clamped to [0, 255]) of an ARGB color integer.
     */
    public static int withAlpha(int argb, int alpha) {
        int clamped = alpha < 0 ? 0 : (alpha > 255 ? 255 : alpha);
        return (clamped << 24) | (argb & 0x00FFFFFF);
    }

    public static int alphaOf(int argb) {
        return (argb >>> 24) & 0xFF;
    }

    public static int redOf(int argb) {
        return (argb >>> 16) & 0xFF;
    }

    public static int greenOf(int argb) {
        return (argb >>> 8) & 0xFF;
    }

    public static int blueOf(int argb) {
        return argb & 0xFF;
    }

    public static int destructiveTextColor(Theme theme) {
        return (theme != null && theme.isDark) ? 0xFFFFB4AB : 0xFFBA1A1A;
    }

    public static int destructiveContainerBg(Theme theme) {
        return (theme != null && theme.isDark) ? 0xFF3E1E1E : 0xFFFFDAD6;
    }

    public static int destructiveButtonBg(Theme theme) {
        return (theme != null && theme.isDark) ? 0xFFBA1A1A : 0xFFB3261E;
    }

    public static int triggerBadgeBg(Theme theme) {
        return (theme != null && theme.isDark) ? 0xFF173832 : 0xFFE6F4F1;
    }

    public static int freeBadgeTextColor(Theme theme) {
        return (theme != null && theme.isDark) ? 0xFF70F7E3 : 0xFF006A60;
    }

    public static int freeBadgeBg(Theme theme) {
        return (theme != null && theme.isDark) ? 0xFF1D3E38 : 0xFFCCE8E3;
    }

    public static int disabledTextColor(Theme theme) {
        return (theme != null && theme.isDark) ? 0x44FFFFFF : 0x44000000;
    }

    public static int disabledPillBg(Theme theme) {
        return (theme != null && theme.isDark) ? 0x12FFFFFF : 0x0A000000;
    }

    public static int selectionScrimColor(Theme theme) {
        return (theme != null && theme.isDark) ? 0x385AE3CF : 0x2E006A60;
    }

    public static int switchTrackInactiveColor(Theme theme) {
        if (theme == null) return 0xFFD2DFDC;
        return theme.isDark ? 0xFF353A38 : theme.outline;
    }

    public static int[] computeSwitchThumbColors(Theme theme) {
        if (theme == null) return new int[]{0xFF006A60, 0xFF43514E};
        return new int[]{theme.primary, theme.textSecondary};
    }

    public static int[] computeSwitchTrackColors(Theme theme) {
        if (theme == null) return new int[]{0xFFB8EBE1, 0xFFD2DFDC};
        return new int[]{theme.primaryContainer, switchTrackInactiveColor(theme)};
    }

    public static int computeCardBackgroundColor(boolean active, Theme theme) {
        if (theme == null) return active ? 0xFFC7EFE7 : 0xFFEEF3F2;
        return active ? theme.cardActive : theme.card;
    }

    public static int computeCardStrokeColor(boolean active, Theme theme) {
        if (theme == null) return active ? 0xFF006A60 : 0xFFCFE0DC;
        return active ? theme.cardBorderActive : theme.cardBorder;
    }

    public static int resolveCardStrokeWidthPx(boolean active, float density, float activeStrokeDp) {
        return active ? strokePx(activeStrokeDp, density) : strokePx(1f, density);
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Drawables, Clipping & Resource Helpers
    // ─────────────────────────────────────────────────────────────────────────

    public static GradientDrawable roundedDrawable(int color, float radiusPx) {
        return MorpheUiPrimitives.roundedDrawable(color, radiusPx);
    }

    public static GradientDrawable outlinedCardDrawable(int bgColor, int strokeColor, float radiusPx) {
        return MorpheUiPrimitives.outlinedDrawable(bgColor, strokeColor, 1, radiusPx);
    }

    public static GradientDrawable cardDrawable(boolean active, float density, Theme theme,
                                                float cornerDp, float activeStrokeDp) {
        return MorpheUiPrimitives.outlinedDrawable(
                computeCardBackgroundColor(active, theme),
                computeCardStrokeColor(active, theme),
                resolveCardStrokeWidthPx(active, density, activeStrokeDp),
                dpF(cornerDp, density));
    }

    public static Drawable actionPillDrawable(int bgColor, float radiusPx) {
        return MorpheUiPrimitives.ripplePillDrawable(
                bgColor, RIPPLE_NEUTRAL, Color.TRANSPARENT, 0, radiusPx);
    }

    public static Drawable outlinedRipplePillDrawable(int fillColor, int strokeColor, float density, float radiusDp) {
        return MorpheUiPrimitives.ripplePillDrawable(
                fillColor, RIPPLE_ACCENT, strokeColor, strokePx(1f, density), dpF(radiusDp, density));
    }

    public static void clipToRoundedRect(View view, float radiusPx) {
        MorpheUiPrimitives.clipToRoundedRect(view, radiusPx);
    }

    public static Drawable getStockDrawable(Context context, String name, int tintColor) {
        if (context == null || name == null) return null;
        try {
            int resId = context.getResources().getIdentifier(name, "drawable", context.getPackageName());
            if (resId != 0) {
                Drawable d = context.getDrawable(resId);
                if (d != null) {
                    d = d.mutate();
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                        d.setTint(tintColor);
                    }
                    return d;
                }
            }
        } catch (Throwable t) {
            Logger.printException(() -> "Error loading stock drawable: " + name, t);
        }
        return null;
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Switch & Horizontal Progress / Bar Builders
    // ─────────────────────────────────────────────────────────────────────────

    public static void applySwitchTint(Switch sw, Theme theme) {
        if (sw == null || theme == null) return;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            int[][] states = new int[][]{
                    new int[]{android.R.attr.state_checked},
                    new int[]{-android.R.attr.state_checked}
            };
            sw.setThumbTintList(new ColorStateList(states, computeSwitchThumbColors(theme)));
            sw.setTrackTintList(new ColorStateList(states, computeSwitchTrackColors(theme)));
        }
    }

    public static Switch createM3Switch(Context context, Theme theme) {
        Switch sw = new Switch(context);
        applySwitchTint(sw, theme);
        return sw;
    }

    public static ProgressBar createHorizontalProgressBar(Context context, Theme theme,
                                                          boolean indeterminate, int max) {
        ProgressBar pb = new ProgressBar(context, null, android.R.attr.progressBarStyleHorizontal);
        pb.setIndeterminate(indeterminate);
        if (!indeterminate && max > 0) {
            pb.setMax(max);
            pb.setProgress(0);
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP && theme != null) {
            ColorStateList tint = ColorStateList.valueOf(theme.primary);
            if (indeterminate) {
                pb.setIndeterminateTintList(tint);
            } else {
                pb.setProgressTintList(tint);
            }
        }
        return pb;
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Headers, Cards, Rows & Dividers
    // ─────────────────────────────────────────────────────────────────────────

    public static View createHeaderIconButton(Activity activity, Drawable iconDrawable,
                                              int touchSizePx, int iconSizePx, String tag) {
        FrameLayout box = new FrameLayout(activity);
        box.setClickable(true);
        box.setFocusable(true);
        if (tag != null) {
            box.setTag(tag);
        }
        box.setLayoutParams(new LinearLayout.LayoutParams(touchSizePx, touchSizePx));
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            TypedValue outValue = new TypedValue();
            activity.getTheme().resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, outValue, true);
            box.setBackgroundResource(outValue.resourceId);
        }

        ImageView iv = new ImageView(activity);
        iv.setImageDrawable(iconDrawable);
        iv.setLayoutParams(new FrameLayout.LayoutParams(iconSizePx, iconSizePx, Gravity.CENTER));
        box.addView(iv);
        return box;
    }

    public static DialogHeaderBar createDialogHeaderBar(Activity activity, float density, Theme theme,
                                                      boolean isLarge, int statusBarHeight, int largeTopPadDp,
                                                      int leadIconType, String titleText, float titleSizeSp,
                                                      Typeface titleTypeface, String subtitleText,
                                                      Runnable onBack) {
        LinearLayout topBar = new LinearLayout(activity);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        int tbPad = dp(16f, density);
        int tbPadV = dp(8f, density);
        int initialTopPadding = isLarge ? dp(largeTopPadDp, density) : (statusBarHeight + tbPadV);
        topBar.setPadding(tbPad, initialTopPadding, tbPad, tbPadV);

        if (!isLarge) {
            Drawable backDrawable = getStockDrawable(
                    activity, "quantum_gm_ic_arrow_back_vd_theme_24", theme.textPrimary);
            if (backDrawable == null) {
                backDrawable = new MaterialVectorDrawable(MaterialVectorDrawable.TYPE_ARROW_BACK, theme.textPrimary);
            }
            View btnBack = MorpheUiPrimitives.createHeaderIconButton(
                    activity, backDrawable, density, theme, "Navigate back", onBack);
            ((LinearLayout.LayoutParams) btnBack.getLayoutParams()).setMargins(
                    dp(-8f, density), 0, dp(4f, density), 0);
            topBar.addView(btnBack);
        } else {
            FrameLayout iconContainer = new FrameLayout(activity);
            int icBox = dp(34f, density);
            LinearLayout.LayoutParams icBoxLp = new LinearLayout.LayoutParams(icBox, icBox);
            icBoxLp.setMargins(0, 0, dp(10f, density), 0);
            iconContainer.setLayoutParams(icBoxLp);
            iconContainer.setBackground(roundedDrawable(theme.surfaceContainer, dpF(10f, density)));

            ImageView ivLead = new ImageView(activity);
            ivLead.setImageDrawable(new MaterialVectorDrawable(leadIconType, theme.primary));
            int ivLeadSize = dp(20f, density);
            ivLead.setLayoutParams(new FrameLayout.LayoutParams(ivLeadSize, ivLeadSize, Gravity.CENTER));
            iconContainer.addView(ivLead);
            topBar.addView(iconContainer);
        }

        LinearLayout titleCol = new LinearLayout(activity);
        titleCol.setOrientation(LinearLayout.VERTICAL);
        titleCol.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView tvTitle = new TextView(activity);
        tvTitle.setText(titleText);
        tvTitle.setTextSize(titleSizeSp);
        tvTitle.setTextColor(theme.textPrimary);
        if (titleTypeface != null) {
            tvTitle.setTypeface(titleTypeface);
        } else {
            tvTitle.setTypeface(null, Typeface.BOLD);
        }
        titleCol.addView(tvTitle);

        TextView tvSub = new TextView(activity);
        tvSub.setText(subtitleText);
        tvSub.setTextSize(11.5f);
        tvSub.setTextColor(theme.textSecondary);
        titleCol.addView(tvSub);
        topBar.addView(titleCol);

        return new DialogHeaderBar(topBar, titleCol, tvTitle, tvSub);
    }

    public static LinearLayout createSurfaceDialogCard(Activity activity, float density, Theme theme,
                                                       float cornerDp, int padLeftDp, int padTopDp,
                                                       int padRightDp, int padBottomDp) {
        LinearLayout box = new LinearLayout(activity);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(roundedDrawable(theme.surface, dpF(cornerDp, density)));
        box.setPadding(
                dp(padLeftDp, density),
                dp(padTopDp, density),
                dp(padRightDp, density),
                dp(padBottomDp, density));
        return box;
    }

    public static LinearLayout createM3DialogShell(Activity activity, float density, Theme theme) {
        LinearLayout root = new LinearLayout(activity);
        root.setOrientation(LinearLayout.VERTICAL);
        float radius = dpF(28f, density);
        root.setBackground(MorpheUiPrimitives.outlinedDrawable(
                theme.surface, theme.cardBorder, strokePx(1f, density), radius));
        clipToRoundedRect(root, radius);
        return root;
    }

    public static LinearLayout createLabeledColumn(Activity activity, String label, float textSizeSp,
                                                   float weight, float rightMarginDp, float density,
                                                   Theme theme) {
        LinearLayout col = new LinearLayout(activity);
        col.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, weight);
        if (rightMarginDp > 0f) {
            lp.rightMargin = dp(rightMarginDp, density);
        }
        col.setLayoutParams(lp);

        TextView tv = new TextView(activity);
        tv.setText(label);
        tv.setTextSize(textSizeSp);
        tv.setTypeface(null, Typeface.BOLD);
        tv.setTextColor(theme.textPrimary);
        col.addView(tv);
        return col;
    }

    public static LinearLayout createIconOptionRow(Activity activity, Drawable iconDrawable, String title,
                                                   String subtitle, int titleColor, float density, Theme theme) {
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setClickable(true);
        row.setFocusable(true);
        int padH = dp(14f, density);
        int padV = dp(10f, density);
        row.setPadding(padH, padV, padH, padV);
        row.setBackground(cardDrawable(false, density, theme, 16f, 1.5f));
        LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rLp.bottomMargin = dp(6f, density);
        row.setLayoutParams(rLp);

        FrameLayout iconBox = new FrameLayout(activity);
        int boxSize = dp(36f, density);
        iconBox.setLayoutParams(new LinearLayout.LayoutParams(boxSize, boxSize));
        iconBox.setBackground(roundedDrawable(theme.surfaceContainer, dpF(12f, density)));

        ImageView ivIcon = new ImageView(activity);
        ivIcon.setImageDrawable(iconDrawable);
        int ivSize = dp(22f, density);
        ivIcon.setLayoutParams(new FrameLayout.LayoutParams(ivSize, ivSize, Gravity.CENTER));
        iconBox.addView(ivIcon);
        row.addView(iconBox);

        LinearLayout textCol = new LinearLayout(activity);
        textCol.setOrientation(LinearLayout.VERTICAL);
        textCol.setPadding(dp(12f, density), 0, 0, 0);
        textCol.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView tvTitle = new TextView(activity);
        tvTitle.setText(title);
        tvTitle.setTextSize(14.5f);
        tvTitle.setTextColor(titleColor);
        tvTitle.setTypeface(null, Typeface.BOLD);
        textCol.addView(tvTitle);

        if (subtitle != null && !subtitle.isEmpty()) {
            TextView tvSub = new TextView(activity);
            tvSub.setText(subtitle);
            tvSub.setTextSize(11.5f);
            tvSub.setTextColor(theme.textSecondary);
            textCol.addView(tvSub);
        }

        row.addView(textCol);
        return row;
    }

    public static LinearLayout createKeyValueRow(Activity activity, String key, String value,
                                                 int keyWidthDp, int topMarginDp, float textSizeSp,
                                                 float density, Theme theme) {
        LinearLayout r = new LinearLayout(activity);
        r.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rLp.topMargin = dp(topMarginDp, density);
        r.setLayoutParams(rLp);

        TextView k = new TextView(activity);
        k.setText(key);
        k.setTextSize(textSizeSp);
        k.setTextColor(theme.textSecondary);
        k.setLayoutParams(new LinearLayout.LayoutParams(dp(keyWidthDp, density), ViewGroup.LayoutParams.WRAP_CONTENT));
        r.addView(k);

        TextView v = new TextView(activity);
        v.setText(value);
        v.setTextSize(textSizeSp);
        v.setTypeface(null, Typeface.BOLD);
        v.setTextColor(theme.textPrimary);
        v.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        r.addView(v);

        return r;
    }

    public static View createDivider(Context context, int color, boolean vertical, int thicknessPx) {
        View div = new View(context);
        div.setBackgroundColor(color);
        if (vertical) {
            div.setLayoutParams(new LinearLayout.LayoutParams(thicknessPx, ViewGroup.LayoutParams.MATCH_PARENT));
        } else {
            div.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, thicknessPx));
        }
        return div;
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Badges, Step Section Headers & Collapsible Sections
    // ─────────────────────────────────────────────────────────────────────────

    public static void styleBadge(TextView badge, int textColor, int bgColor, float cornerDp, float density) {
        badge.setTextColor(textColor);
        badge.setBackground(roundedDrawable(bgColor, dpF(cornerDp, density)));
    }

    public static TextView createBadge(Activity activity, String text, float textSizeSp, int textColor,
                                       int bgColor, float cornerDp, float padHDp, float padVDp, float density) {
        TextView badge = new TextView(activity);
        if (text != null) {
            badge.setText(text);
        }
        badge.setTextSize(textSizeSp);
        badge.setTypeface(null, Typeface.BOLD);
        badge.setPadding(dp(padHDp, density), dp(padVDp, density), dp(padHDp, density), dp(padVDp, density));
        styleBadge(badge, textColor, bgColor, cornerDp, density);
        return badge;
    }

    public static TextView createStepNumberBadge(Activity activity, String stepNum, float density,
                                                 Theme theme, int rightMarginDp) {
        TextView badge = new TextView(activity);
        badge.setText(stepNum);
        badge.setTextSize(11f);
        badge.setTypeface(null, Typeface.BOLD);
        badge.setTextColor(theme.onPrimary);
        badge.setGravity(Gravity.CENTER);
        int size = dp(20f, density);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(size, size);
        lp.rightMargin = dp(rightMarginDp, density);
        badge.setLayoutParams(lp);
        badge.setBackground(roundedDrawable(theme.primary, dpF(10f, density)));
        return badge;
    }

    public static LinearLayout createStepSectionHeader(Activity activity, String stepNum, String label,
                                                       float textSizeSp, int badgeRightMarginDp,
                                                       int padTopDp, int padBottomDp, float density, Theme theme) {
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        if (padTopDp != 0 || padBottomDp != 0) {
            row.setPadding(0, dp(padTopDp, density), 0, dp(padBottomDp, density));
        }

        row.addView(createStepNumberBadge(activity, stepNum, density, theme, badgeRightMarginDp));

        TextView tv = new TextView(activity);
        tv.setText(label);
        tv.setTextSize(textSizeSp);
        tv.setTypeface(null, Typeface.BOLD);
        tv.setTextColor(theme.textPrimary);
        row.addView(tv);
        return row;
    }

    public static CollapsibleSectionHeader createCollapsibleSectionHeader(
            Activity activity, String stepNum, String title, String initialBadgeText,
            int initialBadgeTextColor, int initialBadgeBgColor, boolean badgeEllipsize,
            int badgeRightMarginDp, float density, Theme theme) {
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(48f, density));
        row.setPadding(0, dp(10f, density), 0, dp(8f, density));
        row.setClickable(true);
        row.setFocusable(true);

        row.addView(createStepNumberBadge(activity, stepNum, density, theme, 8));

        TextView tvTitle = new TextView(activity);
        tvTitle.setText(title);
        tvTitle.setTextSize(14f);
        tvTitle.setTypeface(null, Typeface.BOLD);
        tvTitle.setTextColor(theme.textPrimary);
        row.addView(tvTitle);

        TextView tvBadge = createBadge(
                activity, initialBadgeText, 10.5f, initialBadgeTextColor, initialBadgeBgColor,
                10f, 7f, 2f, density);
        if (badgeEllipsize) {
            tvBadge.setSingleLine(true);
            tvBadge.setEllipsize(TextUtils.TruncateAt.END);
        }
        LinearLayout.LayoutParams badgeLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        badgeLp.leftMargin = dp(8f, density);
        if (badgeRightMarginDp > 0) {
            badgeLp.rightMargin = dp(badgeRightMarginDp, density);
        }
        tvBadge.setLayoutParams(badgeLp);
        row.addView(tvBadge);

        View spacer = new View(activity);
        row.addView(spacer, new LinearLayout.LayoutParams(0, 0, 1f));

        ImageView ivChevron = new ImageView(activity);
        ivChevron.setTag("no_avatar");
        ivChevron.setContentDescription("collapse");
        ivChevron.setImageDrawable(new MaterialVectorDrawable(
                MaterialVectorDrawable.TYPE_CHEVRON_UP, theme.textSecondary));
        ivChevron.setLayoutParams(new LinearLayout.LayoutParams(dp(20f, density), dp(20f, density)));
        row.addView(ivChevron);

        return new CollapsibleSectionHeader(row, tvTitle, tvBadge, ivChevron);
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Pills, Buttons, Segmented Controls, Tabs & Rounded Inputs
    // ─────────────────────────────────────────────────────────────────────────

    public static TextView createPillButton(Activity activity, String text, float textSizeSp, int textColor,
                                            Drawable background, float padHDp, float padVDp,
                                            int minHeightDp, float density) {
        TextView btn = new TextView(activity);
        if (text != null) {
            btn.setText(text);
        }
        btn.setTextSize(textSizeSp);
        btn.setTypeface(null, Typeface.BOLD);
        btn.setTextColor(textColor);
        btn.setGravity(Gravity.CENTER);
        if (minHeightDp > 0) {
            btn.setMinimumHeight(dp(minHeightDp, density));
        }
        btn.setPadding(dp(padHDp, density), dp(padVDp, density), dp(padHDp, density), dp(padVDp, density));
        if (background != null) {
            btn.setBackground(background);
        }
        btn.setClickable(true);
        btn.setFocusable(true);
        return btn;
    }

    public static TextView createActionPillButton(Activity activity, String text, float textSizeSp, int textColor,
                                                  int bgColor, float radiusDp, float padHDp, float padVDp,
                                                  int minHeightDp, float density) {
        return createPillButton(activity, text, textSizeSp, textColor,
                actionPillDrawable(bgColor, dpF(radiusDp, density)),
                padHDp, padVDp, minHeightDp, density);
    }

    public static TextView createOutlinedPillButton(Activity activity, String text, float textSizeSp, int textColor,
                                                    int bgColor, int strokeColor, float radiusDp, float padHDp,
                                                    float padVDp, int minHeightDp, float density) {
        return createPillButton(activity, text, textSizeSp, textColor,
                outlinedRipplePillDrawable(bgColor, strokeColor, density, radiusDp),
                padHDp, padVDp, minHeightDp, density);
    }

    public static TextView createFullWidthActionButton(Activity activity, String text, int textColor,
                                                       int bgColor, int strokeColor, float textSizeSp,
                                                       int bottomMarginDp, float density) {
        TextView btn = new TextView(activity);
        btn.setText(text);
        btn.setTextSize(textSizeSp);
        btn.setTypeface(null, Typeface.BOLD);
        btn.setTextColor(textColor);
        btn.setGravity(Gravity.CENTER);
        btn.setMinimumHeight(dp(46f, density));
        int strokePx = (strokeColor == bgColor || strokeColor == Color.TRANSPARENT) ? 0 : strokePx(1f, density);
        int ripple = (strokePx == 0) ? RIPPLE_LIGHT : RIPPLE_ACCENT;
        btn.setBackground(MorpheUiPrimitives.ripplePillDrawable(
                bgColor, ripple, strokeColor, strokePx, dpF(14f, density)));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        if (bottomMarginDp > 0) {
            lp.bottomMargin = dp(bottomMarginDp, density);
        }
        btn.setLayoutParams(lp);
        btn.setClickable(true);
        btn.setFocusable(true);
        return btn;
    }

    public static LinearLayout createIconPillButton(Activity activity, int iconType, int iconSizeDp,
                                                    int iconColor, String text, float textSizeSp,
                                                    int textColor, Drawable background, float padHDp,
                                                    float padVDp, int minHeightDp, float iconGapDp,
                                                    boolean singleLineEllipsize, float density) {
        LinearLayout pill = new LinearLayout(activity);
        pill.setOrientation(LinearLayout.HORIZONTAL);
        pill.setGravity(Gravity.CENTER);
        pill.setClickable(true);
        pill.setFocusable(true);
        if (minHeightDp > 0) {
            pill.setMinimumHeight(dp(minHeightDp, density));
        }
        pill.setPadding(dp(padHDp, density), dp(padVDp, density), dp(padHDp, density), dp(padVDp, density));
        if (background != null) {
            pill.setBackground(background);
        }

        ImageView iv = new ImageView(activity);
        int iconSize = dp(iconSizeDp, density);
        LinearLayout.LayoutParams ivLp = new LinearLayout.LayoutParams(iconSize, iconSize);
        ivLp.rightMargin = dp(iconGapDp, density);
        iv.setLayoutParams(ivLp);
        iv.setImageDrawable(new MaterialVectorDrawable(iconType, iconColor));
        pill.addView(iv);

        TextView tv = new TextView(activity);
        tv.setText(text);
        tv.setTextSize(textSizeSp);
        tv.setTypeface(null, Typeface.BOLD);
        tv.setTextColor(textColor);
        if (singleLineEllipsize) {
            tv.setIncludeFontPadding(false);
            tv.setSingleLine(true);
            tv.setEllipsize(TextUtils.TruncateAt.END);
        }
        pill.addView(tv);
        return pill;
    }

    public static LinearLayout createSegmentedGroup(Activity activity, String[] options, int selectedIdx,
                                                    float density, Theme theme, IndexSelectedListener listener) {
        LinearLayout group = new LinearLayout(activity);
        group.setOrientation(LinearLayout.HORIZONTAL);
        group.setBackground(roundedDrawable(theme.surface, dpF(8f, density)));
        int pad2 = dp(2f, density);
        group.setPadding(pad2, pad2, pad2, pad2);

        List<TextView> pills = new ArrayList<>();
        final int[] currentIdx = new int[]{selectedIdx};

        Runnable updatePills = () -> {
            for (int i = 0; i < options.length; i++) {
                boolean sel = (i == currentIdx[0]);
                TextView p = pills.get(i);
                p.setTextColor(sel ? theme.onPrimary : theme.textSecondary);
                p.setBackground(roundedDrawable(sel ? theme.primary : Color.TRANSPARENT, dpF(6f, density)));
            }
        };

        int padH = dp(8f, density);
        int padV = dp(4f, density);
        for (int i = 0; i < options.length; i++) {
            final int idx = i;
            TextView p = new TextView(activity);
            p.setText(options[i]);
            p.setTextSize(10f);
            p.setTypeface(null, Typeface.BOLD);
            p.setSingleLine(true);
            p.setLines(1);
            p.setIncludeFontPadding(false);
            p.setGravity(Gravity.CENTER);
            p.setClickable(true);
            p.setFocusable(true);
            p.setPadding(padH, padV, padH, padV);
            p.setLayoutParams(new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            p.setOnClickListener(v -> {
                currentIdx[0] = idx;
                updatePills.run();
                if (listener != null) listener.onSelected(idx);
            });
            pills.add(p);
            group.addView(p);
        }
        updatePills.run();
        return group;
    }

    public static RadioGroup createRadioGroup(Activity activity, String[] labels, int defaultIdx,
                                              boolean horizontalPills, float density, Theme theme,
                                              IndexSelectedListener listener) {
        RadioGroup rg = new RadioGroup(activity);
        if (horizontalPills) {
            rg.setOrientation(RadioGroup.HORIZONTAL);
            LinearLayout.LayoutParams rgLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rgLp.topMargin = dp(4f, density);
            rgLp.bottomMargin = dp(4f, density);
            rg.setLayoutParams(rgLp);

            int padV = dp(6.5f, density);
            int padH = dp(4f, density);
            int selectedId = -1;
            for (int i = 0; i < labels.length; i++) {
                RadioButton rb = new RadioButton(activity);
                int id = View.generateViewId();
                rb.setId(id);
                rb.setTag(i);
                rb.setText(labels[i]);
                rb.setTextSize(labels.length > 3 ? 10.5f : 11.5f);
                rb.setTypeface(null, Typeface.BOLD);
                rb.setGravity(Gravity.CENTER);
                rb.setButtonDrawable(new ColorDrawable(Color.TRANSPARENT));
                rb.setPadding(padH, padV, padH, padV);

                boolean isChecked = (i == defaultIdx);
                rb.setTextColor(isChecked ? theme.onPrimaryContainer : theme.textSecondary);
                rb.setBackground(actionPillDrawable(
                        isChecked ? theme.primaryContainer : theme.surfaceContainer, dpF(10f, density)));

                RadioGroup.LayoutParams rLp = new RadioGroup.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f);
                if (i > 0) rLp.leftMargin = dp(4f, density);
                rb.setLayoutParams(rLp);

                rg.addView(rb);
                if (isChecked) {
                    selectedId = id;
                }
            }

            if (selectedId != -1) {
                rg.check(selectedId);
            }

            rg.setOnCheckedChangeListener((group, checkedId) -> {
                for (int c = 0; c < group.getChildCount(); c++) {
                    View child = group.getChildAt(c);
                    if (child instanceof RadioButton) {
                        boolean checked = (child.getId() == checkedId);
                        child.setBackground(actionPillDrawable(
                                checked ? theme.primaryContainer : theme.surfaceContainer, dpF(10f, density)));
                        ((RadioButton) child).setTextColor(checked ? theme.onPrimaryContainer : theme.textSecondary);
                    }
                }
                View v = group.findViewById(checkedId);
                if (v != null && v.getTag() instanceof Integer && listener != null) {
                    listener.onSelected((Integer) v.getTag());
                }
            });
        } else {
            rg.setOrientation(RadioGroup.VERTICAL);
            int selectedId = -1;
            int padV = dp(6f, density);
            for (int i = 0; i < labels.length; i++) {
                RadioButton rb = new RadioButton(activity);
                int id = View.generateViewId();
                rb.setId(id);
                rb.setTag(i);
                rb.setText(labels[i]);
                rb.setTextSize(13f);
                rb.setTextColor(theme.textPrimary);
                rb.setPadding(rb.getPaddingLeft(), padV, rb.getPaddingRight(), padV);
                rg.addView(rb);
                if (i == defaultIdx) {
                    selectedId = id;
                }
            }
            if (selectedId != -1) {
                rg.check(selectedId);
            }
            rg.setOnCheckedChangeListener((group, checkedId) -> {
                if (listener == null) return;
                View v = group.findViewById(checkedId);
                if (v != null && v.getTag() instanceof Integer) {
                    listener.onSelected((Integer) v.getTag());
                } else {
                    for (int i = 0; i < group.getChildCount(); i++) {
                        if (group.getChildAt(i).getId() == checkedId) {
                            listener.onSelected(i);
                            break;
                        }
                    }
                }
            });
        }
        return rg;
    }

    public static TextView createTabPill(Activity activity, String text, float density) {
        TextView tab = new TextView(activity);
        tab.setText(text);
        tab.setTextSize(13f);
        tab.setTypeface(null, Typeface.BOLD);
        tab.setGravity(Gravity.CENTER);
        tab.setIncludeFontPadding(false);
        tab.setSingleLine(true);
        tab.setMaxLines(1);
        tab.setEllipsize(TextUtils.TruncateAt.END);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            tab.setAutoSizeTextTypeUniformWithConfiguration(9, 13, 1, TypedValue.COMPLEX_UNIT_SP);
        }
        int padH = dp(8f, density);
        int padV = dp(7f, density);
        tab.setPadding(padH, padV, padH, padV);
        tab.setClickable(true);
        tab.setFocusable(true);
        return tab;
    }

    public static EditText createRoundedEditText(Activity activity, String hint, String initialText,
                                                 float textSizeSp, int bgColor, int strokeColor,
                                                 int hintTextColor, float cornerDp, int padHDp,
                                                 int padVDp, float density, Theme theme) {
        EditText et = new EditText(activity);
        if (hint != null) {
            et.setHint(hint);
        }
        et.setTextSize(textSizeSp);
        et.setTextColor(theme.textPrimary);
        et.setHintTextColor(hintTextColor);
        if (strokeColor != Color.TRANSPARENT) {
            et.setBackground(MorpheUiPrimitives.outlinedDrawable(
                    bgColor, strokeColor, strokePx(1f, density), dpF(cornerDp, density)));
        } else {
            et.setBackground(roundedDrawable(bgColor, dpF(cornerDp, density)));
        }
        et.setPadding(dp(padHDp, density), dp(padVDp, density), dp(padHDp, density), dp(padVDp, density));
        if (initialText != null && !initialText.isEmpty()) {
            et.setText(initialText);
        }
        return et;
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Dialog Factories & Window Positioning Helpers
    // ─────────────────────────────────────────────────────────────────────────

    public static int resolveStatusBarHeight(Activity activity, float density) {
        int statusBarHeight = 0;
        if (activity != null) {
            try {
                int sbResId = activity.getResources().getIdentifier("status_bar_height", "dimen", "android");
                if (sbResId > 0) {
                    statusBarHeight = activity.getResources().getDimensionPixelSize(sbResId);
                }
            } catch (Throwable ignored) {}
        }
        if (statusBarHeight <= 0) {
            statusBarHeight = dp(28f, density);
        }
        return statusBarHeight;
    }

    public static Dialog createDialog(Activity activity, boolean fullScreenOnPhone, boolean isLarge) {
        Dialog dialog = (isLarge || !fullScreenOnPhone)
                ? new Dialog(activity)
                : new Dialog(activity, android.R.style.Theme_DeviceDefault_NoActionBar);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        return dialog;
    }

    public static void configureDialogWindow(Dialog dialog, int widthPx, int heightPx, int gravity) {
        if (dialog == null) return;
        Window w = dialog.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setLayout(widthPx, heightPx);
            if (gravity != 0) {
                w.setGravity(gravity);
            }
        }
    }

    public static void configureRoundedDialogWindow(Dialog dialog, Activity activity,
                                                  float widthFraction, float maxWidthDp,
                                                  int heightPx, int gravity, float density) {
        if (dialog == null || activity == null) return;
        int screenWidth = activity.getResources().getDisplayMetrics().widthPixels;
        int widthPx = clampDialogWidth(screenWidth, widthFraction, maxWidthDp, density);
        configureDialogWindow(dialog, widthPx, heightPx, gravity);
    }

    public static void applyAdaptiveDialogBounds(Dialog dialog, Activity activity, boolean isLarge) {
        if (dialog == null || activity == null) return;
        DisplayMetrics dm = activity.getResources().getDisplayMetrics();
        boolean isLandscape = activity.getResources().getConfiguration().orientation
                == Configuration.ORIENTATION_LANDSCAPE;
        int[] size = computeAdaptiveDialogSize(dm.widthPixels, dm.heightPixels, dm.density, isLarge, isLandscape);
        configureDialogWindow(dialog, size[0], size[1], Gravity.CENTER);
    }

    public static LinearLayout createMessageBodyView(Activity activity, CharSequence message,
                                                     float textSizeSp, int padHDp, int padBottomDp,
                                                     float lineSpacingExtraPx, float lineSpacingMult,
                                                     int textColor, float density) {
        LinearLayout layout = new LinearLayout(activity);
        layout.setOrientation(LinearLayout.VERTICAL);
        int pH = dp(padHDp, density);
        layout.setPadding(pH, dp(4f, density), pH, dp(padBottomDp, density));

        TextView tv = new TextView(activity);
        tv.setText(message);
        tv.setTextSize(textSizeSp);
        tv.setTextColor(textColor);
        tv.setLineSpacing(lineSpacingExtraPx, lineSpacingMult);
        layout.addView(tv);
        return layout;
    }

    public static Dialog createM3Dialog(Activity activity, String title, View customView) {
        float density = activity.getResources().getDisplayMetrics().density;
        Theme theme = Theme.get(activity);
        Dialog d = createDialog(activity, false, true);

        LinearLayout root = createM3DialogShell(activity, density, theme);

        LinearLayout header = new LinearLayout(activity);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        int pad = dp(20f, density);
        header.setPadding(pad, pad, pad, dp(8f, density));

        TextView tvT = new TextView(activity);
        tvT.setText(title);
        tvT.setTextSize(17.5f);
        tvT.setTextColor(theme.textPrimary);
        tvT.setTypeface(null, Typeface.BOLD);
        header.addView(tvT, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        View btnClose = MorpheUiPrimitives.createHeaderIconButton(
                activity,
                new MaterialVectorDrawable(MaterialVectorDrawable.TYPE_CLOSE, theme.textSecondary),
                density, theme, "Close", d::dismiss);
        ((LinearLayout.LayoutParams) btnClose.getLayoutParams()).setMargins(0, 0, dp(-8f, density), 0);
        header.addView(btnClose);
        root.addView(header);

        if (customView != null) {
            root.addView(customView);
        }

        d.setContentView(root);
        configureRoundedDialogWindow(d, activity, 0.90f, 460f, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER, density);
        return d;
    }

    public static Dialog createM3ActionDialog(Activity activity, String title, View customView,
                                              String actionText, Runnable onAction, boolean isDestructive) {
        float density = activity.getResources().getDisplayMetrics().density;
        Theme theme = Theme.get(activity);
        Dialog d = createM3Dialog(activity, title, customView);

        LinearLayout actions = new LinearLayout(activity);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        int p = dp(20f, density);
        actions.setPadding(p, dp(8f, density), p, dp(18f, density));

        TextView btnCancel = createActionPillButton(
                activity, "Cancel", 13.5f, theme.primary, theme.surfaceContainer,
                18f, 16f, 9.5f, 0, density);
        btnCancel.setOnClickListener(v -> d.dismiss());
        LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cLp.setMargins(0, 0, dp(10f, density), 0);
        actions.addView(btnCancel, cLp);

        int actionBg = isDestructive ? destructiveButtonBg(theme) : theme.primary;
        TextView btnOk = createActionPillButton(
                activity, actionText, 13.5f, theme.onPrimary, actionBg,
                18f, 20f, 9.5f, 0, density);
        btnOk.setOnClickListener(v -> {
            d.dismiss();
            if (onAction != null) onAction.run();
        });
        actions.addView(btnOk, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        ((LinearLayout) ((ViewGroup) d.findViewById(android.R.id.content)).getChildAt(0)).addView(actions);
        return d;
    }

    public static Dialog createM3MessageDialog(Activity activity, String title, CharSequence message,
                                               String actionText, Runnable onAction, boolean isDestructive) {
        float density = activity.getResources().getDisplayMetrics().density;
        Theme theme = Theme.get(activity);
        LinearLayout layout = createMessageBodyView(
                activity, message, 13.5f, 22, 12, 0f, 1.25f, theme.textPrimary, density);
        return createM3ActionDialog(activity, title, layout, actionText, onAction, isDestructive);
    }

    public static Dialog showLoadingDialog(Activity activity, String title, String message) {
        float density = activity.getResources().getDisplayMetrics().density;
        Theme theme = Theme.get(activity);
        Dialog d = createDialog(activity, false, true);
        d.setCancelable(false);

        LinearLayout root = new LinearLayout(activity);
        root.setOrientation(LinearLayout.HORIZONTAL);
        root.setGravity(Gravity.CENTER_VERTICAL);
        int p = dp(20f, density);
        root.setPadding(p, p, p, p);
        float radius = dpF(28f, density);
        root.setBackground(roundedDrawable(theme.surface, radius));
        clipToRoundedRect(root, radius);

        ProgressBar pb = new ProgressBar(activity);
        LinearLayout.LayoutParams pbLp = new LinearLayout.LayoutParams(dp(40f, density), dp(40f, density));
        pbLp.setMargins(0, 0, dp(16f, density), 0);
        pb.setLayoutParams(pbLp);
        root.addView(pb);

        LinearLayout textCol = new LinearLayout(activity);
        textCol.setOrientation(LinearLayout.VERTICAL);
        textCol.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView tvT = new TextView(activity);
        tvT.setText(title);
        tvT.setTextSize(16f);
        tvT.setTextColor(theme.textPrimary);
        tvT.setTypeface(null, Typeface.BOLD);
        textCol.addView(tvT);

        TextView tvM = new TextView(activity);
        tvM.setText(message);
        tvM.setTextSize(12f);
        tvM.setTextColor(theme.textSecondary);
        tvM.setPadding(0, dp(2f, density), 0, 0);
        textCol.addView(tvM);

        root.addView(textCol);

        d.setContentView(root);
        configureRoundedDialogWindow(d, activity, 0.88f, 420f, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER, density);
        d.show();
        return d;
    }
}
