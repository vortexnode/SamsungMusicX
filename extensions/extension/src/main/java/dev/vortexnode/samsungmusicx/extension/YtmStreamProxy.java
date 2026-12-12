package dev.vortexnode.samsungmusicx.extension;

import android.content.Context;
import android.net.Uri;
import android.os.Build;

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
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Local HTTP proxy for streaming YouTube Music audio into Samsung Music's MediaPlayer.
 * Client parameters, endpoints, visitorData handling, pcm2 check, and chunked Range streaming
 * are aligned with MorpheApp/morphe-patches.
 */
public final class YtmStreamProxy {

    private static final String YT_API_BASE = "https://youtubei.googleapis.com/youtubei/v1/";
    private static final long CACHE_TTL_MS = 3L * 60L * 60L * 1000L;
    private static final long MAX_STREAM_RANGE_LENGTH = 10L * 1024L * 1024L;
    private static final long CHUNK_SIZE_BYTES = 2L * 1024L * 1024L;

    private static final class ClientSpec {
        final String key;
        final int id;
        final String clientName;
        final String clientVersion;
        final String deviceMake;
        final String deviceModel;
        final String osName;
        final String osVersion;
        final String androidSdkVersion;
        final String userAgent;
        final boolean usePlayerEndpoint;

        ClientSpec(
                String key,
                int id,
                String clientName,
                String clientVersion,
                String deviceMake,
                String deviceModel,
                String osName,
                String osVersion,
                String androidSdkVersion,
                String userAgent,
                boolean usePlayerEndpoint
        ) {
            this.key = key;
            this.id = id;
            this.clientName = clientName;
            this.clientVersion = clientVersion;
            this.deviceMake = deviceMake;
            this.deviceModel = deviceModel;
            this.osName = osName;
            this.osVersion = osVersion;
            this.androidSdkVersion = androidSdkVersion;
            this.userAgent = userAgent;
            this.usePlayerEndpoint = usePlayerEndpoint;
        }
    }

    private static final ClientSpec CLIENT_VISIONOS = new ClientSpec(
            "VISIONOS_1_02",
            101,
            "VISIONOS",
            "1.02",
            "Apple",
            "RealityDevice14,1",
            "visionOS",
            "26.6.1",
            null,
            "com.google.visionosyoutube/1.02 (RealityDevice14,1; U; CPU visionOS 26_6_1 like Mac OS X; en_US) gzip",
            true
    );

    private static final ClientSpec CLIENT_VR_DASH = new ClientSpec(
            "ANDROID_VR_DASH",
            28,
            "ANDROID_VR",
            "1.64.34",
            "Pico",
            "A8110",
            "Android",
            "10",
            "29",
            "com.google.android.apps.youtube.vr.pico/1.64.34 (Linux; U; Android 10; en_US; A8110; Build/5.13.7)",
            true
    );

    private static final ClientSpec CLIENT_MUSIC_REEL = new ClientSpec(
            "ANDROID_MUSIC_REEL",
            21,
            "ANDROID_MUSIC",
            "9.05.52",
            Build.MANUFACTURER,
            Build.MODEL,
            "Android",
            Build.VERSION.RELEASE,
            String.valueOf(Build.VERSION.SDK_INT),
            "com.google.android.apps.youtube.music/9.05.52 (Linux; U; Android "
                    + Build.VERSION.RELEASE + "; en_US; " + Build.MODEL + "; Build/" + Build.ID + ") gzip",
            false
    );

    private static final ClientSpec CLIENT_MUSIC_NO_SDK = new ClientSpec(
            "ANDROID_MUSIC_NO_SDK",
            21,
            "ANDROID_MUSIC",
            "7.12.52",
            Build.MANUFACTURER,
            Build.MODEL,
            "Android",
            Build.VERSION.RELEASE,
            null,
            "com.google.android.apps.youtube.music/7.12.52 (Linux; U; Android " + Build.VERSION.RELEASE + ") gzip",
            true
    );

    private static final ClientSpec CLIENT_CREATOR = new ClientSpec(
            "ANDROID_CREATOR",
            14,
            "ANDROID_CREATOR",
            "26.10.000",
            "Google",
            "Pixel 10 Pro XL",
            "Android",
            "16",
            "36",
            "com.google.android.apps.youtube.creator/26.10.000 (Linux; U; Android 16; en_US; Pixel 10 Pro XL; Build/BD3A.251005.003.W3)",
            true
    );

