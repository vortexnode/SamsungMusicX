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
import java.util.List;

public final class YtmTrackStore {

    private static final long CP_ATTRS_DLNA_HTTP = 0x20004L;
    private static final int LIST_TYPE_TRACK = 0x110001;

    private YtmTrackStore() {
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
        if (context == null || items == null || items.isEmpty()) return 0;
        Context app = context.getApplicationContext();
        YtmStreamProxy.ensureStarted(app);

        List<Long> ids = new ArrayList<>();
        int mappedStart = 0;
        for (int i = 0; i < items.size(); i++) {
            YtmApiClient.YtmItem item = items.get(i);
            if (item == null || item.videoId == null || item.videoId.isEmpty()) continue;
            if (i == startIndex) {
                mappedStart = ids.size();
            }
            long id = upsertTrack(app, item, albumTitle);
            if (id > 0) {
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

    private static long upsertTrack(Context context, YtmApiClient.YtmItem item, String albumTitle) {
        ContentResolver cr = context.getContentResolver();
        Uri mediaUri = Uri.parse("content://" + context.getPackageName() + "/audio/media");
        String sourceId = "ytm:" + item.videoId;
        String dataUri = "ytm://" + item.videoId;

        try (Cursor c = cr.query(
                mediaUri,
                new String[]{"_id"},
                "source_id=? AND cp_attrs=?",
                new String[]{sourceId, String.valueOf(CP_ATTRS_DLNA_HTTP)},
                null
        )) {
            if (c != null && c.moveToFirst()) {
                long existingId = c.getLong(0);
                if (existingId > 0) {
                    return existingId;
                }
            }
        } catch (Throwable ignored) {
        }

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
        cv.put("album_id", 0L);
        cv.put("artist_id", 0L);
        cv.put("virtual_state", 0);

        try {
            Uri inserted = cr.insert(mediaUri, cv);
            if (inserted != null) {
                return ContentUris.parseId(inserted);
            }
        } catch (Throwable ignored) {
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
