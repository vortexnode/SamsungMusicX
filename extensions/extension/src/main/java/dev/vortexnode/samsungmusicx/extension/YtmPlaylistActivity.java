package dev.vortexnode.samsungmusicx.extension;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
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
    private Button importBtn;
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

        importBtn = new Button(this);
        importBtn.setText(ru ? "В библиотеку" : "Import");
        importBtn.setEnabled(false);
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
                    importBtn.setEnabled(!res.tracks.isEmpty());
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
            YtmApiClient.YtmItem item = tracks.get(i);
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setBackgroundColor(Color.parseColor("#141418"));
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

            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
            );
            lp.bottomMargin = dp(8);
            listContainer.addView(row, lp);
        }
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
                String artist = item.subtitle;
                int dot = artist.indexOf(" \u2022 ");
                if (dot > 0) {
                    artist = artist.substring(0, dot).trim();
                }
                entries.add(new ImportParser.ParsedEntry(item.title, artist, "", ""));
            }
            TrackMatcher.MatchResult mr = TrackMatcher.matchTracks(this, entries);
            int imported = 0;
            if (choice == 0) {
                imported = MusicImporter.importPlaylist(this, currentResult.title, mr.matchedTrackIds);
            } else if (choice == 1) {
                imported = MusicImporter.importFavoriteTracks(this, mr.matchedTrackIds);
            } else if (choice == 2) {
                imported = MusicImporter.importQueue(this, mr.matchedTrackIds);
            }
            final int fImported = imported;
            mainHandler.post(() -> new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                    .setTitle(ru ? "Результат" : "Result")
                    .setMessage((ru ? "Найдено локально: " : "Matched locally: ")
                            + mr.matchedTrackIds.size() + " / " + entries.size()
                            + "\n" + (ru ? "Импортировано: " : "Imported: ") + fImported)
                    .setPositiveButton(android.R.string.ok, null)
                    .show());
        });
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density);
    }
}
