package dev.vortexnode.samsungmusicx.extension;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Insets;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.LruCache;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.BaseAdapter;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class YtmPlaylistActivity extends Activity {

    public static final String EXTRA_BROWSE_ID = "browse_id";
    public static final String EXTRA_TITLE = "title";
    public static final String EXTRA_THUMB_URL = "thumb_url";

    private static final ExecutorService IMG_EXEC = Executors.newFixedThreadPool(4);
    private static final LruCache<String, Bitmap> THUMB_CACHE = new LruCache<>(150);

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private ImageView coverArtView;
    private TextView headerTitle;
    private TextView subtitleView;
    private ProgressBar progressBar;
    private TextView playAllBtn;
    private TextView importBtn;
    private View sheetCap;
    private ListView listView;
    private TrackAdapter adapter;
    private YtmApiClient.YtmPlaylistResult currentResult;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        boolean ru = isRu();
        String browseId = getIntent().getStringExtra(EXTRA_BROWSE_ID);
        String initialTitle = getIntent().getStringExtra(EXTRA_TITLE);
        String initialThumb = getIntent().getStringExtra(EXTRA_THUMB_URL);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.parseColor("#010101"));

        LinearLayout topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.setBackgroundColor(Color.parseColor("#010101"));
        topBar.setPadding(dp(14), dp(10), dp(14), dp(6));

        TextView backBtn = new TextView(this);
        backBtn.setText("\u2190");
        backBtn.setTextColor(Color.WHITE);
        backBtn.setTextSize(22f);
        backBtn.setPadding(dp(4), dp(4), dp(16), dp(4));
        backBtn.setOnClickListener(v -> finish());
        topBar.addView(backBtn);

        root.addView(topBar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        ));

        listView = new ListView(this);
        listView.setBackgroundColor(Color.parseColor("#17171A"));
        listView.setDivider(null);
        listView.setDividerHeight(0);
        listView.setVerticalScrollBarEnabled(false);

        LinearLayout headerView = buildHeaderView(ru, initialTitle, initialThumb);
        listView.addHeaderView(headerView, null, false);

        adapter = new TrackAdapter();
        listView.setAdapter(adapter);
        listView.setOnItemClickListener((parent, view, position, id) -> {
            int trackIndex = position - listView.getHeaderViewsCount();
            if (trackIndex >= 0) {
                playFromIndex(trackIndex);
            }
        });

        root.addView(listView, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,
                1f
        ));

        root.setOnApplyWindowInsetsListener((v, insets) -> {
            int top;
            int bottom;
            int left;
            int right;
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
        loadPlaylist(browseId, initialThumb);
    }

    private LinearLayout buildHeaderView(boolean ru, String initialTitle, String initialThumb) {
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.VERTICAL);
        header.setGravity(Gravity.CENTER_HORIZONTAL);
        header.setBackgroundColor(Color.parseColor("#010101"));

        coverArtView = new ImageView(this);
        coverArtView.setScaleType(ImageView.ScaleType.CENTER_CROP);
        coverArtView.setBackground(roundedRect(Color.parseColor("#1D1D22"), dp(16)));
        coverArtView.setClipToOutline(true);
        LinearLayout.LayoutParams coverLp = new LinearLayout.LayoutParams(dp(148), dp(148));
        coverLp.topMargin = dp(4);
        coverLp.bottomMargin = dp(14);
        header.addView(coverArtView, coverLp);
        if (initialThumb != null && !initialThumb.isEmpty()) {
            loadThumb(coverArtView, initialThumb);
        }

        headerTitle = new TextView(this);
        headerTitle.setText(initialTitle != null && !initialTitle.isEmpty() ? initialTitle : "YouTube Music");
        headerTitle.setTextColor(Color.WHITE);
        headerTitle.setTextSize(20f);
        headerTitle.setTypeface(null, Typeface.BOLD);
        headerTitle.setGravity(Gravity.CENTER_HORIZONTAL);
        headerTitle.setMaxLines(2);
        headerTitle.setEllipsize(TextUtils.TruncateAt.END);
        headerTitle.setPadding(dp(24), 0, dp(24), 0);
        header.addView(headerTitle, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        ));

        LinearLayout badgeRow = new LinearLayout(this);
        badgeRow.setOrientation(LinearLayout.HORIZONTAL);
        badgeRow.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams brLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        );
        brLp.topMargin = dp(6);
        brLp.bottomMargin = dp(14);

        TextView icon = new TextView(this);
        icon.setText("\u25B6");
        icon.setTextColor(Color.WHITE);
        icon.setTextSize(9f);
        icon.setGravity(Gravity.CENTER);
        icon.setBackground(roundedRect(Color.parseColor("#FF0033"), dp(9)));
        LinearLayout.LayoutParams icLp = new LinearLayout.LayoutParams(dp(18), dp(18));
        icLp.rightMargin = dp(6);
        badgeRow.addView(icon, icLp);

        subtitleView = new TextView(this);
        subtitleView.setText(ru ? "YouTube Music • Загрузка..." : "YouTube Music • Loading...");
        subtitleView.setTextColor(Color.parseColor("#D0D0D6"));
        subtitleView.setTextSize(13f);
        subtitleView.setTypeface(null, Typeface.BOLD);
        badgeRow.addView(subtitleView);
        header.addView(badgeRow, brLp);

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams actLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        );
        actLp.bottomMargin = dp(18);

        playAllBtn = makePill(ru ? "Слушать" : "Play", Color.parseColor("#FF0033"));
        playAllBtn.setVisibility(View.GONE);
        playAllBtn.setOnClickListener(v -> playFromIndex(0));
        LinearLayout.LayoutParams playLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        );
        playLp.rightMargin = dp(10);
        actions.addView(playAllBtn, playLp);

        importBtn = makePill(ru ? "В библиотеку" : "Import", Color.parseColor("#242429"));
        importBtn.setVisibility(View.GONE);
        importBtn.setOnClickListener(v -> importIntoSamsungMusic());
        actions.addView(importBtn);
        header.addView(actions, actLp);

        progressBar = new ProgressBar(this);
        LinearLayout.LayoutParams pbLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        );
        pbLp.bottomMargin = dp(16);
        header.addView(progressBar, pbLp);

        sheetCap = new View(this);
        GradientDrawable capBg = new GradientDrawable();
        capBg.setColor(Color.parseColor("#17171A"));
        float r = dp(24);
        capBg.setCornerRadii(new float[]{r, r, r, r, 0, 0, 0, 0});
        sheetCap.setBackground(capBg);
        header.addView(sheetCap, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(14)
        ));

        return header;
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
        tv.setTextSize(13f);
        tv.setTypeface(null, Typeface.BOLD);
        tv.setPadding(dp(18), dp(9), dp(18), dp(9));
        tv.setBackground(roundedRect(bgColor, dp(20)));
        return tv;
    }

    private GradientDrawable roundedRect(int color, int radiusPx) {
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(color);
        gd.setCornerRadius(radiusPx);
        return gd;
    }

    private void loadPlaylist(String browseId, String initialThumb) {
        boolean ru = isRu();
        executor.execute(() -> {
            try {
                YtmApiClient.YtmPlaylistResult res = YtmApiClient.fetchPlaylistOrAlbum(this, browseId);
                mainHandler.post(() -> {
                    progressBar.setVisibility(View.GONE);
                    currentResult = res;
                    headerTitle.setText(res.title);
                    String cover = !res.thumbUrl.isEmpty() ? res.thumbUrl : (initialThumb != null ? initialThumb : "");
                    if (!cover.isEmpty()) {
                        loadThumb(coverArtView, cover);
                    }
                    subtitleView.setText("YouTube Music • " + res.tracks.size() + (ru ? " треков" : " tracks"));
                    boolean hasTracks = !res.tracks.isEmpty();
                    playAllBtn.setVisibility(hasTracks ? View.VISIBLE : View.GONE);
                    importBtn.setVisibility(hasTracks ? View.VISIBLE : View.GONE);
                    adapter.setItems(res.tracks);
                });
            } catch (Exception e) {
                mainHandler.post(() -> {
                    progressBar.setVisibility(View.GONE);
                    subtitleView.setText((ru ? "Ошибка: " : "Error: ") + e.getMessage());
                });
            }
        });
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
                        (ru ? "Не удалось запустить трек" : "Could not play track") + (YtmTrackStore.getLastError().isEmpty() ? "" : ": " + YtmTrackStore.getLastError()),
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

    private void loadThumb(ImageView img, String url) {
        img.setTag(url);
        if (url == null || url.isEmpty()) {
            img.setImageDrawable(null);
            return;
        }
        Bitmap cached = THUMB_CACHE.get(url);
        if (cached != null) {
            img.setImageBitmap(cached);
            return;
        }
        img.setImageDrawable(null);
        IMG_EXEC.execute(() -> {
            try {
                HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
                conn.setConnectTimeout(10000);
                conn.setReadTimeout(10000);
                try (InputStream is = conn.getInputStream()) {
                    Bitmap bmp = BitmapFactory.decodeStream(is);
                    if (bmp != null) {
                        THUMB_CACHE.put(url, bmp);
                        mainHandler.post(() -> {
                            if (url.equals(img.getTag())) {
                                img.setImageBitmap(bmp);
                            }
                        });
                    }
                }
            } catch (Exception ignored) {
            }
        });
    }

    private final class TrackAdapter extends BaseAdapter {
        private final List<YtmApiClient.YtmItem> items = new ArrayList<>();

        void setItems(List<YtmApiClient.YtmItem> newItems) {
            items.clear();
            if (newItems != null) {
                items.addAll(newItems);
            }
            notifyDataSetChanged();
        }

        @Override
        public int getCount() {
            return items.size();
        }

        @Override
        public YtmApiClient.YtmItem getItem(int position) {
            return items.get(position);
        }

        @Override
        public long getItemId(int position) {
            return position;
        }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            ViewHolder holder;
            if (convertView == null) {
                LinearLayout wrapper = new LinearLayout(YtmPlaylistActivity.this);
                wrapper.setOrientation(LinearLayout.VERTICAL);
                wrapper.setBackgroundColor(Color.parseColor("#17171A"));

                LinearLayout row = new LinearLayout(YtmPlaylistActivity.this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(dp(16), dp(10), dp(16), dp(10));

                ImageView thumb = new ImageView(YtmPlaylistActivity.this);
                thumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
                thumb.setBackground(roundedRect(Color.parseColor("#242429"), dp(8)));
                thumb.setClipToOutline(true);
                LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(dp(48), dp(48));
                tLp.rightMargin = dp(12);
                row.addView(thumb, tLp);

                LinearLayout col = new LinearLayout(YtmPlaylistActivity.this);
                col.setOrientation(LinearLayout.VERTICAL);

                TextView title = new TextView(YtmPlaylistActivity.this);
                title.setTextColor(Color.WHITE);
                title.setTextSize(15f);
                title.setMaxLines(1);
                title.setEllipsize(TextUtils.TruncateAt.END);
                col.addView(title);

                TextView sub = new TextView(YtmPlaylistActivity.this);
                sub.setTextColor(Color.parseColor("#9A9AA3"));
                sub.setTextSize(12.5f);
                sub.setMaxLines(1);
                sub.setEllipsize(TextUtils.TruncateAt.END);
                LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                );
                subLp.topMargin = dp(2);
                col.addView(sub, subLp);

                row.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                wrapper.addView(row, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                ));

                View divider = new View(YtmPlaylistActivity.this);
                divider.setBackgroundColor(Color.parseColor("#2E2E36"));
                LinearLayout.LayoutParams divLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        Math.max(2, dp(1))
                );
                divLp.leftMargin = dp(76);
                divLp.rightMargin = dp(16);
                wrapper.addView(divider, divLp);

                holder = new ViewHolder(thumb, title, sub, divider);
                wrapper.setTag(holder);
                convertView = wrapper;
            } else {
                holder = (ViewHolder) convertView.getTag();
            }

            YtmApiClient.YtmItem item = items.get(position);
            holder.title.setText((position + 1) + ". " + item.title);
            if (!item.subtitle.isEmpty()) {
                holder.sub.setVisibility(View.VISIBLE);
                holder.sub.setText(item.subtitle);
            } else {
                holder.sub.setVisibility(View.GONE);
            }
            holder.divider.setVisibility(position == items.size() - 1 ? View.GONE : View.VISIBLE);
            loadThumb(holder.thumb, item.thumbUrl);
            return convertView;
        }
    }

    private static final class ViewHolder {
        final ImageView thumb;
        final TextView title;
        final TextView sub;
        final View divider;

        ViewHolder(ImageView thumb, TextView title, TextView sub, View divider) {
            this.thumb = thumb;
            this.title = title;
            this.sub = sub;
            this.divider = divider;
        }
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
