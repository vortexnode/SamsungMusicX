package dev.vortexnode.samsungmusicx.extension;

import android.content.Context;
import android.database.Cursor;
import android.net.Uri;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

public final class TrackMatcher {

    public static final class LocalTrack {
        public final long id;
        public final long albumId;
        public final String title;
        public final String artist;
        public final String album;
        public final String data;
        public final String normTitle;
        public final String normTitleNoBrackets;
        public final String normArtist;
        public final String normAlbum;
        public final String normFileName;

        public LocalTrack(long id, long albumId, String title, String artist, String album, String data) {
            this.id = id;
            this.albumId = albumId;
            this.title = title == null ? "" : title;
            this.artist = artist == null ? "" : artist;
            this.album = album == null ? "" : album;
            this.data = data == null ? "" : data;
            this.normTitle = normalize(this.title, false);
            this.normTitleNoBrackets = normalize(this.title, true);
            this.normArtist = normalize(this.artist, false);
            this.normAlbum = normalize(this.album, false);
            String fn = stripExtension(fileNameOnly(this.data));
            this.normFileName = normalize(fn, false);
        }
    }

    public static final class LocalAlbum {
        public final long id;
        public final String name;
        public final String artist;
        public final int trackCount;
        public final String normName;
        public final String normArtist;

        public LocalAlbum(long id, String name, String artist, int trackCount) {
            this.id = id;
            this.name = name == null ? "" : name;
            this.artist = artist == null ? "" : artist;
            this.trackCount = trackCount;
            this.normName = normalize(this.name, false);
            this.normArtist = normalize(this.artist, false);
        }
    }

    public static final class MatchResult {
        public final List<Long> matchedTrackIds = new ArrayList<>();
        public final List<LocalAlbum> matchedAlbums = new ArrayList<>();
        public final List<String> unmatchedLabels = new ArrayList<>();
    }

    private static final Pattern LEADING_TRACK_NUM_PATTERN = Pattern.compile("^\\s*\\d{1,3}\\s*[\\.\\)\\-_]+\\s*");
    private static final Pattern SITE_BRACKETS_PATTERN = Pattern.compile(
            "\\s*[\\(\\[][^\\)\\]]*\\.(ru|com|net|org|info|fm|cc|me|su|kz|ua|uz|by|top|xyz|club|music|mp3)[^\\)\\]]*[\\)\\]]",
            Pattern.CASE_INSENSITIVE
    );
    private static final Pattern MEDIA_BRACKETS_PATTERN = Pattern.compile(
            "\\s*[\\(\\[](feat\\.?|ft\\.?|with|official|audio|video|lyrics?|remaster(ed)?|ost|soundtrack|live|original|clean|explicit|hq|hd|320kbps|128kbps|flac|mp3|cover|prod\\.?|remix|edit|version)[^\\)\\]]*[\\)\\]]",
            Pattern.CASE_INSENSITIVE
    );
    private static final Pattern ALL_BRACKETS_PATTERN = Pattern.compile("\\s*[\\(\\[][^\\)\\]]*[\\)\\]]");
    private static final Pattern NON_ALNUM_PATTERN = Pattern.compile("[^\\p{L}\\p{N}\\s]+");
    private static final Pattern SPACES_PATTERN = Pattern.compile("\\s+");
    private static final Pattern DIACRITICS_PATTERN = Pattern.compile("\\p{M}+");

    private TrackMatcher() {
    }

