package dev.vortexnode.samsungmusicx.extension;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsetsController;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.util.Locale;

public final class YtmSettingsActivity extends Activity {

    private TextView qualityValueView;
    private TextView artCacheSummaryView;
    private TextView audioCacheSummaryView;
    private TextView accountSummaryView;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        buildUi();
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshDynamicLabels();
    }

    private boolean isDark() {
        int night = getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        return night == Configuration.UI_MODE_NIGHT_YES;
    }

    private boolean isRu() {
        String lang = Locale.getDefault().getLanguage();
        return lang != null && lang.toLowerCase(Locale.US).startsWith("ru");
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private void buildUi() {
        boolean dark = isDark();
        boolean ru = isRu();
        int bgColor = dark ? Color.parseColor("#000000") : Color.parseColor("#F2F2F7");
        int cardColor = dark ? Color.parseColor("#1C1C1E") : Color.parseColor("#FFFFFF");
        int textPrimary = dark ? Color.parseColor("#F5F5F7") : Color.parseColor("#111114");
        int textSecondary = dark ? Color.parseColor("#9E9EA8") : Color.parseColor("#6E6E77");
        int dividerColor = dark ? Color.parseColor("#2C2C2E") : Color.parseColor("#E5E5EA");
        int accentBlue = Color.parseColor("#3E7BFA");

        Window window = getWindow();
        if (window != null) {
            window.setStatusBarColor(bgColor);
            window.setNavigationBarColor(bgColor);
            if (Build.VERSION.SDK_INT >= 30) {
                View decor = window.getDecorView();
                WindowInsetsController ctrl = decor != null ? decor.getWindowInsetsController() : null;
                if (ctrl != null) {
                    int flags = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                            | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
                    ctrl.setSystemBarsAppearance(dark ? 0 : flags, flags);
                }
            }
        }

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(bgColor);
        root.setFitsSystemWindows(true);

        // One UI Header
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(10), dp(10), dp(16), dp(10));

        ImageView backBtn = new ImageView(this);
        backBtn.setImageResource(android.R.drawable.ic_menu_revert);
        backBtn.setImageDrawable(createBackDrawable(textPrimary));
        backBtn.setPadding(dp(10), dp(10), dp(10), dp(10));
        backBtn.setOnClickListener(v -> finish());
        header.addView(backBtn, new LinearLayout.LayoutParams(dp(44), dp(44)));

        TextView titleView = new TextView(this);
        titleView.setText(ru ? "Настройки YouTube Music" : "YouTube Music Settings");
        titleView.setTextColor(textPrimary);
        titleView.setTextSize(20);
        titleView.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tLp.leftMargin = dp(6);
        header.addView(titleView, tLp);

        root.addView(header);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(14), dp(4), dp(14), dp(24));

        // Section 1: Audio & Playback
        body.addView(createSectionHeader(ru ? "Звук и воспроизведение" : "Audio & Playback", textSecondary));
        LinearLayout cardAudio = createCard(cardColor);

        LinearLayout qualityRow = createRow(
                ru ? "Качество звука" : "Audio quality",
                "",
                textPrimary,
                accentBlue
        );
        qualityValueView = (TextView) qualityRow.getChildAt(1);
        qualityRow.setOnClickListener(v -> showQualityDialog());
        cardAudio.addView(qualityRow);
        cardAudio.addView(createDivider(dividerColor));

        cardAudio.addView(createSwitchRow(
                ru ? "Сохранять очередь воспроизведения" : "Remember playback queue",
                ru ? "Запоминать список треков YouTube Music" : "Keep YouTube Music queue across restarts",
                YtmSettingsStore.isRememberQueueEnabled(this),
                textPrimary,
                textSecondary,
                checked -> YtmSettingsStore.setRememberQueueEnabled(this, checked)
        ));
        body.addView(cardAudio);

        // Section 2: Cache & Offline
        body.addView(createSectionHeader(ru ? "Кэш и локальное сохранение" : "Cache & Offline Storage", textSecondary));
        LinearLayout cardCache = createCard(cardColor);

        cardCache.addView(createSwitchRow(
                ru ? "Кэшировать обложки треков" : "Cache track artwork",
                ru ? "Ускоряет загрузку обложек в плеере и списках" : "Speeds up cover art loading in player and lists",
                YtmSettingsStore.isArtCacheEnabled(this),
                textPrimary,
                textSecondary,
                checked -> YtmSettingsStore.setArtCacheEnabled(this, checked)
        ));
        cardCache.addView(createDivider(dividerColor));

        LinearLayout clearArtRow = createRow(
                ru ? "Очистить кэш обложек" : "Clear artwork cache",
                "",
                textPrimary,
                textSecondary
        );
        artCacheSummaryView = (TextView) clearArtRow.getChildAt(1);
        clearArtRow.setOnClickListener(v -> {
            YtmSettingsStore.clearArtCache(this);
            refreshDynamicLabels();
            Toast.makeText(this, ru ? "Кэш обложек очищен" : "Artwork cache cleared", Toast.LENGTH_SHORT).show();
        });
        cardCache.addView(clearArtRow);
        cardCache.addView(createDivider(dividerColor));

        cardCache.addView(createSwitchRow(
                ru ? "Локальное кэширование треков" : "Local track caching",
                ru ? "Сохранять воспроизведенные треки для офлайн-доступа" : "Save played tracks locally for offline playback",
                YtmSettingsStore.isAudioCacheEnabled(this),
                textPrimary,
                textSecondary,
                checked -> YtmSettingsStore.setAudioCacheEnabled(this, checked)
        ));
        cardCache.addView(createDivider(dividerColor));

        LinearLayout clearAudioRow = createRow(
                ru ? "Очистить кэш треков" : "Clear track cache",
                "",
                textPrimary,
                textSecondary
        );
        audioCacheSummaryView = (TextView) clearAudioRow.getChildAt(1);
        clearAudioRow.setOnClickListener(v -> {
            YtmSettingsStore.clearAudioCache(this);
            refreshDynamicLabels();
            Toast.makeText(this, ru ? "Кэш треков очищен" : "Track cache cleared", Toast.LENGTH_SHORT).show();
        });
        cardCache.addView(clearAudioRow);
        body.addView(cardCache);

        // Section 3: Account
        body.addView(createSectionHeader(ru ? "Аккаунт" : "Account", textSecondary));
        LinearLayout cardAccount = createCard(cardColor);

        LinearLayout accountRow = createRow(
                ru ? "Аккаунт Google / YouTube Music" : "Google / YouTube Music account",
                "",
                textPrimary,
                accentBlue
        );
        accountSummaryView = (TextView) accountRow.getChildAt(1);
        accountRow.setOnClickListener(v -> {
            if (YtmAuthStore.isLoggedIn(this)) {
                new AlertDialog.Builder(this)
                        .setTitle(ru ? "Выйти из аккаунта?" : "Sign out?")
                        .setMessage(ru ? "Персональные плейлисты и уведомления станут недоступны до повторного входа."
                                : "Personal playlists and notifications will be unavailable until you sign in again.")
                        .setPositiveButton(ru ? "Выйти" : "Sign out", (d, w) -> {
                            YtmAuthStore.clear(this);
                            refreshDynamicLabels();
                        })
                        .setNegativeButton(ru ? "Отмена" : "Cancel", null)
                        .show();
            } else {
                startActivity(new Intent(this, YtmAuthActivity.class));
            }
        });
        cardAccount.addView(accountRow);
        body.addView(cardAccount);

        scroll.addView(body);
        root.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(root);
        refreshDynamicLabels();
    }

    private void showQualityDialog() {
        boolean ru = isRu();
        String[] labels = ru
                ? new String[]{"Высокое (до 256 kbps)", "Среднее (128 kbps)", "Экономия трафика (до 64 kbps)"}
                : new String[]{"High (up to 256 kbps)", "Medium (128 kbps)", "Data saver (up to 64 kbps)"};
        String[] values = new String[]{
                YtmSettingsStore.QUALITY_HIGH,
                YtmSettingsStore.QUALITY_MEDIUM,
                YtmSettingsStore.QUALITY_LOW
        };
        String cur = YtmSettingsStore.getAudioQuality(this);
        int checked = 0;
        for (int i = 0; i < values.length; i++) {
            if (values[i].equals(cur)) {
                checked = i;
                break;
            }
        }
        new AlertDialog.Builder(this)
                .setTitle(ru ? "Качество звука" : "Audio quality")
                .setSingleChoiceItems(labels, checked, (dialog, which) -> {
                    YtmSettingsStore.setAudioQuality(this, values[which]);
                    refreshDynamicLabels();
                    dialog.dismiss();
                })
                .setNegativeButton(ru ? "Отмена" : "Cancel", null)
                .show();
    }

    private void refreshDynamicLabels() {
        boolean ru = isRu();
        String q = YtmSettingsStore.getAudioQuality(this);
        if (qualityValueView != null) {
            if (YtmSettingsStore.QUALITY_LOW.equals(q)) {
                qualityValueView.setText(ru ? "Экономия трафика (до 64 kbps)" : "Data saver (up to 64 kbps)");
            } else if (YtmSettingsStore.QUALITY_MEDIUM.equals(q)) {
                qualityValueView.setText(ru ? "Среднее (128 kbps)" : "Medium (128 kbps)");
            } else {
                qualityValueView.setText(ru ? "Высокое (до 256 kbps)" : "High (up to 256 kbps)");
            }
        }
        if (artCacheSummaryView != null) {
            artCacheSummaryView.setText((ru ? "Занято: " : "Used: ")
                    + YtmSettingsStore.formatSize(YtmSettingsStore.getArtCacheBytes(this)));
        }
        if (audioCacheSummaryView != null) {
            audioCacheSummaryView.setText((ru ? "Занято: " : "Used: ")
                    + YtmSettingsStore.formatSize(YtmSettingsStore.getAudioCacheBytes(this)));
        }
        if (accountSummaryView != null) {
            boolean loggedIn = YtmAuthStore.isLoggedIn(this);
            accountSummaryView.setText(loggedIn
                    ? (ru ? "Вход выполнен (нажмите, чтобы выйти)" : "Signed in (tap to sign out)")
                    : (ru ? "Не выполнен (нажмите, чтобы войти)" : "Signed out (tap to sign in)"));
        }
    }

    private TextView createSectionHeader(String text, int color) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextColor(color);
        tv.setTextSize(13);
        tv.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        tv.setPadding(dp(12), dp(14), dp(12), dp(6));
        return tv;
    }

    private LinearLayout createCard(int cardColor) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(cardColor);
        bg.setCornerRadius(dp(22));
        card.setBackground(bg);
        return card;
    }

    private View createDivider(int color) {
        View v = new View(this);
        v.setBackgroundColor(color);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(1) / 2));
        lp.leftMargin = dp(18);
        lp.rightMargin = dp(18);
        v.setLayoutParams(lp);
        return v;
    }

    private LinearLayout createRow(String title, String summary, int titleColor, int summaryColor) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(dp(18), dp(14), dp(18), dp(14));

        TextView t = new TextView(this);
        t.setText(title);
        t.setTextColor(titleColor);
        t.setTextSize(16);
        row.addView(t);

        TextView s = new TextView(this);
        s.setText(summary);
        s.setTextColor(summaryColor);
        s.setTextSize(13);
        s.setPadding(0, dp(2), 0, 0);
        row.addView(s);
        return row;
    }

    private interface OnToggle {
        void onChanged(boolean checked);
    }

    private LinearLayout createSwitchRow(
            String title,
            String summary,
            boolean initial,
            int titleColor,
            int summaryColor,
            OnToggle listener
    ) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(18), dp(12), dp(16), dp(12));

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);

        TextView t = new TextView(this);
        t.setText(title);
        t.setTextColor(titleColor);
        t.setTextSize(16);
        texts.addView(t);

        TextView s = new TextView(this);
        s.setText(summary);
        s.setTextColor(summaryColor);
        s.setTextSize(13);
        s.setPadding(0, dp(2), 0, 0);
        texts.addView(s);

        row.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        Switch sw = new Switch(this);
        sw.setChecked(initial);
        sw.setOnCheckedChangeListener((btn, isChecked) -> {
            if (listener != null) listener.onChanged(isChecked);
        });
        row.addView(sw);
        row.setOnClickListener(v -> sw.toggle());
        return row;
    }

    private android.graphics.drawable.Drawable createBackDrawable(final int color) {
        return new android.graphics.drawable.Drawable() {
            private final android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);

            @Override
            public void draw(android.graphics.Canvas canvas) {
                p.setColor(color);
                p.setStyle(android.graphics.Paint.Style.STROKE);
                p.setStrokeWidth(dp(2));
                p.setStrokeCap(android.graphics.Paint.Cap.ROUND);
                p.setStrokeJoin(android.graphics.Paint.Join.ROUND);
                android.graphics.Rect b = getBounds();
                float cx = b.centerX();
                float cy = b.centerY();
                float r = dp(6);
                android.graphics.Path path = new android.graphics.Path();
                path.moveTo(cx + r * 0.4f, cy - r);
                path.lineTo(cx - r * 0.6f, cy);
                path.lineTo(cx + r * 0.4f, cy + r);
                canvas.drawPath(path, p);
            }

            @Override
            public void setAlpha(int alpha) {
                p.setAlpha(alpha);
            }

            @Override
            public void setColorFilter(android.graphics.ColorFilter colorFilter) {
                p.setColorFilter(colorFilter);
            }

            @Override
            public int getOpacity() {
                return android.graphics.PixelFormat.TRANSLUCENT;
            }
        };
    }
}
