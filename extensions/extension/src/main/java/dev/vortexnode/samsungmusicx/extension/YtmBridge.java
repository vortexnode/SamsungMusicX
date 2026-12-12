package dev.vortexnode.samsungmusicx.extension;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.media.MediaMetadata;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Toast;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;

public final class YtmBridge {

    public static final String ARG_YTM_TAB = "samsungmusicx_ytm";
    public static final int TAB_ID_YTM = 0x10101;
    private static final String TAB_ID_YTM_STR = String.valueOf(TAB_ID_YTM);
    private static final String TAB_ID_SPOTIFY_STR = String.valueOf(0x10100);

    private static final ThreadLocal<Boolean> TLS_IS_YTM = new ThreadLocal<>();
    private static final Handler MAIN_HANDLER = new Handler(Looper.getMainLooper());

    public interface PlaybackListener {
        void onPlaybackChanged(String title, String artist, Bitmap art, boolean isPlaying);
    }

    private static volatile Context appContext;
    private static volatile String currentTitle = "";
    private static volatile String currentArtist = "";
    private static volatile Bitmap currentArt = null;
    private static volatile boolean currentIsPlaying = false;
    private static volatile PlaybackListener playbackListener;

    private YtmBridge() {
    }

    public static void initContext(Context context) {
        if (context != null) {
            appContext = context.getApplicationContext();
            YtmStreamProxy.ensureStarted(appContext);
        }
    }

    public static void injectTabId(ArrayList<String> tabIds) {
        if (tabIds == null || tabIds.contains(TAB_ID_YTM_STR)) {
            return;
        }
        int spotifyIdx = tabIds.indexOf(TAB_ID_SPOTIFY_STR);
        if (spotifyIdx >= 0) {
            tabIds.add(spotifyIdx + 1, TAB_ID_YTM_STR);
        } else {
            tabIds.add(0, TAB_ID_YTM_STR);
        }
    }

