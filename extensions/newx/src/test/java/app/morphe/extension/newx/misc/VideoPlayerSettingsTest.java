/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */

package app.morphe.extension.newx.misc;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.lang.reflect.Field;
import java.util.Map;

import app.morphe.extension.crimera.settings.SettingsRegistry;
import app.morphe.extension.shared.settings.BooleanSetting;
import app.morphe.extension.shared.settings.StringSetting;

public final class VideoPlayerSettingsTest {
    private enum StubPlaybackSpeed {
        X_5,
        X1,
        X1_25,
        X1_5,
        X2,
        X2_5,
        X3
    }

    @Before
    public void clearSettingsBefore() throws ReflectiveOperationException {
        clearOwnedSettings();
    }

    @After
    public void clearSettingsAfter() throws ReflectiveOperationException {
        clearOwnedSettings();
    }

    private static void clearOwnedSettings() throws ReflectiveOperationException {
        Map<String, Object> map = settings();
        map.remove(VideoPlayerSettings.DEFAULT_QUALITY_SETTING);
        map.remove(VideoPlayerSettings.DEFAULT_SPEED_SETTING);
        map.remove(VideoPlayerSettings.HOLD_SPEED_SETTING);
        map.remove(VideoPlayerSettings.RESUME_POSITION_SETTING);
        map.remove(VideoPlayerSettings.PREFER_HEVC_SETTING);
        map.remove(VideoPlayerSettings.DISABLE_FPS_SWITCH_SETTING);
        map.remove(VideoPlayerSettings.DISABLE_ABR_CAP_SETTING);
        map.remove(VideoPlayerSettings.SUPPRESS_AUTOPLAY_SCROLL_SETTING);
        map.remove(VideoPlayerSettings.HIDE_SHORT_COUNTDOWN_SETTING);
    }

    @Test
    public void resolvesDefaultQualityHeightOrPreservesSavedHeightOnAuto() {
        assertEquals(0, VideoPlayerSettings.resolveDefaultQualityHeight(0, "auto"));
        assertEquals(720, VideoPlayerSettings.resolveDefaultQualityHeight(720, "auto"));
        assertEquals(720, VideoPlayerSettings.resolveDefaultQualityHeight(720, null));
        assertEquals(720, VideoPlayerSettings.resolveDefaultQualityHeight(720, "unknown"));

        assertEquals(480, VideoPlayerSettings.resolveDefaultQualityHeight(0, "480"));
        assertEquals(720, VideoPlayerSettings.resolveDefaultQualityHeight(0, "720"));
        assertEquals(1080, VideoPlayerSettings.resolveDefaultQualityHeight(480, "1080"));
        assertEquals(2160, VideoPlayerSettings.resolveDefaultQualityHeight(720, "2160"));
    }

    @Test
    public void mapsAllConfiguredPlaybackSpeedsToEnumConstants() {
        assertNull(VideoPlayerSettings.speedEnumNameForSetting(null));
        assertNull(VideoPlayerSettings.speedEnumNameForSetting("default"));
        assertNull(VideoPlayerSettings.speedEnumNameForSetting("4.0"));

        assertSame(StubPlaybackSpeed.X1, VideoPlayerSettings.resolveDefaultSpeed(StubPlaybackSpeed.X1, "default"));
        assertSame(StubPlaybackSpeed.X_5, VideoPlayerSettings.resolveDefaultSpeed(StubPlaybackSpeed.X1, "0.5"));
        assertSame(StubPlaybackSpeed.X1, VideoPlayerSettings.resolveDefaultSpeed(StubPlaybackSpeed.X2, "1.0"));
        assertSame(StubPlaybackSpeed.X1_25, VideoPlayerSettings.resolveDefaultSpeed(StubPlaybackSpeed.X1, "1.25"));
        assertSame(StubPlaybackSpeed.X1_5, VideoPlayerSettings.resolveDefaultSpeed(StubPlaybackSpeed.X1, "1.5"));
        assertSame(StubPlaybackSpeed.X2, VideoPlayerSettings.resolveDefaultSpeed(StubPlaybackSpeed.X1, "2.0"));
        assertSame(StubPlaybackSpeed.X2_5, VideoPlayerSettings.resolveDefaultSpeed(StubPlaybackSpeed.X1, "2.5"));
        assertSame(StubPlaybackSpeed.X3, VideoPlayerSettings.resolveDefaultSpeed(StubPlaybackSpeed.X1, "3.0"));

        assertNull(VideoPlayerSettings.resolveDefaultSpeed(null, "1.5"));
        Object nonEnum = "not-an-enum";
        assertSame(nonEnum, VideoPlayerSettings.resolveDefaultSpeed(nonEnum, "1.5"));
    }