    public static MatchResult matchTracks(Context context, List<ImportParser.ParsedEntry> entries) {
        MatchResult result = new MatchResult();
        List<LocalTrack> library = loadLocalTracks(context);

        Map<String, LocalTrack> byPath = new HashMap<>();
        Map<String, LocalTrack> byFileName = new HashMap<>();
        Map<String, LocalTrack> byNormFileName = new HashMap<>();
        Map<String, List<LocalTrack>> byNormTitle = new HashMap<>();
        Map<String, List<LocalTrack>> byNormTitleNoBrackets = new HashMap<>();

        for (LocalTrack t : library) {
            if (!t.data.isEmpty()) {
                byPath.put(t.data.toLowerCase(Locale.ROOT), t);
                String fn = fileNameOnly(t.data).toLowerCase(Locale.ROOT);
                byFileName.putIfAbsent(fn, t);
            }
            if (!t.normFileName.isEmpty()) {
                byNormFileName.putIfAbsent(t.normFileName, t);
            }
            if (!t.normTitle.isEmpty()) {
                byNormTitle.computeIfAbsent(t.normTitle, k -> new ArrayList<>()).add(t);
            }
            if (!t.normTitleNoBrackets.isEmpty()) {
                byNormTitleNoBrackets.computeIfAbsent(t.normTitleNoBrackets, k -> new ArrayList<>()).add(t);
            }
        }

        Set<Long> seenIds = new LinkedHashSet<>();
        for (ImportParser.ParsedEntry entry : entries) {
            LocalTrack matched = findBestTrack(
                    entry,
                    library,
                    byPath,
                    byFileName,
                    byNormFileName,
                    byNormTitle,
                    byNormTitleNoBrackets
            );
            if (matched != null) {
                if (seenIds.add(matched.id)) {
                    result.matchedTrackIds.add(matched.id);
                }
            } else {
                result.unmatchedLabels.add(entry.displayLabel());
            }
        }
        return result;
    }

    public static MatchResult matchAlbums(Context context, List<ImportParser.ParsedEntry> entries) {
        MatchResult result = new MatchResult();
        List<LocalAlbum> albums = loadLocalAlbums(context);
        Map<Long, LocalAlbum> albumById = new HashMap<>();
        Map<String, List<LocalAlbum>> byNormAlbum = new HashMap<>();

        for (LocalAlbum a : albums) {
            albumById.put(a.id, a);
            if (!a.normName.isEmpty()) {
                byNormAlbum.computeIfAbsent(a.normName, k -> new ArrayList<>()).add(a);
            }
        }

        Set<Long> seenAlbumIds = new LinkedHashSet<>();
        List<ImportParser.ParsedEntry> remaining = new ArrayList<>();

        for (ImportParser.ParsedEntry entry : entries) {
            String targetAlbum = !entry.album.isEmpty() ? entry.album : entry.title;
            String normTarget = normalize(targetAlbum, false);
            String normArtist = normalize(entry.artist, false);
            LocalAlbum found = null;

            List<LocalAlbum> candidates = byNormAlbum.get(normTarget);
            if (candidates != null && !candidates.isEmpty()) {
                if (candidates.size() == 1 || normArtist.isEmpty()) {
                    found = candidates.get(0);
                } else {
                    for (LocalAlbum c : candidates) {
                        if (artistMatches(c.normArtist, normArtist)) {
                            found = c;
                            break;
                        }
                    }
                    if (found == null) {
                        found = candidates.get(0);
                    }
                }
            }

            if (found != null) {
                if (seenAlbumIds.add(found.id)) {
                    result.matchedAlbums.add(found);
                }
            } else {
                remaining.add(entry);
            }
        }

        if (!remaining.isEmpty()) {
            List<LocalTrack> tracks = loadLocalTracks(context);
            Map<String, LocalTrack> byPath = new HashMap<>();
            Map<String, LocalTrack> byFileName = new HashMap<>();
            Map<String, LocalTrack> byNormFileName = new HashMap<>();
            Map<String, List<LocalTrack>> byNormTitle = new HashMap<>();
            Map<String, List<LocalTrack>> byNormTitleNoBrackets = new HashMap<>();
            for (LocalTrack t : tracks) {
                if (!t.data.isEmpty()) {
                    byPath.put(t.data.toLowerCase(Locale.ROOT), t);
                    byFileName.putIfAbsent(fileNameOnly(t.data).toLowerCase(Locale.ROOT), t);
                }
                if (!t.normFileName.isEmpty()) {
                    byNormFileName.putIfAbsent(t.normFileName, t);
                }
                if (!t.normTitle.isEmpty()) {
                    byNormTitle.computeIfAbsent(t.normTitle, k -> new ArrayList<>()).add(t);
                }
                if (!t.normTitleNoBrackets.isEmpty()) {
                    byNormTitleNoBrackets.computeIfAbsent(t.normTitleNoBrackets, k -> new ArrayList<>()).add(t);
                }
            }
            for (ImportParser.ParsedEntry entry : remaining) {
                LocalTrack track = findBestTrack(
                        entry,
                        tracks,
                        byPath,
                        byFileName,
                        byNormFileName,
                        byNormTitle,
                        byNormTitleNoBrackets
                );
                if (track != null) {
                    LocalAlbum alb = albumById.get(track.albumId);
                    if (alb != null && seenAlbumIds.add(alb.id)) {
                        result.matchedAlbums.add(alb);
                    }
                } else {
                    result.unmatchedLabels.add(entry.displayLabel());
                }
            }
        }

        return result;
    }

