package dev.vortexnode.samsungmusicx.extension;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.StatFs;

import java.io.File;

public final class YtmSettingsStore {

    public static final String QUALITY_HIGH = "high";
    public static final String QUALITY_MEDIUM = "medium";
    public static final String QUALITY_LOW = "low";

    private static final String PREFS_NAME = "samsungmusicx_ytm_settings";
    private static final String KEY_AUDIO_QUALITY = "audio_quality";
    private static final String KEY_CACHE_ART = "cache_artwork";
    private static final String KEY_CACHE_AUDIO = "cache_audio";
    private static final String KEY_REMEMBER_QUEUE = "remember_queue";
    private static final String KEY_DYNAMIC_QUEUE = "dynamic_queue";
    private static final String KEY_WIFI_ONLY = "wifi_only_download";
    private static final String KEY_SMART_DOWNLOAD = "smart_download";
    private static final String KEY_RECENT_DOWNLOAD = "recent_download_enabled";
    private static final String KEY_DISABLE_DRC_AUDIO = "disable_drc_audio";
    private static final String KEY_SMART_LISTENS_REQUIRED = "smart_listens_required";
    private static final String KEY_SMART_MAX_SONGS = "smart_max_songs";
    private static final String KEY_SMART_MAX_STORAGE_MB = "smart_max_storage_mb";
    private static final String KEY_SMART_STORAGE_MODE = "smart_storage_mode";
    private static final String KEY_SMART_CLEANUP_MODE = "smart_cleanup_mode";
    private static final String KEY_SMART_INACTIVE_DAYS = "smart_inactive_days";
    private static final String KEY_SMART_PERIODIC_RESET_DAYS = "smart_periodic_reset_days";
    private static final String KEY_SMART_WIFI_ONLY = "smart_wifi_only";
    private static final String KEY_SMART_DOWNLOAD_LIKED = "smart_download_liked";
    private static final String KEY_SMART_PAUSE_LOW_BATTERY = "smart_pause_low_battery";

    private YtmSettingsStore() {
    }

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    public static String getAudioQuality(Context context) {
        if (context == null) return QUALITY_HIGH;
        String v = prefs(context).getString(KEY_AUDIO_QUALITY, QUALITY_HIGH);
        if (QUALITY_MEDIUM.equals(v) || QUALITY_LOW.equals(v)) return v;
        return QUALITY_HIGH;
    }

    public static void setAudioQuality(Context context, String quality) {
        if (context == null) return;
        String q = (QUALITY_MEDIUM.equals(quality) || QUALITY_LOW.equals(quality)) ? quality : QUALITY_HIGH;
        prefs(context).edit().putString(KEY_AUDIO_QUALITY, q).apply();
        YtmStreamProxy.clearCache();
    }

    public static boolean isArtCacheEnabled(Context context) {
        if (context == null) return true;
        return prefs(context).getBoolean(KEY_CACHE_ART, true);
    }

    public static void setArtCacheEnabled(Context context, boolean enabled) {
        if (context == null) return;
        prefs(context).edit().putBoolean(KEY_CACHE_ART, enabled).apply();
    }

    public static boolean isAudioCacheEnabled(Context context) {
        if (context == null) return false;
        return prefs(context).getBoolean(KEY_CACHE_AUDIO, false);
    }

    public static void setAudioCacheEnabled(Context context, boolean enabled) {
        if (context == null) return;
        prefs(context).edit().putBoolean(KEY_CACHE_AUDIO, enabled).apply();
    }

    public static boolean isRememberQueueEnabled(Context context) {
        if (context == null) return true;
        return prefs(context).getBoolean(KEY_REMEMBER_QUEUE, true);
    }

    public static void setRememberQueueEnabled(Context context, boolean enabled) {
        if (context == null) return;
        prefs(context).edit().putBoolean(KEY_REMEMBER_QUEUE, enabled).apply();
    }

    public static boolean isDynamicQueueEnabled(Context context) {
        if (context == null) return true;
        return prefs(context).getBoolean(KEY_DYNAMIC_QUEUE, true);
    }

    public static void setDynamicQueueEnabled(Context context, boolean enabled) {
        if (context == null) return;
        prefs(context).edit().putBoolean(KEY_DYNAMIC_QUEUE, enabled).apply();
    }

    public static boolean isWifiOnlyDownload(Context context) {
        if (context == null) return true;
        return prefs(context).getBoolean(KEY_WIFI_ONLY, true);
    }

