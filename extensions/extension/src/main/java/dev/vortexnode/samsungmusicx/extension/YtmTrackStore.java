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
import java.util.List;
import java.util.Map;

public final class YtmTrackStore {

    private static final int CP_ATTRS_DLNA_HTTP = 0x20004;
    private static volatile String lastError = "";
    private static final int LIST_TYPE_TRACK = 0x110001;

    private YtmTrackStore() {
    }

    public static String getLastError() {
        return lastError;
    }

    public static void playSingleTrack(Context context, YtmApiClient.YtmItem item) {
        if (context == null || item == null || item.videoId.isEmpty()) return;
        playTracks(context, Collections.singletonList(item), "YouTube Music", 0);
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
        Map<String, Long> existingIds = loadExistingYtmIds(cr, queryAllUri);

        List<Long> ids = new ArrayList<>(items.size());
        int mappedStart = 0;
        for (int i = 0; i < items.size(); i++) {
            YtmApiClient.YtmItem item = items.get(i);
            if (item == null || item.videoId == null || item.videoId.isEmpty()) continue;
            if (i == startIndex) {
                mappedStart = ids.size();
            }
            String sourceId = "ytm:" + item.videoId;
            Long cachedId = existingIds.get(sourceId);
            long id = (cachedId != null && cachedId > 0)
                    ? cachedId
                    : insertTrack(cr, insertUri, item, albumTitle);
            if (id > 0) {
                existingIds.put(sourceId, id);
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
        args.putBoolean("value_5", false);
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

    private static Map<String, Long> loadExistingYtmIds(ContentResolver cr, Uri queryAllUri) {
        Map<String, Long> map = new HashMap<>();
        try (Cursor c = cr.query(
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
                    if (id > 0 && sid != null && !sid.isEmpty()) {
                        map.put(sid, id);
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return map;
    }

    private static long insertTrack(
            ContentResolver cr,
            Uri insertUri,
            YtmApiClient.YtmItem item,
            String albumTitle
    ) {
        String sourceId = "ytm:" + item.videoId;
        String dataUri = "ytm://" + item.videoId;
        String title = (item.title == null || item.title.isEmpty()) ? item.videoId : item.title;
        String artist = extractArtist(item.subtitle);
        String album = (albumTitle == null || albumTitle.isEmpty()) ? "YouTube Music" : albumTitle;

        ContentValues cv = new ContentValues();
        cv.put("source_id", sourceId);
        cv.put("cp_attrs", CP_ATTRS_DLNA_HTTP);
        cv.put("_data", dataUri);
        cv.put("title", title);
        cv.put("_display_name", title);
        cv.put("artist", artist);
        cv.put("album", album);
        cv.put("mime_type", "audio/mp4");
        cv.put("is_music", 1);
        cv.put("duration", 0L);

        try {
            Uri inserted = cr.insert(insertUri, cv);
            if (inserted != null) {
                return ContentUris.parseId(inserted);
            }
            if (lastError.isEmpty()) lastError = "insert_null";
        } catch (Throwable t) {
            if (lastError.isEmpty()) lastError = t.getClass().getSimpleName() + ": " + t.getMessage();
        }
        return -1L;
    }

    private static String extractArtist(String subtitle) {
        if (subtitle == null || subtitle.trim().isEmpty()) return "YouTube Music";
        String s = subtitle.trim();
        int bullet = s.indexOf('\u2022');
        if (bullet > 0) {
            s = s.substring(0, bullet).trim();
        }
        return s.isEmpty() ? "YouTube Music" : s;
    }
}