    @Test
    public void forcesSpeedResetVariantToControlOnlyWhenCustomDefaultSpeedIsSet()
            throws ReflectiveOperationException {
        assertEquals(
                "reset_on_app_launch",
                VideoPlayerSettings.resolveStringFlag(
                        VideoPlayerSettings.FLAG_SPEED_RESET_VARIANT,
                        "reset_on_app_launch"
                )
        );

        StringSetting speedSetting =
                new StringSetting(VideoPlayerSettings.DEFAULT_SPEED_SETTING, "default");
        settings().put(VideoPlayerSettings.DEFAULT_SPEED_SETTING, speedSetting);
        speedSetting.save("1.5");

        assertEquals(
                "control",
                VideoPlayerSettings.resolveStringFlag(
                        VideoPlayerSettings.FLAG_SPEED_RESET_VARIANT,
                        "reset_on_app_launch"
                )
        );
        assertEquals(
                "untouched",
                VideoPlayerSettings.resolveStringFlag("some_other_string_flag", "untouched")
        );
    }

    @Test
    public void defaultTrueVideoFlagsForceTrueUntilDisabled() throws ReflectiveOperationException {
        // Default-true toggles: video_hold_speed and video_resume_position.
        assertTrue(VideoPlayerSettings.resolveBooleanFlag(VideoPlayerSettings.FLAG_GALLERY_SPEED_HOLD, false));
        assertTrue(VideoPlayerSettings.resolveBooleanFlag(VideoPlayerSettings.FLAG_RESUME_POSITION, false));
        assertTrue(VideoPlayerSettings.resolveBooleanFlag(VideoPlayerSettings.FLAG_RESUME_FAST_START, false));

        BooleanSetting holdSetting = new BooleanSetting(VideoPlayerSettings.HOLD_SPEED_SETTING, true, false);
        BooleanSetting resumeSetting = new BooleanSetting(VideoPlayerSettings.RESUME_POSITION_SETTING, true, false);
        settings().put(VideoPlayerSettings.HOLD_SPEED_SETTING, holdSetting);
        settings().put(VideoPlayerSettings.RESUME_POSITION_SETTING, resumeSetting);
        holdSetting.save(false);
        resumeSetting.save(false);

        assertFalse(VideoPlayerSettings.resolveBooleanFlag(VideoPlayerSettings.FLAG_GALLERY_SPEED_HOLD, false));
        assertFalse(VideoPlayerSettings.resolveBooleanFlag(VideoPlayerSettings.FLAG_RESUME_POSITION, false));
        assertFalse(VideoPlayerSettings.resolveBooleanFlag(VideoPlayerSettings.FLAG_RESUME_FAST_START, false));
    }