    public static void setWifiOnlyDownload(Context context, boolean enabled) {
        if (context == null) return;
        prefs(context).edit().putBoolean(KEY_WIFI_ONLY, enabled).apply();
    }

    public static boolean isSmartDownloadEnabled(Context context) {
        if (context == null) return false;
        return prefs(context).getBoolean(KEY_SMART_DOWNLOAD, false);
    }

    public static void setSmartDownloadEnabled(Context context, boolean enabled) {
        if (context == null) return;
        prefs(context).edit().putBoolean(KEY_SMART_DOWNLOAD, enabled).apply();
    }

    public static boolean isRecentDownloadEnabled(Context context) {
        if (context == null) return false;
        return prefs(context).getBoolean(KEY_RECENT_DOWNLOAD, false);
    }

    public static void setRecentDownloadEnabled(Context context, boolean enabled) {
        if (context == null) return;
        prefs(context).edit().putBoolean(KEY_RECENT_DOWNLOAD, enabled).apply();
    }

    public static long getAvailableStorageBytes(Context context) {
        if (context == null) return 0L;
        try {
            StatFs sf = new StatFs(context.getApplicationContext().getFilesDir().getAbsolutePath());
            return sf.getAvailableBytes();
        } catch (Throwable ignored) {
            return 0L;
        }
    }

    public static File getAudioCacheDir(Context context) {
        File dir = new File(context.getApplicationContext().getFilesDir(), "ytm_audio_cache");
        if (!dir.exists()) {
            //noinspection ResultOfMethodCallIgnored
            dir.mkdirs();
        }
        return dir;
    }

    public static long getAudioCacheBytes(Context context) {
        if (context == null) return 0L;
        return dirSize(new File(context.getApplicationContext().getFilesDir(), "ytm_audio_cache"));
    }

    public static void clearAudioCache(Context context) {
        if (context == null) return;
        deleteRecursive(new File(context.getApplicationContext().getFilesDir(), "ytm_audio_cache"));
        YtmStreamProxy.clearCache();
    }

    public static long getArtCacheBytes(Context context) {
        if (context == null) return 0L;
        Context app = context.getApplicationContext();
        long total = 0L;
        File glideDir = new File(app.getCacheDir(), "image_manager_disk_cache");
        total += dirSize(glideDir);
        File ytmArtDir = new File(app.getCacheDir(), "ytm_art_cache");
        total += dirSize(ytmArtDir);
        return total;
    }

    public static void clearArtCache(Context context) {
        if (context == null) return;
        Context app = context.getApplicationContext();
        deleteRecursive(new File(app.getCacheDir(), "image_manager_disk_cache"));
        deleteRecursive(new File(app.getCacheDir(), "ytm_art_cache"));
        YtmBridge.clearArtMemoryCache();
    }

    public static String formatSize(long bytes) {
        if (bytes < 1024L) return bytes + " B";
        double kb = bytes / 1024.0;
        if (kb < 1024.0) return String.format(java.util.Locale.US, "%.1f KB", kb);
        double mb = kb / 1024.0;
        if (mb < 1024.0) return String.format(java.util.Locale.US, "%.1f MB", mb);
        double gb = mb / 1024.0;
        return String.format(java.util.Locale.US, "%.2f GB", gb);
    }

    private static long dirSize(File f) {
        if (f == null || !f.exists()) return 0L;
        if (f.isFile()) return f.length();
        File[] children = f.listFiles();
        if (children == null) return 0L;
        long sum = 0L;
        for (File c : children) {
            sum += dirSize(c);
        }
        return sum;
    }

    private static void deleteRecursive(File f) {
        if (f == null || !f.exists()) return;
        if (f.isDirectory()) {
            File[] children = f.listFiles();
            if (children != null) {
                for (File c : children) {
                    deleteRecursive(c);
                }
            }
        }
        //noinspection ResultOfMethodCallIgnored
        f.delete();
    }

    public static boolean isDisableDrcAudio(Context context) {
        if (context == null) return false;
        return prefs(context).getBoolean(KEY_DISABLE_DRC_AUDIO, false);
    }

    public static void setDisableDrcAudio(Context context, boolean enabled) {
        if (context == null) return;
        prefs(context).edit().putBoolean(KEY_DISABLE_DRC_AUDIO, enabled).apply();
        YtmStreamProxy.clearCache();
    }

    public static int getSmartListensRequired(Context context) {
        if (context == null) return 3;
        int v = prefs(context).getInt(KEY_SMART_LISTENS_REQUIRED, 3);
        return (v == 4 || v == 5) ? v : 3;
    }

