package dev.vortexnode.samsungmusicx.extension;

import android.content.Context;
import android.net.Uri;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

public final class YtmApiClient {

    private static final String API_BASE = "https://music.youtube.com/youtubei/v1/";
    private static final String BROWSE_URL = API_BASE + "browse?prettyPrint=false";
    private static final String EDIT_PLAYLIST_URL = API_BASE + "browse/edit_playlist?prettyPrint=false";
    private static final String YT_WEB_ORIGIN = "https://www.youtube.com";
    private static final String YT_NOTIF_MENU_URL = YT_WEB_ORIGIN + "/youtubei/v1/notification/get_notification_menu?prettyPrint=false";
    private static final String YT_NOTIF_UNSEEN_URL = YT_WEB_ORIGIN + "/youtubei/v1/notification/get_unseen_count?prettyPrint=false";
    private static final String YT_WEB_CLIENT_NAME = "WEB";
    private static final String YT_WEB_CLIENT_VERSION = "2.20241204.01.00";
    private static final String ORIGIN = "https://music.youtube.com";
    private static final String CLIENT_NAME = "WEB_REMIX";
    private static final String CLIENT_VERSION = "1.20241204.01.00";
    private static final String USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36";
    private static final String ANDROID_MUSIC_BROWSE_URL =
            "https://youtubei.googleapis.com/youtubei/v1/browse?prettyPrint=false";
    private static final String ANDROID_MUSIC_CLIENT_NAME = "ANDROID_MUSIC";
    private static final String ANDROID_MUSIC_CLIENT_VERSION = "9.49.53";
    private static final String ANDROID_MUSIC_UA =
            "com.google.android.apps.youtube.music/9.49.53 (Linux; U; Android 16) gzip";
    private static volatile String sBellBrowseId = "";
    private static volatile String sBellParams = "";

    public static final class YtmChip {
        public final String title;
        public final String params;

        public YtmChip(String title, String params) {
            this.title = title;
            this.params = params;
        }
    }

    public static final class YtmItem {
        public final String title;
        public final String subtitle;
        public final String browseId;
        public final String playlistId;
        public final String videoId;
        public final String thumbUrl;

        public YtmItem(String title, String subtitle, String browseId, String playlistId, String videoId, String thumbUrl) {
            this.title = title == null ? "" : title;
            this.subtitle = subtitle == null ? "" : subtitle;
            this.browseId = browseId == null ? "" : browseId;
            this.playlistId = playlistId == null ? "" : playlistId;
            this.videoId = videoId == null ? "" : videoId;
            this.thumbUrl = thumbUrl == null ? "" : thumbUrl;
        }

        public boolean isPlaylistOrCollection() {
            return !browseId.isEmpty() || !playlistId.isEmpty();
        }
    }

    public static final class YtmSection {
        public final String title;
        public final List<YtmItem> items;

        public YtmSection(String title, List<YtmItem> items) {
            this.title = title;
            this.items = items;
        }
    }

    public static final class YtmHomeFeed {
        public final List<YtmChip> chips = new ArrayList<>();
        public final List<YtmSection> sections = new ArrayList<>();
    }

    public static final class YtmSearchResult {
        public final List<YtmSection> sections = new ArrayList<>();
        public String continuation = "";
    }

    public static final class YtmNotification {
        public final String title;
        public final String timeText;
        public final String thumbUrl;
        public final String browseId;
        public final String videoId;
        public final boolean read;

        public YtmNotification(String title, String timeText, String thumbUrl,
                               String browseId, String videoId, boolean read) {
            this.title = title == null ? "" : title;
            this.timeText = timeText == null ? "" : timeText;
            this.thumbUrl = thumbUrl == null ? "" : thumbUrl;
            this.browseId = browseId == null ? "" : browseId;
            this.videoId = videoId == null ? "" : videoId;
            this.read = read;
        }
    }

    public static final class YtmPlaylistResult {
        public final String title;
        public final String thumbUrl;
        public final List<YtmItem> tracks;

        public YtmPlaylistResult(String title, String thumbUrl, List<YtmItem> tracks) {
            this.title = title;
            this.thumbUrl = thumbUrl == null ? "" : thumbUrl;
            this.tracks = tracks;
        }
    }

    private YtmApiClient() {
    }

    public static List<YtmItem> search(Context context, String query) throws IOException {
        YtmSearchResult res = searchPage(context, query, null, null);
        List<YtmItem> out = new ArrayList<>();
        for (YtmSection sec : res.sections) {
            out.addAll(sec.items);
        }
        return out;
    }

    public static YtmSearchResult searchPage(Context context, String query, String params, String continuation) throws IOException {
        YtmSearchResult result = new YtmSearchResult();
        boolean hasCont = continuation != null && !continuation.trim().isEmpty();
        if (!hasCont && (query == null || query.trim().isEmpty())) return result;
        try {
            JSONObject body = new JSONObject();
            body.put("context", buildContextJson());
            if (hasCont) {
                body.put("continuation", continuation.trim());
            } else {
                body.put("query", query.trim());
                if (params != null && !params.trim().isEmpty()) {
                    body.put("params", params.trim());
                }
            }
            JSONObject root = postInnerTube(context, API_BASE + "search?prettyPrint=false", body);
            if (root == null) return result;
            if (hasCont) {
                parseSearchContinuation(root, result);
            } else {
                parseSearchRoot(root, result);
            }
            return result;
        } catch (IOException ioe) {
            throw ioe;
        } catch (Exception e) {
            throw new IOException(e.getMessage(), e);
        }
    }

    private static void parseSearchRoot(JSONObject root, YtmSearchResult result) {
        JSONObject contents = root.optJSONObject("contents");
        if (contents == null) return;
        JSONObject tabbed = contents.optJSONObject("tabbedSearchResultsRenderer");
        JSONObject slr = null;
        if (tabbed != null) {
            JSONArray tabs = tabbed.optJSONArray("tabs");
            if (tabs != null && tabs.length() > 0) {
                JSONObject t0 = tabs.optJSONObject(0);
                if (t0 != null) {
                    slr = optObjPath(t0, "tabRenderer", "content", "sectionListRenderer");
                }
            }
        }
        if (slr == null) {
            slr = findSectionListRenderer(root);
        }
        if (slr != null) {
            JSONArray secArr = slr.optJSONArray("contents");
            if (secArr != null) {
                for (int i = 0; i < secArr.length(); i++) {
                    JSONObject secObj = secArr.optJSONObject(i);
                    if (secObj == null) continue;
                    parseSearchSectionObject(secObj, result);
                }
            }
            String slrCont = extractContinuationToken(slr.optJSONArray("continuations"));
            if (!slrCont.isEmpty() && result.continuation.isEmpty()) {
                result.continuation = slrCont;
            }
        }
        if (result.sections.isEmpty()) {
            List<YtmItem> fallback = new ArrayList<>();
            collectSearchItemsRecursive(root, fallback);
            if (!fallback.isEmpty()) {
                result.sections.add(new YtmSection("", fallback));
            }
        }
    }

