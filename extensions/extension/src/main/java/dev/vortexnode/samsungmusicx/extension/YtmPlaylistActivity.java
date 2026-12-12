package dev.vortexnode.samsungmusicx.extension;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Color;
import android.graphics.Insets;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class YtmPlaylistActivity extends Activity {

    public static final String EXTRA_BROWSE_ID = "browse_id";
    public static final String EXTRA_TITLE = "title";

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private TextView headerTitle;
    private TextView subtitleView;
    private ProgressBar progressBar;
    private LinearLayout listContainer;
    private TextView playAllBtn;
    private TextView importBtn;
    private YtmApiClient.YtmPlaylistResult currentResult;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        boolean ru = isRu();
        String browseId = getIntent().getStringExtra(EXTRA_BROWSE_ID);
        String initialTitle = getIntent().getStringExtra(EXTRA_TITLE);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.parseColor("#010101"));

        LinearLayout topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.setBackgroundColor(Color.parseColor("#17171A"));
        topBar.setPadding(dp(14), dp(12), dp(14), dp(12));

        TextView backBtn = new TextView(this);
        backBtn.setText("\u2190");
        backBtn.setTextColor(Color.WHITE);
        backBtn.setTextSize(19f);
        backBtn.setPadding(dp(2), dp(4), dp(12), dp(4));
        backBtn.setOnClickListener(v -> finish());
        topBar.addView(backBtn);

        LinearLayout titleCol = new LinearLayout(this);
        titleCol.setOrientation(LinearLayout.VERTICAL);
        headerTitle = new TextView(this);
        headerTitle.setText(initialTitle != null && !initialTitle.isEmpty() ? initialTitle : "YouTube Music");
        headerTitle.setTextColor(Color.WHITE);
        headerTitle.setTextSize(17f);
        headerTitle.setTypeface(null, Typeface.BOLD);
        headerTitle.setMaxLines(1);
        headerTitle.setEllipsize(TextUtils.TruncateAt.END);
        titleCol.addView(headerTitle);

        subtitleView = new TextView(this);
        subtitleView.setText(ru ? "Загрузка треков..." : "Loading tracks...");
        subtitleView.setTextColor(Color.parseColor("#A5A5AE"));
        subtitleView.setTextSize(12f);
        titleCol.addView(subtitleView);

        topBar.addView(titleCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        playAllBtn = makePill(ru ? "Слушать" : "Play", Color.parseColor("#FF0033"));
        playAllBtn.setVisibility(View.GONE);
        playAllBtn.setOnClickListener(v -> playFromIndex(0));
        LinearLayout.LayoutParams playLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        );
        playLp.rightMargin = dp(8);
        topBar.addView(playAllBtn, playLp);

        importBtn = makePill(ru ? "В библиотеку" : "Import", Color.parseColor("#2A2A32"));
        importBtn.setVisibility(View.GONE);
        importBtn.setOnClickListener(v -> importIntoSamsungMusic());
        topBar.addView(importBtn);

        root.addView(topBar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        ));

        progressBar = new ProgressBar(this);
        LinearLayout.LayoutParams pbLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        );
        pbLp.gravity = Gravity.CENTER_HORIZONTAL;
        pbLp.topMargin = dp(24);
        root.addView(progressBar, pbLp);

        ScrollView scroll = new ScrollView(this);
        listContainer = new LinearLayout(this);
        listContainer.setOrientation(LinearLayout.VERTICAL);
        listContainer.setPadding(dp(12), dp(8), dp(12), dp(24));
        scroll.addView(listContainer, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        ));
        root.addView(scroll, new LinearLayout.LayoutParams(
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
        loadPlaylist(browseId);
    }

    @Override
    protected void onDestroy() {
        executor.shutdownNow();
        super.onDestroy();
    }

    private boolean isRu() {
        return "ru".equalsIgnoreCase(Locale.getDefault().getLanguage());
    }

    private TextView makePill(String label, int bgColor) {
        TextView tv = new TextView(this);
        tv.setText(label);
        tv.setTextColor(Color.WHITE);
        tv.setTextSize(12f);
        tv.setTypeface(null, Typeface.BOLD);
        tv.setPadding(dp(12), dp(7), dp(12), dp(7));
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(bgColor);
        gd.setCornerRadius(dp(16));
        tv.setBackground(gd);
        return tv;
    }

    private void loadPlaylist(String browseId) {
        boolean ru = isRu();
        executor.execute(() -> {
            try {
                YtmApiClient.YtmPlaylistResult res = YtmApiClient.fetchPlaylistOrAlbum(this, browseId);
                mainHandler.post(() -> {
                    progressBar.setVisibility(View.GONE);
                    currentResult = res;
                    headerTitle.setText(res.title);
                    subtitleView.setText((ru ? "Треков: " : "Tracks: ") + res.tracks.size());
                    boolean hasTracks = !res.tracks.isEmpty();
                    playAllBtn.setVisibility(hasTracks ? View.VISIBLE : View.GONE);
                    importBtn.setVisibility(hasTracks ? View.VISIBLE : View.GONE);
                    renderTracks(res.tracks);
                });
            } catch (Exception e) {
                mainHandler.post(() -> {
                    progressBar.setVisibility(View.GONE);
                    subtitleView.setText((ru ? "Ошибка: " : "Error: ") + e.getMessage());
                });
            }
        });
    }

    private void renderTracks(List<YtmApiClient.YtmItem> tracks) {
        listContainer.removeAllViews();
        for (int i = 0; i < tracks.size(); i++) {
            final int idx = i;
            YtmApiClient.YtmItem item = tracks.get(i);
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.VERTICAL);
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(Color.parseColor("#141418"));
            bg.setCornerRadius(dp(12));
            row.setBackground(bg);
            row.setPadding(dp(14), dp(10), dp(14), dp(10));

            TextView t = new TextView(this);
            t.setText((i + 1) + ". " + item.title);
            t.setTextColor(Color.WHITE);
            t.setTextSize(14f);
            t.setMaxLines(1);
            t.setEllipsize(TextUtils.TruncateAt.END);
            row.addView(t);

            if (!item.subtitle.isEmpty()) {
                TextView sub = new TextView(this);
                sub.setText(item.subtitle);
                sub.setTextColor(Color.parseColor("#9A9AA3"));
                sub.setTextSize(12f);
                sub.setMaxLines(1);
                sub.setEllipsize(TextUtils.TruncateAt.END);
                row.addView(sub);
            }

            row.setOnClickListener(v -> playFromIndex(idx));

            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
            );
            lp.bottomMargin = dp(8);
            listContainer.addView(row, lp);
        }
    }

    private void playFromIndex(int index) {
        if (currentResult == null || currentResult.tracks.isEmpty()) return;
        boolean ru = isRu();
        Toast.makeText(this, ru ? "Запускаю воспроизведение..." : "Starting playback...", Toast.LENGTH_SHORT).show();
        executor.execute(() -> {
            int count = YtmTrackStore.playTracks(this, currentResult.tracks, currentResult.title, index);
            if (count == 0) {
                mainHandler.post(() -> Toast.makeText(
                        this,
                        ru ? "Не удалось запустить трек" : "Could not play track",
                        Toast.LENGTH_SHORT
                ).show());
            }
        });
    }

    private void importIntoSamsungMusic() {
        if (currentResult == null || currentResult.tracks.isEmpty()) return;
        boolean ru = isRu();
        String[] targets = ru
                ? new String[]{"Новый плейлист", "Избранные треки (Лайки)", "Очередь воспроизведения"}
                : new String[]{"New playlist", "Favorite tracks (Likes)", "Playback queue"};

        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle(ru ? "Импортировать из YT Music" : "Import from YT Music")
                .setItems(targets, (d, which) -> runLocalImport(which))
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void runLocalImport(int choice) {
        boolean ru = isRu();
        Toast.makeText(this, ru ? "Ищу треки в медиатеке..." : "Matching local tracks...", Toast.LENGTH_SHORT).show();
        executor.execute(() -> {
            List<ImportParser.ParsedEntry> entries = new ArrayList<>();
            for (YtmApiClient.YtmItem item : currentResult.tracks) {
                entries.add(new ImportParser.ParsedEntry(item.title, item.subtitle, currentResult.title, ""));
            }
            TrackMatcher.MatchResult report = TrackMatcher.matchTracks(this, entries);
            int affected = 0;
            if (!report.matchedTrackIds.isEmpty()) {
                if (choice == 0) {
                    affected = MusicImporter.importPlaylist(this, currentResult.title, report.matchedTrackIds);
                } else if (choice == 1) {
                    affected = MusicImporter.importFavoriteTracks(this, report.matchedTrackIds);
                } else {
                    affected = MusicImporter.importQueue(this, report.matchedTrackIds);
                }
            }
            final int fAffected = affected;
            mainHandler.post(() -> new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                    .setTitle(ru ? "Результат импорта" : "Import result")
                    .setMessage((ru ? "Найдено локально: " : "Matched locally: ") + report.matchedTrackIds.size()
                            + "\n" + (ru ? "Добавлено: " : "Imported: ") + fAffected
                            + "\n" + (ru ? "Не найдено: " : "Not found: ") + report.unmatchedLabels.size())
                    .setPositiveButton(android.R.string.ok, null)
                    .show());
        });
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
