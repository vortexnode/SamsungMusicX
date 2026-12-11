package dev.vortexnode.samsungmusicx.extension;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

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
}