    private static void parseSearchSectionObject(JSONObject secObj, YtmSearchResult result) {
        JSONObject cardShelf = secObj.optJSONObject("musicCardShelfRenderer");
        if (cardShelf != null) {
            String secTitle = readRuns(optObjPath(cardShelf, "header", "musicCardShelfHeaderBasicRenderer", "title"));
            List<YtmItem> items = new ArrayList<>();
            String topTitle = readRuns(cardShelf.optJSONObject("title"));
            String topSub = readRuns(cardShelf.optJSONObject("subtitle"));
            String topThumb = extractLastThumb(cardShelf.optJSONObject("thumbnail"));
            String topBrowse = optPath(cardShelf, "title", "runs", "0");
            JSONObject topNav = null;
            JSONArray tRuns = optObjPath(cardShelf, "title") != null ? cardShelf.optJSONObject("title").optJSONArray("runs") : null;
            if (tRuns != null && tRuns.length() > 0 && tRuns.optJSONObject(0) != null) {
                topNav = tRuns.optJSONObject(0).optJSONObject("navigationEndpoint");
            }
            if (topNav == null) {
                topNav = optObjPath(cardShelf, "onTap");
            }
            String browseId = optPath(topNav, "browseEndpoint", "browseId");
            String videoId = optPath(topNav, "watchEndpoint", "videoId");
            String playlistId = optPath(topNav, "watchEndpoint", "playlistId");
            if (videoId.isEmpty()) {
                videoId = optPath(cardShelf, "buttons", "0");
            }
            if (!topTitle.isEmpty() && (!browseId.isEmpty() || !videoId.isEmpty() || !playlistId.isEmpty())) {
                items.add(new YtmItem(topTitle, topSub, browseId, playlistId, videoId, topThumb));
            }
            JSONArray subContents = cardShelf.optJSONArray("contents");
            if (subContents != null) {
                for (int j = 0; j < subContents.length(); j++) {
                    JSONObject itemWrap = subContents.optJSONObject(j);
                    if (itemWrap == null) continue;
                    JSONObject mrlir = itemWrap.optJSONObject("musicResponsiveListItemRenderer");
                    if (mrlir != null) {
                        YtmItem it = parseResponsiveItem(mrlir);
                        if (it != null) items.add(it);
                    }
                }
            }
            if (!items.isEmpty()) {
                result.sections.add(new YtmSection(secTitle, items));
            }
            return;
        }

        JSONObject shelf = secObj.optJSONObject("musicShelfRenderer");
        if (shelf != null) {
            String secTitle = readRuns(shelf.optJSONObject("title"));
            List<YtmItem> items = new ArrayList<>();
            JSONArray arr = shelf.optJSONArray("contents");
            if (arr != null) {
                for (int j = 0; j < arr.length(); j++) {
                    JSONObject w = arr.optJSONObject(j);
                    if (w == null) continue;
                    JSONObject mrlir = w.optJSONObject("musicResponsiveListItemRenderer");
                    if (mrlir != null) {
                        YtmItem it = parseResponsiveItem(mrlir);
                        if (it != null) items.add(it);
                    }
                }
            }
            if (!items.isEmpty()) {
                result.sections.add(new YtmSection(secTitle, items));
            }
            String cont = extractContinuationToken(shelf.optJSONArray("continuations"));
            if (!cont.isEmpty()) {
                result.continuation = cont;
            }
            return;
        }

        JSONObject itemSec = secObj.optJSONObject("itemSectionRenderer");
        if (itemSec != null) {
            List<YtmItem> items = new ArrayList<>();
            collectSearchItemsRecursive(itemSec, items);
            if (!items.isEmpty()) {
                result.sections.add(new YtmSection("", items));
            }
            String cont = extractContinuationToken(itemSec);
            if (!cont.isEmpty() && result.continuation.isEmpty()) {
                result.continuation = cont;
            }
        }
    }

    private static void parseSearchContinuation(JSONObject root, YtmSearchResult result) {
        List<YtmItem> items = new ArrayList<>();
        JSONObject contContents = root.optJSONObject("continuationContents");
        if (contContents != null) {
            JSONObject msCont = contContents.optJSONObject("musicShelfContinuation");
            if (msCont != null) {
                JSONArray arr = msCont.optJSONArray("contents");
                if (arr != null) {
                    for (int i = 0; i < arr.length(); i++) {
                        JSONObject w = arr.optJSONObject(i);
                        if (w == null) continue;
                        JSONObject mrlir = w.optJSONObject("musicResponsiveListItemRenderer");
                        if (mrlir != null) {
                            YtmItem it = parseResponsiveItem(mrlir);
                            if (it != null) items.add(it);
                        }
                    }
                }
                String next = extractContinuationToken(msCont.optJSONArray("continuations"));
                if (!next.isEmpty()) result.continuation = next;
            }
        }
        if (items.isEmpty()) {
            collectSearchItemsRecursive(root, items);
            String next = extractContinuationToken(root);
            if (!next.isEmpty()) result.continuation = next;
        }
        if (!items.isEmpty()) {
            result.sections.add(new YtmSection("", items));
        }
    }

    private static void collectSearchItemsRecursive(Object node, List<YtmItem> out) {
        if (node instanceof JSONObject) {
            JSONObject o = (JSONObject) node;
            JSONObject mrlir = o.optJSONObject("musicResponsiveListItemRenderer");
            if (mrlir != null) {
                YtmItem it = parseResponsiveItem(mrlir);
                if (it != null && !it.title.isEmpty()) out.add(it);
                return;
            }
            JSONObject mtrir = o.optJSONObject("musicTwoRowItemRenderer");
            if (mtrir != null) {
                YtmItem it = parseTwoRowItem(mtrir);
                if (it != null && !it.title.isEmpty()) out.add(it);
                return;
            }
            JSONArray names = o.names();
            if (names != null) {
                for (int i = 0; i < names.length(); i++) {
                    collectSearchItemsRecursive(o.opt(names.optString(i)), out);
                }
            }
        } else if (node instanceof JSONArray) {
            JSONArray arr = (JSONArray) node;
            for (int i = 0; i < arr.length(); i++) {
                collectSearchItemsRecursive(arr.opt(i), out);
            }
        }
    }

    public static YtmHomeFeed fetchHome(Context context, String chipParams) throws IOException {
        JSONObject root = postBrowse(context, "FEmusic_home", chipParams, null);
        YtmHomeFeed feed = new YtmHomeFeed();
        if (root == null) return feed;
        captureBellEndpoint(root);

        JSONObject sectionList = findSectionListRenderer(root);
        if (sectionList == null) return feed;

        JSONObject header = sectionList.optJSONObject("header");
        if (header != null) {
            JSONObject chipCloud = header.optJSONObject("chipCloudRenderer");
            if (chipCloud != null) {
                JSONArray chips = chipCloud.optJSONArray("chips");
                if (chips != null) {
                    for (int i = 0; i < chips.length(); i++) {
                        JSONObject cObj = chips.optJSONObject(i);
                        if (cObj == null) continue;
                        JSONObject chip = cObj.optJSONObject("chipCloudChipRenderer");
                        if (chip == null) continue;
                        String title = readRuns(chip.optJSONObject("text"));
                        String params = optPath(chip, "navigationEndpoint", "browseEndpoint", "params");
                        if (!title.isEmpty() && !params.isEmpty()) {
                            feed.chips.add(new YtmChip(title, params));
                        }
                    }
                }
            }
        }

        parseSections(sectionList.optJSONArray("contents"), feed.sections);
        return feed;
    }

    public static List<YtmItem> fetchMyPlaylists(Context context) throws IOException {
        List<YtmItem> out = new ArrayList<>();
        JSONObject root = postBrowse(context, "FEmusic_liked_playlists", null, null);
        if (root == null) return out;

        JSONObject sectionList = findSectionListRenderer(root);
        if (sectionList == null) return out;

        List<YtmSection> sections = new ArrayList<>();
        parseSections(sectionList.optJSONArray("contents"), sections);
        for (YtmSection sec : sections) {
            for (YtmItem item : sec.items) {
                if (!item.title.isEmpty() && (!item.browseId.isEmpty() || !item.playlistId.isEmpty() || !item.videoId.isEmpty())) {
                    out.add(item);
                }
            }
        }
        return out;
    }

    public static YtmPlaylistResult fetchPlaylistOrAlbum(Context context, String browseIdOrUrl) throws IOException {
        String browseId = resolveBrowseId(browseIdOrUrl);
        if (browseId.isEmpty()) {
            return new YtmPlaylistResult("YouTube Music", "", new ArrayList<>());
        }
        if (browseId.startsWith("VLRD") || browseId.startsWith("RD")) {
            String plId = browseId.startsWith("VL") ? browseId.substring(2) : browseId;
            YtmPlaylistResult mixRes = fetchWatchPlaylist(context, plId);
            if (!mixRes.tracks.isEmpty()) {
                return mixRes;
            }
        }
        JSONObject root = null;
        try {
            root = postBrowse(context, browseId, null, null);
        } catch (IOException ignored) {
        }
        if (root == null) {
            String plId = browseId.startsWith("VL") ? browseId.substring(2) : browseId;
            return fetchWatchPlaylist(context, plId);
        }

        String title = extractPlaylistTitle(root);
        String thumbUrl = extractPlaylistThumb(root);
        List<YtmItem> tracks = new ArrayList<>();
        collectTracksRecursive(root, tracks);
        if (tracks.isEmpty()) {
            String plId = browseId.startsWith("VL") ? browseId.substring(2) : browseId;
            YtmPlaylistResult fallbackRes = fetchWatchPlaylist(context, plId);
            if (!fallbackRes.tracks.isEmpty()) {
                return fallbackRes;
            }
        }

        Set<String> seenTokens = new HashSet<>();
        String continuation = extractContinuationToken(root);
        int pages = 0;
        while (continuation != null && !continuation.isEmpty() && !seenTokens.contains(continuation) && pages < 30) {
            seenTokens.add(continuation);
            pages++;
            JSONObject nextRoot = postBrowse(context, null, null, continuation);
            if (nextRoot == null) break;
            int before = tracks.size();
            collectTracksRecursive(nextRoot, tracks);
            if (tracks.size() == before) break;
            continuation = extractContinuationToken(nextRoot);
        }

        if (thumbUrl.isEmpty() && !tracks.isEmpty()) {
            thumbUrl = tracks.get(0).thumbUrl;
        }
        if (!thumbUrl.isEmpty()) {
            for (int i = 0; i < tracks.size(); i++) {
                YtmItem t = tracks.get(i);
                if (t.thumbUrl.isEmpty()) {
                    tracks.set(i, new YtmItem(t.title, t.subtitle, t.browseId, t.playlistId, t.videoId, thumbUrl));
                }
            }
        }
        return new YtmPlaylistResult(title.isEmpty() ? "YouTube Music" : title, thumbUrl, tracks);
    }

