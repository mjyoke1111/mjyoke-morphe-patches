package app.crimera.patches.newx.misc.privacy

import app.crimera.patches.newx.misc.featureflags.featureFlagPatch
import app.crimera.patches.newx.misc.featureflags.setNewXFeatureFlagsWhenEnabled
import app.crimera.patches.newx.settings.Categories
import app.crimera.patches.newx.settings.newXSettings
import app.crimera.patches.newx.utils.Constants.COMPATIBILITY_NEW_X
import app.crimera.patches.newx.utils.unsupportedOnMount
import app.crimera.patches.settings.settingStrings
import app.crimera.patches.settings.toggle
import app.morphe.patcher.patch.patch

private const val BLOCK_TELEMETRY_SETTING = "newx.advanced.block_telemetry"
private const val HIDE_PERMISSION_NAGS_SETTING = "newx.advanced.hide_permission_nags"
private const val EXPOSE_DM_READ_RECEIPTS_SETTING = "newx.advanced.expose_dm_read_receipts"

private val TELEMETRY_FLAGS =
    listOf(
        "legacy_deciders_scribe_linger",
        "android_scribe_linger_fair_view_time_enabled",
        "android_scribe_immersive_source_tweet_linger_enabled",
        "xlite_immersive_session_logging_enabled",
        "xlite_immersive_session_logging_v2_enabled",
        "xlite_immersive_send_ranking_signals_enabled",
        "x_android_infra_process_exit_telemetry_enabled",
        "x_lite_infra_session_energy_telemetry_enabled",
        "x_lite_infra_image_cache_telemetry_enabled",
        "x_lite_infra_timeline_pagination_telemetry_enabled",
        "android_scribe_device_status_audio_info_enabled",
        "android_scribe_device_status_low_power_mode_enabled",
    )

private val PERMISSION_NAG_FLAGS =
    listOf(
        "x_lite_notifications_permission_banner_enabled",
        "x_lite_notifications_permission_prompt_enabled",
        "x_lite_notifications_permission_immersive_page_enabled",
        "x_lite_notifications_post_send_permission_prompt_enabled",
        "x_lite_notifications_dm_thread_permission_bar_enabled",
        "android_share_out_return_push_enabled",
        "android_composer_return_push_enabled",
    )

private val NATIVE_PRIVACY_TOGGLE_FLAGS =
    listOf(
        "xchat_read_receipts_setting_enabled",
        "settings_hide_precise_location_enabled",
    )

@Suppress("unused")
val newXBlockTelemetryPatch =
    patch(
        name = "NewX: Privacy & telemetry controls",
        description = "Adds toggles to disable client telemetry/linger logging, suppress notification permission nags, and expose native DM read-receipt and precise-location privacy settings.",
    ) {
        unsupportedOnMount()
        compatibleWith(COMPATIBILITY_NEW_X)
        category("NewX patches")
        dependsOn(featureFlagPatch)

        newXSettings {
            category(Categories.ADVANCED) {
                toggle(
                    id = BLOCK_TELEMETRY_SETTING,
                    strings = settingStrings("piko_newx_block_telemetry"),
                    order = 260,
                    defaultValue = false,
                    rebootApp = true,
                )
                toggle(
                    id = HIDE_PERMISSION_NAGS_SETTING,
                    strings = settingStrings("piko_newx_hide_permission_nags"),
                    order = 270,
                    defaultValue = false,
                    rebootApp = true,
                )
                toggle(
                    id = EXPOSE_DM_READ_RECEIPTS_SETTING,
                    strings = settingStrings("piko_newx_expose_dm_read_receipts"),
                    order = 280,
                    defaultValue = false,
                    rebootApp = true,
                )
            }
        }

        execute {
            setNewXFeatureFlagsWhenEnabled(
                flagNames = TELEMETRY_FLAGS,
                settingId = BLOCK_TELEMETRY_SETTING,
                valueWhenEnabled = false,
            )
            setNewXFeatureFlagsWhenEnabled(
                flagNames = PERMISSION_NAG_FLAGS,
                settingId = HIDE_PERMISSION_NAGS_SETTING,
                valueWhenEnabled = false,
            )
            setNewXFeatureFlagsWhenEnabled(
                flagNames = NATIVE_PRIVACY_TOGGLE_FLAGS,
                settingId = EXPOSE_DM_READ_RECEIPTS_SETTING,
                valueWhenEnabled = true,
            )
        }
    }
