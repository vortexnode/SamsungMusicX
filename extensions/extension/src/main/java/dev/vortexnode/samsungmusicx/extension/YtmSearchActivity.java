package dev.vortexnode.samsungmusicx.extension;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.res.Configuration;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.LruCache;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.AbsListView;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.ImageButton;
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

public final class YtmSearchActivity extends Activity {

    public static final String EXTRA_QUERY = "search_query";
    public static final String EXTRA_MODE = "search_mode";
    public static final String MODE_YTM = "ytm";
    public static final String MODE_LOCAL = "local";

    private static final ExecutorService NET_EXEC = Executors.newFixedThreadPool(4);
    private static final LruCache<String, Bitmap> THUMB_CACHE = new LruCache<>(120);
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private static final class Palette {
        final boolean dark;
        final int bg;
        final int cardBg;
        final int inputBg;
        final int inputStroke;
        final int chipBg;
        final int chipStroke;
        final int activeChipBg;
        final int activeChipText;
        final int primaryText;
        final int secondaryText;

        Palette(boolean dark) {
            this.dark = dark;
            if (dark) {
                bg = Color.parseColor("#010101");
                cardBg = Color.parseColor("#16161A");
                inputBg = Color.parseColor("#2A2A32");
                inputStroke = Color.parseColor("#545464");
                chipBg = Color.parseColor("#24242C");
                chipStroke = Color.parseColor("#4D4D5C");
                activeChipBg = Color.WHITE;
                activeChipText = Color.BLACK;
                primaryText = Color.WHITE;
                secondaryText = Color.parseColor("#A0A0AC");
            } else {
                bg = Color.parseColor("#F6F6F8");
                cardBg = Color.WHITE;
                inputBg = Color.WHITE;
                inputStroke = Color.parseColor("#B8B8C6");
                chipBg = Color.parseColor("#EAEAF0");
                chipStroke = Color.parseColor("#BCBCC8");
                activeChipBg = Color.parseColor("#121214");
                activeChipText = Color.WHITE;
                primaryText = Color.parseColor("#121214");
                secondaryText = Color.parseColor("#6E6E77");
            }
        }
    }

    private static final class SearchRow {
        final boolean isHeader;
        final String headerTitle;
        final YtmApiClient.YtmItem ytmItem;
        final LocalTrack localTrack;
        final int localIndex;

        SearchRow(String headerTitle) {
            this.isHeader = true;
            this.headerTitle = headerTitle;
            this.ytmItem = null;
            this.localTrack = null;
            this.localIndex = -1;
        }

        SearchRow(YtmApiClient.YtmItem item) {
            this.isHeader = false;
            this.headerTitle = "";
            this.ytmItem = item;
            this.localTrack = null;
            this.localIndex = -1;
        }

        SearchRow(LocalTrack track, int localIndex) {
            this.isHeader = false;
            this.headerTitle = "";
            this.ytmItem = null;
            this.localTrack = track;
            this.localIndex = localIndex;
        }
    }

    private static final class LocalTrack {
        final long id;
        final String title;
        final String artist;
        final String album;

        LocalTrack(long id, String title, String artist, String album) {
            this.id = id;
            this.title = title == null ? "" : title;
            this.artist = artist == null ? "" : artist;
            this.album = album == null ? "" : album;
        }
    }

    private Palette pal;
    private boolean ru;
    private boolean useYtm = true;
    private String currentFilterParams = "";
    private String continuationToken = "";
    private boolean loadingMore = false;
    private int searchSeq = 0;

    private EditText queryInput;
    private TextView tabYtm;
    private TextView tabLocal;
    private HorizontalScrollView filterBar;
    private final List<TextView> filterChips = new ArrayList<>();
    private final List<String> filterParamValues = new ArrayList<>();
    private ProgressBar progressBar;
    private TextView statusTv;
    private ListView listView;
    private TextView footerLoadingTv;