    public static boolean likeVideo(Context context, String videoId, String status) throws IOException {
        if (context == null || videoId == null || videoId.isEmpty()) return false;
        if (!YtmAuthStore.isLoggedIn(context)) {
            throw new IOException("Sign in required");
        }
        String endpoint;
        if ("LIKE".equalsIgnoreCase(status)) {
            endpoint = "like/like";
        } else if ("DISLIKE".equalsIgnoreCase(status)) {
            endpoint = "like/dislike";
        } else {
            endpoint = "like/removelike";
        }
        try {
            JSONObject body = new JSONObject();
            body.put("context", buildContextJson());
            JSONObject target = new JSONObject();
            target.put("videoId", videoId);
            body.put("target", target);
            postInnerTube(context, API_BASE + endpoint + "?prettyPrint=false", body);
            return true;
        } catch (IOException ioe) {
            throw ioe;
        } catch (Exception e) {
            throw new IOException(e.getMessage(), e);
        }
    }

    public static boolean addVideoToPlaylist(Context context, String playlistIdOrBrowseId, String videoId) throws IOException {
        if (context == null || playlistIdOrBrowseId == null || playlistIdOrBrowseId.isEmpty()
                || videoId == null || videoId.isEmpty()) {
            return false;
        }
        if (!YtmAuthStore.isLoggedIn(context)) {
            throw new IOException("Sign in required");
        }
        String cleanId = playlistIdOrBrowseId.trim();
        if (cleanId.startsWith("VL")) {
            cleanId = cleanId.substring(2);
        }
        try {
            JSONObject body = new JSONObject();
            body.put("context", buildContextJson());
            body.put("playlistId", cleanId);
            JSONObject action = new JSONObject();
            action.put("action", "ACTION_ADD_VIDEO");
            action.put("addedVideoId", videoId);
            JSONArray actions = new JSONArray();
            actions.put(action);
            body.put("actions", actions);
            JSONObject resp = postInnerTube(context, EDIT_PLAYLIST_URL, body);
            String st = resp == null ? "" : resp.optString("status", "");
            return st.isEmpty() || "STATUS_SUCCEEDED".equals(st);
        } catch (IOException ioe) {
            throw ioe;
        } catch (Exception e) {
            throw new IOException(e.getMessage(), e);
        }
    }

    public static String resolveBrowseId(String input) {
        if (input == null) return "";
        String s = input.trim();
        if (s.isEmpty()) return "";
        if (s.startsWith("http://") || s.startsWith("https://")) {
            try {
                Uri uri = Uri.parse(s);
                String list = uri.getQueryParameter("list");
                if (list != null && !list.isEmpty()) {
                    return list.startsWith("VL") ? list : "VL" + list;
                }
                String v = uri.getQueryParameter("v");
                if (v != null && !v.isEmpty()) {
                    return "VL" + v;
                }
            } catch (Exception ignored) {
            }
        }
        if (s.startsWith("PL") || s.startsWith("OLAK") || s.startsWith("RD") || s.equals("LM")) {
            return "VL" + s;
        }
        return s;
    }

    private static JSONObject buildContextJson() throws Exception {
        JSONObject client = new JSONObject();
        client.put("clientName", CLIENT_NAME);
        client.put("clientVersion", CLIENT_VERSION);
        String lang = Locale.getDefault().getLanguage();
        client.put("hl", (lang == null || lang.isEmpty()) ? "en" : lang);
        String country = Locale.getDefault().getCountry();
        client.put("gl", (country == null || country.isEmpty()) ? "US" : country);

        JSONObject ctx = new JSONObject();
        ctx.put("client", client);
        return ctx;
    }

    private static JSONObject postBrowse(Context context, String browseId, String params, String continuation) throws IOException {
        try {
            JSONObject body = new JSONObject();
            body.put("context", buildContextJson());
            if (continuation != null && !continuation.isEmpty()) {
                body.put("continuation", continuation);
            } else if (browseId != null && !browseId.isEmpty()) {
                body.put("browseId", browseId);
                if (params != null && !params.isEmpty()) {
                    body.put("params", params);
                }
            }
            return postInnerTube(context, BROWSE_URL, body);
        } catch (IOException ioe) {
            throw ioe;
        } catch (Exception e) {
            throw new IOException(e.getMessage(), e);
        }
    }

    private static JSONObject postInnerTube(Context context, String url, JSONObject body) throws IOException {
        try {
            HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
            conn.setRequestMethod("POST");
            conn.setConnectTimeout(15000);
            conn.setReadTimeout(20000);
            conn.setDoOutput(true);
            conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
            conn.setRequestProperty("User-Agent", USER_AGENT);
            conn.setRequestProperty("Origin", ORIGIN);
            conn.setRequestProperty("Referer", ORIGIN + "/");
            conn.setRequestProperty("X-Youtube-Client-Name", "67");
            conn.setRequestProperty("X-Youtube-Client-Version", CLIENT_VERSION);

            if (YtmAuthStore.isLoggedIn(context)) {
                String auth = YtmAuthStore.buildSapisidHashAuth(context);
                if (!auth.isEmpty()) {
                    conn.setRequestProperty("Authorization", auth);
                }
                conn.setRequestProperty("Cookie", YtmAuthStore.getCookies(context));
                conn.setRequestProperty("X-Origin", ORIGIN);
            }

            byte[] payload = body.toString().getBytes(StandardCharsets.UTF_8);
            try (OutputStream os = conn.getOutputStream()) {
                os.write(payload);
            }

            int code = conn.getResponseCode();
            InputStream is = code >= 200 && code < 400 ? conn.getInputStream() : conn.getErrorStream();
            String resp = is == null ? "" : readAll(is);
            if (code >= 400) {
                throw new IOException("HTTP " + code);
            }
            return new JSONObject(resp);
        } catch (IOException ioe) {
            throw ioe;
        } catch (Exception e) {
            throw new IOException(e.getMessage(), e);
        }
    }

    private static JSONObject findSectionListRenderer(JSONObject root) {
        JSONObject single = root.optJSONObject("contents");
        if (single == null) return null;
        JSONObject sc = single.optJSONObject("singleColumnBrowseResultsRenderer");
        if (sc != null) {
            JSONArray tabs = sc.optJSONArray("tabs");
            if (tabs != null && tabs.length() > 0) {
                JSONObject t0 = tabs.optJSONObject(0);
                if (t0 != null) {
                    JSONObject tr = t0.optJSONObject("tabRenderer");
                    if (tr != null) {
                        JSONObject content = tr.optJSONObject("content");
                        if (content != null) {
                            return content.optJSONObject("sectionListRenderer");
                        }
                    }
                }
            }
        }
        return single.optJSONObject("sectionListRenderer");
    }

    private static void parseSections(JSONArray contents, List<YtmSection> out) {
        if (contents == null) return;
        for (int i = 0; i < contents.length(); i++) {
            JSONObject secObj = contents.optJSONObject(i);
            if (secObj == null) continue;

            JSONObject carousel = secObj.optJSONObject("musicCarouselShelfRenderer");
            if (carousel != null) {
                String title = readRuns(carousel.optJSONObject("header") != null
                        ? carousel.optJSONObject("header").optJSONObject("musicCarouselShelfBasicHeaderRenderer") != null
                        ? carousel.optJSONObject("header").optJSONObject("musicCarouselShelfBasicHeaderRenderer").optJSONObject("title")
                        : null
                        : null);
                List<YtmItem> items = new ArrayList<>();
                parseShelfItems(carousel.optJSONArray("contents"), items);
                if (!items.isEmpty()) {
                    out.add(new YtmSection(title, items));
                }
                continue;
            }

            JSONObject shelf = secObj.optJSONObject("musicShelfRenderer");
            if (shelf != null) {
                String title = readRuns(shelf.optJSONObject("title"));
                List<YtmItem> items = new ArrayList<>();
                parseShelfItems(shelf.optJSONArray("contents"), items);
                if (!items.isEmpty()) {
                    out.add(new YtmSection(title, items));
                }
                continue;
            }

            JSONObject grid = secObj.optJSONObject("gridRenderer");
            if (grid != null) {
                String title = "";
                JSONObject hdr = grid.optJSONObject("header");
                if (hdr != null && hdr.optJSONObject("gridHeaderRenderer") != null) {
                    title = readRuns(hdr.optJSONObject("gridHeaderRenderer").optJSONObject("title"));
                }
                List<YtmItem> items = new ArrayList<>();
                parseShelfItems(grid.optJSONArray("items"), items);
                if (!items.isEmpty()) {
                    out.add(new YtmSection(title, items));
                }
            }
        }
    }