    public static void setSmartListensRequired(Context context, int count) {
        if (context == null) return;
        int v = (count == 4 || count == 5) ? count : 3;
        prefs(context).edit().putInt(KEY_SMART_LISTENS_REQUIRED, v).apply();
    }

    public static int getSmartMaxSongs(Context context) {
        if (context == null) return 60;
        int v = prefs(context).getInt(KEY_SMART_MAX_SONGS, 60);
        return Math.max(40, Math.min(1000, v));
    }

    public static void setSmartMaxSongs(Context context, int count) {
        if (context == null) return;
        prefs(context).edit().putInt(KEY_SMART_MAX_SONGS, Math.max(40, Math.min(1000, count))).apply();
    }

    public static int getSmartMaxStorageMb(Context context) {
        if (context == null) return 1000;
        int v = prefs(context).getInt(KEY_SMART_MAX_STORAGE_MB, 1000);
        return Math.max(250, Math.min(5000, v));
    }

    public static void setSmartMaxStorageMb(Context context, int mb) {
        if (context == null) return;
        prefs(context).edit().putInt(KEY_SMART_MAX_STORAGE_MB, Math.max(250, Math.min(5000, mb))).apply();
    }

    public static String getSmartStorageMode(Context context) {
        if (context == null) return "balanced";
        String v = prefs(context).getString(KEY_SMART_STORAGE_MODE, "balanced");
        if ("saver".equals(v) || "more".equals(v)) return v;
        return "balanced";
    }

    public static void setSmartStorageMode(Context context, String mode) {
        if (context == null) return;
        String v = ("saver".equals(mode) || "more".equals(mode)) ? mode : "balanced";
        prefs(context).edit().putString(KEY_SMART_STORAGE_MODE, v).apply();
    }

    public static String getSmartCleanupMode(Context context) {
        if (context == null) return "auto";
        String v = prefs(context).getString(KEY_SMART_CLEANUP_MODE, "auto");
        if ("manual".equals(v) || "never".equals(v)) return v;
        return "auto";
    }

    public static void setSmartCleanupMode(Context context, String mode) {
        if (context == null) return;
        String v = ("manual".equals(mode) || "never".equals(mode)) ? mode : "auto";
        prefs(context).edit().putString(KEY_SMART_CLEANUP_MODE, v).apply();
    }

    public static int getSmartInactiveDays(Context context) {
        if (context == null) return 14;
        int v = prefs(context).getInt(KEY_SMART_INACTIVE_DAYS, 14);
        return (v == 7 || v == 30) ? v : 14;
    }

    public static void setSmartInactiveDays(Context context, int days) {
        if (context == null) return;
        int v = (days == 7 || days == 30) ? days : 14;
        prefs(context).edit().putInt(KEY_SMART_INACTIVE_DAYS, v).apply();
    }

    public static int getSmartPeriodicResetDays(Context context) {
        if (context == null) return 0;
        int v = prefs(context).getInt(KEY_SMART_PERIODIC_RESET_DAYS, 0);
        return (v == 30 || v == 60) ? v : 0;
    }

    public static void setSmartPeriodicResetDays(Context context, int days) {
        if (context == null) return;
        int v = (days == 30 || days == 60) ? days : 0;
        prefs(context).edit().putInt(KEY_SMART_PERIODIC_RESET_DAYS, v).apply();
    }

    public static boolean isSmartWifiOnly(Context context) {
        if (context == null) return true;
        return prefs(context).getBoolean(KEY_SMART_WIFI_ONLY, true);
    }

    public static void setSmartWifiOnly(Context context, boolean enabled) {
        if (context == null) return;
        prefs(context).edit().putBoolean(KEY_SMART_WIFI_ONLY, enabled).apply();
    }

    public static boolean isSmartDownloadLiked(Context context) {
        if (context == null) return true;
        return prefs(context).getBoolean(KEY_SMART_DOWNLOAD_LIKED, true);
    }

    public static void setSmartDownloadLiked(Context context, boolean enabled) {
        if (context == null) return;
        prefs(context).edit().putBoolean(KEY_SMART_DOWNLOAD_LIKED, enabled).apply();
    }

    public static boolean isSmartPauseLowBattery(Context context) {
        if (context == null) return true;
        return prefs(context).getBoolean(KEY_SMART_PAUSE_LOW_BATTERY, true);
    }

    public static void setSmartPauseLowBattery(Context context, boolean enabled) {
        if (context == null) return;
        prefs(context).edit().putBoolean(KEY_SMART_PAUSE_LOW_BATTERY, enabled).apply();
    }

}
