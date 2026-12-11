package dev.vortexnode.samsungmusicx.extension;

import android.app.Activity;
import android.content.Intent;

public final class ExportHubBridge {
    public static final String PREF_KEY_EXPORT_HUB = "samsungmusicx_export_hub";

    private ExportHubBridge() {
    }

    public static boolean onPreferenceClick(Activity activity, String key) {
        if (!PREF_KEY_EXPORT_HUB.equals(key)) {
            return false;
        }
        if (activity == null || activity.isFinishing()) {
            return false;
        }
        Intent intent = new Intent(activity, ExportHubActivity.class);
        activity.startActivity(intent);
        return true;
    }
}
