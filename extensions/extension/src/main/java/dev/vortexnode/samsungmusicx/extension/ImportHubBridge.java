package dev.vortexnode.samsungmusicx.extension;

import android.app.Activity;
import android.content.Intent;

public final class ImportHubBridge {
    public static final String PREF_KEY_IMPORT_HUB = "samsungmusicx_import_hub";

    private ImportHubBridge() {
    }

    public static boolean onPreferenceClick(Activity activity, String key) {
        if (!PREF_KEY_IMPORT_HUB.equals(key)) {
            return false;
        }
        if (activity == null || activity.isFinishing()) {
            return false;
        }
        Intent intent = new Intent(activity, ImportHubActivity.class);
        activity.startActivity(intent);
        return true;
    }
}
