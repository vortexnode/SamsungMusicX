package dev.vortexnode.samsungmusicx.extension;

import android.content.ComponentName;
import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.ContentValues;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class YtmTrackStore {

    private static final int CP_ATTRS_DLNA_HTTP = 0x20004;
    private static final int LIST_TYPE_TRACK = 0x110001;
    private static final Pattern DURATION_PATTERN = Pattern.compile("^\\d{1,2}:\\d{2}(:\\d{2})?$");
    private static final String PREFS_TRACKS = "samsungmusicx_ytm_tracks";
    private static final String KEY_LIKED_VIDEOS = "liked_video_ids";
    private static final Set<Long> KNOWN_YTM_IDS = ConcurrentHashMap.newKeySet();
    private static final Map<Long, String> TRACK_VIDEO_MAP = new ConcurrentHashMap<>();
    private static final Map<Long, String> TRACK_THUMB_MAP = new ConcurrentHashMap<>();
    private static final Set<String> LIKED_VIDEO_IDS = ConcurrentHashMap.newKeySet();
    private static final Map<String, Set<String>> PLAYLIST_VIDEO_MAP = new ConcurrentHashMap<>();

    private static volatile String lastError = "";
    private static volatile boolean preloaded = false;
    private static volatile boolean likedLoaded = false;
    private static volatile boolean likedSyncStarted = false;
    private static volatile Context storeAppContext;

    private static final class ExistingRow {
        final long id;
        final String artist;
        final long albumId;

        ExistingRow(long id, String artist, long albumId) {
            this.id = id;
            this.artist = artist == null ? "" : artist;
            this.albumId = albumId;
        }
    }

    private YtmTrackStore() {
    }

    public static String getLastError() {
        return lastError;
    }

    public static boolean isYtmTrackId(long trackId) {
        if (trackId <= 0L) return false;
        if (KNOWN_YTM_IDS.contains(trackId)) return true;
        if (!preloaded) {
            Context app = YtmStreamProxy.getAppContext();
            if (app != null) {
                preloadKnownIds(app);
                return KNOWN_YTM_IDS.contains(trackId);
            }
        }
        return false;
    }

    public static String getVideoId(long trackId) {
        if (trackId <= 0L) return "";
        String v = TRACK_VIDEO_MAP.get(trackId);
        if (v != null && !v.isEmpty()) return v;
        if (!preloaded) {
            Context app = storeAppContext != null ? storeAppContext : YtmStreamProxy.getAppContext();
            if (app != null) preloadKnownIds(app);
            v = TRACK_VIDEO_MAP.get(trackId);
            if (v != null && !v.isEmpty()) return v;
        }
        Context ctx = storeAppContext != null ? storeAppContext : YtmStreamProxy.getAppContext();
        if (ctx != null) {
            v = ctx.getSharedPreferences(PREFS_TRACKS, Context.MODE_PRIVATE).getString("v_" + trackId, "");
            if (v != null && !v.isEmpty()) {
                TRACK_VIDEO_MAP.put(trackId, v);
                KNOWN_YTM_IDS.add(trackId);
                return v;
            }
        }
        return "";
    }

    public static String getThumbUrl(long trackId) {
        if (trackId <= 0L) return "";
        String t = TRACK_THUMB_MAP.get(trackId);
        if (t != null && !t.isEmpty()) return t;
        Context ctx = storeAppContext != null ? storeAppContext : YtmStreamProxy.getAppContext();
        if (ctx != null) {
            t = ctx.getSharedPreferences(PREFS_TRACKS, Context.MODE_PRIVATE).getString("t_" + trackId, "");
            if (t != null && !t.isEmpty()) {
                TRACK_THUMB_MAP.put(trackId, t);
                return t;
            }
        }
        return "";
    }

    private static void rememberTrackMeta(Context ctx, long id, YtmApiClient.YtmItem item) {
        if (id <= 0L || item == null) return;
        KNOWN_YTM_IDS.add(id);
        if (item.videoId != null && !item.videoId.isEmpty()) {
            TRACK_VIDEO_MAP.put(id, item.videoId);
        }
        String rawThumb = item.thumbUrl;
                if ((rawThumb == null || rawThumb.isEmpty()) && !item.videoId.isEmpty()) {
                    rawThumb = "https://i.ytimg.com/vi/" + item.videoId + "/hqdefault.jpg";
                }
                String thumb = upgradeThumbUrl(rawThumb);
        if (!thumb.isEmpty()) {
            TRACK_THUMB_MAP.put(id, thumb);
        }
        if (ctx != null) {
            SharedPreferences.Editor ed = ctx.getSharedPreferences(PREFS_TRACKS, Context.MODE_PRIVATE).edit();
            if (item.videoId != null && !item.videoId.isEmpty()) ed.putString("v_" + id, item.videoId);
            if (!thumb.isEmpty()) ed.putString("t_" + id, thumb);
            ed.apply();
        }
    }

    public static void preloadKnownIds(Context context) {
        if (context == null || preloaded) return;
        Context app = context.getApplicationContext();
        storeAppContext = app;
        Uri queryAllUri = Uri.parse("content://" + app.getPackageName() + "/audio/media/all");
        try (Cursor c = app.getContentResolver().query(
                queryAllUri,
                new String[]{"_id", "source_id"},
                "cp_attrs=? AND source_id LIKE 'ytm:%'",
                new String[]{String.valueOf(CP_ATTRS_DLNA_HTTP)},
                null
        )) {
            if (c != null) {
                while (c.moveToNext()) {
                    long id = c.getLong(0);
                    String sid = c.getString(1);
                    if (id > 0L) {
                        KNOWN_YTM_IDS.add(id);
                        if (sid != null && sid.startsWith("ytm:") && sid.length() > 4) {
                            TRACK_VIDEO_MAP.put(id, sid.substring(4));
                        }
                    }
                }
            }
            preloaded = true;
        } catch (Throwable ignored) {
        }
    }

    public static void playSingleTrack(Context context, YtmApiClient.YtmItem item) {
        playSingleTrack(context, item, false);
    }

    public static void playSingleTrack(Context context, YtmApiClient.YtmItem item, boolean startMix) {
        if (context == null || item == null || item.videoId.isEmpty()) return;
        playTracks(context, Collections.singletonList(item), "YouTube Music", 0);
        if (startMix || YtmSettingsStore.isDynamicQueueEnabled(context)) {
            expandDynamicQueueAsync(context.getApplicationContext(), item.videoId);
        }
    }

    public static void startMixForVideoAsync(Context context, String seedVideoId) {
        if (context == null || seedVideoId == null || seedVideoId.isEmpty()) return;
        expandDynamicQueueAsync(context.getApplicationContext(), seedVideoId);
    }

    public static void enqueueTracks(Context context, List<YtmApiClient.YtmItem> items, boolean playNext) {
        if (context == null || items == null || items.isEmpty()) return;
        final Context app = context.getApplicationContext();
        final List<YtmApiClient.YtmItem> copy = new ArrayList<>(items);
        new Thread(() -> {
            try {
                YtmStreamProxy.ensureStarted(app);
                ContentResolver cr = app.getContentResolver();
                Uri queryAllUri = Uri.parse("content://" + app.getPackageName() + "/audio/media/all");
                Uri insertUri = Uri.parse("content://" + app.getPackageName() + "/audio/media");
                Uri dlnaArtUri = Uri.parse("content://" + app.getPackageName() + ".dlna/dlna_album_art");
                Map<String, ExistingRow> existing = loadExistingYtmRows(cr, queryAllUri);
                Map<Long, Integer> albumCounts = countAlbumIds(existing);
                List<Long> ids = new ArrayList<>(Math.min(copy.size(), 50));
                for (int i = 0; i < copy.size() && ids.size() < 50; i++) {
                    YtmApiClient.YtmItem item = copy.get(i);
                    if (item == null || item.videoId == null || item.videoId.isEmpty()) continue;
                    long id = ensureSingleTrack(cr, queryAllUri, insertUri, dlnaArtUri, existing, albumCounts, item, "YouTube Music");
                    if (id > 0L) {
                        rememberTrackMeta(app, id, item);
                        ids.add(id);
                    }
                }
                if (ids.isEmpty()) return;
                long[] arr = new long[ids.size()];
                for (int i = 0; i < ids.size(); i++) arr[i] = ids.get(i);

                Bundle args = new Bundle();
                args.putInt("value_1", playNext ? 3 : 4);
                args.putInt("value_2", 0);
                args.putLongArray("value_3", arr);
                args.putBoolean("value_4", false);
                args.putInt("value_5", 0);
                args.putBundle("value_6", new Bundle());

                Intent intent = new Intent("com.samsung.android.app.music.core.action.foreground.ENQUEUE");
                intent.setComponent(new ComponentName(
                        app.getPackageName(),
                        "com.samsung.android.app.music.ui.player.service.PlayerService"
                ));
                intent.putExtra("args", args);
                app.startForegroundService(intent);
            } catch (Throwable ignored) {
            }
        }, "YtmEnqueue").start();
    }

    private static void expandDynamicQueueAsync(Context app, String seedVideoId) {
        if (app == null || seedVideoId == null || seedVideoId.isEmpty()) return;
        new Thread(() -> {
            try {
                Thread.sleep(700L);
                List<YtmApiClient.YtmItem> radio = YtmApiClient.fetchRadioQueue(app, seedVideoId);
                if (radio == null || radio.isEmpty()) return;
                ContentResolver cr = app.getContentResolver();
                Uri queryAllUri = Uri.parse("content://" + app.getPackageName() + "/audio/media/all");
                Uri insertUri = Uri.parse("content://" + app.getPackageName() + "/audio/media");
                Uri dlnaArtUri = Uri.parse("content://" + app.getPackageName() + ".dlna/dlna_album_art");
                Map<String, ExistingRow> existing = loadExistingYtmRows(cr, queryAllUri);
                Map<Long, Integer> albumCounts = countAlbumIds(existing);
                List<Long> ids = new ArrayList<>(radio.size());
                for (int i = 0; i < radio.size() && ids.size() < 15; i++) {
                    YtmApiClient.YtmItem r = radio.get(i);
                    if (r == null || r.videoId == null || r.videoId.isEmpty()) continue;
                    long id = ensureSingleTrack(cr, queryAllUri, insertUri, dlnaArtUri, existing, albumCounts, r, "YouTube Music");
                    if (id > 0L) {
                        rememberTrackMeta(app, id, r);
                        ids.add(id);
                    }
                }
                if (ids.isEmpty()) return;
                long[] arr = new long[ids.size()];
                for (int i = 0; i < ids.size(); i++) arr[i] = ids.get(i);

                Bundle args = new Bundle();
                args.putInt("value_1", 4);
                args.putInt("value_2", 0);
                args.putLongArray("value_3", arr);
                args.putBoolean("value_4", false);
                args.putInt("value_5", 0);
                args.putBundle("value_6", new Bundle());

                Intent intent = new Intent("com.samsung.android.app.music.core.action.foreground.ENQUEUE");
                intent.setComponent(new ComponentName(
                        app.getPackageName(),
                        "com.samsung.android.app.music.ui.player.service.PlayerService"
                ));
                intent.putExtra("args", args);
                app.startForegroundService(intent);
            } catch (Throwable ignored) {
            }
        }).start();
    }

    public static long ensureTrack(Context context, YtmApiClient.YtmItem item, String albumTitle) {
        if (context == null || item == null || item.videoId == null || item.videoId.isEmpty()) {
            return -1L;
        }
        Context app = context.getApplicationContext();
        YtmStreamProxy.ensureStarted(app);
        ContentResolver cr = app.getContentResolver();
        Uri queryAllUri = Uri.parse("content://" + app.getPackageName() + "/audio/media/all");
        Uri insertUri = Uri.parse("content://" + app.getPackageName() + "/audio/media");
        Uri dlnaArtUri = Uri.parse("content://" + app.getPackageName() + ".dlna/dlna_album_art");
        Map<String, ExistingRow> existing = loadExistingYtmRows(cr, queryAllUri);
        Map<Long, Integer> albumCounts = countAlbumIds(existing);
        storeAppContext = app;
        long tid = ensureSingleTrack(cr, queryAllUri, insertUri, dlnaArtUri, existing, albumCounts, item, albumTitle);
        rememberTrackMeta(app, tid, item);
        return tid;
    }

    public static int playTracks(
            Context context,
            List<YtmApiClient.YtmItem> items,
            String albumTitle,
            int startIndex
    ) {
        lastError = "";
        if (context == null || items == null || items.isEmpty()) {
            lastError = "empty_items";
            return 0;
        }
        Context app = context.getApplicationContext();
        storeAppContext = app;
        YtmStreamProxy.ensureStarted(app);

        ContentResolver cr = app.getContentResolver();
        Uri queryAllUri = Uri.parse("content://" + app.getPackageName() + "/audio/media/all");
        Uri insertUri = Uri.parse("content://" + app.getPackageName() + "/audio/media");
        Uri dlnaArtUri = Uri.parse("content://" + app.getPackageName() + ".dlna/dlna_album_art");
        Map<String, ExistingRow> existing = loadExistingYtmRows(cr, queryAllUri);
        Map<Long, Integer> albumCounts = countAlbumIds(existing);

        if (startIndex >= 0 && startIndex < items.size()) {
            YtmApiClient.YtmItem target = items.get(startIndex);
            if (target != null && target.videoId != null && !target.videoId.isEmpty()) {
                final String targetVid = target.videoId;
                new Thread(() -> YtmStreamProxy.preResolve(targetVid)).start();
            }
        }

        List<Long> ids = new ArrayList<>(items.size());
        int mappedStart = 0;
        int windowStart = Math.max(0, startIndex - 25);
        int windowEnd = Math.min(items.size(), startIndex + 75);
        for (int i = 0; i < items.size(); i++) {
            YtmApiClient.YtmItem item = items.get(i);
            if (item == null || item.videoId == null || item.videoId.isEmpty()) continue;
            if (i == startIndex) {
                mappedStart = ids.size();
            }
            ExistingRow cached = existing.get("ytm:" + item.videoId);
            long id;
            if (i == startIndex) {
                id = ensureSingleTrack(cr, queryAllUri, insertUri, dlnaArtUri, existing, albumCounts, item, albumTitle);
            } else if (cached != null && cached.id > 0L) {
                id = cached.id;
            } else if (i >= windowStart && i < windowEnd) {
                id = ensureSingleTrack(cr, queryAllUri, insertUri, dlnaArtUri, existing, albumCounts, item, albumTitle);
            } else {
                continue;
            }
            if (id > 0L) {
                rememberTrackMeta(app, id, item);
                ids.add(id);
            }
        }
        if (ids.isEmpty()) return 0;
        if (mappedStart < 0 || mappedStart >= ids.size()) {
            mappedStart = 0;
        }

        long[] arr = new long[ids.size()];
        for (int i = 0; i < ids.size(); i++) {
            arr[i] = ids.get(i);
        }

        Bundle args = new Bundle();
        args.putInt("value_1", LIST_TYPE_TRACK);
        args.putInt("value_2", 0);
        args.putLongArray("value_3", arr);
        args.putInt("value_4", mappedStart);
        args.putBoolean("value_5", true);
        args.putBundle("value_6", new Bundle());
        args.putLong("value_7", 0L);

        Intent intent = new Intent("com.samsung.android.app.music.core.action.foreground.PLAY_LIST");
        intent.setComponent(new ComponentName(
                app.getPackageName(),
                "com.samsung.android.app.music.ui.player.service.PlayerService"
        ));
        intent.putExtra("args", args);
        app.startForegroundService(intent);
        return arr.length;
    }

    private static long ensureSingleTrack(
            ContentResolver cr,
            Uri queryAllUri,
            Uri insertUri,
            Uri dlnaArtUri,
            Map<String, ExistingRow> existing,
            Map<Long, Integer> albumCounts,
            YtmApiClient.YtmItem item,
            String albumTitle
    ) {
        String sourceId = "ytm:" + item.videoId;
        String parsedArtist = extractArtist(item.subtitle);
        ExistingRow cached = existing.get(sourceId);
        if (cached != null && cached.id > 0L) {
            boolean staleArtist = "YouTube Music".equals(cached.artist) && !"YouTube Music".equals(parsedArtist);
            Integer albCnt = albumCounts.get(cached.albumId);
            boolean sharedAlbum = cached.albumId <= 0L || (albCnt != null && albCnt > 1);
            if (staleArtist || sharedAlbum) {
                int deleted = 0;
                try {
                    deleted = cr.delete(insertUri, "_id=?", new String[]{String.valueOf(cached.id)});
                } catch (Throwable ignored) {
                }
                if (deleted > 0) {
                    existing.remove(sourceId);
                    cached = null;
                } else {
                    updateTrackInPlace(cr, queryAllUri, cached.id, item, albumTitle, parsedArtist);
                    long refreshedAlbumId = queryAlbumId(cr, queryAllUri, cached.id);
                    if (refreshedAlbumId > 0L) {
                        cached = new ExistingRow(cached.id, parsedArtist, refreshedAlbumId);
                        existing.put(sourceId, cached);
                    }
                }
            }
        }

        long id;
        long albumId = -1L;
        if (cached != null && cached.id > 0L) {
            id = cached.id;
            albumId = cached.albumId;
        } else {
            id = insertTrack(cr, queryAllUri, insertUri, item, albumTitle, parsedArtist);
            if (id > 0L) {
                albumId = queryAlbumId(cr, queryAllUri, id);
                existing.put(sourceId, new ExistingRow(id, parsedArtist, albumId));
            }
        }

        if (id > 0L) {
            KNOWN_YTM_IDS.add(id);
            if (albumId > 0L && item.thumbUrl != null && !item.thumbUrl.isEmpty()) {
                upsertDlnaAlbumArt(cr, dlnaArtUri, albumId, upgradeThumbUrl(item.thumbUrl));
            }
        }
        return id;
    }

    private static Map<String, ExistingRow> loadExistingYtmRows(ContentResolver cr, Uri queryAllUri) {
        Map<String, ExistingRow> map = new HashMap<>();
        try (Cursor c = cr.query(
                queryAllUri,
                new String[]{"_id", "source_id", "artist", "album_id"},
                "cp_attrs=? AND source_id LIKE 'ytm:%'",
                new String[]{String.valueOf(CP_ATTRS_DLNA_HTTP)},
                null
        )) {
            if (c != null) {
                while (c.moveToNext()) {
                    long id = c.getLong(0);
                    String sid = c.getString(1);
                    String artist = c.getString(2);
                    long albumId = c.getLong(3);
                    if (id > 0L && sid != null && !sid.isEmpty()) {
                        KNOWN_YTM_IDS.add(id);
                        map.put(sid, new ExistingRow(id, artist, albumId));
                    }
                }
            }
            preloaded = true;
        } catch (Throwable ignored) {
        }
        return map;
    }

    private static Map<Long, Integer> countAlbumIds(Map<String, ExistingRow> existing) {
        Map<Long, Integer> counts = new HashMap<>();
        for (ExistingRow row : existing.values()) {
            if (row.albumId > 0L) {
                Integer cur = counts.get(row.albumId);
                counts.put(row.albumId, cur == null ? 1 : cur + 1);
            }
        }
        return counts;
    }

    private static long queryAlbumId(ContentResolver cr, Uri queryAllUri, long trackId) {
        try (Cursor c = cr.query(
                queryAllUri,
                new String[]{"album_id"},
                "_id=?",
                new String[]{String.valueOf(trackId)},
                null
        )) {
            if (c != null && c.moveToFirst()) {
                return c.getLong(0);
            }
        } catch (Throwable ignored) {
        }
        return -1L;
    }

    private static void upsertDlnaAlbumArt(ContentResolver cr, Uri dlnaArtUri, long albumId, String thumbUrl) {
        if (albumId <= 0L || thumbUrl == null || thumbUrl.isEmpty()) return;
        try {
            ContentValues cv = new ContentValues();
            cv.put("album_id", albumId);
            cv.put("album_art", thumbUrl);
            cr.insert(dlnaArtUri, cv);
        } catch (Throwable ignored) {
        }
    }

    private static void updateTrackInPlace(
            ContentResolver cr,
            Uri queryAllUri,
            long trackId,
            YtmApiClient.YtmItem item,
            String albumTitle,
            String artist
    ) {
        String title = (item.title == null || item.title.isEmpty()) ? item.videoId : item.title;
        String finalArtist = (artist == null || artist.isEmpty()) ? "YouTube Music" : artist;
        String album = (albumTitle == null || albumTitle.isEmpty()) ? finalArtist : albumTitle;
        long durationMs = extractDurationMs(item.subtitle);

        ContentValues cv = new ContentValues();
        cv.put("cp_attrs", CP_ATTRS_DLNA_HTTP);
        cv.put("title", title);
        cv.put("_display_name", title);
        cv.put("artist", finalArtist);
        cv.put("album", album);
        cv.put("source_artist_id", "ytm_artist:" + finalArtist);
        cv.put("source_album_id", "ytm_album:" + item.videoId);
        if (durationMs > 0L) {
            cv.put("duration", durationMs);
        }
        try {
            cr.update(queryAllUri, cv, "_id=?", new String[]{String.valueOf(trackId)});
        } catch (Throwable ignored) {
        }
    }

    private static long insertTrack(
            ContentResolver cr,
            Uri queryAllUri,
            Uri insertUri,
            YtmApiClient.YtmItem item,
            String albumTitle,
            String artist
    ) {
        String sourceId = "ytm:" + item.videoId;
        String dataUri = "ytm://" + item.videoId;
        String title = (item.title == null || item.title.isEmpty()) ? item.videoId : item.title;
        String finalArtist = (artist == null || artist.isEmpty()) ? "YouTube Music" : artist;
        String album = (albumTitle == null || albumTitle.isEmpty()) ? finalArtist : albumTitle;
        long durationMs = extractDurationMs(item.subtitle);

        ContentValues cv = new ContentValues();
        cv.put("source_id", sourceId);
        cv.put("source_artist_id", "ytm_artist:" + finalArtist);
        cv.put("source_album_id", "ytm_album:" + item.videoId);
        cv.put("cp_attrs", CP_ATTRS_DLNA_HTTP);
        cv.put("_data", dataUri);
        cv.put("title", title);
        cv.put("_display_name", title);
        cv.put("artist", finalArtist);
        cv.put("album", album);
        cv.put("mime_type", "audio/mp4");
        cv.put("is_music", 1);
        cv.put("duration", durationMs);

        try {
            Uri inserted = cr.insert(insertUri, cv);
            if (inserted != null) {
                return ContentUris.parseId(inserted);
            }
            try (Cursor c = cr.query(
                    queryAllUri,
                    new String[]{"_id"},
                    "source_id=? OR _data=?",
                    new String[]{sourceId, dataUri},
                    null
            )) {
                if (c != null && c.moveToFirst()) {
                    long existingId = c.getLong(0);
                    if (existingId > 0L) {
                        updateTrackInPlace(cr, queryAllUri, existingId, item, albumTitle, finalArtist);
                        return existingId;
                    }
                }
            } catch (Throwable ignored) {
            }
            if (lastError.isEmpty()) lastError = "insert_null";
        } catch (Throwable t) {
            if (lastError.isEmpty()) lastError = t.getClass().getSimpleName() + ": " + t.getMessage();
        }
        return -1L;
    }

    public static String extractArtist(String subtitle) {
        if (subtitle == null || subtitle.trim().isEmpty()) return "YouTube Music";
        String[] parts = subtitle.split("[\u2022\u00B7]");
        for (String raw : parts) {
            String p = raw.trim();
            if (p.isEmpty()) continue;
            if (DURATION_PATTERN.matcher(p).matches()) continue;
            if (isTypeOrMetaToken(p)) continue;
            return p;
        }
        return "YouTube Music";
    }

    private static boolean isTypeOrMetaToken(String raw) {
        String low = raw.toLowerCase(Locale.ROOT).trim();
        if (low.equals("song") || low.equals("песня")
                || low.equals("video") || low.equals("видео")
                || low.equals("track") || low.equals("трек")
                || low.equals("single") || low.equals("сингл")
                || low.equals("ep")
                || low.equals("album") || low.equals("альбом")
                || low.equals("podcast") || low.equals("подкаст")
                || low.equals("episode") || low.equals("эпизод")
                || low.equals("playlist") || low.equals("плейлист")) {
            return true;
        }
        return low.contains("просмотр") || low.contains("views") || low.contains("прослуш") || low.contains("plays");
    }

    private static long extractDurationMs(String subtitle) {
        if (subtitle == null || subtitle.trim().isEmpty()) return 0L;
        String[] parts = subtitle.split("[\u2022\u00B7]");
        for (String raw : parts) {
            String p = raw.trim();
            if (DURATION_PATTERN.matcher(p).matches()) {
                String[] segs = p.split(":");
                try {
                    long sec = 0L;
                    for (String s : segs) {
                        sec = sec * 60L + Long.parseLong(s);
                    }
                    return sec * 1000L;
                } catch (NumberFormatException ignored) {
                }
            }
        }
        return 0L;
    }

    private static String upgradeThumbUrl(String url) {
        if (url == null || url.isEmpty()) return "";
        if (url.contains("googleusercontent.com") && url.contains("=w")) {
            return url.replaceAll("=w\\d+-h\\d+[^&]*", "=w544-h544-l90-rj");
        }
        return url;
    }

    public static boolean isVideoLiked(Context context, String videoId) {
        if (videoId == null || videoId.isEmpty()) return false;
        ensureLikedLoaded(context);
        return LIKED_VIDEO_IDS.contains(videoId);
    }

    public static void setVideoLiked(Context context, String videoId, boolean liked) {
        if (videoId == null || videoId.isEmpty()) return;
        ensureLikedLoaded(context);
        if (liked) {
            LIKED_VIDEO_IDS.add(videoId);
        } else {
            LIKED_VIDEO_IDS.remove(videoId);
        }
        persistLikedSet(context);
    }

    public static void mergeLikedVideos(Context context, List<YtmApiClient.YtmItem> items) {
        if (items == null || items.isEmpty()) return;
        ensureLikedLoaded(context);
        boolean changed = false;
        for (YtmApiClient.YtmItem item : items) {
            if (item != null && !item.videoId.isEmpty()) {
                if (LIKED_VIDEO_IDS.add(item.videoId)) {
                    changed = true;
                }
            }
        }
        if (changed) {
            persistLikedSet(context);
        }
    }

    public static void ensureLikedSyncedAsync(Context context) {
        if (context == null) return;
        final Context app = context.getApplicationContext();
        storeAppContext = app;
        ensureLikedLoaded(app);
        if (likedSyncStarted || !YtmAuthStore.isLoggedIn(app)) return;
        likedSyncStarted = true;
        new Thread(() -> {
            try {
                YtmApiClient.YtmPlaylistResult res = YtmApiClient.fetchPlaylistOrAlbum(app, "LM");
                if (res != null && res.tracks != null && !res.tracks.isEmpty()) {
                    Set<String> fresh = new HashSet<>();
                    for (YtmApiClient.YtmItem item : res.tracks) {
                        if (item != null && !item.videoId.isEmpty()) {
                            fresh.add(item.videoId);
                        }
                    }
                    if (!fresh.isEmpty()) {
                        LIKED_VIDEO_IDS.clear();
                        LIKED_VIDEO_IDS.addAll(fresh);
                        persistLikedSet(app);
                    }
                }
            } catch (Throwable ignored) {
            }
        }, "YtmLikedSync").start();
    }

    private static void ensureLikedLoaded(Context context) {
        if (likedLoaded) return;
        Context app = context != null ? context.getApplicationContext() : storeAppContext;
        if (app == null) return;
        likedLoaded = true;
        try {
            SharedPreferences prefs = app.getSharedPreferences(PREFS_TRACKS, Context.MODE_PRIVATE);
            Set<String> saved = prefs.getStringSet(KEY_LIKED_VIDEOS, null);
            if (saved != null) {
                LIKED_VIDEO_IDS.addAll(saved);
            }
        } catch (Throwable ignored) {
        }
    }

    private static void persistLikedSet(Context context) {
        Context app = context != null ? context.getApplicationContext() : storeAppContext;
        if (app == null) return;
        try {
            app.getSharedPreferences(PREFS_TRACKS, Context.MODE_PRIVATE)
                    .edit()
                    .putStringSet(KEY_LIKED_VIDEOS, new HashSet<>(LIKED_VIDEO_IDS))
                    .apply();
        } catch (Throwable ignored) {
        }
    }

    public static boolean hasPlaylistCache(Context context, String browseId) {
        if (browseId == null || browseId.isEmpty()) return false;
        if (PLAYLIST_VIDEO_MAP.containsKey(browseId)) return true;
        Context app = context != null ? context.getApplicationContext() : storeAppContext;
        if (app == null) return false;
        try {
            SharedPreferences prefs = app.getSharedPreferences(PREFS_TRACKS, Context.MODE_PRIVATE);
            return prefs.contains("pl_tracks_" + browseId);
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static boolean isVideoInPlaylist(Context context, String browseId, String videoId) {
        if (browseId == null || browseId.isEmpty() || videoId == null || videoId.isEmpty()) {
            return false;
        }
        if ("LM".equals(browseId) || "VLLM".equals(browseId) || "FEmusic_liked_videos".equals(browseId)) {
            if (isVideoLiked(context, videoId)) return true;
        }
        Set<String> set = getOrLoadPlaylistSet(context, browseId);
        return set != null && set.contains(videoId);
    }

    public static void recordPlaylistTracks(Context context, String browseId, List<YtmApiClient.YtmItem> tracks) {
        if (browseId == null || browseId.isEmpty() || tracks == null) return;
        Set<String> set = ConcurrentHashMap.newKeySet();
        for (YtmApiClient.YtmItem t : tracks) {
            if (t != null && !t.videoId.isEmpty()) {
                set.add(t.videoId);
            }
        }
        PLAYLIST_VIDEO_MAP.put(browseId, set);
        persistPlaylistSet(context, browseId, set);
    }

    public static void addVideoToPlaylistCache(Context context, String browseId, String videoId) {
        if (browseId == null || browseId.isEmpty() || videoId == null || videoId.isEmpty()) return;
        Set<String> set = getOrLoadPlaylistSet(context, browseId);
        if (set == null) {
            set = ConcurrentHashMap.newKeySet();
            PLAYLIST_VIDEO_MAP.put(browseId, set);
        }
        if (set.add(videoId)) {
            persistPlaylistSet(context, browseId, set);
        }
    }

    private static Set<String> getOrLoadPlaylistSet(Context context, String browseId) {
        Set<String> cached = PLAYLIST_VIDEO_MAP.get(browseId);
        if (cached != null) return cached;
        Context app = context != null ? context.getApplicationContext() : storeAppContext;
        if (app == null) return null;
        try {
            SharedPreferences prefs = app.getSharedPreferences(PREFS_TRACKS, Context.MODE_PRIVATE);
            Set<String> saved = prefs.getStringSet("pl_tracks_" + browseId, null);
            if (saved != null) {
                Set<String> set = ConcurrentHashMap.newKeySet();
                set.addAll(saved);
                PLAYLIST_VIDEO_MAP.put(browseId, set);
                return set;
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private static void persistPlaylistSet(Context context, String browseId, Set<String> set) {
        Context app = context != null ? context.getApplicationContext() : storeAppContext;
        if (app == null) return;
        try {
            app.getSharedPreferences(PREFS_TRACKS, Context.MODE_PRIVATE)
                    .edit()
                    .putStringSet("pl_tracks_" + browseId, new HashSet<>(set))
                    .apply();
        } catch (Throwable ignored) {
        }
    }
}
