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
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public final class MusicImporter {

    public static final int TARGET_PLAYLIST = 0;
    public static final int TARGET_FAVORITE_TRACKS = 1;
    public static final int TARGET_FAVORITE_ALBUMS = 2;
    public static final int TARGET_QUEUE = 3;

    private static final int FAVORITE_TYPE_ALBUM = 0x10002;
    private static final long CP_ATTRS_LOCAL = 0x10001L;
    private static final int LIST_TYPE_TRACK = 0x110001;

    private MusicImporter() {
    }

    public static int importPlaylist(Context context, String desiredName, List<Long> trackIds) {
        if (trackIds.isEmpty()) return 0;
        ContentResolver cr = context.getContentResolver();
        String pkg = context.getPackageName();
        Uri playlistsUri = Uri.parse("content://" + pkg + "/audio/playlists");

        String finalName = resolveUniquePlaylistName(cr, playlistsUri, desiredName);
        ContentValues pv = new ContentValues();
        pv.put("name", finalName);
        Uri created = cr.insert(playlistsUri, pv);
        if (created == null) return 0;

        long playlistId = ContentUris.parseId(created);
        if (playlistId <= 0) return 0;

        Uri membersUri = Uri.parse("content://" + pkg + "/audio/playlists/" + playlistId + "/members");
        ContentValues[] batch = new ContentValues[trackIds.size()];
        for (int i = 0; i < trackIds.size(); i++) {
            ContentValues cv = new ContentValues();
            cv.put("audio_id", trackIds.get(i));
            batch[i] = cv;
        }
        return cr.bulkInsert(membersUri, batch);
    }

    public static int importFavoriteTracks(Context context, List<Long> trackIds) {
        if (trackIds.isEmpty()) return 0;
        ContentResolver cr = context.getContentResolver();
        String pkg = context.getPackageName();
        Uri favUri = Uri.parse("content://" + pkg + "/audio/media/favorite_tracks");

        Set<Long> existing = new HashSet<>();
        List<Long> duplicateRowIds = new ArrayList<>();
        Cursor favCursor = null;
        try {
            try {
                favCursor = cr.query(favUri, new String[]{"_id", "audio_id"}, null, null, null);
            } catch (Exception e) {
                favCursor = cr.query(favUri, new String[]{"_id"}, null, null, null);
            }
            if (favCursor != null) {
                int rowIdx = favCursor.getColumnIndex("_id");
                int audioIdx = favCursor.getColumnIndex("audio_id");
                while (favCursor.moveToNext()) {
                    long rowId = rowIdx >= 0 ? favCursor.getLong(rowIdx) : -1L;
                    long audioId = audioIdx >= 0 ? favCursor.getLong(audioIdx) : rowId;
                    if (audioId > 0) {
                        if (!existing.add(audioId) && rowId > 0 && audioIdx >= 0) {
                            duplicateRowIds.add(rowId);
                        }
                    }
                }
            }
        } catch (Exception ignored) {
        } finally {
            if (favCursor != null) {
                favCursor.close();
            }
        }

        for (Long dupRowId : duplicateRowIds) {
            try {
                cr.delete(favUri, "_id=?", new String[]{String.valueOf(dupRowId)});
            } catch (Exception ignored) {
            }
        }

        List<ContentValues> toInsert = new ArrayList<>();
        for (Long id : trackIds) {
            if (!existing.contains(id)) {
                ContentValues cv = new ContentValues();
                cv.put("audio_id", id);
                toInsert.add(cv);
                existing.add(id);
            }
        }
        if (toInsert.isEmpty()) return 0;
        return cr.bulkInsert(favUri, toInsert.toArray(new ContentValues[0]));
    }

    public static int importFavoriteAlbums(Context context, List<TrackMatcher.LocalAlbum> albums) {
        if (albums.isEmpty()) return 0;
        ContentResolver cr = context.getContentResolver();
        String pkg = context.getPackageName();
        Uri heartsUri = Uri.parse("content://" + pkg + "/audio/media/favorites");

        Set<String> existing = new HashSet<>();
        try (Cursor c = cr.query(
                heartsUri,
                new String[]{"category_id"},
                "category_type=?",
                new String[]{String.valueOf(FAVORITE_TYPE_ALBUM)},
                null
        )) {
            if (c != null) {
                int idx = c.getColumnIndex("category_id");
                while (c.moveToNext()) {
                    if (idx >= 0) {
                        String cid = c.getString(idx);
                        if (cid != null) existing.add(cid);
                    }
                }
            }
        } catch (Exception ignored) {
        }

        List<ContentValues> toInsert = new ArrayList<>();
        for (TrackMatcher.LocalAlbum album : albums) {
            String cid = String.valueOf(album.id);
            if (existing.contains(cid)) continue;

            ContentValues cv = new ContentValues();
            cv.put("category_id", cid);
            cv.put("category_type", FAVORITE_TYPE_ALBUM);
            cv.put("favorite_name", album.name);
            cv.put("album_id", album.id);
            cv.put("cp_attrs", CP_ATTRS_LOCAL);
            cv.put("data1", String.valueOf(Math.max(album.trackCount, 1)));
            cv.put("data2", album.artist);
            toInsert.add(cv);
            existing.add(cid);
        }
        if (toInsert.isEmpty()) return 0;
        return cr.bulkInsert(heartsUri, toInsert.toArray(new ContentValues[0]));
    }

    public static int importQueue(Context context, List<Long> trackIds) {
        if (trackIds.isEmpty()) return 0;
        long[] ids = new long[trackIds.size()];
        for (int i = 0; i < trackIds.size(); i++) {
            ids[i] = trackIds.get(i);
        }
        Bundle args = new Bundle();
        args.putInt("value_1", LIST_TYPE_TRACK);
        args.putInt("value_2", 0);
        args.putLongArray("value_3", ids);
        args.putInt("value_4", 0);
        args.putBoolean("value_5", false);
        args.putBundle("value_6", new Bundle());
        args.putLong("value_7", 0L);

        Intent intent = new Intent("com.samsung.android.app.music.core.action.foreground.PLAY_LIST");
        intent.setComponent(new ComponentName(
                context.getPackageName(),
                "com.samsung.android.app.music.ui.player.service.PlayerService"
        ));
        intent.putExtra("args", args);
        context.startForegroundService(intent);
        return ids.length;
    }

    private static String resolveUniquePlaylistName(ContentResolver cr, Uri playlistsUri, String desiredName) {
        String base = (desiredName == null || desiredName.trim().isEmpty()) ? "Imported" : desiredName.trim();
        Set<String> existing = new HashSet<>();
        try (Cursor c = cr.query(playlistsUri, new String[]{"name"}, null, null, null)) {
            if (c != null) {
                int idx = c.getColumnIndex("name");
                while (c.moveToNext()) {
                    if (idx >= 0) {
                        String n = c.getString(idx);
                        if (n != null) existing.add(n);
                    }
                }
            }
        } catch (Exception ignored) {
        }
        if (!existing.contains(base)) return base;
        int suffix = 2;
        while (existing.contains(base + " (" + suffix + ")")) {
            suffix++;
        }
        return base + " (" + suffix + ")";
    }
}