    private static LocalTrack findBestTrack(
            ImportParser.ParsedEntry entry,
            List<LocalTrack> library,
            Map<String, LocalTrack> byPath,
            Map<String, LocalTrack> byFileName,
            Map<String, LocalTrack> byNormFileName,
            Map<String, List<LocalTrack>> byNormTitle,
            Map<String, List<LocalTrack>> byNormTitleNoBrackets
    ) {
        if (!entry.path.isEmpty()) {
            LocalTrack exactPath = byPath.get(entry.path.toLowerCase(Locale.ROOT));
            if (exactPath != null) return exactPath;
            String entryFn = fileNameOnly(entry.path).toLowerCase(Locale.ROOT);
            LocalTrack fnMatch = byFileName.get(entryFn);
            if (fnMatch != null) return fnMatch;
            String normEntryFn = normalize(stripExtension(entryFn), false);
            if (!normEntryFn.isEmpty()) {
                LocalTrack normFnMatch = byNormFileName.get(normEntryFn);
                if (normFnMatch != null) return normFnMatch;
            }
        }

        String normDisplay = normalize(entry.displayLabel(), false);
        if (!normDisplay.isEmpty()) {
            LocalTrack fnFromLabel = byNormFileName.get(normDisplay);
            if (fnFromLabel != null) return fnFromLabel;
        }

        String normTitle = normalize(entry.title, false);
        String normTitleNoBrackets = normalize(entry.title, true);
        String normArtist = normalize(entry.artist, false);
        String normAlbum = normalize(entry.album, false);
        if (normTitle.isEmpty() && normTitleNoBrackets.isEmpty()) return null;

        LocalTrack exact = pickFromCandidates(byNormTitle.get(normTitle), normArtist, normAlbum);
        if (exact != null) return exact;

        if (!normTitleNoBrackets.isEmpty()) {
            LocalTrack noBr = pickFromCandidates(byNormTitleNoBrackets.get(normTitleNoBrackets), normArtist, normAlbum);
            if (noBr != null) return noBr;
        }

        String targetTitle = !normTitleNoBrackets.isEmpty() ? normTitleNoBrackets : normTitle;
        if (!normArtist.isEmpty() && !targetTitle.isEmpty()) {
            for (LocalTrack t : library) {
                String libTitle = !t.normTitleNoBrackets.isEmpty() ? t.normTitleNoBrackets : t.normTitle;
                if (!libTitle.isEmpty()
                        && (libTitle.contains(targetTitle) || targetTitle.contains(libTitle))
                        && artistMatches(t.normArtist, normArtist)) {
                    return t;
                }
            }
        }

        if (normArtist.isEmpty() && !targetTitle.isEmpty()) {
            for (LocalTrack t : library) {
                String libTitle = !t.normTitleNoBrackets.isEmpty() ? t.normTitleNoBrackets : t.normTitle;
                if (!libTitle.isEmpty() && !t.normArtist.isEmpty()
                        && targetTitle.contains(libTitle)
                        && targetTitle.contains(t.normArtist)) {
                    return t;
                }
            }
        }

        return null;
    }

    private static LocalTrack pickFromCandidates(List<LocalTrack> candidates, String normArtist, String normAlbum) {
        if (candidates == null || candidates.isEmpty()) return null;
        if (!normArtist.isEmpty()) {
            for (LocalTrack t : candidates) {
                if (artistMatches(t.normArtist, normArtist)) {
                    return t;
                }
            }
        }
        if (!normAlbum.isEmpty()) {
            for (LocalTrack t : candidates) {
                if (t.normAlbum.equals(normAlbum)) {
                    return t;
                }
            }
        }
        if (normArtist.isEmpty() || candidates.size() == 1) {
            return candidates.get(0);
        }
        return null;
    }