    private final List<SearchRow> rows = new ArrayList<>();
    private final List<LocalTrack> localTracks = new ArrayList<>();
    private BaseAdapter adapter;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        boolean dark = (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
        pal = new Palette(dark);
        ru = "ru".equalsIgnoreCase(Locale.getDefault().getLanguage());

        Window w = getWindow();
        if (w != null) {
            w.setStatusBarColor(pal.bg);
            w.setNavigationBarColor(pal.bg);
        }

        String initQuery = getIntent().getStringExtra(EXTRA_QUERY);
        if (initQuery == null) initQuery = "";
        String initMode = getIntent().getStringExtra(EXTRA_MODE);
        useYtm = !MODE_LOCAL.equals(initMode);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(pal.bg);
        root.setFitsSystemWindows(true);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            root.setOnApplyWindowInsetsListener((v, insets) -> {
                android.graphics.Insets sys = insets.getInsets(WindowInsets.Type.systemBars());
                v.setPadding(sys.left, sys.top, sys.right, sys.bottom);
                return insets;
            });
        }

        // Top bar: Back + Search Input + Search Button
        LinearLayout topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.setPadding(dp(4), dp(10), dp(12), dp(8));

        ImageButton backBtn = new ImageButton(this);
        backBtn.setScaleType(ImageView.ScaleType.CENTER);
        applyBorderlessRipple(backBtn);
        Drawable backDrawable = loadAppDrawable(
                pal.dark ? "sesl_ic_ab_back_dark" : "sesl_ic_ab_back_light",
                "music_ic_ab_back"
        );
        if (backDrawable != null) {
            backDrawable = backDrawable.mutate();
            backDrawable.setTint(pal.primaryText);
            backBtn.setImageDrawable(backDrawable);
        } else {
            backBtn.setImageResource(android.R.drawable.ic_media_previous);
        }
        backBtn.setContentDescription(ru ? "Назад" : "Back");
        backBtn.setOnClickListener(v -> finish());
        topBar.addView(backBtn, new LinearLayout.LayoutParams(dp(48), dp(48)));

        queryInput = new EditText(this);
        queryInput.setText(initQuery);
        queryInput.setHint(ru ? "Трек, исполнитель, альбом..." : "Track, artist, album...");
        queryInput.setTextColor(pal.primaryText);
        queryInput.setHintTextColor(pal.secondaryText);
        queryInput.setTextSize(15f);
        queryInput.setSingleLine(true);
        queryInput.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        queryInput.setBackground(roundedBgWithStroke(pal.inputBg, pal.inputStroke, dp(14), dp(1.5f)));
        queryInput.setPadding(dp(14), dp(10), dp(14), dp(10));
        LinearLayout.LayoutParams qLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        qLp.rightMargin = dp(8);
        topBar.addView(queryInput, qLp);

        TextView searchBtn = makePill(ru ? "Найти" : "Search", pal.activeChipBg, pal.activeChipText, 0);
        topBar.addView(searchBtn);
        root.addView(topBar);

        // Mode switcher: YouTube Music | Моя музыка
        LinearLayout modeRow = new LinearLayout(this);
        modeRow.setOrientation(LinearLayout.HORIZONTAL);
        modeRow.setPadding(dp(14), dp(4), dp(14), dp(8));

        tabYtm = makePill("YouTube Music", pal.activeChipBg, pal.activeChipText, 0);
        LinearLayout.LayoutParams t1Lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        t1Lp.rightMargin = dp(8);
        modeRow.addView(tabYtm, t1Lp);

        tabLocal = makePill(ru ? "Моя музыка" : "My Music", pal.chipBg, pal.primaryText, pal.chipStroke);
        LinearLayout.LayoutParams t2Lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        modeRow.addView(tabLocal, t2Lp);
        root.addView(modeRow);

        // Filter chips for YouTube Music
        filterBar = new HorizontalScrollView(this);
        filterBar.setHorizontalScrollBarEnabled(false);
        LinearLayout chipRow = new LinearLayout(this);
        chipRow.setOrientation(LinearLayout.HORIZONTAL);
        chipRow.setPadding(dp(14), dp(2), dp(14), dp(10));

