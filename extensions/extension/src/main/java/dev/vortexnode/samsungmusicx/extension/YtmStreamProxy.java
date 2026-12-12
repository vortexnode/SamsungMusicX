package dev.vortexnode.samsungmusicx.extension;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedInputStream;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class YtmStreamProxy {

    private static final String PLAYER_URL_YT = "https://www.youtube.com/youtubei/v1/player?prettyPrint=false";
    private static final String PLAYER_URL_YTM = "https://music.youtube.com/youtubei/v1/player?prettyPrint=false";

    private static final String UA_VR =
            "com.google.android.apps.youtube.vr.oculus/1.60.19 (Linux; U; Android 14; en_US; Quest 3; Build/UP1A.231005.007; Cronet/122.0.6261.105)";
    private static final String UA_IOS =
            "com.google.ios.youtube/19.45.4 (iPhone16,2; U; CPU iOS 18_1_0 like Mac OS X;)";
    private static final String UA_MUSIC =
            "com.google.android.apps.youtube.music/7.29.52 (Linux; U; Android 14; en_US) gzip";
    private static final String UA_WEB =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36";

    private static final long CACHE_TTL_MS = 3L * 60L * 60L * 1000L;

    private static final class CachedStream {
        final String url;
        final String userAgent;
        final String mimeType;
        final long expiresAtMs;

        CachedStream(String url, String userAgent, String mimeType, long expiresAtMs) {
            this.url = url;
            this.userAgent = userAgent;
            this.mimeType = mimeType;
            this.expiresAtMs = expiresAtMs;
        }
    }

    private static final Map<String, CachedStream> CACHE = new ConcurrentHashMap<>();
    private static final ExecutorService WORKERS = Executors.newCachedThreadPool();

    private static volatile Context appContext;
    private static volatile ServerSocket serverSocket;
    private static volatile int port = -1;

    private YtmStreamProxy() {
    }

    public static synchronized int ensureStarted(Context context) {
        if (context != null) {
            appContext = context.getApplicationContext();
        }
        if (serverSocket != null && !serverSocket.isClosed() && port > 0) {
            return port;
        }
        try {
            ServerSocket ss = new ServerSocket(0, 16, InetAddress.getByName("127.0.0.1"));
            serverSocket = ss;
            port = ss.getLocalPort();
            Thread acceptThread = new Thread(() -> acceptLoop(ss), "YtmStreamProxy");
            acceptThread.setDaemon(true);
            acceptThread.start();
            return port;
        } catch (IOException e) {
            return -1;
        }
    }

    public static String getStreamUrl(Context context, String videoId) {
        int p = ensureStarted(context);
        if (p <= 0 || videoId == null || videoId.isEmpty()) {
            return "";
        }
        return "http://127.0.0.1:" + p + "/stream/" + videoId;
    }

    private static void acceptLoop(ServerSocket ss) {
        while (!ss.isClosed()) {
            try {
                final Socket client = ss.accept();
                WORKERS.execute(() -> handleClient(client));
            } catch (IOException e) {
                if (ss.isClosed()) break;
            }
        }
    }

    private static void handleClient(Socket client) {
        try (Socket s = client) {
            s.setSoTimeout(30000);
            BufferedReader reader = new BufferedReader(
                    new InputStreamReader(s.getInputStream(), StandardCharsets.US_ASCII)
            );
            String requestLine = reader.readLine();
            if (requestLine == null || requestLine.isEmpty()) return;

            String[] reqParts = requestLine.split(" ");
            if (reqParts.length < 2) return;
            String method = reqParts[0].trim().toUpperCase(Locale.US);
            String path = reqParts[1].trim();

            String rangeHeader = null;
            String line;
            while ((line = reader.readLine()) != null && !line.isEmpty()) {
                int colon = line.indexOf(':');
                if (colon > 0) {
                    String name = line.substring(0, colon).trim().toLowerCase(Locale.US);
                    if ("range".equals(name)) {
                        rangeHeader = line.substring(colon + 1).trim();
                    }
                }
            }

            OutputStream out = s.getOutputStream();
            if (!path.startsWith("/stream/")) {
                sendError(out, 404, "Not Found");
                return;
            }
            String videoId = path.substring("/stream/".length());
            int q = videoId.indexOf('?');
            if (q >= 0) videoId = videoId.substring(0, q);
            if (videoId.isEmpty()) {
                sendError(out, 400, "Missing videoId");
                return;
            }

            CachedStream stream = resolveStream(appContext, videoId, false);
            if (stream == null) {
                sendError(out, 502, "No stream");
                return;
            }

            HttpURLConnection conn = openUpstream(stream, method, rangeHeader);
            int code = conn.getResponseCode();
            if (code == 403 || code == 410) {
                conn.disconnect();
                CACHE.remove(videoId);
                stream = resolveStream(appContext, videoId, true);
                if (stream == null) {
                    sendError(out, 502, "Stream expired");
                    return;
                }
                conn = openUpstream(stream, method, rangeHeader);
                code = conn.getResponseCode();
            }

            if (code >= 400) {
                conn.disconnect();
                sendError(out, code, "Upstream error");
                return;
            }

            String contentType = conn.getContentType();
            if (contentType == null || contentType.isEmpty()) {
                contentType = stream.mimeType;
            }
            String contentLength = conn.getHeaderField("Content-Length");
            String contentRange = conn.getHeaderField("Content-Range");

            StringBuilder hdr = new StringBuilder();
            hdr.append("HTTP/1.1 ").append(code).append(code == 206 ? " Partial Content" : " OK").append("\r\n");
            hdr.append("Content-Type: ").append(contentType).append("\r\n");
            hdr.append("Accept-Ranges: bytes\r\n");
            if (contentLength != null && !contentLength.isEmpty()) {
                hdr.append("Content-Length: ").append(contentLength).append("\r\n");
            }
            if (contentRange != null && !contentRange.isEmpty()) {
                hdr.append("Content-Range: ").append(contentRange).append("\r\n");
            }
            hdr.append("Connection: close\r\n\r\n");
            out.write(hdr.toString().getBytes(StandardCharsets.US_ASCII));

            if (!"HEAD".equals(method)) {
                try (InputStream in = new BufferedInputStream(conn.getInputStream(), 32768)) {
                    byte[] buf = new byte[32768];
                    int n;
                    while ((n = in.read(buf)) != -1) {
                        out.write(buf, 0, n);
                    }
                }
            }
            out.flush();
            conn.disconnect();
        } catch (Throwable ignored) {
        }
    }

    private static HttpURLConnection openUpstream(CachedStream stream, String method, String rangeHeader)
            throws IOException {
        HttpURLConnection conn = (HttpURLConnection) new URL(stream.url).openConnection();
        conn.setRequestMethod("HEAD".equals(method) ? "HEAD" : "GET");
        conn.setConnectTimeout(15000);
        conn.setReadTimeout(30000);
        conn.setInstanceFollowRedirects(true);
        conn.setRequestProperty("User-Agent", stream.userAgent);
        if (rangeHeader != null && !rangeHeader.isEmpty()) {
            conn.setRequestProperty("Range", rangeHeader);
        }
        return conn;
    }

    private static void sendError(OutputStream out, int code, String msg) throws IOException {
        String body = msg == null ? "Error" : msg;
        String resp = "HTTP/1.1 " + code + " " + body + "\r\n"
                + "Content-Type: text/plain\r\n"
                + "Content-Length: " + body.length() + "\r\n"
                + "Connection: close\r\n\r\n" + body;
        out.write(resp.getBytes(StandardCharsets.US_ASCII));
        out.flush();
    }

    private static CachedStream resolveStream(Context context, String videoId, boolean forceRefresh) {
        if (!forceRefresh) {
            CachedStream cached = CACHE.get(videoId);
            if (cached != null && System.currentTimeMillis() < cached.expiresAtMs) {
                return cached;
            }
        }
        CachedStream resolved = fetchPlayerStream(context, videoId, "ANDROID_VR");
        if (resolved == null) {
            resolved = fetchPlayerStream(context, videoId, "IOS");
        }
        if (resolved == null) {
            resolved = fetchPlayerStream(context, videoId, "ANDROID_MUSIC");
        }
        if (resolved == null && context != null && YtmAuthStore.isLoggedIn(context)) {
            resolved = fetchPlayerStream(context, videoId, "WEB_REMIX");
        }
        if (resolved != null) {
            CACHE.put(videoId, resolved);
        }
        return resolved;
    }

    private static CachedStream fetchPlayerStream(Context context, String videoId, String clientType) {
        try {
            JSONObject client = new JSONObject();
            String ua;
            String clientId;
            String clientVer;
            String targetUrl = PLAYER_URL_YT;
            if ("ANDROID_VR".equals(clientType)) {
                clientVer = "1.60.19";
                clientId = "28";
                client.put("clientName", "ANDROID_VR");
                client.put("clientVersion", clientVer);
                client.put("deviceMake", "Oculus");
                client.put("deviceModel", "Quest 3");
                client.put("androidSdkVersion", 34);
                client.put("osName", "Android");
                client.put("osVersion", "14");
                ua = UA_VR;
            } else if ("IOS".equals(clientType)) {
                clientVer = "19.45.4";
                clientId = "5";
                client.put("clientName", "IOS");
                client.put("clientVersion", clientVer);
                client.put("deviceMake", "Apple");
                client.put("deviceModel", "iPhone16,2");
                client.put("osName", "iPhone");
                client.put("osVersion", "18.1.0.22B83");
                ua = UA_IOS;
            } else if ("ANDROID_MUSIC".equals(clientType)) {
                clientVer = "7.29.52";
                clientId = "21";
                client.put("clientName", "ANDROID_MUSIC");
                client.put("clientVersion", clientVer);
                client.put("androidSdkVersion", 34);
                client.put("osName", "Android");
                client.put("osVersion", "14");
                ua = UA_MUSIC;
                targetUrl = PLAYER_URL_YTM;
            } else {
                clientVer = "1.20241106.01.00";
                clientId = "67";
                client.put("clientName", "WEB_REMIX");
                client.put("clientVersion", clientVer);
                ua = UA_WEB;
                targetUrl = PLAYER_URL_YTM;
            }
            client.put("hl", "en");
            client.put("gl", "US");

            JSONObject ctx = new JSONObject();
            ctx.put("client", client);

            JSONObject body = new JSONObject();
            body.put("context", ctx);
            body.put("videoId", videoId);
            body.put("contentCheckOk", true);
            body.put("racyCheckOk", true);

            HttpURLConnection conn = (HttpURLConnection) new URL(targetUrl).openConnection();
            conn.setRequestMethod("POST");
            conn.setConnectTimeout(15000);
            conn.setReadTimeout(20000);
            conn.setDoOutput(true);
            conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
            conn.setRequestProperty("User-Agent", ua);
            conn.setRequestProperty("X-YouTube-Client-Name", clientId);
            conn.setRequestProperty("X-YouTube-Client-Version", clientVer);
            if ("WEB_REMIX".equals(clientType) && context != null && YtmAuthStore.isLoggedIn(context)) {
                String auth = YtmAuthStore.buildSapisidHashAuth(context);
                if (!auth.isEmpty()) conn.setRequestProperty("Authorization", auth);
                conn.setRequestProperty("Cookie", YtmAuthStore.getCookies(context));
                conn.setRequestProperty("Origin", "https://music.youtube.com");
                conn.setRequestProperty("X-Origin", "https://music.youtube.com");
            }

            try (OutputStream os = conn.getOutputStream()) {
                os.write(body.toString().getBytes(StandardCharsets.UTF_8));
            }
            int code = conn.getResponseCode();
            if (code >= 400) {
                conn.disconnect();
                return null;
            }
            String json = readAll(conn.getInputStream());
            conn.disconnect();

            JSONObject root = new JSONObject(json);
            JSONObject sd = root.optJSONObject("streamingData");
            if (sd == null) return null;

            JSONArray adaptive = sd.optJSONArray("adaptiveFormats");
            JSONObject best = pickBestAudioFormat(adaptive);
            if (best == null) {
                best = pickBestAudioFormat(sd.optJSONArray("formats"));
            }
            if (best == null) return null;

            String url = best.optString("url", "");
            if (url.isEmpty()) return null;
            String mime = best.optString("mimeType", "audio/mp4");
            int semi = mime.indexOf(';');
            if (semi > 0) mime = mime.substring(0, semi).trim();

            return new CachedStream(url, ua, mime, System.currentTimeMillis() + CACHE_TTL_MS);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static JSONObject pickBestAudioFormat(JSONArray arr) {
        if (arr == null) return null;
        JSONObject bestMp4 = null;
        int bestMp4Bitrate = -1;
        JSONObject bestOther = null;
        int bestOtherBitrate = -1;

        for (int i = 0; i < arr.length(); i++) {
            JSONObject fmt = arr.optJSONObject(i);
            if (fmt == null) continue;
            String url = fmt.optString("url", "");
            if (url.isEmpty()) continue;
            String mime = fmt.optString("mimeType", "");
            if (!mime.startsWith("audio/")) continue;
            int bitrate = fmt.optInt("bitrate", 0);
            if (mime.startsWith("audio/mp4")) {
                if (bitrate > bestMp4Bitrate) {
                    bestMp4Bitrate = bitrate;
                    bestMp4 = fmt;
                }
            } else {
                if (bitrate > bestOtherBitrate) {
                    bestOtherBitrate = bitrate;
                    bestOther = fmt;
                }
            }
        }
        return bestMp4 != null ? bestMp4 : bestOther;
    }

    private static String readAll(InputStream is) throws IOException {
        BufferedReader br = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8));
        StringBuilder sb = new StringBuilder();
        String line;
        while ((line = br.readLine()) != null) {
            sb.append(line);
        }
        return sb.toString();
    }
}
