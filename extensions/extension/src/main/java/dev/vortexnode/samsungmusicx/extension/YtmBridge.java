package dev.vortexnode.samsungmusicx.extension;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.MediaMetadata;
import android.net.Uri;
import android.os.Bundle;
import android.widget.ListView;
import android.widget.EditText;
import android.text.TextWatcher;
import android.text.Editable;
import android.os.LocaleList;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.io.InputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class YtmBridge {

    public static final String ARG_YTM_TAB = "samsungmusicx_ytm";
    public static final int TAB_ID_YTM = 0x10101;
    private static final String TAB_ID_YTM_STR = String.valueOf(TAB_ID_YTM);
    private static final String TAB_ID_SPOTIFY_STR = String.valueOf(0x10100);

    private static final ThreadLocal<Boolean> TLS_IS_YTM = new ThreadLocal<>();
    private static final Handler MAIN_HANDLER = new Handler(Looper.getMainLooper());
    private static final ExecutorService BG_EXEC = Executors.newCachedThreadPool();
    private static final LruCache<String, Bitmap> ART_BITMAP_CACHE = new LruCache<>(64);

    public interface PlaybackListener {
        void onPlaybackChanged(String title, String artist, Bitmap art, boolean isPlaying);
    }

    private static volatile Context appContext;
    private static volatile String currentTitle = "";
    private static volatile String currentArtist = "";
    private static volatile Bitmap currentArt = null;
    private static volatile boolean currentIsPlaying = false;
    private static volatile PlaybackListener playbackListener;

    private static volatile long currentSessionTrackId = -1L;
    private static volatile String returnBrowseId = "";
    private static volatile String returnTitle = "";
    private static volatile String returnThumb = "";
    private static volatile boolean returnPending = false;

    private YtmBridge() {
    }

    public static void initContext(Context context) {
        if (context != null) {
            appContext = context.getApplicationContext();
            YtmStreamProxy.ensureStarted(appContext);
            YtmTrackStore.ensureLikedSyncedAsync(appContext);
        }
    }

    public static Context getOrInitAppContext() {
        if (appContext != null) return appContext;
        try {
            Class<?> at = Class.forName("android.app.ActivityThread");
            Object app = at.getMethod("currentApplication").invoke(null);
            if (app instanceof Context) {
                initContext((Context) app);
            }
        } catch (Throwable ignored) {
        }
        return appContext;
    }

    public static void clearArtMemoryCache() {
        ART_BITMAP_CACHE.evictAll();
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

    public static String getTrackThumbUrl(long trackId) {
        String url = YtmTrackStore.getThumbUrl(trackId);
        return (url != null && !url.isEmpty()) ? url : null;
    }

    public static String resolveArtUrl(String fallbackUrl, long trackId) {
        String url = YtmTrackStore.getThumbUrl(trackId);
        return (url != null && !url.isEmpty()) ? url : fallbackUrl;
    }

    public static void markSessionTrackId(long trackId) {
        currentSessionTrackId = trackId;
    }

    public static Bitmap resolveSessionArt(Bitmap fallback) {
        long trackId = currentSessionTrackId;
        if (trackId <= 0L) return fallback;
        String url = YtmTrackStore.getThumbUrl(trackId);
        if (url == null || url.isEmpty()) return fallback;
        Context ctx = getOrInitAppContext();
        boolean useCache = ctx == null || YtmSettingsStore.isArtCacheEnabled(ctx);
        if (useCache) {
            Bitmap cached = ART_BITMAP_CACHE.get(url);
            if (cached != null && !cached.isRecycled()) {
                return cached;
            }
        }
        Bitmap downloaded = downloadBitmapSync(url);
        if (downloaded != null) {
            if (useCache) {
                ART_BITMAP_CACHE.put(url, downloaded);
            }
            return downloaded;
        }
        return fallback;
    }

    private static Bitmap downloadBitmapSync(String urlStr) {
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(urlStr).openConnection();
            conn.setConnectTimeout(4000);
            conn.setReadTimeout(4000);
            conn.setInstanceFollowRedirects(true);
            try (InputStream is = conn.getInputStream()) {
                return BitmapFactory.decodeStream(is);
            }
        } catch (Throwable ignored) {
            return null;
        } finally {
            if (conn != null) conn.disconnect();
        }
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

    public static void setReturnPlaylist(String browseId, String title, String thumb) {
        if (browseId == null || browseId.isEmpty()) {
            returnPending = false;
            return;
        }
        returnBrowseId = browseId;
        returnTitle = title != null ? title : "";
        returnThumb = thumb != null ? thumb : "";
        returnPending = true;
    }

    public static void clearReturnPlaylist() {
        returnPending = false;
    }

    public static void maybeReturnToPlaylist(Activity activity) {
        if (!returnPending || activity == null || returnBrowseId.isEmpty()) {
            return;
        }
        returnPending = false;
        final String bId = returnBrowseId;
        final String title = returnTitle;
        final String thumb = returnThumb;
        MAIN_HANDLER.postDelayed(() -> {
            try {
                if (activity.isFinishing() || activity.isDestroyed()) return;
                Intent intent = new Intent(activity, YtmPlaylistActivity.class);
                intent.addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
                intent.putExtra(YtmPlaylistActivity.EXTRA_BROWSE_ID, bId);
                intent.putExtra(YtmPlaylistActivity.EXTRA_TITLE, title);
                intent.putExtra(YtmPlaylistActivity.EXTRA_THUMB_URL, thumb);
                activity.startActivity(intent);
                activity.overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
            } catch (Throwable ignored) {
            }
        }, 140L);
    }

    public static boolean resolveIsFavorite(boolean localFav, long trackId) {
        String videoId = YtmTrackStore.getVideoId(trackId);
        if (videoId == null || videoId.isEmpty()) {
            return localFav;
        }
        return YtmTrackStore.isVideoLiked(appContext, videoId);
    }

    public static void onFavoriteAdded(long[] ids) {
        handleFavoriteChange(ids, true);
    }

    public static void onFavoriteRemoved(long[] ids) {
        handleFavoriteChange(ids, false);
    }

    private static void handleFavoriteChange(long[] ids, boolean like) {
        if (ids == null || ids.length == 0) return;
        final String videoId = YtmTrackStore.getVideoId(ids[0]);
        if (videoId == null || videoId.isEmpty()) return;
        final Context ctx = appContext;
        if (ctx == null) return;
        YtmTrackStore.setVideoLiked(ctx, videoId, like);
        BG_EXEC.execute(() -> {
            boolean ru = "ru".equalsIgnoreCase(Locale.getDefault().getLanguage());
            try {
                boolean ok = YtmApiClient.likeVideo(ctx, videoId, like ? "LIKE" : "INDIFFERENT");
                String msg;
                if (like) {
                    msg = ok
                            ? (ru ? "Лайк отправлен в YouTube Music" : "Liked on YouTube Music")
                            : (ru ? "Не удалось поставить лайк в YT Music" : "Could not like on YT Music");
                } else {
                    msg = ok
                            ? (ru ? "Оценка убрана из YouTube Music" : "Removed rating on YouTube Music")
                            : (ru ? "Не удалось убрать оценку в YT Music" : "Could not remove rating on YT Music");
                }
                showShortToast(ctx, msg);
            } catch (Throwable ignored) {
            }
        });
    }

    public static boolean maybeHandleFullPlayerPlus(Activity activity, long[] ids) {
        if (activity == null || ids == null || ids.length == 0) {
            return false;
        }
        final String videoId = YtmTrackStore.getVideoId(ids[0]);
        if (videoId == null || videoId.isEmpty()) {
            return false;
        }
        final boolean ru = "ru".equalsIgnoreCase(Locale.getDefault().getLanguage());
        boolean dark = (activity.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
        final int dialogTheme = dark
                ? android.R.style.Theme_DeviceDefault_Dialog_Alert
                : android.R.style.Theme_DeviceDefault_Light_Dialog_Alert;

        showShortToast(activity, ru ? "Загрузка плейлистов YouTube Music..." : "Loading YouTube Music playlists...");
        BG_EXEC.execute(() -> {
            List<YtmApiClient.YtmItem> playlists = new ArrayList<>();
            try {
                playlists = YtmApiClient.fetchMyPlaylists(activity);
            } catch (Throwable ignored) {
            }
            final List<YtmApiClient.YtmItem> finalPlaylists = playlists;
            MAIN_HANDLER.post(() -> {
                if (activity.isFinishing() || activity.isDestroyed()) return;
                final float density = activity.getResources().getDisplayMetrics().density;
                final int primaryColor = dark ? Color.WHITE : Color.parseColor("#121214");
                final int secondaryColor = dark ? Color.parseColor("#9A9AA3") : Color.parseColor("#6E6E77");
                final int thumbBgColor = dark ? Color.parseColor("#2A2A32") : Color.parseColor("#EAEAEF");
                final int totalCount = finalPlaylists.size() + 1;

                BaseAdapter playlistAdapter = new BaseAdapter() {
                    @Override
                    public int getCount() {
                        return totalCount;
                    }

                    @Override
                    public Object getItem(int position) {
                        return position < finalPlaylists.size() ? finalPlaylists.get(position) : null;
                    }

                    @Override
                    public long getItemId(int position) {
                        return position;
                    }

                    @Override
                    public View getView(int position, View convertView, ViewGroup parent) {
                        LinearLayout row;
                        ImageView icon;
                        TextView titleView;
                        TextView subView;
                        if (convertView instanceof LinearLayout) {
                            row = (LinearLayout) convertView;
                            icon = (ImageView) row.getChildAt(0);
                            LinearLayout col = (LinearLayout) row.getChildAt(1);
                            titleView = (TextView) col.getChildAt(0);
                            subView = (TextView) col.getChildAt(1);
                        } else {
                            row = new LinearLayout(activity);
                            row.setOrientation(LinearLayout.HORIZONTAL);
                            row.setGravity(Gravity.CENTER_VERTICAL);
                            int padH = Math.round(18 * density);
                            int padV = Math.round(10 * density);
                            row.setPadding(padH, padV, padH, padV);

                            icon = new ImageView(activity);
                            icon.setScaleType(ImageView.ScaleType.CENTER_CROP);
                            GradientDrawable bg = new GradientDrawable();
                            bg.setColor(thumbBgColor);
                            bg.setCornerRadius(Math.round(10 * density));
                            icon.setBackground(bg);
                            icon.setClipToOutline(true);
                            int sz = Math.round(44 * density);
                            LinearLayout.LayoutParams icLp = new LinearLayout.LayoutParams(sz, sz);
                            icLp.rightMargin = Math.round(12 * density);
                            row.addView(icon, icLp);

                            LinearLayout col = new LinearLayout(activity);
                            col.setOrientation(LinearLayout.VERTICAL);

                            titleView = new TextView(activity);
                            titleView.setTextColor(primaryColor);
                            titleView.setTextSize(15f);
                            titleView.setTypeface(null, Typeface.BOLD);
                            titleView.setSingleLine(true);
                            titleView.setEllipsize(TextUtils.TruncateAt.END);
                            col.addView(titleView);

                            subView = new TextView(activity);
                            subView.setTextColor(secondaryColor);
                            subView.setTextSize(12f);
                            subView.setSingleLine(true);
                            subView.setEllipsize(TextUtils.TruncateAt.END);
                            col.addView(subView);

                            row.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

                            TextView badge = new TextView(activity);
                            badge.setText("✓");
                            badge.setTextColor(Color.WHITE);
                            badge.setTextSize(13f);
                            badge.setTypeface(null, Typeface.BOLD);
                            badge.setGravity(Gravity.CENTER);
                            GradientDrawable badgeBg = new GradientDrawable();
                            badgeBg.setColor(Color.parseColor("#FF0033"));
                            badgeBg.setCornerRadius(Math.round(12 * density));
                            badge.setBackground(badgeBg);
                            int bSz = Math.round(24 * density);
                            LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(bSz, bSz);
                            bLp.leftMargin = Math.round(10 * density);
                            row.addView(badge, bLp);
                        }
                        TextView badgeView = (TextView) row.getChildAt(2);

                        if (position < finalPlaylists.size()) {
                            YtmApiClient.YtmItem pl = finalPlaylists.get(position);
                            titleView.setText(pl.title);
                            subView.setText("YouTube Music");
                            final String thumb = pl.thumbUrl;
                            icon.setTag(thumb);
                            if (thumb != null && !thumb.isEmpty()) {
                                Bitmap cached = ART_BITMAP_CACHE.get(thumb);
                                if (cached != null && !cached.isRecycled()) {
                                    icon.setImageBitmap(cached);
                                } else {
                                    icon.setImageDrawable(null);
                                    BG_EXEC.execute(() -> {
                                        Bitmap bmp = downloadBitmapSync(thumb);
                                        if (bmp != null) {
                                            ART_BITMAP_CACHE.put(thumb, bmp);
                                            MAIN_HANDLER.post(() -> {
                                                if (thumb.equals(icon.getTag())) {
                                                    icon.setImageBitmap(bmp);
                                                }
                                            });
                                        }
                                    });
                                }
                            } else {
                                icon.setImageDrawable(null);
                            }
                            boolean inPl = YtmTrackStore.isVideoInPlaylist(activity, pl.browseId, videoId);
                            badgeView.setVisibility(inPl ? View.VISIBLE : View.GONE);
                        } else {
                            titleView.setText(ru ? "Локальные плейлисты" : "Local playlists");
                            subView.setText("Samsung Music");
                            icon.setTag(null);
                            icon.setImageResource(android.R.drawable.ic_menu_add);
                            badgeView.setVisibility(View.GONE);
                        }
                        return row;
                    }
                };

                new AlertDialog.Builder(activity, dialogTheme)
                        .setTitle(ru ? "Добавить в плейлист" : "Add to playlist")
                        .setAdapter(playlistAdapter, (d, which) -> {
                            if (which < finalPlaylists.size()) {
                                YtmApiClient.YtmItem target = finalPlaylists.get(which);
                                BG_EXEC.execute(() -> {
                                    try {
                                        boolean ok = YtmApiClient.addVideoToPlaylist(activity, target.browseId, videoId);
                                        if (ok) {
                                            YtmTrackStore.addVideoToPlaylistCache(activity, target.browseId, videoId);
                                        }
                                        showShortToast(
                                                activity,
                                                ok
                                                        ? (ru ? "Добавлено в " + target.title : "Added to " + target.title)
                                                        : (ru ? "Не удалось добавить в плейлист YT Music" : "Could not add to YT Music playlist")
                                        );
                                    } catch (Throwable e) {
                                        showShortToast(activity, (ru ? "Ошибка: " : "Error: ") + e.getMessage());
                                    }
                                });
                            } else {
                                launchLocalAddToPlaylist(activity, ids);
                            }
                        })
                        .show();

                BG_EXEC.execute(() -> {
                    for (YtmApiClient.YtmItem pl : finalPlaylists) {
                        if (activity.isFinishing() || activity.isDestroyed()) break;
                        if (!YtmTrackStore.hasPlaylistCache(activity, pl.browseId)) {
                            try {
                                YtmApiClient.YtmPlaylistResult res = YtmApiClient.fetchPlaylistOrAlbum(activity, pl.browseId);
                                if (res != null && res.tracks != null) {
                                    YtmTrackStore.recordPlaylistTracks(activity, pl.browseId, res.tracks);
                                    MAIN_HANDLER.post(playlistAdapter::notifyDataSetChanged);
                                }
                            } catch (Throwable ignored) {
                            }
                        }
                    }
                });
            });
        });
        return true;
    }

    private static void launchLocalAddToPlaylist(Activity activity, long[] ids) {
        try {
            Intent intent = new Intent();
            intent.setClassName(
                    activity.getPackageName(),
                    "com.samsung.android.app.music.activity.AddToPlaylistActivity"
            );
            intent.putExtra("key_checked_ids", ids);
            activity.startActivityForResult(intent, 0x7c0);
        } catch (Throwable ignored) {
        }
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
            intent.setFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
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
                String streamUrl = resolveAndWarmStream(getOrInitAppContext(), videoId);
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

    private static void showShortToast(Context context, String msg) {
        Context ctx = context != null ? context.getApplicationContext() : appContext;
        if (ctx == null || msg == null || msg.isEmpty()) return;
        MAIN_HANDLER.post(() ->
                Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show()
        );
    }

    private static final String PREF_KEY_YTM_HUB = "ytm_settings_hub";
    private static final String PREF_KEY_YTM_CAT = "ytm_settings_category";
    private static final String PREF_KEY_APP_LANG = "smx_app_language";
    private static final String PREF_KEY_APP_LANG_CAT = "smx_app_language_category";
    private static final String[] SUPPORTED_LOCALES = new String[]{
            "", "ru", "en", "en-US", "en-GB", "uk", "be", "kk", "uz", "az", "hy", "ka", "ky", "tg", "tk",
            "de", "fr", "es", "es-ES", "es-419", "it", "pt", "pt-BR", "pt-PT", "pl", "nl", "tr", "ar",
            "ja", "ko", "zh-CN", "zh-TW", "zh-HK", "zh-SG", "hi", "vi", "th", "id", "ms", "cs", "sk",
            "hu", "ro", "bg", "el", "he", "fa", "sv", "da", "nb", "fi", "et", "lt", "lv", "hr", "sr",
            "sr-Latn", "sl", "bs", "mk", "sq", "is", "ga", "ca", "eu", "gl", "af", "am", "as", "az-AZ",
            "be-BY", "bn", "bn-BD", "bn-IN", "bo", "ckb-IQ", "ckb-IR", "en-AU", "en-CA", "en-DI",
            "en-IE", "en-IN", "en-PH", "en-XC", "en-ZG", "es-US", "et-EE", "eu-ES", "fr-CA", "gl-ES",
            "gu", "gu-IN", "ha", "hy-AM", "ig", "in", "is-IS", "iw", "ka-GE", "kk-KZ", "km", "km-KH",
            "kn", "kn-IN", "ku", "ky-KG", "lo", "lo-LA", "mg", "mk-MK", "ml", "ml-IN", "mn", "mn-MN",
            "mr", "mr-IN", "ms-MY", "my", "my-MM", "my-ZG", "ne", "ne-NP", "or", "pa", "pa-IN", "pl-SP",
            "si", "si-LK", "sq-AL", "sw", "ta", "ta-IN", "te", "te-IN", "tl", "ug-CN", "ur", "ur-PK",
            "uz-UZ", "xh", "yo", "zu"
    };

    public static void injectYtmSettings(Object prefScreenObj, Activity activity) {
        if (prefScreenObj == null || activity == null) return;
        initContext(activity);
        try {
            ClassLoader cl = prefScreenObj.getClass().getClassLoader();
            Class<?> prefGroupClass = Class.forName("androidx.preference.PreferenceGroup", false, cl);
            Class<?> prefCatClass = Class.forName("androidx.preference.PreferenceCategory", false, cl);
            Class<?> prefClass = Class.forName("androidx.preference.Preference", false, cl);

            Method findPref = prefGroupClass.getMethod("H", CharSequence.class);
            if (findPref.invoke(prefScreenObj, PREF_KEY_YTM_HUB) != null) {
                return;
            }

            Method addPref = prefGroupClass.getMethod("G", prefClass);
            Field keyField = prefClass.getField("l");
            Field titleField = prefClass.getField("h");
            Method setSummary = prefClass.getMethod("C", CharSequence.class);

            Object cat = prefCatClass.getConstructor(Context.class).newInstance(activity);
            keyField.set(cat, PREF_KEY_YTM_CAT);
            titleField.set(cat, "YouTube Music");
            addPref.invoke(prefScreenObj, cat);

            try {
                Field listField = prefGroupClass.getField("u0");
                @SuppressWarnings("unchecked")
                java.util.List<Object> groupList = (java.util.List<Object>) listField.get(prefScreenObj);
                if (groupList != null && groupList.size() >= 3) {
                    int targetIdx = -1;
                    for (int i = 0; i < groupList.size() - 1; i++) {
                        Object entry = groupList.get(i);
                        if (entry == null) continue;
                        Object tObj = titleField.get(entry);
                        Object kObj = keyField.get(entry);
                        String t = tObj == null ? "" : tObj.toString().toLowerCase(Locale.US);
                        String k = kObj == null ? "" : kObj.toString().toLowerCase(Locale.US);
                        if (t.contains("конфиденциальност") || t.contains("privacy") || k.contains("privacy")) {
                            targetIdx = i;
                            break;
                        }
                    }
                    if (targetIdx < 0) {
                        targetIdx = Math.max(0, groupList.size() - 3);
                    }
                    if (groupList.remove(cat)) {
                        groupList.add(Math.min(targetIdx, groupList.size()), cat);
                    }
                }
            } catch (Throwable ignored) {
            }

            Object item = prefClass.getConstructor(Context.class).newInstance(activity);
            keyField.set(item, PREF_KEY_YTM_HUB);
            boolean ru = Locale.getDefault().getLanguage().toLowerCase(Locale.US).startsWith("ru");
            titleField.set(item, ru ? "Настройки YouTube Music" : "YouTube Music settings");

            String q = YtmSettingsStore.getAudioQuality(activity);
            String qLabel;
            if (YtmSettingsStore.QUALITY_LOW.equals(q)) {
                qLabel = ru ? "Экономия" : "Data saver";
            } else if (YtmSettingsStore.QUALITY_MEDIUM.equals(q)) {
                qLabel = ru ? "Среднее" : "Medium";
            } else {
                qLabel = ru ? "Высокое" : "High";
            }
            long totalCache = YtmSettingsStore.getArtCacheBytes(activity)
                    + YtmSettingsStore.getAudioCacheBytes(activity);
            String summary = (ru ? "Качество: " : "Quality: ") + qLabel
                    + " • " + (ru ? "Кэш: " : "Cache: ") + YtmSettingsStore.formatSize(totalCache);
            setSummary.invoke(item, summary);

            addPref.invoke(cat, item);

            // Add App Language selector at the very bottom of Samsung Music Settings
            if (findPref.invoke(prefScreenObj, PREF_KEY_APP_LANG) == null) {
                Object langCat = prefCatClass.getConstructor(Context.class).newInstance(activity);
                keyField.set(langCat, PREF_KEY_APP_LANG_CAT);
                titleField.set(langCat, ru ? "Язык" : "Language");
                addPref.invoke(prefScreenObj, langCat);

                Object langItem = prefClass.getConstructor(Context.class).newInstance(activity);
                keyField.set(langItem, PREF_KEY_APP_LANG);
                titleField.set(langItem, ru ? "Язык приложения" : "App language");
                setSummary.invoke(langItem, getCurrentAppLocaleLabel(activity, ru));
                addPref.invoke(langCat, langItem);
            }
        } catch (Throwable ignored) {
        }
    }

    public static boolean maybeHandleYtmSettingClick(Object prefObj, Activity activity) {
        if (prefObj == null || activity == null) return false;
        try {
            Field keyField = prefObj.getClass().getField("l");
            Object key = keyField.get(prefObj);
            if (PREF_KEY_YTM_HUB.equals(key)) {
                Intent intent = new Intent(activity, YtmSettingsActivity.class);
                activity.startActivity(intent);
                return true;
            }
            if (PREF_KEY_APP_LANG.equals(key)) {
                showAppLanguageDialog(activity);
                return true;
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    private static String getCurrentAppLocaleLabel(Context ctx, boolean ru) {
        String tag = getAppLocaleTag(ctx);
        if (tag.isEmpty()) {
            return ru ? "Системный по умолчанию" : "System default";
        }
        Locale loc = Locale.forLanguageTag(tag);
        String name = loc.getDisplayName(loc);
        if (name == null || name.isEmpty()) name = tag;
        return name + " (" + tag + ")";
    }

    private static String getAppLocaleTag(Context ctx) {
        if (Build.VERSION.SDK_INT >= 33 && ctx != null) {
            try {
                Object lm = ctx.getSystemService("locale");
                if (lm != null) {
                    Method getAppLocales = lm.getClass().getMethod("getApplicationLocales");
                    Object ll = getAppLocales.invoke(lm);
                    if (ll instanceof LocaleList) {
                        LocaleList list = (LocaleList) ll;
                        if (!list.isEmpty()) {
                            return list.get(0).toLanguageTag();
                        }
                    }
                }
            } catch (Throwable ignored) {
            }
        }
        return "";
    }

    private static void applyAppLocaleTag(Activity activity, String tag) {
        if (activity == null) return;
        if (Build.VERSION.SDK_INT >= 33) {
            try {
                Object lm = activity.getSystemService("locale");
                if (lm != null) {
                    Method setAppLocales = lm.getClass().getMethod("setApplicationLocales", LocaleList.class);
                    LocaleList list = (tag == null || tag.isEmpty())
                            ? LocaleList.getEmptyLocaleList()
                            : LocaleList.forLanguageTags(tag);
                    setAppLocales.invoke(lm, list);
                    activity.recreate();
                    return;
                }
            } catch (Throwable ignored) {
            }
        }
        Locale target = (tag == null || tag.isEmpty()) ? Locale.getDefault() : Locale.forLanguageTag(tag);
        Locale.setDefault(target);
        Configuration cfg = new Configuration(activity.getResources().getConfiguration());
        cfg.setLocale(target);
        activity.getResources().updateConfiguration(cfg, activity.getResources().getDisplayMetrics());
        activity.recreate();
    }

    private static void showAppLanguageDialog(Activity activity) {
        if (activity == null || activity.isFinishing()) return;
        final boolean ru = Locale.getDefault().getLanguage().toLowerCase(Locale.US).startsWith("ru");
        boolean dark = (activity.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
        int dialogTheme = dark
                ? android.R.style.Theme_DeviceDefault_Dialog_Alert
                : android.R.style.Theme_DeviceDefault_Light_Dialog_Alert;
        float d = activity.getResources().getDisplayMetrics().density;
        int pad = Math.round(16 * d);
        int textColor = dark ? Color.WHITE : Color.parseColor("#121214");
        int subColor = dark ? Color.parseColor("#9A9AA3") : Color.parseColor("#6E6E77");

        final List<String[]> allEntries = new ArrayList<>();
        for (String tag : SUPPORTED_LOCALES) {
            if (tag.isEmpty()) {
                allEntries.add(new String[]{"", ru ? "Системный по умолчанию" : "System default"});
            } else {
                Locale loc = Locale.forLanguageTag(tag);
                String nativeName = loc.getDisplayName(loc);
                String localName = loc.getDisplayName(Locale.getDefault());
                String label = (nativeName != null && !nativeName.isEmpty()) ? nativeName : tag;
                if (localName != null && !localName.isEmpty() && !localName.equalsIgnoreCase(label)) {
                    label = label + " / " + localName;
                }
                allEntries.add(new String[]{tag, label + " (" + tag + ")"});
            }
        }
        final List<String[]> filtered = new ArrayList<>(allEntries);

        LinearLayout root = new LinearLayout(activity);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(pad, Math.round(8 * d), pad, 0);

        EditText search = new EditText(activity);
        search.setHint(ru ? "Поиск языка (ru, en, de, ar...)" : "Search language (en, ru, de, ar...)");
        search.setTextColor(textColor);
        search.setHintTextColor(subColor);
        search.setSingleLine(true);
        root.addView(search);

        ListView lv = new ListView(activity);
        BaseAdapter adapter = new BaseAdapter() {
            @Override public int getCount() { return filtered.size(); }
            @Override public Object getItem(int pos) { return filtered.get(pos); }
            @Override public long getItemId(int pos) { return pos; }
            @Override
            public View getView(int pos, View convertView, ViewGroup parent) {
                TextView tv = convertView instanceof TextView ? (TextView) convertView : new TextView(activity);
                tv.setPadding(Math.round(8 * d), Math.round(12 * d), Math.round(8 * d), Math.round(12 * d));
                tv.setTextColor(textColor);
                tv.setTextSize(15f);
                tv.setText(filtered.get(pos)[1]);
                return tv;
            }
        };
        lv.setAdapter(adapter);
        root.addView(lv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                Math.round(340 * d)
        ));

        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                String q = s == null ? "" : s.toString().trim().toLowerCase(Locale.US);
                filtered.clear();
                for (String[] entry : allEntries) {
                    if (q.isEmpty()
                            || entry[0].toLowerCase(Locale.US).contains(q)
                            || entry[1].toLowerCase(Locale.US).contains(q)) {
                        filtered.add(entry);
                    }
                }
                adapter.notifyDataSetChanged();
            }
            @Override public void afterTextChanged(Editable s) {}
        });

        final AlertDialog dlg = new AlertDialog.Builder(activity, dialogTheme)
                .setTitle(ru ? "Язык приложения" : "App language")
                .setView(root)
                .setNegativeButton(ru ? "Отмена" : "Cancel", null)
                .create();

        lv.setOnItemClickListener((parent, view, position, id) -> {
            String tag = filtered.get(position)[0];
            dlg.dismiss();
            applyAppLocaleTag(activity, tag);
        });
        dlg.show();
    }

    public static void populateFullPlayerMenu(Object toolbarObj, Activity activity) {
        if (toolbarObj == null || activity == null) return;
        initContext(activity);
        try {
            Method getMenu = toolbarObj.getClass().getMethod("getMenu");
            Object menuObj = getMenu.invoke(toolbarObj);
            if (!(menuObj instanceof Menu)) return;
            Menu menu = (Menu) menuObj;
            if (menu.findItem(0x70101) != null || menu.findItem(0x70108) != null) return;

            final boolean ru = Locale.getDefault().getLanguage().toLowerCase(Locale.US).startsWith("ru");
            final long trackId = currentSessionTrackId;
            final String videoId = trackId > 0L ? YtmTrackStore.getVideoId(trackId) : "";

            if (videoId != null && !videoId.isEmpty()) {
                final String title = (currentTitle == null || currentTitle.isEmpty()) ? videoId : currentTitle;
                final String artist = currentArtist == null ? "" : currentArtist;
                final String thumb = YtmTrackStore.getThumbUrl(trackId);
                final YtmApiClient.YtmItem ytmItem = new YtmApiClient.YtmItem(title, artist, "", "", videoId, thumb);

                addOverflowItem(menu, 0x70101, ru ? "Включить следующим" : "Play next", () -> {
                    YtmTrackStore.enqueueTracks(activity, Collections.singletonList(ytmItem), true);
                    showShortToast(activity, ru ? "Добавлено следующим в очередь" : "Playing next");
                });
                addOverflowItem(menu, 0x70102, ru ? "Добавить в плейлист" : "Add to playlist", () ->
                        maybeHandleFullPlayerPlus(activity, new long[]{trackId}));
                addOverflowItem(menu, 0x70103, ru ? "Поделиться" : "Share", () -> {
                    try {
                        Intent share = new Intent(Intent.ACTION_SEND);
                        share.setType("text/plain");
                        share.putExtra(Intent.EXTRA_TEXT, title + "\nhttps://music.youtube.com/watch?v=" + videoId);
                        activity.startActivity(Intent.createChooser(share, ru ? "Поделиться" : "Share"));
                    } catch (Throwable ignored) {
                    }
                });
                addOverflowItem(menu, 0x70104, ru ? "Включить микс" : "Start mix", () -> {
                    YtmTrackStore.startMixForVideoAsync(activity, videoId);
                    showShortToast(activity, ru ? "Микс добавляется в очередь..." : "Starting mix...");
                });
                addOverflowItem(menu, 0x70105, ru ? "Добавить в очередь" : "Add to queue", () -> {
                    YtmTrackStore.enqueueTracks(activity, Collections.singletonList(ytmItem), false);
                    showShortToast(activity, ru ? "Добавлено в очередь" : "Added to queue");
                });
                addOverflowItem(menu, 0x70106, ru ? "Скачать (офлайн)" : "Download (offline)", () ->
                        showShortToast(activity, ru ? "Офлайн-загрузка треков готовится к следующему этапу"
                                : "Offline track download is coming next"));
                addOverflowItem(menu, 0x70107, ru ? "Очистить очередь" : "Clear queue", () -> {
                    try {
                        Intent closeIntent = new Intent("com.samsung.android.app.music.action.foreground.CLOSE");
                        closeIntent.setComponent(new ComponentName(
                                activity.getPackageName(),
                                "com.samsung.android.app.music.ui.player.service.PlayerService"
                        ));
                        activity.startForegroundService(closeIntent);
                        showShortToast(activity, ru ? "Очередь остановлена" : "Queue cleared");
                    } catch (Throwable ignored) {
                    }
                });
            }

            addOverflowItem(menu, 0x70108, ru ? "Настройки YouTube Music" : "YouTube Music settings", () -> {
                try {
                    activity.startActivity(new Intent(activity, YtmSettingsActivity.class));
                } catch (Throwable ignored) {
                }
            });
        } catch (Throwable ignored) {
        }
    }

    public static boolean isYtmFragmentArgs(Bundle args) {
        return args != null && args.getBoolean(ARG_YTM_TAB, false);
    }

    public static boolean maybeHandleYtmMenuItem(Bundle args, Activity activity, int itemId) {
        if (!isYtmFragmentArgs(args) || activity == null) {
            return false;
        }
        if (itemId == 0x7f0b039b) {
            YtmHomeView.showUnifiedSearchDialog(activity);
            return true;
        }
        return false;
    }

    private static void addOverflowItem(Menu menu, int id, String title, Runnable action) {
        MenuItem mi = menu.add(Menu.NONE, id, Menu.NONE, title);
        mi.setShowAsAction(MenuItem.SHOW_AS_ACTION_NEVER);
        mi.setOnMenuItemClickListener(item -> {
            if (action != null) action.run();
            return true;
        });
    }
}
