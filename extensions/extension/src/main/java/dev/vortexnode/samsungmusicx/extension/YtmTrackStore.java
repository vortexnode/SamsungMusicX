package dev.vortexnode.samsungmusicx.extension;

import android.content.ComponentName;
import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.ContentValues;
import android.content.Context;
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
    private static final Set<Long> KNOWN_YTM_IDS = ConcurrentHashMap.newKeySet();

    private static volatile String lastError = "";
    private static volatile boolean preloaded = false;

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

    public static void preloadKnownIds(Context context) {
        if (context == null || preloaded) return;
        Context app = context.getApplicationContext();
        Uri queryAllUri = Uri.parse("content://" + app.getPackageName() + "/audio/media/all");
        try (Cursor c = app.getContentResolver().query(
                queryAllUri,
                new String[]{"_id"},
                "cp_attrs=? AND source_id LIKE 'ytm:%'",
                new String[]{String.valueOf(CP_ATTRS_DLNA_HTTP)},
                null
        )) {
            if (c != null) {
                while (c.moveToNext()) {
                    long id = c.getLong(0);
                    if (id > 0L) {
                        KNOWN_YTM_IDS.add(id);
                    }
                }
            }
            preloaded = true;
        } catch (Throwable ignored) {
        }
    }

    public static void playSingleTrack(Context context, YtmApiClient.YtmItem item) {
        if (context == null || item == null || item.videoId.isEmpty()) return;
        playTracks(context, Collections.singletonList(item), "YouTube Music", 0);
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
        return ensureSingleTrack(cr, queryAllUri, insertUri, dlnaArtUri, existing, albumCounts, item, albumTitle);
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
        YtmStreamProxy.ensureStarted(app);

        ContentResolver cr = app.getContentResolver();
        Uri queryAllUri = Uri.parse("content://" + app.getPackageName() + "/audio/media/all");
        Uri insertUri = Uri.parse("content://" + app.getPackageName() + "/audio/media");
        Uri dlnaArtUri = Uri.parse("content://" + app.getPackageName() + ".dlna/dlna_album_art");
        Map<String, ExistingRow> existing = loadExistingYtmRows(cr, queryAllUri);
        Map<Long, Integer> albumCounts = countAlbumIds(existing);

        List<Long> ids = new ArrayList<>(items.size());
        int mappedStart = 0;
        for (int i = 0; i < items.size(); i++) {
            YtmApiClient.YtmItem item = items.get(i);
            if (item == null || item.videoId == null || item.videoId.isEmpty()) continue;
            if (i == startIndex) {
                mappedStart = ids.size();
            }
            long id = ensureSingleTrack(cr, queryAllUri, insertUri, dlnaArtUri, existing, albumCounts, item, albumTitle);
            if (id > 0L) {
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
        args.putInt("value_2", mappedStart);
        args.putLongArray("value_3", arr);
        args.putInt("value_4", 0);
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
            cr.delete(dlnaArtUri, "album_id=?", new String[]{String.valueOf(albumId)});
        } catch (Throwable ignored) {
        }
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
}