    private static void parseShelfItems(JSONArray arr, List<YtmItem> out) {
        if (arr == null) return;
        for (int i = 0; i < arr.length(); i++) {
            JSONObject obj = arr.optJSONObject(i);
            if (obj == null) continue;

            JSONObject twoRow = obj.optJSONObject("musicTwoRowItemRenderer");
            if (twoRow != null) {
                YtmItem item = parseTwoRowItem(twoRow);
                if (item != null) out.add(item);
                continue;
            }

            JSONObject resp = obj.optJSONObject("musicResponsiveListItemRenderer");
            if (resp != null) {
                YtmItem item = parseResponsiveItem(resp);
                if (item != null) out.add(item);
            }
        }
    }

    private static YtmItem parseTwoRowItem(JSONObject o) {
        String title = readRuns(o.optJSONObject("title"));
        if (title.isEmpty()) return null;
        String subtitle = readRuns(o.optJSONObject("subtitle"));
        String browseId = optPath(o, "navigationEndpoint", "browseEndpoint", "browseId");
        String videoId = optPath(o, "navigationEndpoint", "watchEndpoint", "videoId");
        String playlistId = optPath(o, "navigationEndpoint", "watchEndpoint", "playlistId");
        if (playlistId.isEmpty()) {
            playlistId = optPath(o, "navigationEndpoint", "watchPlaylistEndpoint", "playlistId");
        }
        String thumb = extractLastThumb(o.optJSONObject("thumbnailRenderer"));
        return new YtmItem(title, subtitle, browseId, playlistId, videoId, thumb);
    }

    private static YtmItem parseResponsiveItem(JSONObject o) {
        JSONArray flex = o.optJSONArray("flexColumns");
        if (flex == null || flex.length() == 0) return null;
        String title = readFlexColumn(flex.optJSONObject(0));
        if (title.isEmpty()) return null;
        StringBuilder subSb = new StringBuilder();
        for (int i = 1; i < flex.length(); i++) {
            String part = readFlexColumn(flex.optJSONObject(i));
            if (!part.isEmpty()) {
                if (subSb.length() > 0) subSb.append(" \u2022 ");
                subSb.append(part);
            }
        }
        String fixed = "";
        JSONArray fixedCols = o.optJSONArray("fixedColumns");
        if (fixedCols != null && fixedCols.length() > 0) {
            JSONObject fc0 = fixedCols.optJSONObject(0);
            if (fc0 != null && fc0.optJSONObject("musicResponsiveListItemFixedColumnRenderer") != null) {
                fixed = readRuns(fc0.optJSONObject("musicResponsiveListItemFixedColumnRenderer").optJSONObject("text"));
            }
        }
        if (!fixed.isEmpty()) {
            if (subSb.length() > 0) subSb.append(" \u2022 ");
            subSb.append(fixed);
        }
        String subtitle = subSb.toString();

        String videoId = optPath(
                o,
                "overlay",
                "musicItemThumbnailOverlayRenderer",
                "content",
                "musicPlayButtonRenderer",
                "playNavigationEndpoint",
                "watchEndpoint",
                "videoId"
        );
        String playlistId = optPath(
                o,
                "overlay",
                "musicItemThumbnailOverlayRenderer",
                "content",
                "musicPlayButtonRenderer",
                "playNavigationEndpoint",
                "watchEndpoint",
                "playlistId"
        );
        if (videoId.isEmpty()) {
            videoId = optPath(o, "playlistItemData", "videoId");
        }
        String browseId = optPath(o, "navigationEndpoint", "browseEndpoint", "browseId");
        String thumb = extractLastThumb(o.optJSONObject("thumbnail"));
        return new YtmItem(title, subtitle, browseId, playlistId, videoId, thumb);
    }

    private static String extractPlaylistTitle(JSONObject root) {
        JSONObject header = root.optJSONObject("header");
        if (header != null) {
            JSONObject detail = header.optJSONObject("musicDetailHeaderRenderer");
            if (detail != null) {
                String t = readRuns(detail.optJSONObject("title"));
                if (!t.isEmpty()) return t;
            }
            JSONObject editable = header.optJSONObject("musicEditablePlaylistDetailHeaderRenderer");
            if (editable != null) {
                JSONObject inner = editable.optJSONObject("header");
                if (inner != null && inner.optJSONObject("musicDetailHeaderRenderer") != null) {
                    String t = readRuns(inner.optJSONObject("musicDetailHeaderRenderer").optJSONObject("title"));
                    if (!t.isEmpty()) return t;
                }
                if (inner != null && inner.optJSONObject("musicResponsiveHeaderRenderer") != null) {
                    String t = readRuns(inner.optJSONObject("musicResponsiveHeaderRenderer").optJSONObject("title"));
                    if (!t.isEmpty()) return t;
                }
            }
            JSONObject resp = header.optJSONObject("musicResponsiveHeaderRenderer");
            if (resp != null) {
                String t = readRuns(resp.optJSONObject("title"));
                if (!t.isEmpty()) return t;
            }
            JSONObject imm = header.optJSONObject("musicImmersiveHeaderRenderer");
            if (imm != null) {
                String t = readRuns(imm.optJSONObject("title"));
                if (!t.isEmpty()) return t;
            }
        }
        return "";
    }

    private static String extractPlaylistThumb(JSONObject root) {
        JSONObject header = root.optJSONObject("header");
        if (header != null) {
            JSONObject detail = header.optJSONObject("musicDetailHeaderRenderer");
            if (detail != null) {
                String t = extractLastThumb(detail.optJSONObject("thumbnail"));
                if (!t.isEmpty()) return t;
            }
            JSONObject editable = header.optJSONObject("musicEditablePlaylistDetailHeaderRenderer");
            if (editable != null) {
                JSONObject inner = editable.optJSONObject("header");
                if (inner != null && inner.optJSONObject("musicDetailHeaderRenderer") != null) {
                    String t = extractLastThumb(inner.optJSONObject("musicDetailHeaderRenderer").optJSONObject("thumbnail"));
                    if (!t.isEmpty()) return t;
                }
                if (inner != null && inner.optJSONObject("musicResponsiveHeaderRenderer") != null) {
                    String t = extractLastThumb(inner.optJSONObject("musicResponsiveHeaderRenderer").optJSONObject("thumbnail"));
                    if (!t.isEmpty()) return t;
                }
            }
            JSONObject resp = header.optJSONObject("musicResponsiveHeaderRenderer");
            if (resp != null) {
                String t = extractLastThumb(resp.optJSONObject("thumbnail"));
                if (!t.isEmpty()) return t;
            }
        }
        return "";
    }

    private static String extractContinuationToken(Object node) {
        if (node instanceof JSONObject) {
            JSONObject o = (JSONObject) node;
            JSONObject nextCont = o.optJSONObject("nextContinuationData");
            if (nextCont != null) {
                String tok = nextCont.optString("continuation", "").trim();
                if (!tok.isEmpty()) return tok;
            }
            JSONObject contItem = o.optJSONObject("continuationItemRenderer");
            if (contItem != null) {
                String tok = optPath(contItem, "continuationEndpoint", "continuationCommand", "token");
                if (!tok.isEmpty()) return tok;
            }
            JSONArray names = o.names();
            if (names != null) {
                for (int i = 0; i < names.length(); i++) {
                    String key = names.optString(i);
                    String tok = extractContinuationToken(o.opt(key));
                    if (!tok.isEmpty()) return tok;
                }
            }
        } else if (node instanceof JSONArray) {
            JSONArray arr = (JSONArray) node;
            for (int i = 0; i < arr.length(); i++) {
                String tok = extractContinuationToken(arr.opt(i));
                if (!tok.isEmpty()) return tok;
            }
        }
        return "";
    }

    private static void collectTracksRecursive(Object node, List<YtmItem> out) {
        if (node instanceof JSONObject) {
            JSONObject o = (JSONObject) node;
            JSONObject resp = o.optJSONObject("musicResponsiveListItemRenderer");
            if (resp != null) {
                YtmItem item = parseResponsiveItem(resp);
                if (item != null) out.add(item);
                return;
            }
            JSONObject respHdr = o.optJSONObject("musicResponsiveHeaderRenderer");
            if (respHdr != null) {
                return;
            }
            JSONArray names = o.names();
            if (names != null) {
                for (int i = 0; i < names.length(); i++) {
                    String key = names.optString(i);
                    collectTracksRecursive(o.opt(key), out);
                }
            }
        } else if (node instanceof JSONArray) {
            JSONArray arr = (JSONArray) node;
            for (int i = 0; i < arr.length(); i++) {
                collectTracksRecursive(arr.opt(i), out);
            }
        }
    }

    private static String readFlexColumn(JSONObject col) {
        if (col == null) return "";
        JSONObject r = col.optJSONObject("musicResponsiveListItemFlexColumnRenderer");
        if (r == null) return "";
        return readRuns(r.optJSONObject("text"));
    }