    @Test
    public void optInVideoFlagsApplyOnlyWhenEnabled() throws ReflectiveOperationException {
        // Defaults are false -> stock values preserved.
        assertFalse(VideoPlayerSettings.resolveBooleanFlag(VideoPlayerSettings.FLAG_HEVC_PREFERRED, false));
        assertFalse(VideoPlayerSettings.resolveBooleanFlag(VideoPlayerSettings.FLAG_DISABLE_FRAME_RATE_CHANGE, false));
        assertTrue(VideoPlayerSettings.resolveBooleanFlag(VideoPlayerSettings.FLAG_ABR_CONSERVATIVE_FRACTION, true));
        assertTrue(VideoPlayerSettings.resolveBooleanFlag(VideoPlayerSettings.FLAG_SOFT_RENDITION_CAP, true));
        assertFalse(VideoPlayerSettings.resolveBooleanFlag(VideoPlayerSettings.FLAG_HOME_AUTOPLAY_FLING_SUPPRESSION, false));
        assertFalse(VideoPlayerSettings.resolveBooleanFlag(VideoPlayerSettings.FLAG_PROFILE_AUTOPLAY_SCROLL_SUPPRESSION, false));
        assertFalse(VideoPlayerSettings.resolveBooleanFlag(VideoPlayerSettings.FLAG_SEARCH_AUTOPLAY_SCROLL_SUPPRESSION, false));
        assertFalse(VideoPlayerSettings.resolveBooleanFlag(VideoPlayerSettings.FLAG_HIDE_SHORT_COUNTDOWN, false));

        enableBoolean(VideoPlayerSettings.PREFER_HEVC_SETTING);
        enableBoolean(VideoPlayerSettings.DISABLE_FPS_SWITCH_SETTING);
        enableBoolean(VideoPlayerSettings.DISABLE_ABR_CAP_SETTING);
        enableBoolean(VideoPlayerSettings.SUPPRESS_AUTOPLAY_SCROLL_SETTING);
        enableBoolean(VideoPlayerSettings.HIDE_SHORT_COUNTDOWN_SETTING);

        assertTrue(VideoPlayerSettings.resolveBooleanFlag(VideoPlayerSettings.FLAG_HEVC_PREFERRED, false));
        assertTrue(VideoPlayerSettings.resolveBooleanFlag(VideoPlayerSettings.FLAG_DISABLE_FRAME_RATE_CHANGE, false));
        assertFalse(VideoPlayerSettings.resolveBooleanFlag(VideoPlayerSettings.FLAG_ABR_CONSERVATIVE_FRACTION, true));
        assertFalse(VideoPlayerSettings.resolveBooleanFlag(VideoPlayerSettings.FLAG_SOFT_RENDITION_CAP, true));
        assertTrue(VideoPlayerSettings.resolveBooleanFlag(VideoPlayerSettings.FLAG_HOME_AUTOPLAY_FLING_SUPPRESSION, false));
        assertTrue(VideoPlayerSettings.resolveBooleanFlag(VideoPlayerSettings.FLAG_PROFILE_AUTOPLAY_SCROLL_SUPPRESSION, false));
        assertTrue(VideoPlayerSettings.resolveBooleanFlag(VideoPlayerSettings.FLAG_SEARCH_AUTOPLAY_SCROLL_SUPPRESSION, false));
        assertTrue(VideoPlayerSettings.resolveBooleanFlag(VideoPlayerSettings.FLAG_HIDE_SHORT_COUNTDOWN, false));

        // Unrelated & null keys remain untouched.
        assertTrue(VideoPlayerSettings.resolveBooleanFlag("unrelated_flag", true));
        assertFalse(VideoPlayerSettings.resolveBooleanFlag("unrelated_flag", false));
        assertTrue(VideoPlayerSettings.resolveBooleanFlag(null, true));
    }

    private static void enableBoolean(String key) throws ReflectiveOperationException {
        BooleanSetting setting = new BooleanSetting(key, false, false);
        settings().put(key, setting);
        setting.save(true);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> settings() throws ReflectiveOperationException {
        Field field = SettingsRegistry.class.getDeclaredField("SETTINGS");
        field.setAccessible(true);
        return (Map<String, Object>) field.get(null);
    }
}
