package app.morphe.extension.shared.patches;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;

import app.morphe.extension.shared.settings.MorpheUiPrimitives.Theme;
import org.junit.Test;

/**
 * Pure-JVM unit tests for {@link ToolkitUiBuilder} spacing, pagination/grid math,
 * bitwise ARGB helpers, and Material 3 semantic color/state tokens.
 */
public class ToolkitUiBuilderTest {

    private static Theme createSampleTheme(boolean isDark) {
        if (isDark) {
            return new Theme(
                    true,
                    0xFF07090A, 0xFF0C0F10, 0xFF161B1D, 0xFF1A2123,
                    0xFF111517, 0xFF174E47, 0xFF273033, 0xFF5AE3CF,
                    0xFF5AE3CF, 0xFF19524B, 0xFF00241F, 0xFFB8FFF3,
                    0xFFF2F5F4, 0xFFA7B3B0, 0xFF83908D, 0xFF2B3538,
                    0xFF14191B, 0xFFA7B3B0, 0xFF1C2325, 0xFFB8FFF3, 0xFF19524B);
        }
        return new Theme(
                false,
                0xFFF2F5F4, 0xFFF8FAFA, 0xFFFFFFFF, 0xFFEDF4F2,
                0xFFEEF3F2, 0xFFC7EFE7, 0xFFCFE0DC, 0xFF006A60,
                0xFF006A60, 0xFFB8EBE1, 0xFFFFFFFF, 0xFF00332D,
                0xFF141918, 0xFF43514E, 0xFF5D6B68, 0xFFD2DFDC,
                0xFFEAF0EE, 0xFF43514E, 0xFFE6ECEA, 0xFF00332D, 0xFFB8EBE1);
    }

    @Test
    public void dpAndStrokeConversionsMatchTruncationRules() {
        assertEquals(0, ToolkitUiBuilder.dp(16f, 0f));
        assertEquals(0, ToolkitUiBuilder.dp(16f, -2f));
        assertEquals(0, ToolkitUiBuilder.dp(16f, Float.NaN));
        assertEquals(0, ToolkitUiBuilder.dp(Float.NaN, 2f));
        assertEquals(0f, ToolkitUiBuilder.dpF(16f, -1f), 0.0001f);

        assertEquals(16, ToolkitUiBuilder.dp(16f, 1.0f));
        assertEquals(42, ToolkitUiBuilder.dp(16f, 2.625f));
        assertEquals(10, ToolkitUiBuilder.dp(3.5f, 3.0f));
        assertEquals(-24, ToolkitUiBuilder.dp(-8f, 3.0f));
        assertEquals(39.375f, ToolkitUiBuilder.dpF(15f, 2.625f), 0.0001f);

        assertEquals(1, ToolkitUiBuilder.strokePx(1f, 0.5f));
        assertEquals(1, ToolkitUiBuilder.strokePx(1f, 0f));
        assertEquals(2, ToolkitUiBuilder.strokePx(1f, 2.5f));
        assertEquals(6, ToolkitUiBuilder.strokePx(2f, 3.0f));
    }

    @Test
    public void dialogWidthAndAdaptiveBoundsClampProperly() {
        // Narrow phone: fraction smaller than maxDp * density
        assertEquals((int) (1080 * 0.90f), ToolkitUiBuilder.clampDialogWidth(1080, 0.90f, 460f, 3.0f));
        // Tablet: fraction larger than maxDp * density, clamps to maxDp * density
        assertEquals(920, ToolkitUiBuilder.clampDialogWidth(2560, 0.90f, 460f, 2.0f));
        assertEquals(0, ToolkitUiBuilder.clampDialogWidth(0, 0.90f, 460f, 2.0f));
        assertEquals(0, ToolkitUiBuilder.clampDialogWidth(1080, 0f, 460f, 2.0f));

        // Phone portrait
        assertArrayEquals(
                new int[]{(int) (1080 * 0.94f), (int) (2400 * 0.88f)},
                ToolkitUiBuilder.computeAdaptiveDialogSize(1080, 2400, 3.0f, false, false));

        // Phone-mode wide screen clamps to 520dp
        assertArrayEquals(
                new int[]{1040, (int) (1080 * 0.88f)},
                ToolkitUiBuilder.computeAdaptiveDialogSize(2400, 1080, 2.0f, false, true));

        // Tablet portrait clamps to 720dp width
        assertArrayEquals(
                new int[]{1440, (int) (2560 * 0.86f)},
                ToolkitUiBuilder.computeAdaptiveDialogSize(1800, 2560, 2.0f, true, false));

        // Tablet landscape clamps to 1050dp x 760dp
        assertArrayEquals(
                new int[]{2100, 1472},
                ToolkitUiBuilder.computeAdaptiveDialogSize(2560, 1600, 2.0f, true, true));
        assertArrayEquals(
                new int[]{2100, 1520},
                ToolkitUiBuilder.computeAdaptiveDialogSize(2560, 1800, 2.0f, true, true));

        assertArrayEquals(
                new int[]{0, 0},
                ToolkitUiBuilder.computeAdaptiveDialogSize(0, 1000, 2.0f, true, true));
    }