    private static boolean artistMatches(String a, String b) {
        if (a.isEmpty() || b.isEmpty()) return false;
        return a.equals(b) || a.contains(b) || b.contains(a);
    }

    private static List<LocalTrack> loadLocalTracks(Context context) {
        List<LocalTrack> list = new ArrayList<>();
        Uri uri = Uri.parse("content://" + context.getPackageName() + "/audio/media");
        String[] projection = {"_id", "album_id", "title", "artist", "album", "_data"};
        try (Cursor c = context.getContentResolver().query(uri, projection, null, null, null)) {
            if (c != null) {
                int idIdx = c.getColumnIndex("_id");
                int albumIdIdx = c.getColumnIndex("album_id");
                int titleIdx = c.getColumnIndex("title");
                int artistIdx = c.getColumnIndex("artist");
                int albumIdx = c.getColumnIndex("album");
                int dataIdx = c.getColumnIndex("_data");
                while (c.moveToNext()) {
                    long id = idIdx >= 0 ? c.getLong(idIdx) : -1L;
                    long albumId = albumIdIdx >= 0 ? c.getLong(albumIdIdx) : -1L;
                    String title = titleIdx >= 0 ? c.getString(titleIdx) : "";
                    String artist = artistIdx >= 0 ? c.getString(artistIdx) : "";
                    String album = albumIdx >= 0 ? c.getString(albumIdx) : "";
                    String data = dataIdx >= 0 ? c.getString(dataIdx) : "";
                    if (id > 0) {
                        list.add(new LocalTrack(id, albumId, title, artist, album, data));
                    }
                }
            }
        } catch (Exception ignored) {
        }
        return list;
    }

    private static List<LocalAlbum> loadLocalAlbums(Context context) {
        List<LocalAlbum> list = new ArrayList<>();
        Uri uri = Uri.parse("content://" + context.getPackageName() + "/audio/media/music_albums");
        String[] projection = {"_id", "album", "artist", "numsongs"};
        try (Cursor c = context.getContentResolver().query(uri, projection, null, null, null)) {
            if (c != null) {
                int idIdx = c.getColumnIndex("_id");
                int albumIdx = c.getColumnIndex("album");
                int artistIdx = c.getColumnIndex("artist");
                int countIdx = c.getColumnIndex("numsongs");
                while (c.moveToNext()) {
                    long id = idIdx >= 0 ? c.getLong(idIdx) : -1L;
                    String album = albumIdx >= 0 ? c.getString(albumIdx) : "";
                    String artist = artistIdx >= 0 ? c.getString(artistIdx) : "";
                    int count = countIdx >= 0 ? c.getInt(countIdx) : 0;
                    if (id > 0) {
                        list.add(new LocalAlbum(id, album, artist, count));
                    }
                }
            }
        } catch (Exception ignored) {
        }
        return list;
    }

    private static String normalize(String input, boolean stripAllBrackets) {
        if (input == null || input.isEmpty()) return "";
        String s = input.replace('_', ' ');
        s = LEADING_TRACK_NUM_PATTERN.matcher(s).replaceFirst("");
        s = SITE_BRACKETS_PATTERN.matcher(s).replaceAll(" ");
        s = MEDIA_BRACKETS_PATTERN.matcher(s).replaceAll(" ");
        if (stripAllBrackets) {
            s = ALL_BRACKETS_PATTERN.matcher(s).replaceAll(" ");
        }
        s = Normalizer.normalize(s, Normalizer.Form.NFD);
        s = DIACRITICS_PATTERN.matcher(s).replaceAll("");
        s = s.toLowerCase(Locale.ROOT);
        s = NON_ALNUM_PATTERN.matcher(s).replaceAll(" ");
        s = SPACES_PATTERN.matcher(s).replaceAll(" ").trim();
        return s;
    }

    private static String fileNameOnly(String path) {
        String p = path.replace('\\', '/');
        int slash = p.lastIndexOf('/');
        return slash >= 0 ? p.substring(slash + 1) : p;
    }

    private static String stripExtension(String name) {
        if (name == null || name.isEmpty()) return "";
        int dot = name.lastIndexOf('.');
        return dot > 0 ? name.substring(0, dot) : name;
    }
}