    private static String readRuns(JSONObject obj) {
        if (obj == null) return "";
        JSONArray runs = obj.optJSONArray("runs");
        if (runs == null) return obj.optString("simpleText", "").trim();
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < runs.length(); i++) {
            JSONObject r = runs.optJSONObject(i);
            if (r != null) {
                sb.append(r.optString("text", ""));
            }
        }
        return sb.toString().trim();
    }

    private static String extractLastThumb(JSONObject container) {
        if (container == null) return "";
        JSONObject mtr = container.optJSONObject("musicThumbnailRenderer");
        if (mtr == null) mtr = container;
        JSONObject thumb = mtr.optJSONObject("thumbnail");
        if (thumb == null) return "";
        JSONArray arr = thumb.optJSONArray("thumbnails");
        if (arr == null || arr.length() == 0) return "";
        JSONObject last = arr.optJSONObject(arr.length() - 1);
        return last == null ? "" : last.optString("url", "");
    }

    private static String optPath(JSONObject root, String... keys) {
        JSONObject cur = root;
        for (int i = 0; i < keys.length - 1; i++) {
            if (cur == null) return "";
            cur = cur.optJSONObject(keys[i]);
        }
        return cur == null ? "" : cur.optString(keys[keys.length - 1], "").trim();
    }

    private static String readAll(InputStream is) throws IOException {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = is.read(buf)) != -1) {
            bos.write(buf, 0, n);
        }
        return new String(bos.toByteArray(), StandardCharsets.UTF_8);
    }

    private static JSONObject buildWebContextJson() throws Exception {
        JSONObject client = new JSONObject();
        client.put("clientName", YT_WEB_CLIENT_NAME);
        client.put("clientVersion", YT_WEB_CLIENT_VERSION);
        String lang = Locale.getDefault().getLanguage();
        client.put("hl", (lang == null || lang.isEmpty()) ? "en" : lang);
        String country = Locale.getDefault().getCountry();
        client.put("gl", (country == null || country.isEmpty()) ? "US" : country);
        JSONObject ctx = new JSONObject();
        ctx.put("client", client);
        return ctx;
    }

    private static JSONObject postWebInnerTube(Context context, String url, JSONObject body) throws IOException {
        try {
            HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
            conn.setRequestMethod("POST");
            conn.setConnectTimeout(15000);
            conn.setReadTimeout(20000);
            conn.setDoOutput(true);
            conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
            conn.setRequestProperty("User-Agent", USER_AGENT);
            conn.setRequestProperty("Origin", YT_WEB_ORIGIN);
            conn.setRequestProperty("Referer", YT_WEB_ORIGIN + "/");
            conn.setRequestProperty("X-Youtube-Client-Name", "1");
            conn.setRequestProperty("X-Youtube-Client-Version", YT_WEB_CLIENT_VERSION);

            if (YtmAuthStore.isLoggedIn(context)) {
                String auth = YtmAuthStore.buildSapisidHashAuth(context, YT_WEB_ORIGIN);
                if (!auth.isEmpty()) {
                    conn.setRequestProperty("Authorization", auth);
                }
                conn.setRequestProperty("Cookie", YtmAuthStore.getCookies(context));
                conn.setRequestProperty("X-Origin", YT_WEB_ORIGIN);
            }

            byte[] payload = body.toString().getBytes(StandardCharsets.UTF_8);
            try (OutputStream os = conn.getOutputStream()) {
                os.write(payload);
            }

            int code = conn.getResponseCode();
            InputStream is = code >= 200 && code < 400 ? conn.getInputStream() : conn.getErrorStream();
            String resp = is == null ? "" : readAll(is);
            if (code >= 400) {
                throw new IOException("HTTP " + code);
            }
            return new JSONObject(resp);
        } catch (IOException ioe) {
            throw ioe;
        } catch (Exception e) {
            throw new IOException(e.getMessage(), e);
        }
    }

    public static int fetchUnseenNotificationCount(Context context) {
        if (context == null || !YtmAuthStore.isLoggedIn(context)) return 0;
        try {
            JSONObject body = new JSONObject();
            body.put("context", buildWebContextJson());
            JSONObject root = postWebInnerTube(context, YT_NOTIF_UNSEEN_URL, body);
            if (root == null) return 0;
            if (root.has("unseenCount")) {
                return root.optInt("unseenCount", 0);
            }
            JSONArray actions = root.optJSONArray("actions");
            if (actions != null) {
                for (int i = 0; i < actions.length(); i++) {
                    JSONObject act = actions.optJSONObject(i);
                    if (act == null) continue;
                    JSONObject upd = act.optJSONObject("updateNotificationsUnseenCountAction");
                    if (upd != null) {
                        return upd.optInt("unseenCount", 0);
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return 0;
    }

    private static void captureBellEndpoint(Object node) {
        if (node instanceof JSONObject) {
            JSONObject o = (JSONObject) node;
            JSONObject notifBtn = o.optJSONObject("notificationTopbarButtonRenderer");
            if (notifBtn != null) {
                JSONObject nav = notifBtn.optJSONObject("navigationEndpoint");
                if (nav == null) nav = notifBtn.optJSONObject("menuRequest");
                if (nav != null) {
                    JSONObject be = nav.optJSONObject("browseEndpoint");
                    if (be != null) {
                        String bid = be.optString("browseId", "");
                        if (!bid.isEmpty()) {
                            sBellBrowseId = bid;
                            sBellParams = be.optString("params", "");
                            return;
                        }
                    }
                }
            }
            JSONObject btn = o.optJSONObject("buttonRenderer");
            if (btn != null) {
                String iconType = optPath(btn, "icon", "iconType");
                if (iconType.contains("BELL") || iconType.contains("NOTIFICATION")) {
                    JSONObject be = optObjPath(btn, "navigationEndpoint", "browseEndpoint");
                    if (be != null) {
                        String bid = be.optString("browseId", "");
                        if (!bid.isEmpty()) {
                            sBellBrowseId = bid;
                            sBellParams = be.optString("params", "");
                            return;
                        }
                    }
                }
            }
            JSONArray names = o.names();
            if (names != null) {
                for (int i = 0; i < names.length(); i++) {
                    captureBellEndpoint(o.opt(names.optString(i)));
                }
            }
        } else if (node instanceof JSONArray) {
            JSONArray arr = (JSONArray) node;
            for (int i = 0; i < arr.length(); i++) {
                captureBellEndpoint(arr.opt(i));
            }
        }
    }

    private static JSONObject optObjPath(JSONObject obj, String... keys) {
        JSONObject cur = obj;
        for (String k : keys) {
            if (cur == null) return null;
            cur = cur.optJSONObject(k);
        }
        return cur;
    }

    private static JSONObject postAndroidMusicBrowse(Context context, String browseId, String params) throws IOException {
        HttpURLConnection conn = null;
        try {
            JSONObject client = new JSONObject();
            client.put("clientName", ANDROID_MUSIC_CLIENT_NAME);
            client.put("clientVersion", ANDROID_MUSIC_CLIENT_VERSION);
            client.put("hl", Locale.getDefault().getLanguage().isEmpty() ? "ru" : Locale.getDefault().getLanguage());
            client.put("gl", Locale.getDefault().getCountry().isEmpty() ? "RU" : Locale.getDefault().getCountry());
            JSONObject ctx = new JSONObject();
            ctx.put("client", client);
            JSONObject body = new JSONObject();
            body.put("context", ctx);
            body.put("browseId", browseId);
            if (params != null && !params.isEmpty()) {
                body.put("params", params);
            }

            conn = (HttpURLConnection) new URL(ANDROID_MUSIC_BROWSE_URL).openConnection();
            conn.setRequestMethod("POST");
            conn.setConnectTimeout(15000);
            conn.setReadTimeout(20000);
            conn.setDoOutput(true);
            conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
            conn.setRequestProperty("User-Agent", ANDROID_MUSIC_UA);
            conn.setRequestProperty("X-Youtube-Client-Name", "21");
            conn.setRequestProperty("X-Youtube-Client-Version", ANDROID_MUSIC_CLIENT_VERSION);
            if (YtmAuthStore.isLoggedIn(context)) {
                String auth = YtmAuthStore.buildSapisidHashAuth(context, ORIGIN);
                if (!auth.isEmpty()) {
                    conn.setRequestProperty("Authorization", auth);
                }
                conn.setRequestProperty("Cookie", YtmAuthStore.getCookies(context));
                conn.setRequestProperty("X-Origin", ORIGIN);
            }
            byte[] payload = body.toString().getBytes(StandardCharsets.UTF_8);
            try (OutputStream os = conn.getOutputStream()) {
                os.write(payload);
            }
            int code = conn.getResponseCode();
            InputStream is = code >= 200 && code < 400 ? conn.getInputStream() : conn.getErrorStream();
            String resp = is == null ? "" : readAll(is);
            if (code >= 400) return null;
            return new JSONObject(resp);
        } catch (Throwable ignored) {
            return null;
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    public static List<YtmNotification> fetchNotifications(Context context) throws IOException {
        List<YtmNotification> out = new ArrayList<>();
        if (context == null || !YtmAuthStore.isLoggedIn(context)) return out;
        try {
            // 1. Collect user's YouTube Music followed/library artists & channel IDs
            Set<String> musicArtists = new HashSet<>();
            Set<String> musicChannels = new HashSet<>();
            collectUserMusicArtists(context, musicArtists, musicChannels);

            // 2. Fetch personal inbox from WEB FEnotifications_inbox (paginated up to 8 pages)
            List<YtmNotification> rawInbox = new ArrayList<>();
            Set<String> seenKeys = new HashSet<>();
            try {
                JSONObject webInboxBody = new JSONObject();
                webInboxBody.put("context", buildWebContextJson());
                webInboxBody.put("browseId", "FEnotifications_inbox");
                JSONObject webInboxRoot = postWebInnerTube(
                        context, YT_WEB_ORIGIN + "/youtubei/v1/browse?prettyPrint=false", webInboxBody);
                if (webInboxRoot != null) {
                    collectNotificationsFiltered(webInboxRoot, rawInbox, seenKeys, musicArtists, musicChannels, true);
                    String cont = extractContinuationToken(webInboxRoot);
                    int pages = 0;
                    Set<String> seenCont = new HashSet<>();
                    while (cont != null && !cont.isEmpty() && !seenCont.contains(cont) && pages < 8 && rawInbox.size() < 100) {
                        seenCont.add(cont);
                        pages++;
                        JSONObject nextBody = new JSONObject();
                        nextBody.put("context", buildWebContextJson());
                        nextBody.put("continuation", cont);
                        JSONObject nextRoot = postWebInnerTube(
                                context, YT_WEB_ORIGIN + "/youtubei/v1/browse?prettyPrint=false", nextBody);
                        if (nextRoot == null) break;
                        int before = rawInbox.size();
                        collectNotificationsFiltered(nextRoot, rawInbox, seenKeys, musicArtists, musicChannels, true);
                        cont = extractContinuationToken(nextRoot);
                        if (rawInbox.size() == before && (cont == null || cont.isEmpty())) break;
                    }
                }
            } catch (Throwable ignored) {
            }

            // 3. Also include older items from get_notification_menu (deduplicated by videoId/browseId)
            if (rawInbox.size() < 20) {
                try {
                    JSONObject body = new JSONObject();
                    body.put("context", buildWebContextJson());
                    body.put("notificationsMenuRequestType", "NOTIFICATIONS_MENU_REQUEST_TYPE_INBOX");
                    JSONObject root = postWebInnerTube(context, YT_NOTIF_MENU_URL, body);
                    if (root != null) {
                        collectNotificationsFiltered(root, rawInbox, seenKeys, musicArtists, musicChannels, true);
                        String cont = extractContinuationToken(root);
                        int pages = 0;
                        Set<String> seenCont = new HashSet<>();
                        while (cont != null && !cont.isEmpty() && !seenCont.contains(cont) && pages < 3 && rawInbox.size() < 60) {
                            seenCont.add(cont);
                            pages++;
                            JSONObject nextBody = new JSONObject();
                            nextBody.put("context", buildWebContextJson());
                            nextBody.put("continuation", cont);
                            JSONObject nextRoot = postWebInnerTube(context, YT_NOTIF_MENU_URL, nextBody);
                            if (nextRoot == null) break;
                            int before = rawInbox.size();
                            collectNotificationsFiltered(nextRoot, rawInbox, seenKeys, musicArtists, musicChannels, true);
                            if (rawInbox.size() == before) break;
                            cont = extractContinuationToken(nextRoot);
                        }
                    }
                } catch (Throwable ignored) {
                }
            }

            out.addAll(rawInbox);

            // 4. Add latest uploads from FEsubscriptions strictly filtered to user's YTM music channels/artists
            if (out.size() < 15 && (!musicChannels.isEmpty() || !musicArtists.isEmpty())) {
                try {
                    JSONObject subBody = new JSONObject();
                    subBody.put("context", buildWebContextJson());
                    subBody.put("browseId", "FEsubscriptions");
                    JSONObject subRoot = postWebInnerTube(
                            context, YT_WEB_ORIGIN + "/youtubei/v1/browse?prettyPrint=false", subBody);
                    if (subRoot != null) {
                        collectSubscriptionMusicVideos(subRoot, out, seenKeys, musicArtists, musicChannels);
                    }
                } catch (Throwable ignored) {
                }
            }

            // 5. If still fewer than 5 items, fetch latest releases from user's own followed YTM library artists
            if (out.size() < 5 && !musicChannels.isEmpty()) {
                collectFollowedArtistReleases(context, musicChannels, out, seenKeys);
            }
        } catch (Exception e) {
            throw new IOException(e.getMessage(), e);
        }
        return out;
    }

    private static void collectFollowedArtistReleases(Context context, Set<String> musicChannels,
                                                      List<YtmNotification> out, Set<String> seenKeys) {
        List<String> artistIds = new ArrayList<>();
        for (String ch : musicChannels) {
            if (ch != null && ch.startsWith("UC")) {
                artistIds.add(ch);
                if (artistIds.size() >= 10) break;
            }
        }
        if (artistIds.isEmpty()) return;
        ExecutorService pool = Executors.newFixedThreadPool(4);
        List<Future<List<YtmNotification>>> futures = new ArrayList<>();
        for (final String artistId : artistIds) {
            futures.add(pool.submit(() -> {
                List<YtmNotification> items = new ArrayList<>();
                try {
                    JSONObject root = postBrowse(context, artistId, null, null);
                    if (root == null) return items;
                    String artistName = extractArtistHeaderTitle(root);
                    YtmHomeFeed parsed = new YtmHomeFeed();
                    JSONObject slr = findSectionListRenderer(root);
                    if (slr != null) {
                        parseSections(slr.optJSONArray("contents"), parsed.sections);
                    }
                    int addedForArtist = 0;
                    for (YtmSection sec : parsed.sections) {
                        for (YtmItem it : sec.items) {
                            if (it.title.isEmpty()) continue;
                            boolean isRelease = it.browseId.startsWith("MPRE")
                                    || it.browseId.startsWith("OLAK")
                                    || !it.videoId.isEmpty();
                            if (!isRelease) continue;
                            String msg = artistName.isEmpty() ? it.title : (artistName + ": " + it.title);
                            String sub = it.subtitle.isEmpty() ? sec.title : it.subtitle;
                            items.add(new YtmNotification(msg, sub, it.thumbUrl, it.browseId, it.videoId, true));
                            addedForArtist++;
                            if (addedForArtist >= 2) break;
                        }
                        if (addedForArtist >= 2) break;
                    }
                } catch (Throwable ignored) {
                }
                return items;
            }));
        }
        pool.shutdown();
        for (Future<List<YtmNotification>> f : futures) {
            try {
                List<YtmNotification> list = f.get();
                if (list != null) {
                    for (YtmNotification n : list) {
                        String dedup = !n.videoId.isEmpty() ? ("v:" + n.videoId)
                                : (!n.browseId.isEmpty() ? ("b:" + n.browseId) : (n.title + "|" + n.timeText));
                        if (seenKeys.add(dedup)) {
                            out.add(n);
                        }
                    }
                }
            } catch (Throwable ignored) {
            }
        }
    }

    private static String extractArtistHeaderTitle(JSONObject root) {
        JSONObject header = root.optJSONObject("header");
        if (header == null) return "";
        JSONObject imm = header.optJSONObject("musicImmersiveHeaderRenderer");
        if (imm != null) {
            String t = readRuns(imm.optJSONObject("title"));
            if (!t.isEmpty()) return t;
        }
        JSONObject vis = header.optJSONObject("musicVisualHeaderRenderer");
        if (vis != null) {
            String t = readRuns(vis.optJSONObject("title"));
            if (!t.isEmpty()) return t;
        }
        return extractPlaylistTitle(root);
    }

    private static void collectSubscriptionMusicVideos(Object node, List<YtmNotification> out,
                                                       Set<String> seenKeys,
                                                       Set<String> musicArtists,
                                                       Set<String> musicChannels) {
        if (out.size() >= 60) return;
        if (node instanceof JSONObject) {
            JSONObject o = (JSONObject) node;
            String[] keys = new String[]{"videoRenderer", "gridVideoRenderer"};
            for (String k : keys) {
                JSONObject vr = o.optJSONObject(k);
                if (vr != null) {
                    String videoId = vr.optString("videoId", "");
                    String title = readRuns(vr.optJSONObject("title"));
                    String time = readRuns(vr.optJSONObject("publishedTimeText"));
                    String thumb = extractLastDirectThumb(vr.optJSONObject("thumbnail"));
                    JSONObject ownerObj = vr.optJSONObject("ownerText");
                    if (ownerObj == null) ownerObj = vr.optJSONObject("shortBylineText");
                    if (ownerObj == null) ownerObj = vr.optJSONObject("longBylineText");
                    String channelName = readRuns(ownerObj);
                    String channelId = findFirstChannelId(ownerObj);
                    boolean isMusic = false;
                    if (!channelId.isEmpty() && musicChannels.contains(channelId)) {
                        isMusic = true;
                    } else if (!channelName.isEmpty()) {
                        String lowerCh = channelName.trim().toLowerCase(Locale.US);
                        if (musicArtists.contains(lowerCh) || lowerCh.endsWith(" - topic")) {
                            isMusic = true;
                        }
                    }
                    if (isMusic && !title.isEmpty() && !videoId.isEmpty()) {
                        String msg = channelName.isEmpty() ? title : (channelName + ": " + title);
                        String key = "v:" + videoId;
                        if (seenKeys.add(key)) {
                            out.add(new YtmNotification(msg, time, thumb, "", videoId, true));
                        }
                    }
                }
            }
            JSONArray names = o.names();
            if (names != null) {
                for (int i = 0; i < names.length(); i++) {
                    collectSubscriptionMusicVideos(o.opt(names.optString(i)), out, seenKeys, musicArtists, musicChannels);
                }
            }
        } else if (node instanceof JSONArray) {
            JSONArray arr = (JSONArray) node;
            for (int i = 0; i < arr.length(); i++) {
                collectSubscriptionMusicVideos(arr.opt(i), out, seenKeys, musicArtists, musicChannels);
            }
        }
    }

    private static void collectUserMusicArtists(Context context, Set<String> artistNames, Set<String> channelIds) {
        String[] endpoints = new String[]{
                "FEmusic_library_corpus_artists",
                "FEmusic_library_corpus_track_artists",
                "FEmusic_liked_albums"
        };
        for (String ep : endpoints) {
            try {
                JSONObject root = postBrowse(context, ep, null, null);
                if (root != null) {
                    extractArtistsAndChannelsRecursive(root, artistNames, channelIds);
                    if ("FEmusic_library_corpus_artists".equals(ep)) {
                        String cont = extractContinuationToken(root);
                        if (cont != null && !cont.isEmpty()) {
                            JSONObject next = postBrowse(context, null, null, cont);
                            if (next != null) {
                                extractArtistsAndChannelsRecursive(next, artistNames, channelIds);
                            }
                        }
                    }
                }
            } catch (Throwable ignored) {
            }
        }
    }

    private static void extractArtistsAndChannelsRecursive(Object node, Set<String> artistNames, Set<String> channelIds) {
        if (node instanceof JSONObject) {
            JSONObject o = (JSONObject) node;
            JSONObject mrlir = o.optJSONObject("musicResponsiveListItemRenderer");
            if (mrlir != null) {
                YtmItem it = parseResponsiveItem(mrlir);
                if (it != null) {
                    if (it.browseId.startsWith("UC")) {
                        channelIds.add(it.browseId);
                        addArtistCandidate(it.title, artistNames);
                    } else if (it.browseId.startsWith("MPLAUC")) {
                        channelIds.add(it.browseId.substring(4));
                        addArtistCandidate(it.title, artistNames);
                    }
                    if (!it.subtitle.isEmpty()) {
                        String[] parts = it.subtitle.split("•");
                        for (String part : parts) {
                            addArtistCandidate(part, artistNames);
                        }
                    }
                }
            }
            JSONObject mtrir = o.optJSONObject("musicTwoRowItemRenderer");
            if (mtrir != null) {
                YtmItem it = parseTwoRowItem(mtrir);
                if (it != null) {
                    if (it.browseId.startsWith("UC")) {
                        addArtistCandidate(it.title, artistNames);
                        channelIds.add(it.browseId);
                    }
                    if (!it.subtitle.isEmpty()) {
                        String[] parts = it.subtitle.split("•");
                        for (String part : parts) {
                            addArtistCandidate(part, artistNames);
                        }
                    }
                }
            }
            JSONArray names = o.names();
            if (names != null) {
                for (int i = 0; i < names.length(); i++) {
                    extractArtistsAndChannelsRecursive(o.opt(names.optString(i)), artistNames, channelIds);
                }
            }
        } else if (node instanceof JSONArray) {
            JSONArray arr = (JSONArray) node;
            for (int i = 0; i < arr.length(); i++) {
                extractArtistsAndChannelsRecursive(arr.opt(i), artistNames, channelIds);
            }
        }
    }

    private static void addArtistCandidate(String raw, Set<String> out) {
        if (raw == null) return;
        String clean = raw.trim().toLowerCase(Locale.US);
        if (clean.length() < 3) return;
        if (clean.matches("^\\d{4}$") || clean.matches("^\\d+.*")) return;
        if (clean.equals("альбом") || clean.equals("сингл") || clean.equals("album")
                || clean.equals("single") || clean.equals("ep") || clean.equals("плейлист")
                || clean.equals("playlist") || clean.equals("youtube music")
                || clean.equals("various artists") || clean.equals("new")
                || clean.equals("mix") || clean.equals("live") || clean.equals("music")
                || clean.equals("исполнитель") || clean.equals("artist")) {
            return;
        }
        out.add(clean);
    }

    private static boolean isCommentOrSocialSpam(String msg) {
        if (msg == null) return false;
        String lower = msg.toLowerCase(Locale.US);
        return lower.contains("оставил комментарий")
                || lower.contains("ваш комментарий")
                || lower.contains("под вашим комментарием")
                || lower.contains("ответил на")
                || lower.contains("нажал ❤")
                || lower.contains("идет трансляция")
                || lower.contains("началась трансляция")
                || lower.contains("commented:")
                || lower.contains("liked your comment")
                || lower.contains("replied to")
                || lower.contains("is live")
                || lower.contains("your comment");
    }

    private static String extractNotificationActor(String msg) {
        if (msg == null) return "";
        int q1 = msg.indexOf('"');
        if (q1 >= 0) {
            int q2 = msg.indexOf('"', q1 + 1);
            if (q2 > q1 + 1) {
                return msg.substring(q1 + 1, q2).trim().toLowerCase(Locale.US);
            }
        }
        int colon = msg.indexOf(':');
        if (colon > 1 && colon < 60) {
            String prefix = msg.substring(0, colon).trim().toLowerCase(Locale.US);
            prefix = prefix.replace("uploaded a short", "")
                    .replace("uploaded", "")
                    .replace("posted", "")
                    .replace("новое видео на канале", "")
                    .replace("на канале", "")
                    .trim();
            if (!prefix.isEmpty()) return prefix;
        }
        return "";
    }

    private static boolean isMusicNotification(String msg, String browseId, String foundChannelId,
                                               Set<String> musicArtists, Set<String> musicChannels) {
        if (browseId != null) {
            if (browseId.startsWith("MPRE") || browseId.startsWith("VL")
                    || browseId.startsWith("OLAK") || browseId.startsWith("RD")) {
                return true;
            }
            if (musicChannels.contains(browseId)) return true;
        }
        if (foundChannelId != null && !foundChannelId.isEmpty() && musicChannels.contains(foundChannelId)) {
            return true;
        }
        String lower = msg.toLowerCase(Locale.US);
        String[] markers = new String[]{
                "music recap", "новый альбом", "новый сингл", "новый трек", "новый клип", "новый ep",
                "ремикс для вас", "создал плейлист", "new album", "new single", "new track", "new ep",
                "remix for you", "created a playlist", "official audio", "official music video",
                "lyric video", "visualizer", " - topic", "премьера клипа", "youtube music"
        };
        for (String m : markers) {
            if (lower.contains(m)) return true;
        }
        String actor = extractNotificationActor(msg);
        if (!actor.isEmpty()) {
            for (String artist : musicArtists) {
                if (actor.equals(artist) || actor.equals(artist + " - topic")) {
                    return true;
                }
            }
        }
        return false;
    }

    private static String findFirstChannelId(Object node) {
        if (node instanceof JSONObject) {
            JSONObject o = (JSONObject) node;
            JSONObject be = o.optJSONObject("browseEndpoint");
            if (be != null) {
                String bid = be.optString("browseId", "");
                if (bid.startsWith("UC")) return bid;
            }
            String cid = o.optString("channelId", "");
            if (cid.startsWith("UC")) return cid;
            JSONArray names = o.names();
            if (names != null) {
                for (int i = 0; i < names.length(); i++) {
                    String found = findFirstChannelId(o.opt(names.optString(i)));
                    if (!found.isEmpty()) return found;
                }
            }
        } else if (node instanceof JSONArray) {
            JSONArray arr = (JSONArray) node;
            for (int i = 0; i < arr.length(); i++) {
                String found = findFirstChannelId(arr.opt(i));
                if (!found.isEmpty()) return found;
            }
        }
        return "";
    }

    private static void collectNotificationsFiltered(Object node, List<YtmNotification> out,
                                                     Set<String> seenKeys,
                                                     Set<String> musicArtists,
                                                     Set<String> musicChannels,
                                                     boolean filterToMusic) {
        if (node instanceof JSONObject) {
            JSONObject o = (JSONObject) node;
            String[] rendererKeys = new String[]{
                    "notificationRenderer",
                    "musicNotificationRenderer",
                    "compactNotificationRenderer"
            };
            for (String rk : rendererKeys) {
                JSONObject nr = o.optJSONObject(rk);
                if (nr != null) {
                    String msg = readRuns(nr.optJSONObject("shortMessage"));
                    if (msg.isEmpty()) msg = readRuns(nr.optJSONObject("message"));
                    if (msg.isEmpty()) msg = readRuns(nr.optJSONObject("title"));
                    if (msg.isEmpty()) msg = readRuns(nr.optJSONObject("headline"));
                    String time = readRuns(nr.optJSONObject("sentTimeText"));
                    if (time.isEmpty()) time = readRuns(nr.optJSONObject("subtitle"));
                    String thumb = extractLastDirectThumb(nr.optJSONObject("videoThumbnail"));
                    if (thumb.isEmpty()) thumb = extractLastDirectThumb(nr.optJSONObject("thumbnail"));
                    if (thumb.isEmpty()) thumb = extractLastDirectThumb(nr.optJSONObject("channelThumbnail"));
                    JSONObject nav = nr.optJSONObject("navigationEndpoint");
                    String browseId = "";
                    String videoId = "";
                    if (nav != null) {
                        JSONObject be = nav.optJSONObject("browseEndpoint");
                        if (be != null) browseId = be.optString("browseId", "");
                        JSONObject we = nav.optJSONObject("watchEndpoint");
                        if (we != null) videoId = we.optString("videoId", "");
                    }
                    String foundChannelId = findFirstChannelId(nr);
                    boolean read = nr.optBoolean("read", true);
                    if (!msg.isEmpty()) {
                        if (filterToMusic) {
                            if (isCommentOrSocialSpam(msg)) continue;
                            if (!isMusicNotification(msg, browseId, foundChannelId, musicArtists, musicChannels)) {
                                continue;
                            }
                        }
                        String key = !videoId.isEmpty() ? ("v:" + videoId)
                                : (!browseId.isEmpty() ? ("b:" + browseId + "|" + time) : (msg + "|" + time));
                        if (seenKeys.add(key)) {
                            out.add(new YtmNotification(msg, time, thumb, browseId, videoId, read));
                        }
                    }
                }
            }

            if (!filterToMusic) {
                JSONObject mrlir = o.optJSONObject("musicResponsiveListItemRenderer");
                if (mrlir != null) {
                    YtmItem item = parseResponsiveItem(mrlir);
                    if (item != null && !item.title.isEmpty()) {
                        String key = item.title + "|" + item.subtitle;
                        if (seenKeys.add(key)) {
                            out.add(new YtmNotification(item.title, item.subtitle, item.thumbUrl, item.browseId, item.videoId, true));
                        }
                    }
                }
                JSONObject mtrir = o.optJSONObject("musicTwoRowItemRenderer");
                if (mtrir != null) {
                    YtmItem item = parseTwoRowItem(mtrir);
                    if (item != null && !item.title.isEmpty() && (!item.browseId.isEmpty() || !item.videoId.isEmpty())) {
                        String key = item.title + "|" + item.subtitle;
                        if (seenKeys.add(key)) {
                            out.add(new YtmNotification(item.title, item.subtitle, item.thumbUrl, item.browseId, item.videoId, true));
                        }
                    }
                }
            }

            JSONArray names = o.names();
            if (names != null) {
                for (int i = 0; i < names.length(); i++) {
                    String k = names.optString(i);
                    collectNotificationsFiltered(o.opt(k), out, seenKeys, musicArtists, musicChannels, filterToMusic);
                }
            }
        } else if (node instanceof JSONArray) {
            JSONArray arr = (JSONArray) node;
            for (int i = 0; i < arr.length(); i++) {
                collectNotificationsFiltered(arr.opt(i), out, seenKeys, musicArtists, musicChannels, filterToMusic);
            }
        }
    }

    private static YtmPlaylistResult fetchWatchPlaylist(Context context, String playlistId) {
        List<YtmItem> tracks = new ArrayList<>();
        String title = "YouTube Music";
        String thumb = "";
        if (context == null || playlistId == null || playlistId.isEmpty()) {
            return new YtmPlaylistResult(title, thumb, tracks);
        }
        try {
            JSONObject body = new JSONObject();
            body.put("context", buildContextJson());
            body.put("playlistId", playlistId);
            body.put("isAudioOnly", true);
            body.put("enablePersistentPlaylistPanel", true);
            JSONObject root = postInnerTube(context, API_BASE + "next?prettyPrint=false", body);
            if (root != null) {
                Set<String> seen = new HashSet<>();
                collectRadioQueueRecursive(root, tracks, seen, 50);
                if (!tracks.isEmpty()) {
                    thumb = tracks.get(0).thumbUrl;
                }
            }
        } catch (Throwable ignored) {
        }
        return new YtmPlaylistResult(title, thumb, tracks);
    }

    public static List<YtmItem> fetchRadioQueue(Context context, String seedVideoId) {
        List<YtmItem> out = new ArrayList<>();
        if (context == null || seedVideoId == null || seedVideoId.isEmpty()) return out;
        try {
            JSONObject body = new JSONObject();
            body.put("context", buildContextJson());
            body.put("videoId", seedVideoId);
            body.put("playlistId", "RDAMVM" + seedVideoId);
            body.put("isAudioOnly", true);
            body.put("enablePersistentPlaylistPanel", true);
            body.put("tunerSettingValue", "AUTOMIX_SETTING_NORMAL");
            JSONObject root = postInnerTube(context, API_BASE + "next?prettyPrint=false", body);
            if (root != null) {
                Set<String> seen = new HashSet<>();
                seen.add(seedVideoId);
                collectRadioQueueRecursive(root, out, seen, 20);
            }
        } catch (Throwable ignored) {
        }
        return out;
    }

    private static void collectRadioQueueRecursive(Object node, List<YtmItem> out, Set<String> seen, int limit) {
        if (out.size() >= limit) return;
        if (node instanceof JSONObject) {
            JSONObject o = (JSONObject) node;
            JSONObject ppvr = o.optJSONObject("playlistPanelVideoRenderer");
            if (ppvr == null) {
                JSONObject wrapper = o.optJSONObject("playlistPanelVideoWrapperRenderer");
                if (wrapper != null) {
                    JSONObject primary = wrapper.optJSONObject("primaryRenderer");
                    if (primary != null) {
                        ppvr = primary.optJSONObject("playlistPanelVideoRenderer");
                    }
                }
            }
            if (ppvr != null) {
                String vid = ppvr.optString("videoId", "");
                if (!vid.isEmpty() && !seen.contains(vid)) {
                    seen.add(vid);
                    String title = readRuns(ppvr.optJSONObject("title"));
                    String subtitle = readRuns(ppvr.optJSONObject("shortBylineText"));
                    if (subtitle.isEmpty()) subtitle = readRuns(ppvr.optJSONObject("longBylineText"));
                    String length = readRuns(ppvr.optJSONObject("lengthText"));
                    if (!length.isEmpty() && !subtitle.isEmpty()) {
                        subtitle = subtitle + " • " + length;
                    } else if (!length.isEmpty()) {
                        subtitle = length;
                    }
                    String thumb = extractLastDirectThumb(ppvr.optJSONObject("thumbnail"));
                    if (thumb.isEmpty()) {
                        thumb = "https://i.ytimg.com/vi/" + vid + "/hqdefault.jpg";
                    }
                    out.add(new YtmItem(title.isEmpty() ? vid : title, subtitle, "", "", vid, thumb));
                    if (out.size() >= limit) return;
                }
            }
            JSONArray names = o.names();
            if (names != null) {
                for (int i = 0; i < names.length(); i++) {
                    collectRadioQueueRecursive(o.opt(names.optString(i)), out, seen, limit);
                    if (out.size() >= limit) return;
                }
            }
        } else if (node instanceof JSONArray) {
            JSONArray arr = (JSONArray) node;
            for (int i = 0; i < arr.length(); i++) {
                collectRadioQueueRecursive(arr.opt(i), out, seen, limit);
                if (out.size() >= limit) return;
            }
        }
    }

    private static String extractLastDirectThumb(JSONObject thumbObj) {
        if (thumbObj == null) return "";
        JSONArray arr = thumbObj.optJSONArray("thumbnails");
        if (arr == null || arr.length() == 0) return "";
        JSONObject last = arr.optJSONObject(arr.length() - 1);
        return last == null ? "" : last.optString("url", "");
    }
}
