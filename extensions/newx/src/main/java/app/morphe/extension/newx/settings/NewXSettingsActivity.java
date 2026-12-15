package app.morphe.extension.newx.settings;

import android.content.Intent;
import android.os.Bundle;

import androidx.annotation.Nullable;

import app.morphe.extension.crimera.settings.PikoSettingsActivity;
import app.morphe.extension.newx.featureswitches.FeatureSwitchImportExport;
import app.morphe.extension.newx.misc.RtlOverrideHelper;
import app.morphe.extension.newx.misc.UpdateFont;

/**
 * The activity the patch declares in the manifest. Layout, navigation and theming live in the shared
 * {@link PikoSettingsActivity}; NewX supplies its configuration through {@link NewXSettingsHost} and
 * only handles the results of the NewX features launched from its screens.
 */
public final class NewXSettingsActivity extends PikoSettingsActivity {
    private static final int RESTORE_BACKUP_REQUEST_CODE = 0x5052;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        RtlOverrideHelper.applyConfigurationLtr(this);
        NewXSettingsSearchEnhancer.install();
        super.onCreate(savedInstanceState);
        NewXSettingsSearchEnhancer.install();
        RtlOverrideHelper.applyToActivity(this);
    }

    @Override
    protected void onResume() {
        super.onResume();
        RtlOverrideHelper.applyToActivity(this);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, @Nullable Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == RESTORE_BACKUP_REQUEST_CODE
                && resultCode == RESULT_OK
                && data != null
                && data.getData() != null) {
            NewXSettingsHost.showPostRestoreNoticeIfNeeded(this);
        }
    }

    @Override
    protected void onUnhandledActivityResult(int requestCode, int resultCode, @Nullable Intent data) {
        if (FeatureSwitchImportExport.handleActivityResult(this, requestCode, resultCode, data)) {
            return;
        }
        UpdateFont.handleActivityResult(this, requestCode, resultCode, data);
    }
}
