package dev.vortexnode.samsungmusicx.extension;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.Insets;
import android.os.Build;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.webkit.CookieManager;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.Locale;

public class YtmAuthActivity extends Activity {

    private static final String LOGIN_URL =
            "https://accounts.google.com/ServiceLogin?service=youtube&uilel=3&passive=true&continue=https%3A%2F%2Fmusic.youtube.com%2F";
    private static final String YTM_URL = "https://music.youtube.com";

    private WebView webView;
    private boolean finishedAuth = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        boolean ru = isRu();

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.parseColor("#010101"));

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackgroundColor(Color.parseColor("#17171A"));
        bar.setPadding(dp(12), dp(10), dp(12), dp(10));

        TextView closeBtn = new TextView(this);
        closeBtn.setText("\u2715");
        closeBtn.setTextColor(Color.WHITE);
        closeBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        closeBtn.setPadding(dp(8), dp(4), dp(12), dp(4));
        closeBtn.setOnClickListener(v -> finish());
        bar.addView(closeBtn);

        TextView title = new TextView(this);
        title.setText(ru ? "Вход в YouTube Music" : "YouTube Music Sign-In");
        title.setTextColor(Color.WHITE);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        LinearLayout.LayoutParams titleLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f
        );
        bar.addView(title, titleLp);

        TextView doneBtn = new TextView(this);
        doneBtn.setText(ru ? "Готово" : "Done");
        doneBtn.setTextColor(Color.parseColor("#FF4D6D"));
        doneBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        doneBtn.setPadding(dp(12), dp(6), dp(8), dp(6));
        doneBtn.setOnClickListener(v -> {
            if (!tryCaptureCookies(true)) {
                Toast.makeText(
                        this,
                        ru ? "Сначала войдите в аккаунт Google" : "Please sign in to your Google account first",
                        Toast.LENGTH_SHORT
                ).show();
            }
        });
        bar.addView(doneBtn);

        root.addView(bar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        ));

        webView = new WebView(this);
        WebSettings ws = webView.getSettings();
        ws.setJavaScriptEnabled(true);
        ws.setDomStorageEnabled(true);
        ws.setDatabaseEnabled(true);
        ws.setUseWideViewPort(true);
        ws.setLoadWithOverviewMode(true);

        CookieManager cm = CookieManager.getInstance();
        cm.setAcceptCookie(true);
        cm.setAcceptThirdPartyCookies(webView, true);

        webView.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageFinished(WebView view, String url) {
                super.onPageFinished(view, url);
                if (!finishedAuth && url != null && url.startsWith(YTM_URL)) {
                    tryCaptureCookies(false);
                }
            }
        });

        root.addView(webView, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,
                1f
        ));

        root.setOnApplyWindowInsetsListener((v, insets) -> {
            int top = 0;
            int bottom = 0;
            int left = 0;
            int right = 0;
            if (Build.VERSION.SDK_INT >= 30) {
                Insets sys = insets.getInsets(WindowInsets.Type.systemBars());
                top = sys.top;
                bottom = sys.bottom;
                left = sys.left;
                right = sys.right;
            } else {
                top = insets.getSystemWindowInsetTop();
                bottom = insets.getSystemWindowInsetBottom();
                left = insets.getSystemWindowInsetLeft();
                right = insets.getSystemWindowInsetRight();
            }
            v.setPadding(left, top, right, bottom);
            return insets;
        });

        setContentView(root);
        webView.loadUrl(LOGIN_URL);
    }

    private boolean tryCaptureCookies(boolean manual) {
        CookieManager cm = CookieManager.getInstance();
        String ytmCookies = cm.getCookie(YTM_URL);
        if (ytmCookies == null || YtmAuthStore.extractSapisid(ytmCookies).isEmpty()) {
            String ytCookies = cm.getCookie("https://www.youtube.com");
            if (ytCookies != null && !YtmAuthStore.extractSapisid(ytCookies).isEmpty()) {
                ytmCookies = ytCookies;
            }
        }
        if (ytmCookies != null && !YtmAuthStore.extractSapisid(ytmCookies).isEmpty()) {
            finishedAuth = true;
            YtmAuthStore.saveCookies(this, ytmCookies);
            try {
                cm.flush();
            } catch (Throwable ignored) {
            }
            Toast.makeText(
                    this,
                    isRu() ? "Вход в YouTube Music выполнен" : "Signed in to YouTube Music",
                    Toast.LENGTH_SHORT
            ).show();
            setResult(RESULT_OK);
            finish();
            return true;
        }
        return false;
    }

    @Override
    public void onBackPressed() {
        if (webView != null && webView.canGoBack()) {
            webView.goBack();
        } else {
            super.onBackPressed();
        }
    }

    @Override
    protected void onDestroy() {
        if (webView != null) {
            webView.destroy();
            webView = null;
        }
        super.onDestroy();
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private static boolean isRu() {
        return "ru".equalsIgnoreCase(Locale.getDefault().getLanguage());
    }
}
