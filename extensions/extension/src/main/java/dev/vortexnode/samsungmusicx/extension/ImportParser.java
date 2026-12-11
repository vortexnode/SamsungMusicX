package dev.vortexnode.samsungmusicx.extension;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class ImportParser {

    public static final class ParsedEntry {
        public final String title;
        public final String artist;
        public final String album;
        public final String path;

        public ParsedEntry(String title, String artist, String album, String path) {
            this.title = title == null ? "" : title.trim();
            this.artist = artist == null ? "" : artist.trim();
            this.album = album == null ? "" : album.trim();
            this.path = path == null ? "" : path.trim();
        }

        public String displayLabel() {
            String cleanArtist = cleanDisplayPart(artist);
            String cleanTitle = cleanDisplayPart(title);
            if (!cleanArtist.isEmpty() && !cleanTitle.isEmpty()) {
                return cleanArtist + " - " + cleanTitle;
            }
            if (!cleanTitle.isEmpty()) {
                return cleanTitle;
            }
            String cleanAlbum = cleanDisplayPart(album);
            if (!cleanAlbum.isEmpty()) {
                return cleanAlbum;
            }
            return path;
        }

        private static String cleanDisplayPart(String s) {
            if (s == null || s.isEmpty()) return "";
            String out = s.replace("_-_", " - ").replace('_', ' ').trim();
            out = out.replaceFirst("^\\s*\\d{1,3}\\s*[\\.\\)\\-_]+\\s*", "");
            out = out.replaceAll("(?i)\\s*[\\(\\[][^\\)\\]]*\\.(ru|com|net|org|info|fm|cc|me|su|kz|ua|uz|by|top|xyz|club|music|mp3)[^\\)\\]]*[\\)\\]]", "");
            return out.replaceAll("\\s+", " ").trim();
        }
    }

    public static final class ParseResult {
        public final String suggestedName;
        public final List<ParsedEntry> entries;

        public ParseResult(String suggestedName, List<ParsedEntry> entries) {
            this.suggestedName = suggestedName;
            this.entries = entries;
        }
    }

    private ImportParser() {
    }

    public static ParseResult parse(InputStream in, String fileName) throws IOException {
        String text = readAllUtf8(in);
        if (text.startsWith("\uFEFF")) {
            text = text.substring(1);
        }
        String baseName = stripExtension(fileName);
        String ext = getExtension(fileName);
        String trimmed = text.trim();

        if (ext.equals("smpl") || trimmed.startsWith("!#SamsungMusic") || (trimmed.startsWith("{") && trimmed.contains("\"members\""))) {
            return parseSmplOrJson(trimmed, baseName);
        }
        if (ext.equals("json") || trimmed.startsWith("[") || trimmed.startsWith("{")) {
            return parseSmplOrJson(trimmed, baseName);
        }
        if (ext.equals("m3u") || ext.equals("m3u8") || trimmed.startsWith("#EXTM3U") || trimmed.contains("#EXTINF:")) {
            return new ParseResult(baseName, parseM3u(text));
        }
        if (ext.equals("csv") || ext.equals("tsv")) {
            return new ParseResult(baseName, parseCsv(text));
        }
        if (looksLikeCsv(trimmed)) {
            return new ParseResult(baseName, parseCsv(text));
        }
        return new ParseResult(baseName, parsePlainText(text));
    }

    private static List<ParsedEntry> parseM3u(String text) {
        List<ParsedEntry> out = new ArrayList<>();
        BufferedReader reader = new BufferedReader(new StringReader(text));
        String pendingTitle = "";
        String pendingArtist = "";
        String line;
        try {
            while ((line = reader.readLine()) != null) {
                line = line.trim();
                if (line.isEmpty()) {
                    continue;
                }
                if (line.startsWith("#EXTINF:")) {
                    int comma = line.indexOf(',');
                    if (comma >= 0 && comma + 1 < line.length()) {
                        String meta = line.substring(comma + 1).trim();
                        int sep = meta.indexOf(" - ");
                        if (sep > 0) {
                            pendingArtist = meta.substring(0, sep).trim();
                            pendingTitle = meta.substring(sep + 3).trim();
                        } else {
                            pendingArtist = "";
                            pendingTitle = meta;
                        }
                    }
                    continue;
                }
                if (line.startsWith("#")) {
                    continue;
                }
                if (pendingTitle.isEmpty()) {
                    String fromFile = titleFromPath(line);
                    int sep = findArtistTitleSeparator(fromFile);
                    if (sep > 0) {
                        out.add(new ParsedEntry(fromFile.substring(sep + 3), fromFile.substring(0, sep), "", line));
                    } else {
                        out.add(new ParsedEntry(fromFile, "", "", line));
                    }
                } else {
                    out.add(new ParsedEntry(pendingTitle, pendingArtist, "", line));
                }
                pendingTitle = "";
                pendingArtist = "";
            }
        } catch (IOException ignored) {
        }
        if (!pendingTitle.isEmpty()) {
            out.add(new ParsedEntry(pendingTitle, pendingArtist, "", ""));
        }
        return out;
    }

    private static ParseResult parseSmplOrJson(String text, String fallbackName) {
        List<ParsedEntry> out = new ArrayList<>();
        String name = fallbackName;
        String jsonBody = text;
        if (jsonBody.startsWith("!#")) {
            int nl = jsonBody.indexOf('\n');
            if (nl >= 0) {
                jsonBody = jsonBody.substring(nl + 1).trim();
            }
        }
        try {
            if (jsonBody.startsWith("[")) {
                JSONArray arr = new JSONArray(jsonBody);
                collectJsonArray(arr, out);
            } else if (jsonBody.startsWith("{")) {
                JSONObject obj = new JSONObject(jsonBody);
                String optName = firstNonEmpty(obj, "name", "title", "playlistName", "playlist_name");
                if (!optName.isEmpty()) {
                    name = optName;
                }
                String[] arrayKeys = {"members", "tracks", "items", "songs", "entries", "albums", "data", "list"};
                boolean found = false;
                for (String key : arrayKeys) {
                    JSONArray arr = obj.optJSONArray(key);
                    if (arr != null) {
                        collectJsonArray(arr, out);
                        found = true;
                        break;
                    }
                }
                if (!found) {
                    JSONArray playlists = obj.optJSONArray("playlists");
                    if (playlists != null && playlists.length() > 0) {
                        JSONObject firstPl = playlists.optJSONObject(0);
                        if (firstPl != null) {
                            String plName = firstNonEmpty(firstPl, "name", "title");
                            if (!plName.isEmpty()) {
                                name = plName;
                            }
                            for (String key : arrayKeys) {
                                JSONArray arr = firstPl.optJSONArray(key);
                                if (arr != null) {
                                    collectJsonArray(arr, out);
                                    break;
                                }
                            }
                        }
                    }
                }
            }
        } catch (Exception ignored) {
        }
        if (out.isEmpty()) {
            out.addAll(parsePlainText(text));
        }
        return new ParseResult(name, out);
    }

    private static void collectJsonArray(JSONArray arr, List<ParsedEntry> out) {
        for (int i = 0; i < arr.length(); i++) {
            Object item = arr.opt(i);
            if (item instanceof String) {
                ParsedEntry e = parseTextLine((String) item);
                if (e != null) {
                    out.add(e);
                }
                continue;
            }
            if (!(item instanceof JSONObject)) {
                continue;
            }
            JSONObject obj = (JSONObject) item;
            JSONObject nested = obj.optJSONObject("track");
            if (nested != null) {
                obj = nested;
            }
            String title = firstNonEmpty(obj, "title", "track", "trackName", "track_name", "name", "song");
            String artist = extractArtist(obj);
            String album = extractAlbum(obj);
            String path = firstNonEmpty(obj, "info", "path", "_data", "file", "filePath", "file_path");
            if (title.isEmpty() && !path.isEmpty()) {
                title = titleFromPath(path);
            }
            if (!title.isEmpty() || !album.isEmpty() || !path.isEmpty()) {
                out.add(new ParsedEntry(title, artist, album, path));
            }
        }
    }

    private static String extractArtist(JSONObject obj) {
        String s = firstNonEmpty(obj, "artist", "artistName", "artist_name", "artists_name", "performer");
        if (!s.isEmpty()) {
            return s;
        }
        JSONArray arr = obj.optJSONArray("artists");
        if (arr != null && arr.length() > 0) {
            Object first = arr.opt(0);
            if (first instanceof String) {
                return (String) first;
            }
            if (first instanceof JSONObject) {
                return firstNonEmpty((JSONObject) first, "name", "title", "artist");
            }
        }
        JSONObject artistObj = obj.optJSONObject("artist");
        if (artistObj != null) {
            return firstNonEmpty(artistObj, "name", "title");
        }
        return "";
    }

    private static String extractAlbum(JSONObject obj) {
        String s = firstNonEmpty(obj, "album", "albumName", "album_name");
        if (!s.isEmpty()) {
            return s;
        }
        JSONObject albumObj = obj.optJSONObject("album");
        if (albumObj != null) {
            return firstNonEmpty(albumObj, "name", "title", "album");
        }
        return "";
    }

    private static String firstNonEmpty(JSONObject obj, String... keys) {
        for (String key : keys) {
            Object val = obj.opt(key);
            if (val instanceof String) {
                String s = ((String) val).trim();
                if (!s.isEmpty() && !s.equalsIgnoreCase("null")) {
                    return s;
                }
            }
        }
        return "";
    }

    private static List<ParsedEntry> parseCsv(String text) {
        List<ParsedEntry> out = new ArrayList<>();
        List<String> lines = splitLines(text);
        if (lines.isEmpty()) {
            return out;
        }
        char delim = detectDelimiter(lines.get(0));
        List<String> firstRow = parseCsvRow(lines.get(0), delim);

        int titleCol = -1;
        int artistCol = -1;
        int albumCol = -1;
        int pathCol = -1;
        boolean hasHeader = false;

        for (int i = 0; i < firstRow.size(); i++) {
            String h = firstRow.get(i).trim().toLowerCase(Locale.ROOT);
            if (h.equals("title") || h.equals("track") || h.equals("track name") || h.equals("track_name")
                    || h.equals("song") || h.equals("name") || h.equals("название") || h.equals("трек")) {
                titleCol = i;
                hasHeader = true;
            } else if (h.equals("artist") || h.equals("artists") || h.equals("artist name")
                    || h.equals("artist name(s)") || h.equals("artist_name") || h.equals("исполнитель") || h.equals("артист")) {
                artistCol = i;
                hasHeader = true;
            } else if (h.equals("album") || h.equals("album name") || h.equals("album_name") || h.equals("альбом")) {
                albumCol = i;
                hasHeader = true;
            } else if (h.equals("path") || h.equals("_data") || h.equals("file") || h.equals("filepath")) {
                pathCol = i;
                hasHeader = true;
            }
        }

        int startRow = hasHeader ? 1 : 0;
        if (!hasHeader) {
            titleCol = 0;
            if (firstRow.size() > 1) artistCol = 1;
            if (firstRow.size() > 2) albumCol = 2;
        }

        for (int r = startRow; r < lines.size(); r++) {
            List<String> cols = parseCsvRow(lines.get(r), delim);
            if (cols.isEmpty()) {
                continue;
            }
            String title = getCol(cols, titleCol);
            String artist = getCol(cols, artistCol);
            String album = getCol(cols, albumCol);
            String path = getCol(cols, pathCol);
            if (!title.isEmpty() || !album.isEmpty() || !path.isEmpty()) {
                out.add(new ParsedEntry(title, artist, album, path));
            }
        }
        return out;
    }

    private static String getCol(List<String> cols, int index) {
        if (index < 0 || index >= cols.size()) {
            return "";
        }
        return cols.get(index).trim();
    }

    private static char detectDelimiter(String headerLine) {
        int tabs = countChar(headerLine, '\t');
        int semis = countChar(headerLine, ';');
        int commas = countChar(headerLine, ',');
        if (tabs >= semis && tabs >= commas && tabs > 0) return '\t';
        if (semis > commas) return ';';
        return ',';
    }

    private static int countChar(String s, char c) {
        int count = 0;
        for (int i = 0; i < s.length(); i++) {
            if (s.charAt(i) == c) count++;
        }
        return count;
    }

    private static List<String> parseCsvRow(String line, char delim) {
        List<String> cols = new ArrayList<>();
        StringBuilder sb = new StringBuilder();
        boolean inQuotes = false;
        for (int i = 0; i < line.length(); i++) {
            char ch = line.charAt(i);
            if (ch == '"') {
                if (inQuotes && i + 1 < line.length() && line.charAt(i + 1) == '"') {
                    sb.append('"');
                    i++;
                } else {
                    inQuotes = !inQuotes;
                }
            } else if (ch == delim && !inQuotes) {
                cols.add(sb.toString());
                sb.setLength(0);
            } else {
                sb.append(ch);
            }
        }
        cols.add(sb.toString());
        return cols;
    }

    private static List<ParsedEntry> parsePlainText(String text) {
        List<ParsedEntry> out = new ArrayList<>();
        for (String raw : splitLines(text)) {
            ParsedEntry entry = parseTextLine(raw);
            if (entry != null) {
                out.add(entry);
            }
        }
        return out;
    }

    private static ParsedEntry parseTextLine(String raw) {
        String line = raw == null ? "" : raw.trim();
        if (line.isEmpty() || line.startsWith("#") || line.startsWith("//")) {
            return null;
        }
        if (line.contains("/") || line.contains("\\")) {
            String fromFile = titleFromPath(line);
            int sep = findArtistTitleSeparator(fromFile);
            if (sep > 0) {
                return new ParsedEntry(fromFile.substring(sep + 3), fromFile.substring(0, sep), "", line);
            }
            return new ParsedEntry(fromFile, "", "", line);
        }
        int sep = findArtistTitleSeparator(line);
        if (sep > 0) {
            return new ParsedEntry(line.substring(sep + 3), line.substring(0, sep), "", "");
        }
        return new ParsedEntry(line, "", "", "");
    }

    private static int findArtistTitleSeparator(String s) {
        int sep = s.indexOf(" - ");
        if (sep < 0) sep = s.indexOf("_-_");
        if (sep < 0) sep = s.indexOf(" \u2014 ");
        if (sep < 0) sep = s.indexOf(" \u2013 ");
        return sep;
    }

    private static boolean looksLikeCsv(String trimmed) {
        int nl = trimmed.indexOf('\n');
        String first = nl > 0 ? trimmed.substring(0, nl) : trimmed;
        String lower = first.toLowerCase(Locale.ROOT);
        return (first.contains(",") || first.contains(";") || first.contains("\t"))
                && (lower.contains("title") || lower.contains("artist") || lower.contains("track") || lower.contains("album"));
    }

    private static List<String> splitLines(String text) {
        List<String> lines = new ArrayList<>();
        BufferedReader reader = new BufferedReader(new StringReader(text));
        String line;
        try {
            while ((line = reader.readLine()) != null) {
                if (!line.trim().isEmpty()) {
                    lines.add(line);
                }
            }
        } catch (IOException ignored) {
        }
        return lines;
    }

    private static String titleFromPath(String path) {
        String p = path.replace('\\', '/');
        int slash = p.lastIndexOf('/');
        String name = slash >= 0 ? p.substring(slash + 1) : p;
        return stripExtension(name);
    }

    private static String stripExtension(String fileName) {
        if (fileName == null || fileName.isEmpty()) return "Imported";
        int dot = fileName.lastIndexOf('.');
        return dot > 0 ? fileName.substring(0, dot) : fileName;
    }

    private static String getExtension(String fileName) {
        if (fileName == null) return "";
        int dot = fileName.lastIndexOf('.');
        return dot > 0 && dot + 1 < fileName.length()
                ? fileName.substring(dot + 1).toLowerCase(Locale.ROOT)
                : "";
    }

    private static String readAllUtf8(InputStream in) throws IOException {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) != -1) {
            bos.write(buf, 0, n);
        }
        return new String(bos.toByteArray(), StandardCharsets.UTF_8);
    }
}