    public static String injectTabListString(String tabList) {
        if (tabList == null || tabList.trim().isEmpty()) {
            return TAB_ID_YTM_STR;
        }
        String[] parts = tabList.split("\\|");
        ArrayList<String> list = new ArrayList<>(parts.length + 1);
        for (String p : parts) {
            String t = p.trim();
            if (!t.isEmpty()) {
                list.add(t);
            }
        }
        injectTabId(list);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < list.size(); i++) {
            if (i > 0) sb.append('|');
            sb.append(list.get(i));
        }
        return sb.toString();
    }

    public static View maybeCreateView(Bundle args, LayoutInflater inflater, ViewGroup container) {
        if (args == null || !args.getBoolean(ARG_YTM_TAB, false) || inflater == null) {
            return null;
        }
        initContext(inflater.getContext());
        return YtmHomeView.createView(inflater.getContext());
    }

    public static void markIfYtmMediaMetadata(MediaMetadata metadata) {
        boolean isYtm = false;
        if (metadata != null) {
            try {
                String mediaId = metadata.getString(MediaMetadata.METADATA_KEY_MEDIA_ID);
                if (mediaId != null && !mediaId.isEmpty()) {
                    long trackId = Long.parseLong(mediaId);
                    isYtm = YtmTrackStore.isYtmTrackId(trackId);
                }
            } catch (Throwable ignored) {
            }
        }
        TLS_IS_YTM.set(isYtm);
    }

    public static Uri resolveArtBaseUri(Uri fallbackUri, long trackId) {
        if (YtmTrackStore.isYtmTrackId(trackId) && appContext != null) {
            return Uri.parse("content://" + appContext.getPackageName() + ".dlna/dlna_album_art");
        }
        return fallbackUri;
    }

    public static long resolveArtId(long trackId, long albumId) {
        if (YtmTrackStore.isYtmTrackId(trackId) && albumId > 0L) {
            return albumId;
        }
        return trackId;
    }

    public static boolean unhideIfMarkedYtm(boolean isDlna) {
        Boolean marked = TLS_IS_YTM.get();
        TLS_IS_YTM.remove();
        if (!isDlna) return false;
        return !Boolean.TRUE.equals(marked);
    }

    public static void onMediaMetadata(Object metadataCompat) {
        if (metadataCompat == null) return;
        try {
            Bundle b = extractBundle(metadataCompat);
            if (b == null) return;
            String title = b.getString("android.media.metadata.TITLE", "");
            String artist = b.getString("android.media.metadata.ARTIST", "");
            Bitmap art = b.getParcelable("android.media.metadata.ALBUM_ART");
            if (art == null) {
                art = b.getParcelable("android.media.metadata.DISPLAY_ICON");
            }
            if (title != null && !title.isEmpty()) {
                currentTitle = title;
                currentArtist = artist == null ? "" : artist;
                currentArt = art;
                notifyListener();
            }
        } catch (Throwable ignored) {
        }
    }

    public static void onPlaybackState(Object playbackStateCompat) {
        if (playbackStateCompat == null) return;
        try {
            int state = extractPlaybackState(playbackStateCompat);
            boolean playing = (state == 3); // PlaybackStateCompat.STATE_PLAYING
            if (playing != currentIsPlaying) {
                currentIsPlaying = playing;
                notifyListener();
            }
        } catch (Throwable ignored) {
        }
    }

    public static void setPlaybackListener(PlaybackListener listener) {
        playbackListener = listener;
        if (listener != null && !currentTitle.isEmpty()) {
            final String t = currentTitle;
            final String a = currentArtist;
            final Bitmap bmp = currentArt;
            final boolean playing = currentIsPlaying;
            MAIN_HANDLER.post(() -> {
                PlaybackListener l = playbackListener;
                if (l != null) {
                    l.onPlaybackChanged(t, a, bmp, playing);
                }
            });
        }
    }

    public static String getCurrentTitle() {
        return currentTitle;
    }

    public static String getCurrentArtist() {
        return currentArtist;
    }

    public static Bitmap getCurrentArt() {
        return currentArt;
    }

    public static boolean isPlaying() {
        return currentIsPlaying;
    }

    public static void sendPlayerAction(Context context, String actionSuffix) {
        if (context == null || actionSuffix == null || actionSuffix.isEmpty()) return;
        Context app = context.getApplicationContext();
        try {
            Intent intent = new Intent("com.samsung.android.app.music.core.action.foreground." + actionSuffix);
            intent.setComponent(new ComponentName(
                    app.getPackageName(),
                    "com.samsung.android.app.music.ui.player.service.PlayerService"
            ));
            app.startForegroundService(intent);
        } catch (Throwable ignored) {
        }
    }

    public static void openFullPlayer(Context context) {
        if (context == null) return;
        try {
            Intent intent = new Intent("com.sec.android.app.music.intent.action.LAUNCH_MUSIC");
            intent.setClassName(
                    context.getPackageName(),
                    "com.sec.android.app.music.common.activity.MusicMainActivity"
            );
            intent.setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            intent.putExtra("launchMusicPlayer", true);
            intent.putExtra("player_extra_vi_enabled", false);
            intent.putExtra("player_extra_launch_from", 101);
            context.startActivity(intent);
        } catch (Throwable ignored) {
        }
    }

    private static void notifyListener() {
        final PlaybackListener l = playbackListener;
        if (l == null || currentTitle.isEmpty()) return;
        final String t = currentTitle;
        final String a = currentArtist;
        final Bitmap bmp = currentArt;
        final boolean playing = currentIsPlaying;
        MAIN_HANDLER.post(() -> {
            PlaybackListener cur = playbackListener;
            if (cur != null) {
                cur.onPlaybackChanged(t, a, bmp, playing);
            }
        });
    }

    private static Bundle extractBundle(Object metadataCompat) {
        try {
            Field f = metadataCompat.getClass().getDeclaredField("a");
            f.setAccessible(true);
            Object val = f.get(metadataCompat);
            if (val instanceof Bundle) {
                return (Bundle) val;
            }
        } catch (Throwable ignored) {
        }
        try {
            for (Field f : metadataCompat.getClass().getDeclaredFields()) {
                if (f.getType() == Bundle.class) {
                    f.setAccessible(true);
                    return (Bundle) f.get(metadataCompat);
                }
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private static int extractPlaybackState(Object playbackStateCompat) {
        try {
            Field f = playbackStateCompat.getClass().getDeclaredField("a");
            f.setAccessible(true);
            Object val = f.get(playbackStateCompat);
            if (val instanceof Integer) {
                return (Integer) val;
            }
        } catch (Throwable ignored) {
        }
        try {
            Method m = playbackStateCompat.getClass().getMethod("getState");
            Object val = m.invoke(playbackStateCompat);
            if (val instanceof Integer) {
                return (Integer) val;
            }
        } catch (Throwable ignored) {
        }
        return 0;
    }

    public static Uri resolvePlaybackUri(Context context, Uri uri) {
        if (context != null) initContext(context);
        if (uri == null) return null;
        if ("ytm".equalsIgnoreCase(uri.getScheme())) {
            String videoId = uri.getHost();
            if (videoId == null || videoId.isEmpty()) {
                String raw = uri.toString();
                if (raw.startsWith("ytm://")) {
                    videoId = raw.substring(6);
                }
            }
            if (videoId != null && !videoId.isEmpty()) {
                String streamUrl = resolveAndWarmStream(context, videoId);
                if (!streamUrl.isEmpty()) {
                    return Uri.parse(streamUrl);
                }
            }
        }
        return uri;
    }

    public static String resolvePlaybackPath(String path) {
        if (path != null && path.startsWith("ytm://")) {
            String videoId = path.substring(6);
            if (!videoId.isEmpty()) {
                String streamUrl = resolveAndWarmStream(YtmStreamProxy.getAppContext(), videoId);
                if (!streamUrl.isEmpty()) {
                    return streamUrl;
                }
            }
        }
        return path;
    }

    private static String resolveAndWarmStream(Context context, String videoId) {
        String streamUrl = YtmStreamProxy.getStreamUrl(context, videoId);
        if (streamUrl.isEmpty()) {
            showDiagnosticToast(context, "YTM proxy error: " + YtmStreamProxy.getLastError());
            return "";
        }
        long bytesBefore = YtmStreamProxy.getTotalBytesServed();
        if (!YtmStreamProxy.preResolve(videoId)) {
            showDiagnosticToast(context, "YTM stream error: " + YtmStreamProxy.getLastError());
            return streamUrl;
        }
        MAIN_HANDLER.postDelayed(() -> {
            if (YtmStreamProxy.getTotalBytesServed() == bytesBefore) {
                showDiagnosticToast(context, "YTM diag: " + YtmStreamProxy.getDebugStatus());
            }
        }, 4000L);
        return streamUrl;
    }

    private static void showDiagnosticToast(Context context, String msg) {
        Context ctx = context != null ? context.getApplicationContext() : YtmStreamProxy.getAppContext();
        if (ctx == null || msg == null || msg.isEmpty()) return;
        MAIN_HANDLER.post(() ->
                Toast.makeText(ctx, msg, Toast.LENGTH_LONG).show()
        );
    }
}