    @Test
    public void paginationAndGridSpacerCalculationsHandleBoundaries() {
        assertEquals(1, ToolkitUiBuilder.computeTotalPages(0, 48));
        assertEquals(1, ToolkitUiBuilder.computeTotalPages(-5, 48));
        assertEquals(1, ToolkitUiBuilder.computeTotalPages(100, 0));
        assertEquals(1, ToolkitUiBuilder.computeTotalPages(48, 48));
        assertEquals(2, ToolkitUiBuilder.computeTotalPages(49, 48));
        assertEquals(4, ToolkitUiBuilder.computeTotalPages(91, 30));

        assertEquals(0, ToolkitUiBuilder.clampPageIndex(-3, 5));
        assertEquals(0, ToolkitUiBuilder.clampPageIndex(2, 1));
        assertEquals(2, ToolkitUiBuilder.clampPageIndex(2, 5));
        assertEquals(4, ToolkitUiBuilder.clampPageIndex(10, 5));

        assertEquals(0, ToolkitUiBuilder.computeGridSpacerCount(0, 4));
        assertEquals(0, ToolkitUiBuilder.computeGridSpacerCount(5, 1));
        assertEquals(0, ToolkitUiBuilder.computeGridSpacerCount(8, 4));
        assertEquals(1, ToolkitUiBuilder.computeGridSpacerCount(7, 4));
        assertEquals(3, ToolkitUiBuilder.computeGridSpacerCount(5, 4));
        assertEquals(2, ToolkitUiBuilder.computeGridSpacerCount(1, 3));
    }

    @Test
    public void bitwiseColorHelpersPreserveChannelsAndClampAlpha() {
        int teal = 0xFF5AE3CF;
        assertEquals(0xFF, ToolkitUiBuilder.alphaOf(teal));
        assertEquals(0x5A, ToolkitUiBuilder.redOf(teal));
        assertEquals(0xE3, ToolkitUiBuilder.greenOf(teal));
        assertEquals(0xCF, ToolkitUiBuilder.blueOf(teal));

        assertEquals(0x385AE3CF, ToolkitUiBuilder.withAlpha(teal, 0x38));
        assertEquals(0x005AE3CF, ToolkitUiBuilder.withAlpha(teal, -20));
        assertEquals(0xFF5AE3CF, ToolkitUiBuilder.withAlpha(0x125AE3CF, 999));
    }

    @Test
    public void semanticThemeTokensAndCardStatesMatchDarkAndLightPalettes() {
        Theme light = createSampleTheme(false);
        Theme dark = createSampleTheme(true);

        assertEquals(0xFFBA1A1A, ToolkitUiBuilder.destructiveTextColor(light));
        assertEquals(0xFFFFB4AB, ToolkitUiBuilder.destructiveTextColor(dark));
        assertEquals(0xFFFFDAD6, ToolkitUiBuilder.destructiveContainerBg(light));
        assertEquals(0xFF3E1E1E, ToolkitUiBuilder.destructiveContainerBg(dark));
        assertEquals(0xFFB3261E, ToolkitUiBuilder.destructiveButtonBg(light));
        assertEquals(0xFFBA1A1A, ToolkitUiBuilder.destructiveButtonBg(dark));

        assertEquals(0xFFE6F4F1, ToolkitUiBuilder.triggerBadgeBg(light));
        assertEquals(0xFF173832, ToolkitUiBuilder.triggerBadgeBg(dark));
        assertEquals(0xFF006A60, ToolkitUiBuilder.freeBadgeTextColor(light));
        assertEquals(0xFF70F7E3, ToolkitUiBuilder.freeBadgeTextColor(dark));
        assertEquals(0xFFCCE8E3, ToolkitUiBuilder.freeBadgeBg(light));
        assertEquals(0xFF1D3E38, ToolkitUiBuilder.freeBadgeBg(dark));

        assertEquals(0x44000000, ToolkitUiBuilder.disabledTextColor(light));
        assertEquals(0x44FFFFFF, ToolkitUiBuilder.disabledTextColor(dark));
        assertEquals(0x0A000000, ToolkitUiBuilder.disabledPillBg(light));
        assertEquals(0x12FFFFFF, ToolkitUiBuilder.disabledPillBg(dark));
        assertEquals(0x2E006A60, ToolkitUiBuilder.selectionScrimColor(light));
        assertEquals(0x385AE3CF, ToolkitUiBuilder.selectionScrimColor(dark));

        assertEquals(light.outline, ToolkitUiBuilder.switchTrackInactiveColor(light));
        assertEquals(0xFF353A38, ToolkitUiBuilder.switchTrackInactiveColor(dark));
        assertArrayEquals(new int[]{light.primary, light.textSecondary}, ToolkitUiBuilder.computeSwitchThumbColors(light));
        assertArrayEquals(new int[]{dark.primaryContainer, 0xFF353A38}, ToolkitUiBuilder.computeSwitchTrackColors(dark));

        assertEquals(light.cardActive, ToolkitUiBuilder.computeCardBackgroundColor(true, light));
        assertEquals(light.card, ToolkitUiBuilder.computeCardBackgroundColor(false, light));
        assertEquals(dark.cardBorderActive, ToolkitUiBuilder.computeCardStrokeColor(true, dark));
        assertEquals(dark.cardBorder, ToolkitUiBuilder.computeCardStrokeColor(false, dark));

        assertEquals(3, ToolkitUiBuilder.resolveCardStrokeWidthPx(true, 2.0f, 1.5f));
        assertEquals(4, ToolkitUiBuilder.resolveCardStrokeWidthPx(true, 2.0f, 2.0f));
        assertEquals(2, ToolkitUiBuilder.resolveCardStrokeWidthPx(false, 2.0f, 2.0f));
        assertEquals(1, ToolkitUiBuilder.resolveCardStrokeWidthPx(false, 0.75f, 1.5f));

        // Null-theme fallbacks never throw
        assertEquals(0xFFBA1A1A, ToolkitUiBuilder.destructiveTextColor(null));
        assertEquals(0xFFD2DFDC, ToolkitUiBuilder.switchTrackInactiveColor(null));
        assertEquals(0xFFC7EFE7, ToolkitUiBuilder.computeCardBackgroundColor(true, null));
        assertEquals(0xFFCFE0DC, ToolkitUiBuilder.computeCardStrokeColor(false, null));
    }
}