        String[][] filters = new String[][]{
                {ru ? "Все" : "All", ""},
                {ru ? "Треки" : "Songs", "EgWKAQIIAWoMEA4QChADEAQQCRAF"},
                {ru ? "Видео" : "Videos", "EgWKAQIQAWoMEA4QChADEAQQCRAF"},
                {ru ? "Альбомы" : "Albums", "EgWKAQIYAWoMEA4QChADEAQQCRAF"},
                {ru ? "Исполнители" : "Artists", "EgWKAQIgAWoMEA4QChADEAQQCRAF"},
                {ru ? "Плейлисты" : "Playlists", "EgWKAQIoAWoMEA4QChADEAQQCRAF"}
        };
        for (int i = 0; i < filters.length; i++) {
            final int idx = i;
            String label = filters[i][0];
            String param = filters[i][1];
            TextView chip = makePill(label, i == 0 ? pal.activeChipBg : pal.chipBg,
                    i == 0 ? pal.activeChipText : pal.primaryText, i == 0 ? 0 : pal.chipStroke);
            chip.setTextSize(12.5f);
            chip.setPadding(dp(14), dp(6), dp(14), dp(6));
            LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            cLp.rightMargin = dp(8);
            chip.setOnClickListener(v -> {
                currentFilterParams = filterParamValues.get(idx);
                updateFilterChipsUI();
                hideKeyboard();
                runSearch();
            });
            filterChips.add(chip);
            filterParamValues.add(param);
            chipRow.addView(chip, cLp);
        }
        filterBar.addView(chipRow);
        root.addView(filterBar);

        progressBar = new ProgressBar(this);
        progressBar.setVisibility(View.GONE);
        LinearLayout.LayoutParams pbLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        pbLp.gravity = Gravity.CENTER_HORIZONTAL;
        pbLp.topMargin = dp(18);
        root.addView(progressBar, pbLp);

        statusTv = new TextView(this);
        statusTv.setTextColor(pal.secondaryText);
        statusTv.setTextSize(14f);
        statusTv.setGravity(Gravity.CENTER);
        statusTv.setPadding(dp(24), dp(32), dp(24), dp(32));
        statusTv.setVisibility(View.GONE);
        root.addView(statusTv);

        listView = new ListView(this);
        listView.setDividerHeight(0);
        listView.setPadding(0, dp(4), 0, dp(24));
        listView.setClipToPadding(false);

        footerLoadingTv = new TextView(this);
        footerLoadingTv.setText(ru ? "Загрузка ещё..." : "Loading more...");
        footerLoadingTv.setTextColor(pal.secondaryText);
        footerLoadingTv.setTextSize(13f);
        footerLoadingTv.setGravity(Gravity.CENTER);
        footerLoadingTv.setPadding(dp(16), dp(16), dp(16), dp(24));
        footerLoadingTv.setVisibility(View.GONE);
        listView.addFooterView(footerLoadingTv, null, false);