    private static final ClientSpec[] CLIENT_CHAIN = new ClientSpec[]{
            CLIENT_VISIONOS,
            CLIENT_MUSIC_NO_SDK,
            CLIENT_MUSIC_REEL,
            CLIENT_VR_DASH,
            CLIENT_CREATOR
    };

    private static final class CachedStream {
        final String clientKey;
        final String url;
        final String userAgent;
        final String mimeType;
        final long contentLength;
        final long expiresAtMs;

        CachedStream(String clientKey, String url, String userAgent, String mimeType, long contentLength, long expiresAtMs) {
            this.clientKey = clientKey;
            this.url = url;
            this.userAgent = userAgent;
            this.mimeType = mimeType;
            this.contentLength = contentLength;
            this.expiresAtMs = expiresAtMs;
        }
    }

    private static final Map<String, CachedStream> STREAM_CACHE = new ConcurrentHashMap<>();
    private static final Map<String, String> VISITOR_CACHE = new ConcurrentHashMap<>();
    private static final ExecutorService WORKERS = Executors.newCachedThreadPool();

    private static volatile Context appContext;
    private static volatile ServerSocket serverSocket;
    private static volatile int port = -1;
    private static volatile String lastError = "";
    private static volatile String lastDebugStatus = "init";
    private static final AtomicLong TOTAL_BYTES_SERVED = new AtomicLong(0);

    private YtmStreamProxy() {
    }

    public static String getLastError() {
        return lastError;
    }

    public static String getDebugStatus() {
        return lastDebugStatus + " bytes=" + TOTAL_BYTES_SERVED.get();
    }

    public static long getTotalBytesServed() {
        return TOTAL_BYTES_SERVED.get();
    }

    public static Context getAppContext() {
        return appContext;
    }

    public static void clearCache() {
        STREAM_CACHE.clear();
    }

