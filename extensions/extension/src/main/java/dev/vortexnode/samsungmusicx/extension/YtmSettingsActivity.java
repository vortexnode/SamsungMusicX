package dev.vortexnode.samsungmusicx.extension;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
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
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.util.Locale;

public final class YtmSettingsActivity extends Activity {

    private static final int PAGE_MAIN = 0;
    private static final int PAGE_DOWNLOADS = 1;
    private static final int PAGE_PLAYER = 2;
    private static final int PAGE_APPEARANCE = 3;
    private static final int PAGE_ACCOUNT = 4;

    private int currentPage = PAGE_MAIN;
    private TextView headerTitleView;
    private LinearLayout bodyLayout;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        buildShell();
        renderPage(PAGE_MAIN);
    }

    @Override
    protected void onResume() {
        super.onResume();
        renderPage(currentPage);
    }

    @Override
    public void onBackPressed() {
        if (currentPage != PAGE_MAIN) {
            renderPage(PAGE_MAIN);
            return;
        }
        super.onBackPressed();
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

    private void buildShell() {
        boolean dark = isDark();
        int bgColor = dark ? Color.parseColor("#000000") : Color.parseColor("#F2F2F7");
        int textPrimary = dark ? Color.parseColor("#F5F5F7") : Color.parseColor("#111114");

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

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(10), dp(10), dp(16), dp(10));

        ImageView backBtn = new ImageView(this);
        backBtn.setImageDrawable(createBackDrawable(textPrimary));
        backBtn.setPadding(dp(10), dp(10), dp(10), dp(10));
        backBtn.setOnClickListener(v -> onBackPressed());
        header.addView(backBtn, new LinearLayout.LayoutParams(dp(44), dp(44)));

        headerTitleView = new TextView(this);
        headerTitleView.setTextColor(textPrimary);
        headerTitleView.setTextSize(20);
        headerTitleView.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tLp.leftMargin = dp(6);
        header.addView(headerTitleView, tLp);
        root.addView(header);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        bodyLayout = new LinearLayout(this);
        bodyLayout.setOrientation(LinearLayout.VERTICAL);
        bodyLayout.setPadding(dp(14), dp(4), dp(14), dp(28));
        scroll.addView(bodyLayout);
        root.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        setContentView(root);
    }

    private void renderPage(int page) {
        currentPage = page;
        bodyLayout.removeAllViews();

        boolean dark = isDark();
        boolean ru = isRu();
        int cardColor = dark ? Color.parseColor("#1C1C1E") : Color.parseColor("#FFFFFF");
        int textPrimary = dark ? Color.parseColor("#F5F5F7") : Color.parseColor("#111114");
        int textSecondary = dark ? Color.parseColor("#9E9EA8") : Color.parseColor("#6E6E77");
        int dividerColor = dark ? Color.parseColor("#2C2C2E") : Color.parseColor("#E5E5EA");
        int accentBlue = Color.parseColor("#3E7BFA");

        if (page == PAGE_MAIN) {
            headerTitleView.setText(ru ? "YouTube Music" : "YouTube Music");

            // Контент
            bodyLayout.addView(createSectionHeader(ru ? "Контент" : "Content", textSecondary));
            LinearLayout cardContent = createCard(cardColor);
            cardContent.addView(createNavRow(
                    ru ? "Скачивание и хранение" : "Downloads & storage",
                    (ru ? "Занято: " : "Used: ") + YtmSettingsStore.formatSize(YtmSettingsStore.getAudioCacheBytes(this))
                            + " • " + qualityLabel(ru),
                    textPrimary, textSecondary,
                    () -> renderPage(PAGE_DOWNLOADS)
            ));
            cardContent.addView(createDivider(dividerColor));
            cardContent.addView(createNavRow(
                    ru ? "Лента и уведомления" : "Feed & notifications",
                    ru ? "Музыкальные уведомления и фильтры ленты" : "Music notifications and feed filters",
                    textPrimary, textSecondary,
                    () -> Toast.makeText(
                            this,
                            ru ? "Уведомления доступны по колокольчику на вкладке YT Music"
                                    : "Notifications are available via the bell on YT Music tab",
                            Toast.LENGTH_SHORT
                    ).show()
            ));
            bodyLayout.addView(cardContent);

            // Воспроизведение
            bodyLayout.addView(createSectionHeader(ru ? "Воспроизведение" : "Playback", textSecondary));
            LinearLayout cardPlayback = createCard(cardColor);
            cardPlayback.addView(createNavRow(
                    ru ? "Проигрыватель" : "Player",
                    (YtmSettingsStore.isDynamicQueueEnabled(this)
                            ? (ru ? "Динамическая очередь: Вкл" : "Dynamic queue: On")
                            : (ru ? "Динамическая очередь: Выкл" : "Dynamic queue: Off"))
                            + " • " + qualityLabel(ru),
                    textPrimary, accentBlue,
                    () -> renderPage(PAGE_PLAYER)
            ));
            cardPlayback.addView(createDivider(dividerColor));
            cardPlayback.addView(createNavRow(
                    ru ? "Текст песни" : "Lyrics",
                    ru ? "Синхронизированные тексты треков (скоро)" : "Synced track lyrics (coming soon)",
                    textPrimary, textSecondary,
                    () -> Toast.makeText(
                            this,
                            ru ? "Раздел текстов песен будет добавлен в следующем обновлении"
                                    : "Lyrics settings will be added in the next update",
                            Toast.LENGTH_SHORT
                    ).show()
            ));
            bodyLayout.addView(cardPlayback);

            // Приложение и аккаунт
            bodyLayout.addView(createSectionHeader(ru ? "Приложение и прочее" : "App & Other", textSecondary));
            LinearLayout cardApp = createCard(cardColor);
            cardApp.addView(createNavRow(
                    ru ? "Внешний вид и кэш обложек" : "Appearance & artwork cache",
                    (ru ? "Кэш обложек: " : "Artwork cache: ")
                            + YtmSettingsStore.formatSize(YtmSettingsStore.getArtCacheBytes(this)),
                    textPrimary, textSecondary,
                    () -> renderPage(PAGE_APPEARANCE)
            ));
            cardApp.addView(createDivider(dividerColor));
            cardApp.addView(createNavRow(
                    ru ? "Аккаунт и резервное копирование" : "Account & backup",
                    YtmAuthStore.isLoggedIn(this)
                            ? (ru ? "Вход в Google выполнен" : "Signed in to Google")
                            : (ru ? "Вход не выполнен" : "Not signed in"),
                    textPrimary, accentBlue,
                    () -> renderPage(PAGE_ACCOUNT)
            ));
            bodyLayout.addView(cardApp);
        } else if (page == PAGE_DOWNLOADS) {
            headerTitleView.setText(ru ? "Скачивание и хранение" : "Downloads & storage");

            bodyLayout.addView(createSectionHeader(ru ? "Хранилище" : "Storage", textSecondary));
            LinearLayout storageCard = createCard(cardColor);
            storageCard.setPadding(dp(18), dp(14), dp(18), dp(14));
            long usedBytes = YtmSettingsStore.getAudioCacheBytes(this);
            long freeBytes = YtmSettingsStore.getAvailableStorageBytes(this);

            TextView availTv = new TextView(this);
            availTv.setText((ru ? "Доступно: " : "Available: ") + YtmSettingsStore.formatSize(freeBytes));
            availTv.setTextColor(textSecondary);
            availTv.setTextSize(13);
            availTv.setGravity(Gravity.END);
            storageCard.addView(availTv);

            ProgressBar bar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
            bar.setMax(100);
            int pct = (freeBytes + usedBytes) > 0 ? (int) Math.min(100L, Math.max(1L, (usedBytes * 100L) / (freeBytes + usedBytes))) : 0;
            bar.setProgress(usedBytes == 0L ? 0 : pct);
            LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(6));
            bLp.topMargin = dp(8);
            bLp.bottomMargin = dp(8);
            storageCard.addView(bar, bLp);

            TextView usedTv = new TextView(this);
            usedTv.setText((ru ? "Занято: " : "Used: ") + YtmSettingsStore.formatSize(usedBytes));
            usedTv.setTextColor(textSecondary);
            usedTv.setTextSize(13);
            storageCard.addView(usedTv);
            bodyLayout.addView(storageCard);

            bodyLayout.addView(createSectionHeader(ru ? "Параметры загрузки" : "Download options", textSecondary));
            LinearLayout dlCard = createCard(cardColor);
            dlCard.addView(createSwitchRow(
                    ru ? "Скачивать только через Wi-Fi" : "Download over Wi-Fi only",
                    ru ? "Экономия мобильного интернета при загрузках" : "Save mobile data during downloads",
                    YtmSettingsStore.isWifiOnlyDownload(this),
                    textPrimary, textSecondary,
                    checked -> YtmSettingsStore.setWifiOnlyDownload(this, checked)
            ));
            dlCard.addView(createDivider(dividerColor));
            dlCard.addView(createRow(
                    ru ? "Качество аудио" : "Audio quality",
                    qualityLabel(ru),
                    textPrimary, accentBlue,
                    this::showQualityDialog
            ));
            dlCard.addView(createDivider(dividerColor));
            dlCard.addView(createSwitchRow(
                    ru ? "Умное скачивание" : "Smart downloads",
                    ru ? "Автосохранение плейлистов и миксов для офлайна" : "Auto-save playlists and mixes for offline",
                    YtmSettingsStore.isSmartDownloadEnabled(this),
                    textPrimary, textSecondary,
                    checked -> YtmSettingsStore.setSmartDownloadEnabled(this, checked)
            ));
            dlCard.addView(createDivider(dividerColor));
            dlCard.addView(createSwitchRow(
                    ru ? "Недавно прослушанные" : "Recently played",
                    ru ? "Сохранять до 200 недавно прослушанных треков" : "Keep up to 200 recently played tracks",
                    YtmSettingsStore.isRecentDownloadEnabled(this),
                    textPrimary, textSecondary,
                    checked -> YtmSettingsStore.setRecentDownloadEnabled(this, checked)
            ));
            dlCard.addView(createDivider(dividerColor));
            dlCard.addView(createSwitchRow(
                    ru ? "Кэшировать воспроизведенные треки" : "Cache played tracks",
                    ru ? "Сохранять аудиофайлы локально при воспроизведении" : "Keep audio files locally during playback",
                    YtmSettingsStore.isAudioCacheEnabled(this),
                    textPrimary, textSecondary,
                    checked -> YtmSettingsStore.setAudioCacheEnabled(this, checked)
            ));
            dlCard.addView(createDivider(dividerColor));
            dlCard.addView(createRow(
                    ru ? "Удалить весь скачанный контент" : "Delete all downloaded content",
                    (ru ? "Освободить " : "Free up ") + YtmSettingsStore.formatSize(usedBytes),
                    Color.parseColor("#FF3B30"), textSecondary,
                    () -> {
                        YtmSettingsStore.clearAudioCache(this);
                        Toast.makeText(this, ru ? "Скачанный кэш удален" : "Downloaded cache deleted", Toast.LENGTH_SHORT).show();
                        renderPage(PAGE_DOWNLOADS);
                    }
            ));
            bodyLayout.addView(dlCard);
        } else if (page == PAGE_PLAYER) {
            headerTitleView.setText(ru ? "Проигрыватель" : "Player");

            bodyLayout.addView(createSectionHeader(ru ? "Очередь и поток" : "Queue & Stream", textSecondary));
            LinearLayout card = createCard(cardColor);
            card.addView(createSwitchRow(
                    ru ? "Динамическая очередь воспроизведения" : "Dynamic playback queue",
                    ru ? "Обновлять очередь воспроизведения и радио исходя из ваших действий при прослушивании"
                            : "Update playback queue and radio based on your listening activity",
                    YtmSettingsStore.isDynamicQueueEnabled(this),
                    textPrimary, textSecondary,
                    checked -> YtmSettingsStore.setDynamicQueueEnabled(this, checked)
            ));
            card.addView(createDivider(dividerColor));
            card.addView(createSwitchRow(
                    ru ? "Сохранять очередь воспроизведения" : "Remember playback queue",
                    ru ? "Не сбрасывать список треков при перезапуске" : "Keep track list across app restarts",
                    YtmSettingsStore.isRememberQueueEnabled(this),
                    textPrimary, textSecondary,
                    checked -> YtmSettingsStore.setRememberQueueEnabled(this, checked)
            ));
            card.addView(createDivider(dividerColor));
            card.addView(createRow(
                    ru ? "Качество аудио" : "Audio quality",
                    qualityLabel(ru),
                    textPrimary, accentBlue,
                    this::showQualityDialog
            ));
            bodyLayout.addView(card);
        } else if (page == PAGE_APPEARANCE) {
            headerTitleView.setText(ru ? "Внешний вид и кэш" : "Appearance & cache");

            bodyLayout.addView(createSectionHeader(ru ? "Обложки" : "Artwork", textSecondary));
            LinearLayout card = createCard(cardColor);
            card.addView(createSwitchRow(
                    ru ? "Кэшировать обложки треков" : "Cache track artwork",
                    ru ? "Ускоряет загрузку обложек в плеере и списках" : "Speeds up cover art loading",
                    YtmSettingsStore.isArtCacheEnabled(this),
                    textPrimary, textSecondary,
                    checked -> YtmSettingsStore.setArtCacheEnabled(this, checked)
            ));
            card.addView(createDivider(dividerColor));
            card.addView(createRow(
                    ru ? "Очистить кэш обложек" : "Clear artwork cache",
                    (ru ? "Занято: " : "Used: ") + YtmSettingsStore.formatSize(YtmSettingsStore.getArtCacheBytes(this)),
                    textPrimary, textSecondary,
                    () -> {
                        YtmSettingsStore.clearArtCache(this);
                        Toast.makeText(this, ru ? "Кэш обложек очищен" : "Artwork cache cleared", Toast.LENGTH_SHORT).show();
                        renderPage(PAGE_APPEARANCE);
                    }
            ));
            bodyLayout.addView(card);
        } else if (page == PAGE_ACCOUNT) {
            headerTitleView.setText(ru ? "Аккаунт и резервное копирование" : "Account & backup");

            bodyLayout.addView(createSectionHeader(ru ? "Аккаунт" : "Account", textSecondary));
            LinearLayout card = createCard(cardColor);
            boolean loggedIn = YtmAuthStore.isLoggedIn(this);
            card.addView(createRow(
                    ru ? "Аккаунт Google / YouTube Music" : "Google / YouTube Music account",
                    loggedIn
                            ? (ru ? "Вход выполнен (нажмите, чтобы выйти)" : "Signed in (tap to sign out)")
                            : (ru ? "Не выполнен (нажмите, чтобы войти)" : "Signed out (tap to sign in)"),
                    textPrimary, accentBlue,
                    () -> {
                        if (YtmAuthStore.isLoggedIn(this)) {
                            new AlertDialog.Builder(this)
                                    .setTitle(ru ? "Выйти из аккаунта?" : "Sign out?")
                                    .setMessage(ru ? "Персональные плейлисты и уведомления станут недоступны до повторного входа."
                                            : "Personal playlists and notifications will be unavailable until you sign in again.")
                                    .setPositiveButton(ru ? "Выйти" : "Sign out", (d, w) -> {
                                        YtmAuthStore.clear(this);
                                        renderPage(PAGE_ACCOUNT);
                                    })
                                    .setNegativeButton(ru ? "Отмена" : "Cancel", null)
                                    .show();
                        } else {
                            startActivity(new Intent(this, YtmAuthActivity.class));
                        }
                    }
            ));
            bodyLayout.addView(card);
        }
    }

    private String qualityLabel(boolean ru) {
        String q = YtmSettingsStore.getAudioQuality(this);
        if (YtmSettingsStore.QUALITY_LOW.equals(q)) {
            return ru ? "Экономия (до 64 kbps)" : "Data saver (up to 64 kbps)";
        }
        if (YtmSettingsStore.QUALITY_MEDIUM.equals(q)) {
            return ru ? "Среднее (128 kbps)" : "Medium (128 kbps)";
        }
        return ru ? "Высокое (до 256 kbps)" : "High (up to 256 kbps)";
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
                .setTitle(ru ? "Качество аудио" : "Audio quality")
                .setSingleChoiceItems(labels, checked, (dialog, which) -> {
                    YtmSettingsStore.setAudioQuality(this, values[which]);
                    dialog.dismiss();
                    renderPage(currentPage);
                })
                .setNegativeButton(ru ? "Отмена" : "Cancel", null)
                .show();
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

    private LinearLayout createNavRow(
            String title,
            String summary,
            int titleColor,
            int summaryColor,
            Runnable onClick
    ) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(18), dp(14), dp(16), dp(14));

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

        ImageView arrow = new ImageView(this);
        arrow.setImageDrawable(createChevronDrawable(summaryColor));
        row.addView(arrow, new LinearLayout.LayoutParams(dp(18), dp(18)));

        row.setOnClickListener(v -> {
            if (onClick != null) onClick.run();
        });
        return row;
    }

    private LinearLayout createRow(
            String title,
            String summary,
            int titleColor,
            int summaryColor,
            Runnable onClick
    ) {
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

        row.setOnClickListener(v -> {
            if (onClick != null) onClick.run();
        });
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

    private Drawable createBackDrawable(final int color) {
        return new Drawable() {
            private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

            @Override
            public void draw(Canvas canvas) {
                p.setColor(color);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(dp(2));
                p.setStrokeCap(Paint.Cap.ROUND);
                p.setStrokeJoin(Paint.Join.ROUND);
                Rect b = getBounds();
                float cx = b.centerX();
                float cy = b.centerY();
                float r = dp(6);
                Path path = new Path();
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
            public void setColorFilter(ColorFilter colorFilter) {
                p.setColorFilter(colorFilter);
            }

            @Override
            public int getOpacity() {
                return PixelFormat.TRANSLUCENT;
            }
        };
    }

    private Drawable createChevronDrawable(final int color) {
        return new Drawable() {
            private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

            @Override
            public void draw(Canvas canvas) {
                p.setColor(color);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(dp(1) * 1.6f);
                p.setStrokeCap(Paint.Cap.ROUND);
                p.setStrokeJoin(Paint.Join.ROUND);
                Rect b = getBounds();
                float cx = b.centerX();
                float cy = b.centerY();
                float r = dp(4);
                Path path = new Path();
                path.moveTo(cx - r * 0.4f, cy - r);
                path.lineTo(cx + r * 0.5f, cy);
                path.lineTo(cx - r * 0.4f, cy + r);
                canvas.drawPath(path, p);
            }

            @Override
            public void setAlpha(int alpha) {
                p.setAlpha(alpha);
            }

            @Override
            public void setColorFilter(ColorFilter colorFilter) {
                p.setColorFilter(colorFilter);
            }

            @Override
            public int getOpacity() {
                return PixelFormat.TRANSLUCENT;
            }
        };
    }
}
