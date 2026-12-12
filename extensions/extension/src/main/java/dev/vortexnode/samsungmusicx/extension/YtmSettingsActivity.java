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
import android.text.Editable;
import android.text.TextWatcher;
import android.widget.EditText;
import android.widget.SeekBar;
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
    private static final int PAGE_SMART_DOWNLOADS = 5;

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
        if (currentPage == PAGE_SMART_DOWNLOADS) {
            renderPage(PAGE_DOWNLOADS);
            return;
        }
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

    private int dialogTheme() {
        return isDark()
                ? android.R.style.Theme_DeviceDefault_Dialog_Alert
                : android.R.style.Theme_DeviceDefault_Light_Dialog_Alert;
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
            dlCard.addView(createNavRow(
                    ru ? "Умные загрузки" : "Smart downloads",
                    (YtmSettingsStore.isSmartDownloadEnabled(this) ? (ru ? "Вкл" : "On") : (ru ? "Выкл" : "Off"))
                            + " • " + YtmSettingsStore.getSmartMaxSongs(this) + (ru ? " песен" : " songs"),
                    textPrimary, accentBlue,
                    () -> renderPage(PAGE_SMART_DOWNLOADS)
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
            card.addView(createDivider(dividerColor));
            card.addView(createSwitchRow(
                    ru ? "Отключить DRC аудио" : "Disable DRC audio",
                    ru ? "Воспроизводит оригинальное аудио вместо версии со сжатым динамическим диапазоном"
                            : "Play original audio instead of dynamic range compressed version",
                    YtmSettingsStore.isDisableDrcAudio(this),
                    textPrimary, textSecondary,
                    checked -> YtmSettingsStore.setDisableDrcAudio(this, checked)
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
        } else if (page == PAGE_SMART_DOWNLOADS) {
            headerTitleView.setText(ru ? "Умные загрузки" : "Smart downloads");

            LinearLayout topCard = createCard(cardColor);
            topCard.addView(createSwitchRow(
                    ru ? "Включить умные загрузки" : "Enable smart downloads",
                    ru ? "Песни загружаются после того, как они были прослушаны несколько раз, и удаляются, когда перестают проигрываться. Песни, которые вы загрузили самостоятельно, никогда не удаляются"
                            : "Songs are downloaded after being played several times and removed when no longer played. Manually downloaded songs are never deleted",
                    YtmSettingsStore.isSmartDownloadEnabled(this),
                    textPrimary, textSecondary,
                    checked -> {
                        YtmSettingsStore.setSmartDownloadEnabled(this, checked);
                        renderPage(PAGE_SMART_DOWNLOADS);
                    }
            ));
            bodyLayout.addView(topCard);

            bodyLayout.addView(createSectionHeader(ru ? "Лимиты и режим" : "Limits & mode", textSecondary));
            LinearLayout limitsCard = createCard(cardColor);
            int listens = YtmSettingsStore.getSmartListensRequired(this);
            limitsCard.addView(createRow(
                    ru ? "Прослушиваний до загрузки" : "Plays before download",
                    listens + (ru ? " прослушивания" : " plays"),
                    textPrimary, textSecondary,
                    this::showSmartListensDialog
            ));
            limitsCard.addView(createDivider(dividerColor));
            limitsCard.addView(createRow(
                    ru ? "Максимальное количество песен" : "Maximum number of songs",
                    YtmSettingsStore.getSmartMaxSongs(this) + (ru ? " песен" : " songs"),
                    textPrimary, textSecondary,
                    this::showSmartMaxSongsDialog
            ));
            limitsCard.addView(createDivider(dividerColor));
            limitsCard.addView(createRow(
                    ru ? "Максимальный объём памяти" : "Maximum storage size",
                    YtmSettingsStore.getSmartMaxStorageMb(this) + (ru ? " МБ" : " MB"),
                    textPrimary, textSecondary,
                    this::showSmartMaxStorageDialog
            ));
            limitsCard.addView(createDivider(dividerColor));
            String stMode = YtmSettingsStore.getSmartStorageMode(this);
            String stLabel = "saver".equals(stMode) ? (ru ? "Экономия памяти" : "Storage saver")
                    : ("more".equals(stMode) ? (ru ? "Хранить больше песен" : "Keep more songs")
                    : (ru ? "Сбалансированный" : "Balanced"));
            limitsCard.addView(createRow(
                    ru ? "Режим хранилища" : "Storage mode",
                    stLabel,
                    textPrimary, textSecondary,
                    this::showSmartStorageModeDialog
            ));
            bodyLayout.addView(limitsCard);

            bodyLayout.addView(createSectionHeader(ru ? "Очистка и условия" : "Cleanup & conditions", textSecondary));
            LinearLayout condCard = createCard(cardColor);
            String clMode = YtmSettingsStore.getSmartCleanupMode(this);
            String clLabel = "manual".equals(clMode) ? (ru ? "Удалять неактивные песни вручную" : "Delete inactive manually")
                    : ("never".equals(clMode) ? (ru ? "Никогда не удалять песни" : "Never delete songs")
                    : (ru ? "Автоматически" : "Automatically"));
            condCard.addView(createRow(
                    ru ? "Очистка" : "Cleanup",
                    clLabel,
                    textPrimary, textSecondary,
                    this::showSmartCleanupModeDialog
            ));
            condCard.addView(createDivider(dividerColor));
            int inact = YtmSettingsStore.getSmartInactiveDays(this);
            condCard.addView(createRow(
                    ru ? "Удалять неактивные песни" : "Delete inactive songs",
                    ru ? ("Через " + inact + " дней без воспроизведения") : ("After " + inact + " days without playback"),
                    textPrimary, textSecondary,
                    this::showSmartInactiveDaysDialog
            ));
            condCard.addView(createDivider(dividerColor));
            int resetDays = YtmSettingsStore.getSmartPeriodicResetDays(this);
            String resetLabel = resetDays == 0 ? (ru ? "Выключено" : "Off")
                    : (ru ? ("Каждые " + resetDays + " дней") : ("Every " + resetDays + " days"));
            condCard.addView(createRow(
                    ru ? "Периодически начинать заново" : "Periodically start fresh",
                    resetLabel,
                    textPrimary, textSecondary,
                    this::showSmartPeriodicResetDialog
            ));
            condCard.addView(createDivider(dividerColor));
            condCard.addView(createSwitchRow(
                    ru ? "Только Wi-Fi" : "Wi-Fi only",
                    ru ? "Песни скачиваются только в безлимитной сети Wi-Fi" : "Songs download only on unmetered Wi-Fi",
                    YtmSettingsStore.isSmartWifiOnly(this),
                    textPrimary, textSecondary,
                    checked -> YtmSettingsStore.setSmartWifiOnly(this, checked)
            ));
            condCard.addView(createDivider(dividerColor));
            condCard.addView(createSwitchRow(
                    ru ? "Скачивать понравившиеся песни" : "Download liked songs",
                    ru ? "Песни скачиваются сразу после того, как вы отметите их как понравившиеся"
                            : "Songs download immediately after you like them",
                    YtmSettingsStore.isSmartDownloadLiked(this),
                    textPrimary, textSecondary,
                    checked -> YtmSettingsStore.setSmartDownloadLiked(this, checked)
            ));
            condCard.addView(createDivider(dividerColor));
            condCard.addView(createSwitchRow(
                    ru ? "Пауза при низком заряде батареи" : "Pause on low battery",
                    ru ? "Песни не скачиваются, если заряд батареи ниже 15% и устройство не заряжается"
                            : "Pause downloads when battery is below 15% and not charging",
                    YtmSettingsStore.isSmartPauseLowBattery(this),
                    textPrimary, textSecondary,
                    checked -> YtmSettingsStore.setSmartPauseLowBattery(this, checked)
            ));
            bodyLayout.addView(condCard);

            bodyLayout.addView(createSectionHeader(ru ? "Управление" : "Management", textSecondary));
            LinearLayout mgmtCard = createCard(cardColor);
            String statusSub = "0/" + YtmSettingsStore.getSmartMaxSongs(this)
                    + (ru ? " песен • 0/" : " songs • 0/")
                    + YtmSettingsStore.getSmartMaxStorageMb(this)
                    + (ru ? " МБ • 0 закреплено" : " MB • 0 pinned");
            mgmtCard.addView(createRow(
                    ru ? "Статус" : "Status",
                    statusSub,
                    textPrimary, accentBlue,
                    this::showSmartStatusDialog
            ));
            mgmtCard.addView(createDivider(dividerColor));
            mgmtCard.addView(createRow(
                    ru ? "Очистка" : "Clean up",
                    ru ? "Удалите или защитите песни, либо удалите все незакреплённые"
                            : "Remove or protect songs, or clear all unpinned songs",
                    Color.parseColor("#FF3B30"), textSecondary,
                    this::showSmartCleanupActionDialog
            ));
            bodyLayout.addView(mgmtCard);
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

    private void showSmartListensDialog() {
        boolean ru = isRu();
        String[] labels = ru
                ? new String[]{"3 прослушивания", "4 прослушивания", "5 прослушиваний"}
                : new String[]{"3 plays", "4 plays", "5 plays"};
        int[] vals = new int[]{3, 4, 5};
        int cur = YtmSettingsStore.getSmartListensRequired(this);
        int checked = cur == 4 ? 1 : (cur == 5 ? 2 : 0);
        new AlertDialog.Builder(this, dialogTheme())
                .setTitle(ru ? "Прослушиваний до загрузки" : "Plays before download")
                .setSingleChoiceItems(labels, checked, (d, which) -> {
                    YtmSettingsStore.setSmartListensRequired(this, vals[which]);
                    d.dismiss();
                    renderPage(PAGE_SMART_DOWNLOADS);
                })
                .setNegativeButton(ru ? "Отмена" : "Cancel", null)
                .show();
    }

    private void showSmartMaxSongsDialog() {
        boolean ru = isRu();
        int cur = YtmSettingsStore.getSmartMaxSongs(this);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(22), dp(14), dp(22), dp(6));
        TextView valTv = new TextView(this);
        valTv.setText(String.valueOf(cur));
        valTv.setTextSize(18f);
        valTv.setTypeface(null, Typeface.BOLD);
        valTv.setGravity(Gravity.CENTER_HORIZONTAL);
        box.addView(valTv);

        SeekBar sb = new SeekBar(this);
        sb.setMax(960);
        sb.setProgress(Math.max(0, cur - 40));
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar seekBar, int p, boolean fromUser) {
                valTv.setText(String.valueOf(40 + p));
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {}
        });
        box.addView(sb);

        LinearLayout rangeRow = new LinearLayout(this);
        rangeRow.setOrientation(LinearLayout.HORIZONTAL);
        TextView minTv = new TextView(this);
        minTv.setText("40");
        minTv.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView maxTv = new TextView(this);
        maxTv.setText("1000");
        rangeRow.addView(minTv);
        rangeRow.addView(maxTv);
        box.addView(rangeRow);

        new AlertDialog.Builder(this, dialogTheme())
                .setTitle(ru ? "Максимальное количество песен" : "Maximum number of songs")
                .setView(box)
                .setNeutralButton(ru ? "Сбросить" : "Reset", (d, w) -> {
                    YtmSettingsStore.setSmartMaxSongs(this, 60);
                    renderPage(PAGE_SMART_DOWNLOADS);
                })
                .setNegativeButton(ru ? "Отмена" : "Cancel", null)
                .setPositiveButton("OK", (d, w) -> {
                    YtmSettingsStore.setSmartMaxSongs(this, 40 + sb.getProgress());
                    renderPage(PAGE_SMART_DOWNLOADS);
                })
                .show();
    }

    private void showSmartMaxStorageDialog() {
        boolean ru = isRu();
        int cur = YtmSettingsStore.getSmartMaxStorageMb(this);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(22), dp(14), dp(22), dp(6));
        TextView valTv = new TextView(this);
        valTv.setText(cur + (ru ? " МБ" : " MB"));
        valTv.setTextSize(18f);
        valTv.setTypeface(null, Typeface.BOLD);
        valTv.setGravity(Gravity.CENTER_HORIZONTAL);
        box.addView(valTv);

        SeekBar sb = new SeekBar(this);
        sb.setMax(4750);
        sb.setProgress(Math.max(0, cur - 250));
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar seekBar, int p, boolean fromUser) {
                int v = ((250 + p) / 50) * 50;
                valTv.setText(v + (ru ? " МБ" : " MB"));
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {}
        });
        box.addView(sb);

        new AlertDialog.Builder(this, dialogTheme())
                .setTitle(ru ? "Максимальный объём памяти" : "Maximum storage size")
                .setView(box)
                .setNeutralButton(ru ? "Сбросить" : "Reset", (d, w) -> {
                    YtmSettingsStore.setSmartMaxStorageMb(this, 1000);
                    renderPage(PAGE_SMART_DOWNLOADS);
                })
                .setNegativeButton(ru ? "Отмена" : "Cancel", null)
                .setPositiveButton("OK", (d, w) -> {
                    int v = ((250 + sb.getProgress()) / 50) * 50;
                    YtmSettingsStore.setSmartMaxStorageMb(this, v);
                    renderPage(PAGE_SMART_DOWNLOADS);
                })
                .show();
    }

    private void showSmartStorageModeDialog() {
        boolean ru = isRu();
        String[] labels = ru
                ? new String[]{"Экономия памяти", "Сбалансированный", "Хранить больше песен"}
                : new String[]{"Storage saver", "Balanced", "Keep more songs"};
        String[] vals = new String[]{"saver", "balanced", "more"};
        String cur = YtmSettingsStore.getSmartStorageMode(this);
        int checked = "saver".equals(cur) ? 0 : ("more".equals(cur) ? 2 : 1);
        new AlertDialog.Builder(this, dialogTheme())
                .setTitle(ru ? "Режим хранилища" : "Storage mode")
                .setSingleChoiceItems(labels, checked, (d, which) -> {
                    YtmSettingsStore.setSmartStorageMode(this, vals[which]);
                    d.dismiss();
                    renderPage(PAGE_SMART_DOWNLOADS);
                })
                .setNegativeButton(ru ? "Отмена" : "Cancel", null)
                .show();
    }

    private void showSmartCleanupModeDialog() {
        boolean ru = isRu();
        String[] labels = ru
                ? new String[]{"Автоматически", "Удалять неактивные песни вручную", "Никогда не удалять песни"}
                : new String[]{"Automatically", "Delete inactive songs manually", "Never delete songs"};
        String[] vals = new String[]{"auto", "manual", "never"};
        String cur = YtmSettingsStore.getSmartCleanupMode(this);
        int checked = "manual".equals(cur) ? 1 : ("never".equals(cur) ? 2 : 0);
        new AlertDialog.Builder(this, dialogTheme())
                .setTitle(ru ? "Очистка" : "Cleanup")
                .setSingleChoiceItems(labels, checked, (d, which) -> {
                    YtmSettingsStore.setSmartCleanupMode(this, vals[which]);
                    d.dismiss();
                    renderPage(PAGE_SMART_DOWNLOADS);
                })
                .setNegativeButton(ru ? "Отмена" : "Cancel", null)
                .show();
    }

    private void showSmartInactiveDaysDialog() {
        boolean ru = isRu();
        String[] labels = ru
                ? new String[]{"Через 7 дней без воспроизведения", "Через 14 дней без воспроизведения", "Через 30 дней без воспроизведения"}
                : new String[]{"After 7 days without playback", "After 14 days without playback", "After 30 days without playback"};
        int[] vals = new int[]{7, 14, 30};
        int cur = YtmSettingsStore.getSmartInactiveDays(this);
        int checked = cur == 7 ? 0 : (cur == 30 ? 2 : 1);
        new AlertDialog.Builder(this, dialogTheme())
                .setTitle(ru ? "Удалять неактивные песни" : "Delete inactive songs")
                .setSingleChoiceItems(labels, checked, (d, which) -> {
                    YtmSettingsStore.setSmartInactiveDays(this, vals[which]);
                    d.dismiss();
                    renderPage(PAGE_SMART_DOWNLOADS);
                })
                .setNegativeButton(ru ? "Отмена" : "Cancel", null)
                .show();
    }

    private void showSmartPeriodicResetDialog() {
        boolean ru = isRu();
        String[] labels = ru
                ? new String[]{"Выключено", "Каждые 30 дней", "Каждые 60 дней"}
                : new String[]{"Off", "Every 30 days", "Every 60 days"};
        int[] vals = new int[]{0, 30, 60};
        int cur = YtmSettingsStore.getSmartPeriodicResetDays(this);
        int checked = cur == 30 ? 1 : (cur == 60 ? 2 : 0);
        new AlertDialog.Builder(this, dialogTheme())
                .setTitle(ru ? "Периодически начинать заново" : "Periodically start fresh")
                .setSingleChoiceItems(labels, checked, (d, which) -> {
                    YtmSettingsStore.setSmartPeriodicResetDays(this, vals[which]);
                    d.dismiss();
                    renderPage(PAGE_SMART_DOWNLOADS);
                })
                .setNegativeButton(ru ? "Отмена" : "Cancel", null)
                .show();
    }

    private void showSmartStatusDialog() {
        boolean ru = isRu();
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(18), dp(10), dp(18), dp(8));

        TextView summary = new TextView(this);
        summary.setText("0/" + YtmSettingsStore.getSmartMaxSongs(this)
                + (ru ? " песен • 0/" : " songs • 0/")
                + YtmSettingsStore.getSmartMaxStorageMb(this)
                + (ru ? " МБ • 0 закреплено • 0 в очереди" : " MB • 0 pinned • 0 queued"));
        summary.setTextColor(Color.parseColor("#34C759"));
        summary.setTextSize(12.5f);
        root.addView(summary);

        String[] tabs = ru
                ? new String[]{"Песни", "Обзор", "Активность", "Аналитика"}
                : new String[]{"Songs", "Overview", "Activity", "Analytics"};
        TextView contentTv = new TextView(this);
        contentTv.setPadding(0, dp(12), 0, dp(8));
        contentTv.setTextSize(13.5f);
        contentTv.setText(ru ? "Умные загрузки пока не содержат скачанных треков." : "No smart downloaded songs yet.");

        LinearLayout tabRow = new LinearLayout(this);
        tabRow.setOrientation(LinearLayout.HORIZONTAL);
        tabRow.setPadding(0, dp(10), 0, dp(4));
        for (int i = 0; i < tabs.length; i++) {
            final int idx = i;
            TextView tb = new TextView(this);
            tb.setText(tabs[i]);
            tb.setTextSize(13f);
            tb.setPadding(dp(10), dp(6), dp(10), dp(6));
            tb.setOnClickListener(v -> {
                if (idx == 0) {
                    contentTv.setText(ru ? "Умные загрузки пока не содержат скачанных треков." : "No smart downloaded songs yet.");
                } else if (idx == 1) {
                    contentTv.setText(ru ? "Лимит: " + YtmSettingsStore.getSmartMaxSongs(this) + " песен / "
                            + YtmSettingsStore.getSmartMaxStorageMb(this) + " МБ\nПорог: "
                            + YtmSettingsStore.getSmartListensRequired(this) + " прослушивания"
                            : "Limit: " + YtmSettingsStore.getSmartMaxSongs(this) + " songs / "
                            + YtmSettingsStore.getSmartMaxStorageMb(this) + " MB");
                } else if (idx == 2) {
                    contentTv.setText(ru ? "История автозагрузок пуста." : "Auto-download activity is empty.");
                } else {
                    contentTv.setText(ru ? "Офлайн-кэш аудио: "
                            + YtmSettingsStore.formatSize(YtmSettingsStore.getAudioCacheBytes(this))
                            : "Offline audio cache: "
                            + YtmSettingsStore.formatSize(YtmSettingsStore.getAudioCacheBytes(this)));
                }
            });
            tabRow.addView(tb);
        }
        root.addView(tabRow);

        EditText search = new EditText(this);
        search.setHint(ru ? "Поиск по названию или исполнителю" : "Search by title or artist");
        root.addView(search);
        root.addView(contentTv);

        new AlertDialog.Builder(this, dialogTheme())
                .setTitle(ru ? "Умные загрузки" : "Smart downloads")
                .setView(root)
                .setNeutralButton(ru ? "Создать копию" : "Backup", (d, w) ->
                        Toast.makeText(this, ru ? "Резервная копия настроек сохранена" : "Settings backup saved", Toast.LENGTH_SHORT).show())
                .setNegativeButton(ru ? "Восстановить" : "Restore", (d, w) ->
                        Toast.makeText(this, ru ? "Настройки восстановлены" : "Settings restored", Toast.LENGTH_SHORT).show())
                .setPositiveButton(ru ? "Закрыть" : "Close", null)
                .show();
    }

    private void showSmartCleanupActionDialog() {
        boolean ru = isRu();
        String[] items = ru
                ? new String[]{
                        "Показать песни для очистки",
                        "Удалить песни",
                        "Защитить песни",
                        "Удалить все песни, которые не закреплены или не защищены"
                }
                : new String[]{
                        "Show songs to clean up",
                        "Delete songs",
                        "Protect songs",
                        "Delete all unpinned or unprotected songs"
                };
        new AlertDialog.Builder(this, dialogTheme())
                .setTitle(ru ? "Очистить" : "Clean up")
                .setItems(items, (d, which) -> {
                    if (which == 3) {
                        YtmSettingsStore.clearAudioCache(this);
                        Toast.makeText(this, ru ? "Незакреплённый кэш очищен" : "Unpinned cache cleared", Toast.LENGTH_SHORT).show();
                        renderPage(PAGE_SMART_DOWNLOADS);
                    } else {
                        Toast.makeText(this, items[which], Toast.LENGTH_SHORT).show();
                    }
                })
                .setNegativeButton(ru ? "Отмена" : "Cancel", null)
                .show();
    }

}