        adapter = new BaseAdapter() {
            @Override
            public int getCount() {
                return rows.size();
            }

            @Override
            public Object getItem(int position) {
                return rows.get(position);
            }

            @Override
            public long getItemId(int position) {
                return position;
            }

            @Override
            public int getViewTypeCount() {
                return 2;
            }

            @Override
            public int getItemViewType(int position) {
                return rows.get(position).isHeader ? 0 : 1;
            }

            @Override
            public boolean areAllItemsEnabled() {
                return false;
            }

            @Override
            public boolean isEnabled(int position) {
                return !rows.get(position).isHeader;
            }

            @Override
            public View getView(int position, View convertView, ViewGroup parent) {
                SearchRow r = rows.get(position);
                if (r.isHeader) {
                    TextView hdr;
                    if (convertView instanceof TextView) {
                        hdr = (TextView) convertView;
                    } else {
                        hdr = new TextView(YtmSearchActivity.this);
                        hdr.setTextColor(pal.primaryText);
                        hdr.setTextSize(16f);
                        hdr.setTypeface(null, Typeface.BOLD);
                        hdr.setPadding(dp(16), dp(14), dp(16), dp(6));
                    }
                    hdr.setText(r.headerTitle);
                    return hdr;
                }

                LinearLayout row;
                ImageView thumb;
                TextView titleTv;
                TextView subTv;
                if (convertView instanceof LinearLayout) {
                    row = (LinearLayout) convertView;
                    thumb = (ImageView) row.getChildAt(0);
                    LinearLayout col = (LinearLayout) row.getChildAt(1);
                    titleTv = (TextView) col.getChildAt(0);
                    subTv = (TextView) col.getChildAt(1);
                } else {
                    row = new LinearLayout(YtmSearchActivity.this);
                    row.setOrientation(LinearLayout.HORIZONTAL);
                    row.setGravity(Gravity.CENTER_VERTICAL);
                    row.setPadding(dp(16), dp(9), dp(16), dp(9));

                    thumb = new ImageView(YtmSearchActivity.this);
                    thumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
                    thumb.setBackground(roundedBgWithStroke(pal.cardBg, pal.chipStroke, dp(8), dp(0.8f)));
                    thumb.setClipToOutline(true);
                    LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(dp(54), dp(54));
                    tLp.rightMargin = dp(14);
                    row.addView(thumb, tLp);

                    LinearLayout col = new LinearLayout(YtmSearchActivity.this);
                    col.setOrientation(LinearLayout.VERTICAL);

                    titleTv = new TextView(YtmSearchActivity.this);
                    titleTv.setTextColor(pal.primaryText);
                    titleTv.setTextSize(15f);
                    titleTv.setTypeface(null, Typeface.BOLD);
                    titleTv.setMaxLines(2);
                    titleTv.setEllipsize(TextUtils.TruncateAt.END);
                    col.addView(titleTv);

                    subTv = new TextView(YtmSearchActivity.this);
                    subTv.setTextColor(pal.secondaryText);
                    subTv.setTextSize(13f);
                    subTv.setMaxLines(2);
                    subTv.setEllipsize(TextUtils.TruncateAt.END);
                    col.addView(subTv);

                    row.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                }

                if (r.ytmItem != null) {
                    thumb.setVisibility(View.VISIBLE);
                    titleTv.setText(r.ytmItem.title);
                    subTv.setText(r.ytmItem.subtitle);
                    loadThumb(thumb, r.ytmItem.thumbUrl);
                } else if (r.localTrack != null) {
                    thumb.setVisibility(View.GONE);
                    titleTv.setText(r.localTrack.title);
                    String sub = r.localTrack.artist;
                    if (!r.localTrack.album.isEmpty()) {
                        sub = sub.isEmpty() ? r.localTrack.album : (sub + " • " + r.localTrack.album);
                    }
                    subTv.setText(sub);
                }
                return row;
            }
        };
        listView.setAdapter(adapter);
        root.addView(listView, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        listView.setOnItemClickListener((parent, view, position, id) -> {
            if (position < 0 || position >= rows.size()) return;
            SearchRow r = rows.get(position);
            if (r.isHeader) return;
            hideKeyboard();
            if (r.ytmItem != null) {
                openYtmItem(r.ytmItem);
            } else if (r.localTrack != null && r.localIndex >= 0) {
                playLocalTracks(r.localIndex);
            }
        });

        listView.setOnScrollListener(new AbsListView.OnScrollListener() {
            @Override
            public void onScrollStateChanged(AbsListView view, int scrollState) {
            }

            @Override
            public void onScroll(AbsListView view, int firstVisibleItem, int visibleItemCount, int totalItemCount) {
                if (useYtm && !loadingMore && !continuationToken.isEmpty() && totalItemCount > 0) {
                    if (firstVisibleItem + visibleItemCount >= totalItemCount - 4) {
                        loadMoreYtm();
                    }
                }
            }
        });

        tabYtm.setOnClickListener(v -> {
            if (!useYtm) {
                useYtm = true;
                updateModeUI();
                hideKeyboard();
                runSearch();
            }
        });
        tabLocal.setOnClickListener(v -> {
            if (useYtm) {
                useYtm = false;
                updateModeUI();
                hideKeyboard();
                runSearch();
            }
        });
        searchBtn.setOnClickListener(v -> {
            hideKeyboard();
            runSearch();
        });
        queryInput.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEARCH || actionId == EditorInfo.IME_ACTION_DONE) {
                hideKeyboard();
                runSearch();
                return true;
            }
            return false;
        });

        setContentView(root);
        try {
            Window w2 = getWindow();
            if (w2 != null) {
                w2.getDecorView();
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    WindowInsetsController ctrl = w2.getInsetsController();
                    if (ctrl != null) {
                        int mask = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                                | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
                        ctrl.setSystemBarsAppearance(dark ? 0 : mask, mask);
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        updateModeUI();
        updateFilterChipsUI();

        if (!initQuery.isEmpty() || !useYtm) {
            mainHandler.post(this::hideKeyboard);
            runSearch();
        }
    }

    private void hideKeyboard() {
        try {
            InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null && queryInput != null) {
                imm.hideSoftInputFromWindow(queryInput.getWindowToken(), 0);
                queryInput.clearFocus();
            }
        } catch (Throwable ignored) {
        }
    }

    private void updateModeUI() {
        if (useYtm) {
            tabYtm.setBackground(roundedBgWithStroke(pal.activeChipBg, 0, dp(20), 0));
            tabYtm.setTextColor(pal.activeChipText);
            tabLocal.setBackground(roundedBgWithStroke(pal.chipBg, pal.chipStroke, dp(20), dp(1.2f)));
            tabLocal.setTextColor(pal.primaryText);
            filterBar.setVisibility(View.VISIBLE);
        } else {
            tabLocal.setBackground(roundedBgWithStroke(pal.activeChipBg, 0, dp(20), 0));
            tabLocal.setTextColor(pal.activeChipText);
            tabYtm.setBackground(roundedBgWithStroke(pal.chipBg, pal.chipStroke, dp(20), dp(1.2f)));
            tabYtm.setTextColor(pal.primaryText);
            filterBar.setVisibility(View.GONE);
        }
    }

    private void updateFilterChipsUI() {
        for (int i = 0; i < filterChips.size(); i++) {
            TextView chip = filterChips.get(i);
            boolean active = filterParamValues.get(i).equals(currentFilterParams);
            chip.setBackground(roundedBgWithStroke(
                    active ? pal.activeChipBg : pal.chipBg,
                    active ? 0 : pal.chipStroke,
                    dp(18),
                    active ? 0 : dp(1f)
            ));
            chip.setTextColor(active ? pal.activeChipText : pal.primaryText);
        }
    }

    private void runSearch() {
        final String q = queryInput.getText().toString().trim();
        final int seq = ++searchSeq;
        continuationToken = "";
        loadingMore = false;
        footerLoadingTv.setVisibility(View.GONE);

        if (useYtm && q.isEmpty()) {
            rows.clear();
            adapter.notifyDataSetChanged();
            progressBar.setVisibility(View.GONE);
            listView.setVisibility(View.GONE);
            statusTv.setVisibility(View.VISIBLE);
            statusTv.setText(ru ? "Введите запрос для поиска в YouTube Music" : "Enter a query to search YouTube Music");
            return;
        }

        rows.clear();
        adapter.notifyDataSetChanged();
        statusTv.setVisibility(View.GONE);
        listView.setVisibility(View.GONE);
        progressBar.setVisibility(View.VISIBLE);

        if (useYtm) {
            final String params = currentFilterParams;
            NET_EXEC.execute(() -> {
                YtmApiClient.YtmSearchResult res = null;
                String err = null;
                try {
                    res = YtmApiClient.searchPage(this, q, params, null);
                } catch (Exception e) {
                    err = e.getMessage();
                }
                final YtmApiClient.YtmSearchResult fRes = res;
                final String fErr = err;
                mainHandler.post(() -> {
                    if (seq != searchSeq || !useYtm || isFinishing() || isDestroyed()) return;
                    progressBar.setVisibility(View.GONE);
                    rows.clear();
                    if (fRes != null) {
                        for (YtmApiClient.YtmSection sec : fRes.sections) {
                            if (sec.items.isEmpty()) continue;
                            if (sec.title != null && !sec.title.isEmpty()) {
                                rows.add(new SearchRow(sec.title));
                            }
                            for (YtmApiClient.YtmItem item : sec.items) {
                                rows.add(new SearchRow(item));
                            }
                        }
                        continuationToken = fRes.continuation == null ? "" : fRes.continuation;
                    }
                    adapter.notifyDataSetChanged();
                    if (fErr != null) {
                        statusTv.setVisibility(View.VISIBLE);
                        statusTv.setText((ru ? "Ошибка: " : "Error: ") + fErr);
                    } else if (rows.isEmpty()) {
                        statusTv.setVisibility(View.VISIBLE);
                        statusTv.setText(ru ? "Ничего не найдено" : "Nothing found");
                    } else {
                        listView.setVisibility(View.VISIBLE);
                    }
                });
            });
        } else {
            NET_EXEC.execute(() -> {
                List<LocalTrack> found = queryLocalTracks(q);
                mainHandler.post(() -> {
                    if (seq != searchSeq || useYtm || isFinishing() || isDestroyed()) return;
                    progressBar.setVisibility(View.GONE);
                    rows.clear();
                    localTracks.clear();
                    localTracks.addAll(found);
                    for (int i = 0; i < localTracks.size(); i++) {
                        rows.add(new SearchRow(localTracks.get(i), i));
                    }
                    adapter.notifyDataSetChanged();
                    if (rows.isEmpty()) {
                        statusTv.setVisibility(View.VISIBLE);
                        statusTv.setText(ru ? "Локальные треки не найдены" : "No local tracks found");
                    } else {
                        listView.setVisibility(View.VISIBLE);
                    }
                });
            });
        }
    }

    private void loadMoreYtm() {
        if (loadingMore || continuationToken.isEmpty()) return;
        loadingMore = true;
        final int seq = searchSeq;
        final String cont = continuationToken;
        footerLoadingTv.setVisibility(View.VISIBLE);

        NET_EXEC.execute(() -> {
            YtmApiClient.YtmSearchResult res = null;
            try {
                res = YtmApiClient.searchPage(this, null, null, cont);
            } catch (Throwable ignored) {
            }
            final YtmApiClient.YtmSearchResult fRes = res;
            mainHandler.post(() -> {
                if (seq != searchSeq || !useYtm || isFinishing() || isDestroyed()) return;
                loadingMore = false;
                footerLoadingTv.setVisibility(View.GONE);
                if (fRes == null) {
                    continuationToken = "";
                    return;
                }
                int added = 0;
                for (YtmApiClient.YtmSection sec : fRes.sections) {
                    for (YtmApiClient.YtmItem item : sec.items) {
                        rows.add(new SearchRow(item));
                        added++;
                    }
                }
                continuationToken = (added > 0 && fRes.continuation != null) ? fRes.continuation : "";
                adapter.notifyDataSetChanged();
            });
        });
    }

    private void openYtmItem(YtmApiClient.YtmItem item) {
        String target = !item.browseId.isEmpty() ? item.browseId : item.playlistId;
        if (!target.isEmpty()) {
            Intent i = new Intent(this, YtmPlaylistActivity.class);
            i.putExtra(YtmPlaylistActivity.EXTRA_BROWSE_ID, target);
            i.putExtra(YtmPlaylistActivity.EXTRA_TITLE, item.title);
            i.putExtra(YtmPlaylistActivity.EXTRA_THUMB_URL, item.thumbUrl);
            startActivity(i);
            return;
        }
        if (!item.videoId.isEmpty()) {
            Toast.makeText(this, (ru ? "Включаю: " : "Playing: ") + item.title, Toast.LENGTH_SHORT).show();
            NET_EXEC.execute(() -> YtmTrackStore.playSingleTrack(this, item));
            return;
        }
        Toast.makeText(this, item.title, Toast.LENGTH_SHORT).show();
    }

    private List<LocalTrack> queryLocalTracks(String q) {
        List<LocalTrack> out = new ArrayList<>();
        try {
            Uri uri = Uri.parse("content://" + getPackageName() + "/audio/media/all");
            String selection = "(source_id IS NULL OR source_id NOT LIKE 'ytm:%')";
            String[] args = null;
            if (q != null && !q.isEmpty()) {
                selection += " AND (title LIKE ? OR artist LIKE ? OR album LIKE ?)";
                String like = "%" + q + "%";
                args = new String[]{like, like, like};
            }
            try (Cursor c = getContentResolver().query(
                    uri,
                    new String[]{"_id", "title", "artist", "album"},
                    selection,
                    args,
                    "title COLLATE NOCASE ASC LIMIT 200"
            )) {
                if (c != null) {
                    while (c.moveToNext()) {
                        long id = c.getLong(0);
                        if (id <= 0L) continue;
                        out.add(new LocalTrack(id, c.getString(1), c.getString(2), c.getString(3)));
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return out;
    }

    private void playLocalTracks(int startIndex) {
        if (localTracks.isEmpty()) return;
        Context app = getApplicationContext();
        long[] ids = new long[localTracks.size()];
        for (int i = 0; i < localTracks.size(); i++) {
            ids[i] = localTracks.get(i).id;
        }
        int pos = Math.max(0, Math.min(startIndex, ids.length - 1));
        Bundle args = new Bundle();
        args.putInt("value_1", 0x110001);
        args.putInt("value_2", 0);
        args.putLongArray("value_3", ids);
        args.putInt("value_4", pos);
        args.putBoolean("value_5", true);
        args.putBundle("value_6", new Bundle());
        args.putLong("value_7", 0L);

        Intent intent = new Intent("com.samsung.android.app.music.core.action.foreground.PLAY_LIST");
        intent.setComponent(new ComponentName(
                app.getPackageName(),
                "com.samsung.android.app.music.ui.player.service.PlayerService"
        ));
        intent.putExtra("args", args);
        try {
            app.startForegroundService(intent);
        } catch (Throwable ignored) {
        }
    }

    private void loadThumb(ImageView img, String url) {
        img.setImageDrawable(null);
        if (url == null || url.isEmpty()) return;
        img.setTag(url);
        Bitmap cached = THUMB_CACHE.get(url);
        if (cached != null && !cached.isRecycled()) {
            img.setImageBitmap(cached);
            return;
        }
        NET_EXEC.execute(() -> {
            try {
                HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
                conn.setConnectTimeout(8000);
                conn.setReadTimeout(8000);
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
            } catch (Throwable ignored) {
            }
        });
    }

    private TextView makePill(String text, int bgColor, int textColor, int strokeColor) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextColor(textColor);
        tv.setTextSize(13.5f);
        tv.setTypeface(null, Typeface.BOLD);
        tv.setGravity(Gravity.CENTER);
        tv.setBackground(roundedBgWithStroke(bgColor, strokeColor, dp(20), strokeColor == 0 ? 0 : dp(1.2f)));
        tv.setPadding(dp(16), dp(9), dp(16), dp(9));
        tv.setSingleLine(true);
        return tv;
    }

    private GradientDrawable roundedBgWithStroke(int fillColor, int strokeColor, int radiusPx, float strokePx) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fillColor);
        d.setCornerRadius(radiusPx);
        if (strokeColor != 0 && strokePx > 0) {
            d.setStroke(Math.round(strokePx), strokeColor);
        }
        return d;
    }

    private Drawable loadAppDrawable(String primary, String fallback) {
        try {
            int id = getResources().getIdentifier(primary, "drawable", getPackageName());
            if (id == 0 && fallback != null) {
                id = getResources().getIdentifier(fallback, "drawable", getPackageName());
            }
            if (id != 0) {
                return getDrawable(id);
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private void applyBorderlessRipple(View v) {
        try {
            TypedValue tv = new TypedValue();
            if (getTheme().resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, tv, true)) {
                v.setBackgroundResource(tv.resourceId);
                return;
            }
        } catch (Throwable ignored) {
        }
        v.setBackgroundColor(Color.TRANSPARENT);
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private int dp(float v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