    public static boolean preResolve(String videoId) {
        if (videoId == null || videoId.isEmpty()) return false;
        lastDebugStatus = "preResolve:" + videoId;
        CachedStream cs = resolveStream(videoId, false);
        if (cs != null) {
            lastDebugStatus = "resolved:" + cs.clientKey + ":" + cs.mimeType + ":clen=" + cs.contentLength;
            return true;
        }
        lastDebugStatus = "resolveFail:" + lastError;
        return false;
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
            lastError = "socket:" + e.getMessage();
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

            lastDebugStatus = "http:" + method + ":" + (rangeHeader == null ? "noRange" : rangeHeader);
            CachedStream stream = resolveStream(videoId, false);
            if (stream == null) {
                sendError(out, 502, lastError.isEmpty() ? "No stream" : lastError);
                return;
            }

            if (rangeHeader == null && stream.contentLength > 0 && !"HEAD".equals(method)) {
                streamChunkedFull(stream, out, videoId);
                return;
            }

            String effectiveRange = clampRangeHeader(rangeHeader);
            HttpURLConnection conn = openUpstream(stream, method, effectiveRange);
            int code = conn.getResponseCode();
            if (code == 403 || code == 410) {
                conn.disconnect();
                STREAM_CACHE.remove(videoId);
                Set<String> failed = new HashSet<>();
                failed.add(stream.clientKey);
                stream = resolveStream(videoId, true, failed);
                if (stream == null) {
                    sendError(out, 502, lastError.isEmpty() ? "Stream expired" : lastError);
                    return;
                }
                conn = openUpstream(stream, method, effectiveRange);
                code = conn.getResponseCode();
            }

            if (code >= 400) {
                lastError = "upstream:" + code;
                lastDebugStatus = "httpErr:" + code;
                conn.disconnect();
                sendError(out, code, "Upstream " + code);
                return;
            }

            String contentType = conn.getContentType();
            if (contentType == null || contentType.isEmpty()) {
                contentType = stream.mimeType;
            }
            String contentLength = conn.getHeaderField("Content-Length");
            if ((contentLength == null || contentLength.isEmpty())
                    && effectiveRange == null
                    && stream.contentLength > 0) {
                contentLength = String.valueOf(stream.contentLength);
            }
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
            lastDebugStatus = "httpResp:" + code + ":" + contentType;

            if (!"HEAD".equals(method)) {
                try (InputStream in = new BufferedInputStream(conn.getInputStream(), 32768)) {
                    byte[] buf = new byte[32768];
                    int n;
                    while ((n = in.read(buf)) != -1) {
                        out.write(buf, 0, n);
                        TOTAL_BYTES_SERVED.addAndGet(n);
                    }
                }
            }
            out.flush();
            conn.disconnect();
        } catch (Throwable t) {
            lastDebugStatus = "sockEnd:" + t.getClass().getSimpleName();
        }
    }

    /**
     * Serves a full 200 OK response to MediaPlayer while fetching from googlevideo.com
     * in <= 2 MiB Range chunks to prevent YouTube server-side 1x throttling.
     */
    private static void streamChunkedFull(CachedStream stream, OutputStream out, String videoId) throws IOException {
        long total = stream.contentLength;
        StringBuilder hdr = new StringBuilder();
        hdr.append("HTTP/1.1 200 OK\r\n");
        hdr.append("Content-Type: ").append(stream.mimeType).append("\r\n");
        hdr.append("Accept-Ranges: bytes\r\n");
        hdr.append("Content-Length: ").append(total).append("\r\n");
        hdr.append("Connection: close\r\n\r\n");
        out.write(hdr.toString().getBytes(StandardCharsets.US_ASCII));
        out.flush();
        lastDebugStatus = "chunk200:" + stream.mimeType + ":len=" + total;

        long offset = 0;
        byte[] buf = new byte[32768];
        Set<String> failedClients = new HashSet<>();
        while (offset < total) {
            long end = Math.min(offset + CHUNK_SIZE_BYTES - 1, total - 1);
            String range = "bytes=" + offset + "-" + end;
            HttpURLConnection conn = openUpstream(stream, "GET", range);
            int code = conn.getResponseCode();
            while ((code == 403 || code == 410) && failedClients.size() < CLIENT_CHAIN.length) {
                conn.disconnect();
                failedClients.add(stream.clientKey);
                STREAM_CACHE.remove(videoId);
                CachedStream refreshed = resolveStream(videoId, true, failedClients);
                if (refreshed == null) break;
                stream = refreshed;
                conn = openUpstream(stream, "GET", range);
                code = conn.getResponseCode();
            }
            if ((code == 403 || code == 410) && offset == 0) {
                conn.disconnect();
                conn = openUpstream(stream, "GET", null);
                code = conn.getResponseCode();
            }
            if (code >= 400) {
                conn.disconnect();
                lastDebugStatus = "chunkErr:" + code + ":" + stream.clientKey;
                break;
            }
            try (InputStream in = new BufferedInputStream(conn.getInputStream(), 32768)) {
                int n;
                while ((n = in.read(buf)) != -1) {
                    out.write(buf, 0, n);
                    offset += n;
                    TOTAL_BYTES_SERVED.addAndGet(n);
                }
            } finally {
                conn.disconnect();
            }
            out.flush();
        }
    }

    private static String clampRangeHeader(String rangeHeader) {
        if (rangeHeader == null || rangeHeader.isEmpty()) return null;
        String lower = rangeHeader.toLowerCase(Locale.US).trim();
        if (!lower.startsWith("bytes=")) return rangeHeader;
        String spec = lower.substring(6).trim();
        int dash = spec.indexOf('-');
        if (dash < 0) return rangeHeader;
        try {
            String startStr = spec.substring(0, dash).trim();
            String endStr = spec.substring(dash + 1).trim();
            if (startStr.isEmpty()) return rangeHeader;
            long start = Long.parseLong(startStr);
            if (endStr.isEmpty()) {
                return "bytes=" + start + "-" + (start + MAX_STREAM_RANGE_LENGTH - 1);
            }
            long end = Long.parseLong(endStr);
            if (end - start + 1 > MAX_STREAM_RANGE_LENGTH) {
                end = start + MAX_STREAM_RANGE_LENGTH - 1;
            }
            return "bytes=" + start + "-" + end;
        } catch (NumberFormatException e) {
            return rangeHeader;
        }
    }

    private static HttpURLConnection openUpstream(CachedStream stream, String method, String rangeHeader)
            throws IOException {
        HttpURLConnection conn = (HttpURLConnection) new URL(stream.url).openConnection();
        conn.setRequestMethod("HEAD".equals(method) ? "HEAD" : "GET");
        conn.setConnectTimeout(8000);
        conn.setReadTimeout(15000);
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

    private static CachedStream resolveStream(String videoId, boolean forceRefresh) {
        return resolveStream(videoId, forceRefresh, null);
    }

    private static CachedStream resolveStream(String videoId, boolean forceRefresh, Set<String> skipClients) {
        if (!forceRefresh) {
            CachedStream cached = STREAM_CACHE.get(videoId);
            if (cached != null
                    && System.currentTimeMillis() < cached.expiresAtMs
                    && (skipClients == null || !skipClients.contains(cached.clientKey))) {
                return cached;
            }
        }
        StringBuilder errs = new StringBuilder();
        for (ClientSpec spec : CLIENT_CHAIN) {
            if (skipClients != null && skipClients.contains(spec.key)) {
                continue;
            }
            CachedStream candidate = fetchWithVisitorRetry(spec, videoId, errs);
            if (candidate != null && verifyUpstreamPlayable(candidate, errs, spec.key)) {
                lastError = "";
                STREAM_CACHE.put(videoId, candidate);
                return candidate;
            }
        }
        lastError = errs.toString();
        return null;
    }

    private static CachedStream fetchWithVisitorRetry(ClientSpec spec, String videoId, StringBuilder errs) {
        for (int attempt = 0; attempt < 2; attempt++) {
            String visitorId = getOrFetchVisitorId(spec, attempt > 0);
            PlayerFetchResult res = fetchPlayerStream(spec, videoId, visitorId, errs);
            if (res == null) {
                return null;
            }
            if (res.pcm2Attestation) {
                VISITOR_CACHE.remove(spec.key);
                if (attempt == 0) continue;
                appendErr(errs, spec.key + ":pcm2");
                return null;
            }
            return res.stream;
        }
        return null;
    }

    private static final class PlayerFetchResult {
        final CachedStream stream;
        final boolean pcm2Attestation;

        PlayerFetchResult(CachedStream stream, boolean pcm2Attestation) {
            this.stream = stream;
            this.pcm2Attestation = pcm2Attestation;
        }
    }

    private static String getOrFetchVisitorId(ClientSpec spec, boolean forceRefresh) {
        if (!forceRefresh) {
            String cached = VISITOR_CACHE.get(spec.key);
            if (cached != null && !cached.isEmpty()) {
                return cached;
            }
        }
        try {
            String url = YT_API_BASE + "visitor_id?prettyPrint=false&fields=responseContext.visitorData";
            HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
            conn.setRequestMethod("POST");
            conn.setConnectTimeout(5000);
            conn.setReadTimeout(5000);
            conn.setDoOutput(true);
            conn.setRequestProperty("Accept-Language", "en-GB, en;q=0.9");
            conn.setRequestProperty("Content-Type", "application/json");
            conn.setRequestProperty("User-Agent", spec.userAgent);
            conn.setRequestProperty("X-YouTube-Client-Name", String.valueOf(spec.id));
            conn.setRequestProperty("X-YouTube-Client-Version", spec.clientVersion);

            JSONObject body = new JSONObject();
            JSONObject context = new JSONObject();
            context.put("client", buildClientJson(spec, null));
            JSONObject user = new JSONObject();
            user.put("lockedSafetyMode", false);
            context.put("user", user);
            body.put("context", context);

            try (OutputStream os = conn.getOutputStream()) {
                os.write(body.toString().getBytes(StandardCharsets.UTF_8));
            }
            int code = conn.getResponseCode();
            if (code == 200) {
                String json = readAll(conn.getInputStream());
                conn.disconnect();
                JSONObject root = new JSONObject(json);
                JSONObject rc = root.optJSONObject("responseContext");
                if (rc != null) {
                    String vd = rc.optString("visitorData", "");
                    if (!vd.isEmpty()) {
                        VISITOR_CACHE.put(spec.key, vd);
                        return vd;
                    }
                }
            } else {
                conn.disconnect();
            }
        } catch (Throwable ignored) {
        }
        return "";
    }

    private static JSONObject buildClientJson(ClientSpec spec, String visitorId) throws Exception {
        JSONObject client = new JSONObject();
        client.put("deviceMake", spec.deviceMake);
        client.put("deviceModel", spec.deviceModel);
        client.put("clientName", spec.clientName);
        client.put("clientVersion", spec.clientVersion);
        if (visitorId != null && !visitorId.isEmpty()) {
            client.put("visitorData", visitorId);
        }
        client.put("osName", spec.osName);
        client.put("osVersion", spec.osVersion);
        if (spec.androidSdkVersion != null && !spec.androidSdkVersion.isEmpty()) {
            client.put("androidSdkVersion", spec.androidSdkVersion);
        }
        client.put("hl", "en");
        client.put("gl", "US");
        return client;
    }

    private static PlayerFetchResult fetchPlayerStream(
            ClientSpec spec,
            String videoId,
            String visitorId,
            StringBuilder errs
    ) {
        try {
            String endpoint = spec.usePlayerEndpoint
                    ? YT_API_BASE + "player?prettyPrint=false"
                    : YT_API_BASE + "reel/reel_item_watch?prettyPrint=false";

            JSONObject context = new JSONObject();
            context.put("client", buildClientJson(spec, visitorId));

            JSONObject body = new JSONObject();
            body.put("context", context);
            if (spec.usePlayerEndpoint) {
                body.put("videoId", videoId);
                body.put("contentCheckOk", true);
                body.put("racyCheckOk", true);
            } else {
                JSONObject pr = new JSONObject();
                pr.put("videoId", videoId);
                pr.put("contentCheckOk", true);
                pr.put("racyCheckOk", true);
                body.put("playerRequest", pr);
                body.put("disablePlayerResponse", false);
            }

            HttpURLConnection conn = (HttpURLConnection) new URL(endpoint).openConnection();
            conn.setRequestMethod("POST");
            conn.setConnectTimeout(6000);
            conn.setReadTimeout(8000);
            conn.setDoOutput(true);
            conn.setRequestProperty("Content-Type", "application/json");
            conn.setRequestProperty("User-Agent", spec.userAgent);
            conn.setRequestProperty("X-YouTube-Client-Name", String.valueOf(spec.id));
            conn.setRequestProperty("X-YouTube-Client-Version", spec.clientVersion);
            if (visitorId != null && !visitorId.isEmpty()) {
                conn.setRequestProperty("X-Goog-Visitor-Id", visitorId);
            }

            try (OutputStream os = conn.getOutputStream()) {
                os.write(body.toString().getBytes(StandardCharsets.UTF_8));
            }
            int code = conn.getResponseCode();
            if (code >= 400) {
                appendErr(errs, spec.key + ":HTTP" + code);
                conn.disconnect();
                return null;
            }
            String json = readAll(conn.getInputStream());
            conn.disconnect();

            JSONObject root = new JSONObject(json);
            JSONObject rc = root.optJSONObject("responseContext");
            if (rc != null) {
                String newVd = rc.optString("visitorData", "");
                if (!newVd.isEmpty()) {
                    VISITOR_CACHE.put(spec.key, newVd);
                }
            }

            JSONObject playerResp = spec.usePlayerEndpoint
                    ? root
                    : root.optJSONObject("playerResponse");
            if (playerResp == null) {
                appendErr(errs, spec.key + ":noPlayerResp");
                return null;
            }

            JSONObject playability = playerResp.optJSONObject("playabilityStatus");
            if (playability != null) {
                String status = playability.optString("status", "");
                if (!"OK".equals(status)) {
                    appendErr(errs, spec.key + ":" + status);
                    return null;
                }
            }

            JSONObject sd = playerResp.optJSONObject("streamingData");
            if (sd == null) {
                appendErr(errs, spec.key + ":noSD");
                return null;
            }

            JSONArray adaptive = sd.optJSONArray("adaptiveFormats");
            if ("VISIONOS".equals(spec.clientName) && hasPcm2Challenge(adaptive)) {
                return new PlayerFetchResult(null, true);
            }

            JSONObject best = pickBestAudioFormat(adaptive);
            if (best == null) {
                best = pickBestAudioFormat(sd.optJSONArray("formats"));
            }
            if (best == null) {
                appendErr(errs, spec.key + ":noAudioUrl");
                return null;
            }

            String url = best.optString("url", "");
            if (url.isEmpty()) {
                appendErr(errs, spec.key + ":emptyUrl");
                return null;
            }
            String mime = best.optString("mimeType", "audio/mp4");
            int semi = mime.indexOf(';');
            if (semi > 0) mime = mime.substring(0, semi).trim();

            long clen = parseContentLength(best, url);
            return new PlayerFetchResult(
                    new CachedStream(spec.key, url, spec.userAgent, mime, clen, System.currentTimeMillis() + CACHE_TTL_MS),
                    false
            );
        } catch (Throwable t) {
            appendErr(errs, spec.key + ":" + t.getClass().getSimpleName());
            return null;
        }
    }

    private static boolean hasPcm2Challenge(JSONArray adaptive) {
        if (adaptive == null) return false;
        for (int i = 0; i < adaptive.length(); i++) {
            JSONObject fmt = adaptive.optJSONObject(i);
            if (fmt == null) continue;
            String url = fmt.optString("url", "");
            if (url.isEmpty()) continue;
            try {
                if ("yes".equals(Uri.parse(url).getQueryParameter("pcm2"))) {
                    return true;
                }
            } catch (Throwable ignored) {
            }
        }
        return false;
    }

    private static boolean verifyUpstreamPlayable(CachedStream stream, StringBuilder errs, String clientKey) {
        HttpURLConnection conn = null;
        try {
            conn = openUpstream(stream, "GET", "bytes=0-65535");
            conn.setConnectTimeout(5000);
            conn.setReadTimeout(5000);
            int code = conn.getResponseCode();
            if (code == 200 || code == 206) {
                try (InputStream is = conn.getInputStream()) {
                    if (is.read() >= 0) {
                        return true;
                    }
                }
            }
            appendErr(errs, clientKey + ":up" + code);
            return false;
        } catch (Throwable t) {
            appendErr(errs, clientKey + ":upErr");
            return false;
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private static long parseContentLength(JSONObject fmt, String url) {
        try {
            String cl = fmt.optString("contentLength", "");
            if (!cl.isEmpty()) return Long.parseLong(cl);
        } catch (Throwable ignored) {
        }
        try {
            String clParam = Uri.parse(url).getQueryParameter("clen");
            if (clParam != null && !clParam.isEmpty()) return Long.parseLong(clParam);
        } catch (Throwable ignored) {
        }
        return -1L;
    }

    private static boolean isDrcFormat(JSONObject fmt) {
        if (fmt == null) return false;
        if (fmt.optBoolean("isDrc", false)) return true;
        String xtags = fmt.optString("xtags", "");
        if (xtags.contains("acont=drc")) return true;
        JSONObject at = fmt.optJSONObject("audioTrack");
        if (at != null && at.optString("id", "").toLowerCase(Locale.US).contains("drc")) {
            return true;
        }
        return false;
    }

    private static JSONObject pickBestAudioFormat(JSONArray arr) {
        if (arr == null) return null;
        boolean disableDrc = appContext != null && YtmSettingsStore.isDisableDrcAudio(appContext);
        if (disableDrc) {
            JSONObject nonDrc = pickBestAudioFormatFiltered(arr, true);
            if (nonDrc != null) return nonDrc;
        }
        return pickBestAudioFormatFiltered(arr, false);
    }

    private static JSONObject pickBestAudioFormatFiltered(JSONArray arr, boolean skipDrc) {
        String quality = appContext != null
                ? YtmSettingsStore.getAudioQuality(appContext)
                : YtmSettingsStore.QUALITY_HIGH;

        JSONObject bestMp4 = null;
        int bestMp4Score = Integer.MIN_VALUE;
        JSONObject bestOther = null;
        int bestOtherScore = Integer.MIN_VALUE;

        for (int i = 0; i < arr.length(); i++) {
            JSONObject fmt = arr.optJSONObject(i);
            if (fmt == null) continue;
            String url = fmt.optString("url", "");
            if (url.isEmpty()) continue;
            String mime = fmt.optString("mimeType", "");
            if (!mime.startsWith("audio/")) continue;
            if (skipDrc && isDrcFormat(fmt)) continue;
            int bitrate = fmt.optInt("bitrate", 0);
            int score;
            if (YtmSettingsStore.QUALITY_LOW.equals(quality)) {
                score = bitrate > 0 ? -bitrate : Integer.MIN_VALUE + 1;
            } else if (YtmSettingsStore.QUALITY_MEDIUM.equals(quality)) {
                int target = 128000;
                score = bitrate > 0 ? -Math.abs(bitrate - target) : Integer.MIN_VALUE + 1;
            } else {
                score = bitrate;
            }
            if (mime.startsWith("audio/mp4")) {
                if (score > bestMp4Score) {
                    bestMp4Score = score;
                    bestMp4 = fmt;
                }
            } else {
                if (score > bestOtherScore) {
                    bestOtherScore = score;
                    bestOther = fmt;
                }
            }
        }
        return bestMp4 != null ? bestMp4 : bestOther;
    }

    private static void appendErr(StringBuilder sb, String item) {
        if (sb.length() > 0) sb.append(',');
        sb.append(item);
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
