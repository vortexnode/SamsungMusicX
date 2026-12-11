package dev.vortexnode.samsungmusicx.extension;

import android.content.ContentResolver;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.net.Uri;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class MusicExporter {

    public static final int SOURCE_PLAYLIST = 0;
    public static final int SOURCE_FAVORITE_TRACKS = 1;
    public static final int SOURCE_FAVORITE_ALBUMS = 2;
    public static final int SOURCE_QUEUE = 3;

    public static final int FORMAT_M3U8 = 0;
    public static final int FORMAT_JSON = 1;
    public static final int FORMAT_CSV = 2;
    public static final int FORMAT_SMPL = 3;
    public static final int FORMAT_TXT = 4;

    private static final int FAVORITE_TYPE_ALBUM = 0x10002;

    public static final class PlaylistInfo {
        public final long id;
        public final String name;

        public PlaylistInfo(long id, String name) {
            this.id = id;
            this.name = name == null || name.trim().isEmpty() ? "Playlist" : name.trim();
        }
    }

    public static final class ExportItem {
        public final String title;
        public final String artist;
        public final String album;
        public final String path;
        public final long albumId;

        public ExportItem(String title, String artist, String album, String path, long albumId) {
            this.title = title == null ? "" : title;
            this.artist = artist == null ? "" : artist;
            this.album = album == null ? "" : album;
            this.path = path == null ? "" : path;
            this.albumId = albumId;
        }
    }

    private MusicExporter() {
    }

    public static List<PlaylistInfo> loadPlaylists(Context context) {
        List<PlaylistInfo> out = new ArrayList<>();
        ContentResolver cr = context.getContentResolver();
        Uri uri = Uri.parse("content://" + context.getPackageName() + "/audio/playlists");
        try (Cursor c = cr.query(uri, new String[]{"_id", "name"}, null, null, "name ASC")) {
            if (c != null) {
                int idIdx = c.getColumnIndex("_id");
                int nameIdx = c.getColumnIndex("name");
                while (c.moveToNext()) {
                    long id = idIdx >= 0 ? c.getLong(idIdx) : -1L;
                    String name = nameIdx >= 0 ? c.getString(nameIdx) : "";
                    if (id > 0) {
                        out.add(new PlaylistInfo(id, name));
                    }
                }
            }
        } catch (Exception ignored) {
        }
        return out;
    }

    public static List<ExportItem> loadPlaylistTracks(Context context, long playlistId) {
        List<ExportItem> out = new ArrayList<>();
        ContentResolver cr = context.getContentResolver();
        Uri uri = Uri.parse("content://" + context.getPackageName() + "/audio/playlists/" + playlistId + "/members");
        String[] proj = new String[]{"audio_id", "title", "artist", "album", "_data"};
        Cursor c = null;
        try {
            try {
                c = cr.query(uri, proj, null, null, "play_order ASC");
            } catch (Exception e) {
                c = cr.query(uri, proj, null, null, null);
            }
            if (c != null) {
                int titleIdx = c.getColumnIndex("title");
                int artistIdx = c.getColumnIndex("artist");
                int albumIdx = c.getColumnIndex("album");
                int dataIdx = c.getColumnIndex("_data");
                while (c.moveToNext()) {
                    String title = titleIdx >= 0 ? c.getString(titleIdx) : "";
                    String artist = artistIdx >= 0 ? c.getString(artistIdx) : "";
                    String album = albumIdx >= 0 ? c.getString(albumIdx) : "";
                    String path = dataIdx >= 0 ? c.getString(dataIdx) : "";
                    out.add(new ExportItem(title, artist, album, path, -1L));
                }
            }
        } catch (Exception ignored) {
        } finally {
            if (c != null) {
                c.close();
            }
        }
        return out;
    }

    public static List<ExportItem> loadFavoriteTracks(Context context) {
        List<ExportItem> out = new ArrayList<>();
        ContentResolver cr = context.getContentResolver();
        Uri uri = Uri.parse("content://" + context.getPackageName() + "/audio/media/favorite_tracks");
        String[] proj = new String[]{"_id", "title", "artist", "album", "_data"};
        try (Cursor c = cr.query(uri, proj, null, null, null)) {
            if (c != null) {
                int titleIdx = c.getColumnIndex("title");
                int artistIdx = c.getColumnIndex("artist");
                int albumIdx = c.getColumnIndex("album");
                int dataIdx = c.getColumnIndex("_data");
                while (c.moveToNext()) {
                    String title = titleIdx >= 0 ? c.getString(titleIdx) : "";
                    String artist = artistIdx >= 0 ? c.getString(artistIdx) : "";
                    String album = albumIdx >= 0 ? c.getString(albumIdx) : "";
                    String path = dataIdx >= 0 ? c.getString(dataIdx) : "";
                    out.add(new ExportItem(title, artist, album, path, -1L));
                }
            }
        } catch (Exception ignored) {
        }
        return out;
    }

    public static List<ExportItem> loadFavoriteAlbums(Context context, boolean expandToTracks) {
        List<ExportItem> albumItems = new ArrayList<>();
        ContentResolver cr = context.getContentResolver();
        Uri heartsUri = Uri.parse("content://" + context.getPackageName() + "/audio/media/favorites");
        String[] proj = new String[]{"category_id", "favorite_name", "album_id", "data2"};
        List<Long> albumIds = new ArrayList<>();

        try (Cursor c = cr.query(
                heartsUri,
                proj,
                "category_type=?",
                new String[]{String.valueOf(FAVORITE_TYPE_ALBUM)},
                null
        )) {
            if (c != null) {
                int cidIdx = c.getColumnIndex("category_id");
                int nameIdx = c.getColumnIndex("favorite_name");
                int albIdIdx = c.getColumnIndex("album_id");
                int artistIdx = c.getColumnIndex("data2");
                while (c.moveToNext()) {
                    long albId = albIdIdx >= 0 ? c.getLong(albIdIdx) : -1L;
                    if (albId <= 0 && cidIdx >= 0) {
                        try {
                            albId = Long.parseLong(c.getString(cidIdx));
                        } catch (Exception ignored) {
                        }
                    }
                    String name = nameIdx >= 0 ? c.getString(nameIdx) : "";
                    String artist = artistIdx >= 0 ? c.getString(artistIdx) : "";
                    if (albId > 0) {
                        albumIds.add(albId);
                    }
                    albumItems.add(new ExportItem(name, artist, name, "", albId));
                }
            }
        } catch (Exception ignored) {
        }

        if (!expandToTracks || albumIds.isEmpty()) {
            return albumItems;
        }

        Map<Long, List<ExportItem>> tracksByAlbum = new LinkedHashMap<>();
        for (Long id : albumIds) {
            tracksByAlbum.put(id, new ArrayList<>());
        }
        Uri mediaUri = Uri.parse("content://" + context.getPackageName() + "/audio/media");
        try (Cursor c = cr.query(mediaUri, new String[]{"album_id", "title", "artist", "album", "_data"}, null, null, null)) {
            if (c != null) {
                int albIdx = c.getColumnIndex("album_id");
                int titleIdx = c.getColumnIndex("title");
                int artistIdx = c.getColumnIndex("artist");
                int albumIdx = c.getColumnIndex("album");
                int dataIdx = c.getColumnIndex("_data");
                while (c.moveToNext()) {
                    long albId = albIdx >= 0 ? c.getLong(albIdx) : -1L;
                    List<ExportItem> bucket = tracksByAlbum.get(albId);
                    if (bucket != null) {
                        String title = titleIdx >= 0 ? c.getString(titleIdx) : "";
                        String artist = artistIdx >= 0 ? c.getString(artistIdx) : "";
                        String album = albumIdx >= 0 ? c.getString(albumIdx) : "";
                        String path = dataIdx >= 0 ? c.getString(dataIdx) : "";
                        bucket.add(new ExportItem(title, artist, album, path, albId));
                    }
                }
            }
        } catch (Exception ignored) {
        }

        List<ExportItem> expanded = new ArrayList<>();
        for (List<ExportItem> bucket : tracksByAlbum.values()) {
            expanded.addAll(bucket);
        }
        return expanded;
    }

    public static List<ExportItem> loadQueueTracks(Context context) {
        List<ExportItem> out = new ArrayList<>();
        File dbFile = context.getDatabasePath("queue");
        if (dbFile == null || !dbFile.exists()) {
            return out;
        }

        List<Long> queueIds = new ArrayList<>();
        SQLiteDatabase db = null;
        try {
            db = SQLiteDatabase.openDatabase(dbFile.getAbsolutePath(), null, SQLiteDatabase.OPEN_READONLY);
            try (Cursor c = db.rawQuery(
                    "SELECT audio_id, source_audio_id FROM audio_meta WHERE virtual_state!=1 ORDER BY _id ASC",
                    null
            )) {
                while (c.moveToNext()) {
                    long audioId = c.isNull(0) ? -1L : c.getLong(0);
                    if (audioId <= 0 && !c.isNull(1)) {
                        try {
                            audioId = Long.parseLong(c.getString(1));
                        } catch (Exception ignored) {
                        }
                    }
                    if (audioId > 0) {
                        queueIds.add(audioId);
                    }
                }
            }
        } catch (Exception ignored) {
        } finally {
            if (db != null) {
                db.close();
            }
        }

        if (queueIds.isEmpty()) {
            return out;
        }

        Map<Long, ExportItem> byId = new HashMap<>();
        Uri mediaUri = Uri.parse("content://" + context.getPackageName() + "/audio/media");
        try (Cursor c = context.getContentResolver().query(
                mediaUri,
                new String[]{"_id", "album_id", "title", "artist", "album", "_data"},
                null,
                null,
                null
        )) {
            if (c != null) {
                int idIdx = c.getColumnIndex("_id");
                int albIdx = c.getColumnIndex("album_id");
                int titleIdx = c.getColumnIndex("title");
                int artistIdx = c.getColumnIndex("artist");
                int albumIdx = c.getColumnIndex("album");
                int dataIdx = c.getColumnIndex("_data");
                while (c.moveToNext()) {
                    long id = idIdx >= 0 ? c.getLong(idIdx) : -1L;
                    if (id > 0) {
                        long albId = albIdx >= 0 ? c.getLong(albIdx) : -1L;
                        String title = titleIdx >= 0 ? c.getString(titleIdx) : "";
                        String artist = artistIdx >= 0 ? c.getString(artistIdx) : "";
                        String album = albumIdx >= 0 ? c.getString(albumIdx) : "";
                        String path = dataIdx >= 0 ? c.getString(dataIdx) : "";
                        byId.put(id, new ExportItem(title, artist, album, path, albId));
                    }
                }
            }
        } catch (Exception ignored) {
        }

        for (Long id : queueIds) {
            ExportItem item = byId.get(id);
            if (item != null) {
                out.add(item);
            }
        }
        return out;
    }

    public static byte[] format(String exportName, List<ExportItem> items, int format) {
        String text;
        switch (format) {
            case FORMAT_M3U8:
                text = formatM3u8(items);
                break;
            case FORMAT_JSON:
                text = formatJson(exportName, items);
                break;
            case FORMAT_CSV:
                text = formatCsv(items);
                break;
            case FORMAT_SMPL:
                text = formatSmpl(exportName, items);
                break;
            case FORMAT_TXT:
            default:
                text = formatTxt(items);
                break;
        }
        return text.getBytes(StandardCharsets.UTF_8);
    }

    public static String extensionForFormat(int format) {
        switch (format) {
            case FORMAT_M3U8:
                return ".m3u8";
            case FORMAT_JSON:
                return ".json";
            case FORMAT_CSV:
                return ".csv";
            case FORMAT_SMPL:
                return ".smpl";
            case FORMAT_TXT:
            default:
                return ".txt";
        }
    }

    private static String formatM3u8(List<ExportItem> items) {
        StringBuilder sb = new StringBuilder("#EXTM3U\n");
        for (ExportItem item : items) {
            String label = !item.artist.isEmpty() && !item.title.isEmpty()
                    ? item.artist + " - " + item.title
                    : (!item.title.isEmpty() ? item.title : item.album);
            sb.append("#EXTINF:-1,").append(label).append('\n');
            if (!item.path.isEmpty()) {
                sb.append(item.path).append('\n');
            } else {
                sb.append(label).append('\n');
            }
        }
        return sb.toString();
    }

    private static String formatJson(String exportName, List<ExportItem> items) {
        try {
            JSONObject root = new JSONObject();
            root.put("name", exportName);
            root.put("count", items.size());
            JSONArray arr = new JSONArray();
            for (ExportItem item : items) {
                JSONObject o = new JSONObject();
                o.put("title", item.title);
                o.put("artist", item.artist);
                o.put("album", item.album);
                if (!item.path.isEmpty()) {
                    o.put("path", item.path);
                }
                arr.put(o);
            }
            root.put("tracks", arr);
            return root.toString(2);
        } catch (Exception e) {
            return "{\"name\":\"" + exportName + "\",\"tracks\":[]}";
        }
    }

    private static String formatCsv(List<ExportItem> items) {
        StringBuilder sb = new StringBuilder("\uFEFFTitle,Artist,Album,Path\n");
        for (ExportItem item : items) {
            sb.append(csvEscape(item.title)).append(',')
                    .append(csvEscape(item.artist)).append(',')
                    .append(csvEscape(item.album)).append(',')
                    .append(csvEscape(item.path)).append('\n');
        }
        return sb.toString();
    }

    private static String formatSmpl(String exportName, List<ExportItem> items) {
        try {
            JSONObject root = new JSONObject();
            root.put("name", exportName);
            root.put("recentlyPlayedDate", System.currentTimeMillis());
            root.put("sortBy", -1);
            root.put("version", 1);
            JSONArray members = new JSONArray();
            for (int i = 0; i < items.size(); i++) {
                ExportItem item = items.get(i);
                JSONObject m = new JSONObject();
                m.put("info", item.path);
                m.put("order", i);
                m.put("title", item.title);
                m.put("artist", item.artist);
                m.put("album", item.album);
                members.put(m);
            }
            root.put("members", members);
            return "!#SamsungMusic_playlist#!\n" + root.toString();
        } catch (Exception e) {
            return "!#SamsungMusic_playlist#!\n{\"name\":\"" + exportName + "\",\"members\":[]}";
        }
    }

    private static String formatTxt(List<ExportItem> items) {
        StringBuilder sb = new StringBuilder();
        for (ExportItem item : items) {
            if (!item.artist.isEmpty() && !item.title.isEmpty()) {
                sb.append(item.artist).append(" - ").append(item.title);
            } else if (!item.title.isEmpty()) {
                sb.append(item.title);
            } else if (!item.album.isEmpty()) {
                sb.append(item.album);
            } else if (!item.path.isEmpty()) {
                sb.append(item.path);
            }
            sb.append('\n');
        }
        return sb.toString();
    }

    private static String csvEscape(String value) {
        if (value == null) return "\"\"";
        return "\"" + value.replace("\"", "\"\"") + "\"";
    }
}
