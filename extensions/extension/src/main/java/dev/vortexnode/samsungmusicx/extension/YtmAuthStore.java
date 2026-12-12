package dev.vortexnode.samsungmusicx.extension;

import android.content.Context;
import android.content.SharedPreferences;
import android.webkit.CookieManager;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

public final class YtmAuthStore {

    private static final String PREFS_NAME = "samsungmusicx_ytm_auth";
    private static final String KEY_COOKIES = "cookies";
    private static final String KEY_SAPISID = "sapisid";
    private static final String ORIGIN = "https://music.youtube.com";

    private YtmAuthStore() {
    }

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    public static boolean isLoggedIn(Context context) {
        if (context == null) return false;
        SharedPreferences p = prefs(context);
        String cookies = p.getString(KEY_COOKIES, "");
        String sapisid = p.getString(KEY_SAPISID, "");
        return cookies != null && !cookies.isEmpty() && sapisid != null && !sapisid.isEmpty();
    }

    public static String getCookies(Context context) {
        if (context == null) return "";
        String cookies = prefs(context).getString(KEY_COOKIES, "");
        return cookies == null ? "" : cookies;
    }

    public static void saveCookies(Context context, String cookies) {
        if (context == null || cookies == null) return;
        String trimmed = cookies.trim();
        String sapisid = extractSapisid(trimmed);
        prefs(context).edit()
                .putString(KEY_COOKIES, trimmed)
                .putString(KEY_SAPISID, sapisid)
                .apply();
    }

    public static void clear(Context context) {
        if (context == null) return;
        prefs(context).edit()
                .remove(KEY_COOKIES)
                .remove(KEY_SAPISID)
                .apply();
        try {
            CookieManager cm = CookieManager.getInstance();
            cm.removeAllCookies(null);
            cm.flush();
        } catch (Throwable ignored) {
        }
    }

    public static String buildSapisidHashAuth(Context context) {
        return buildSapisidHashAuth(context, ORIGIN);
    }

    public static String buildSapisidHashAuth(Context context, String origin) {
        if (context == null) return "";
        String sapisid = prefs(context).getString(KEY_SAPISID, "");
        if (sapisid == null || sapisid.isEmpty()) {
            sapisid = extractSapisid(getCookies(context));
        }
        if (sapisid.isEmpty()) {
            return "";
        }
        String effOrigin = (origin == null || origin.isEmpty()) ? ORIGIN : origin;
        long ts = System.currentTimeMillis() / 1000L;
        String input = ts + " " + sapisid + " " + effOrigin;
        String hash = sha1Hex(input);
        if (hash.isEmpty()) return "";
        return "SAPISIDHASH " + ts + "_" + hash;
    }

    public static String extractSapisid(String cookies) {
        if (cookies == null || cookies.isEmpty()) return "";
        String fallback3p = "";
        String fallback1p = "";
        String[] parts = cookies.split(";");
        for (String part : parts) {
            String item = part.trim();
            int eq = item.indexOf('=');
            if (eq <= 0) continue;
            String name = item.substring(0, eq).trim();
            String val = item.substring(eq + 1).trim();
            if (val.isEmpty()) continue;
            if ("SAPISID".equals(name)) {
                return val;
            } else if ("__Secure-3PAPISID".equals(name)) {
                fallback3p = val;
            } else if ("__Secure-1PAPISID".equals(name)) {
                fallback1p = val;
            }
        }
        if (!fallback3p.isEmpty()) return fallback3p;
        return fallback1p;
    }

    private static String sha1Hex(String input) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-1");
            byte[] digest = md.digest(input.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(digest.length * 2);
            for (byte b : digest) {
                int v = b & 0xFF;
                if (v < 0x10) sb.append('0');
                sb.append(Integer.toHexString(v));
            }
            return sb.toString();
        } catch (Exception e) {
            return "";
        }
    }
}
