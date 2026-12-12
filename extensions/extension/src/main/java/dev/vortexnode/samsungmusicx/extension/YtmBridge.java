package dev.vortexnode.samsungmusicx.extension;

import android.content.Context;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Toast;

import java.util.ArrayList;

public final class YtmBridge {

    public static final String ARG_YTM_TAB = "samsungmusicx_ytm";
    public static final int TAB_ID_YTM = 0x10101;
    private static final String TAB_ID_YTM_STR = String.valueOf(TAB_ID_YTM);
    private static final String TAB_ID_SPOTIFY_STR = String.valueOf(0x10100);

    private YtmBridge() {
    }

    public static void injectTabId(ArrayList<String> tabIds) {
        if (tabIds == null || tabIds.contains(TAB_ID_YTM_STR)) {
            return;
        }
        int spotifyIdx = tabIds.indexOf(TAB_ID_SPOTIFY_STR);
        if (spotifyIdx >= 0) {
            tabIds.add(spotifyIdx + 1, TAB_ID_YTM_STR);
        } else {
            tabIds.add(0, TAB_ID_YTM_STR);
        }
    }

    public static String injectTabListString(String tabList) {
        if (tabList == null || tabList.trim().isEmpty()) {
            return TAB_ID_YTM_STR;
        }
        String[] parts = tabList.split("\\|");
        ArrayList<String> list = new ArrayList<>(parts.length + 1);
        for (String p : parts) {
            String t = p.trim();
            if (!t.isEmpty()) {
                list.add(t);
            }
        }
        injectTabId(list);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < list.size(); i++) {
            if (i > 0) sb.append('|');
            sb.append(list.get(i));
        }
        return sb.toString();
    }

    public static View maybeCreateView(Bundle args, LayoutInflater inflater, ViewGroup container) {
        if (args == null || !args.getBoolean(ARG_YTM_TAB, false) || inflater == null) {
            return null;
        }
        return YtmHomeView.createView(inflater.getContext());
    }

    public static Uri resolvePlaybackUri(Context context, Uri uri) {
        if (uri == null) return null;
        if ("ytm".equalsIgnoreCase(uri.getScheme())) {
            String videoId = uri.getHost();
            if (videoId == null || videoId.isEmpty()) {
                String raw = uri.toString();
                if (raw.startsWith("ytm://")) {
                    videoId = raw.substring(6);
                }
            }
            if (videoId != null && !videoId.isEmpty()) {
                String streamUrl = resolveAndWarmStream(context, videoId);
                if (!streamUrl.isEmpty()) {
                    return Uri.parse(streamUrl);
                }
            }
        }
        return uri;
    }

    public static String resolvePlaybackPath(String path) {
        if (path != null && path.startsWith("ytm://")) {
            String videoId = path.substring(6);
            if (!videoId.isEmpty()) {
                String streamUrl = resolveAndWarmStream(YtmStreamProxy.getAppContext(), videoId);
                if (!streamUrl.isEmpty()) {
                    return streamUrl;
                }
            }
        }
        return path;
    }

    private static String resolveAndWarmStream(Context context, String videoId) {
        String streamUrl = YtmStreamProxy.getStreamUrl(context, videoId);
        if (streamUrl.isEmpty()) {
            showDiagnosticToast(context, "YTM proxy error: " + YtmStreamProxy.getLastError());
            return "";
        }
        long bytesBefore = YtmStreamProxy.getTotalBytesServed();
        if (!YtmStreamProxy.preResolve(videoId)) {
            showDiagnosticToast(context, "YTM stream error: " + YtmStreamProxy.getLastError());
            return streamUrl;
        }
        new Handler(Looper.getMainLooper()).postDelayed(() -> {
            if (YtmStreamProxy.getTotalBytesServed() == bytesBefore) {
                showDiagnosticToast(context, "YTM diag: " + YtmStreamProxy.getDebugStatus());
            }
        }, 4000L);
        return streamUrl;
    }

    private static void showDiagnosticToast(Context context, String msg) {
        Context ctx = context != null ? context.getApplicationContext() : YtmStreamProxy.getAppContext();
        if (ctx == null || msg == null || msg.isEmpty()) return;
        new Handler(Looper.getMainLooper()).post(() ->
                Toast.makeText(ctx, msg, Toast.LENGTH_LONG).show()
        );
    }
}
