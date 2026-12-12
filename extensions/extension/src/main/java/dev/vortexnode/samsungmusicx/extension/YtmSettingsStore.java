package dev.vortexnode.samsungmusicx.extension;

import android.content.Context;
import android.content.SharedPreferences;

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
}
