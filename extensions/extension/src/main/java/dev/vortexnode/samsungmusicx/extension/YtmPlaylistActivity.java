package dev.vortexnode.samsungmusicx.extension;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Intent;
import android.content.res.Configuration;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Insets;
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
import android.widget.BaseAdapter;
import android.widget.FrameLayout;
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
import java.util.Collections;
import java.util.List;
import android.text.Editable;
import android.text.TextWatcher;
import android.widget.EditText;
import java.util.Comparator;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class YtmPlaylistActivity extends Activity implements YtmBridge.PlaybackListener {

    public static final String EXTRA_BROWSE_ID = "browse_id";
    public static final String EXTRA_TITLE = "title";
    public static final String EXTRA_THUMB_URL = "thumb_url";

    private static final ExecutorService IMG_EXEC = Executors.newFixedThreadPool(4);
    private static final LruCache<String, Bitmap> THUMB_CACHE = new LruCache<>(150);
    private static final LruCache<String, YtmApiClient.YtmPlaylistResult> PLAYLIST_CACHE = new LruCache<>(16);
    private static final LruCache<String, int[]> SCROLL_CACHE = new LruCache<>(16);

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private Palette pal;
    private ImageView coverArtView;
    private TextView headerTitle;
    private TextView subtitleView;
    private ProgressBar progressBar;
    private TextView sortBtn;
    private TextView playAllBtn;
    private TextView importBtn;
    private TextView moreBtn;
    private final List<YtmApiClient.YtmItem> originalTracks = new ArrayList<>();
    private int currentSortMode = 0;
    private String currentSearchQuery = "";
    private View sheetCap;
    private ListView listView;
    private TrackAdapter adapter;
    private YtmApiClient.YtmPlaylistResult currentResult;
    private String currentBrowseId = "";
    private String currentInitialTitle = "";
    private String currentInitialThumb = "";

    // Floating pill Mini-Player views
    private LinearLayout miniPlayerPill;
    private ImageView miniArtView;
    private TextView miniTitleView;
    private TextView miniArtistView;
    private ImageButton miniPlayPauseBtn;

    private static final class Palette {
        final boolean dark;
        final int windowBg;
        final int sheetBg;
        final int secondaryBtnBg;
        final int thumbPlaceholderBg;
        final int primaryText;
        final int secondaryText;
        final int divider;
        final int miniBg;
        final int miniText;
        final int miniSubText;
        final int dialogTheme;

        Palette(boolean dark) {
            this.dark = dark;
            if (dark) {
                windowBg = Color.parseColor("#010101");
                sheetBg = Color.parseColor("#17171A");
                secondaryBtnBg = Color.parseColor("#242429");
                thumbPlaceholderBg = Color.parseColor("#1D1D22");
                primaryText = Color.WHITE;
                secondaryText = Color.parseColor("#9A9AA3");
                divider = Color.parseColor("#2E2E36");
                miniBg = Color.parseColor("#26262C");
                miniText = Color.WHITE;
                miniSubText = Color.parseColor("#B4B4BE");
                dialogTheme = android.R.style.Theme_DeviceDefault_Dialog_Alert;
            } else {
                windowBg = Color.parseColor("#F6F6F8");
                sheetBg = Color.parseColor("#FFFFFF");
                secondaryBtnBg = Color.parseColor("#E9E9EE");
                thumbPlaceholderBg = Color.parseColor("#EAEAEF");
                primaryText = Color.parseColor("#121214");
                secondaryText = Color.parseColor("#6E6E77");
                divider = Color.parseColor("#E4E4EA");
                miniBg = Color.parseColor("#FFFFFF");
                miniText = Color.parseColor("#121214");
                miniSubText = Color.parseColor("#6E6E77");
                dialogTheme = android.R.style.Theme_DeviceDefault_Light_Dialog_Alert;
            }
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        YtmBridge.initContext(this);
        boolean dark = (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
        pal = new Palette(dark);

        boolean ru = isRu();
        String browseId = getIntent().getStringExtra(EXTRA_BROWSE_ID);
        String initialTitle = getIntent().getStringExtra(EXTRA_TITLE);
        String initialThumb = getIntent().getStringExtra(EXTRA_THUMB_URL);
        currentBrowseId = browseId != null ? browseId : "";
        currentInitialTitle = initialTitle != null ? initialTitle : "";
        currentInitialThumb = initialThumb != null ? initialThumb : "";

        FrameLayout outerRoot = new FrameLayout(this);
        outerRoot.setBackgroundColor(pal.windowBg);

        LinearLayout contentCol = new LinearLayout(this);
        contentCol.setOrientation(LinearLayout.VERTICAL);
        contentCol.setBackgroundColor(pal.windowBg);

        LinearLayout topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.setBackgroundColor(pal.windowBg);
        topBar.setPadding(dp(4), 0, dp(12), 0);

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
        backBtn.setOnClickListener(v -> {
            YtmBridge.clearReturnPlaylist();
            finish();
        });
        topBar.addView(backBtn, new LinearLayout.LayoutParams(dp(48), dp(48)));

        contentCol.addView(topBar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(56)
        ));

        listView = new ListView(this);
        listView.setBackgroundColor(pal.sheetBg);
        listView.setDivider(null);
        listView.setDividerHeight(0);
        listView.setVerticalScrollBarEnabled(false);
        listView.setClipToPadding(false);
        listView.setPadding(0, 0, 0, dp(88));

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

        contentCol.addView(listView, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,
                1f
        ));

        outerRoot.addView(contentCol, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
        ));

        miniPlayerPill = buildMiniPlayerPill();
        FrameLayout.LayoutParams mpLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(58)
        );
        mpLp.gravity = Gravity.BOTTOM;
        mpLp.leftMargin = dp(12);
        mpLp.rightMargin = dp(12);
        mpLp.bottomMargin = dp(10);
        outerRoot.addView(miniPlayerPill, mpLp);

        outerRoot.setOnApplyWindowInsetsListener((v, insets) -> {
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

        setContentView(outerRoot);
        applySystemBarsTheme();
        loadPlaylist(browseId, initialThumb);
    }

    @Override
    protected void onResume() {
        super.onResume();
        YtmBridge.setPlaybackListener(this);
        onPlaybackChanged(
                YtmBridge.getCurrentTitle(),
                YtmBridge.getCurrentArtist(),
                YtmBridge.getCurrentArt(),
                YtmBridge.isPlaying()
        );
    }

    @Override
    protected void onPause() {
        if (listView != null && currentBrowseId != null && !currentBrowseId.isEmpty()) {
            int pos = listView.getFirstVisiblePosition();
            View first = listView.getChildAt(0);
            int top = first != null ? first.getTop() : 0;
            SCROLL_CACHE.put(currentBrowseId, new int[]{pos, top});
        }
        YtmBridge.setPlaybackListener(null);
        super.onPause();
    }

    @Override
    public void onPlaybackChanged(String title, String artist, Bitmap art, boolean isPlaying) {
        if (miniPlayerPill == null) return;
        if (title == null || title.isEmpty()) {
            miniPlayerPill.setVisibility(View.GONE);
            return;
        }
        miniPlayerPill.setVisibility(View.VISIBLE);
        miniTitleView.setText(title);
        miniArtistView.setText((artist == null || artist.isEmpty()) ? "YouTube Music" : artist);
        if (art != null) {
            miniArtView.setImageBitmap(art);
        } else {
            miniArtView.setImageDrawable(null);
        }
        Drawable pp = loadAppDrawable(
                isPlaying ? "music_player_ic_control_pause" : "music_player_ic_control_play",
                null
        );
        if (pp != null) {
            pp = pp.mutate();
            pp.setTint(pal.miniText);
            miniPlayPauseBtn.setImageDrawable(pp);
        } else {
            miniPlayPauseBtn.setImageResource(
                    isPlaying ? android.R.drawable.ic_media_pause : android.R.drawable.ic_media_play
            );
        }
    }

    private LinearLayout buildMiniPlayerPill() {
        LinearLayout pill = new LinearLayout(this);
        pill.setOrientation(LinearLayout.HORIZONTAL);
        pill.setGravity(Gravity.CENTER_VERTICAL);
        pill.setPadding(dp(10), dp(6), dp(8), dp(6));
        GradientDrawable bg = roundedRect(pal.miniBg, dp(29));
        if (!pal.dark) {
            bg.setStroke(dp(1), Color.parseColor("#14000000"));
        } else {
            bg.setStroke(dp(1), Color.parseColor("#22FFFFFF"));
        }
        pill.setBackground(bg);
        pill.setElevation(dp(6));
        pill.setVisibility(View.GONE);

        miniArtView = new ImageView(this);
        miniArtView.setScaleType(ImageView.ScaleType.CENTER_CROP);
        miniArtView.setBackground(roundedRect(pal.thumbPlaceholderBg, dp(20)));
        miniArtView.setClipToOutline(true);
        LinearLayout.LayoutParams artLp = new LinearLayout.LayoutParams(dp(40), dp(40));
        artLp.rightMargin = dp(10);
        pill.addView(miniArtView, artLp);

        LinearLayout textCol = new LinearLayout(this);
        textCol.setOrientation(LinearLayout.VERTICAL);

        miniTitleView = new TextView(this);
        miniTitleView.setTextColor(pal.miniText);
        miniTitleView.setTextSize(14f);
        miniTitleView.setTypeface(null, Typeface.BOLD);
        miniTitleView.setSingleLine(true);
        miniTitleView.setEllipsize(TextUtils.TruncateAt.END);
        textCol.addView(miniTitleView);

        miniArtistView = new TextView(this);
        miniArtistView.setTextColor(pal.miniSubText);
        miniArtistView.setTextSize(12f);
        miniArtistView.setSingleLine(true);
        miniArtistView.setEllipsize(TextUtils.TruncateAt.END);
        textCol.addView(miniArtistView);

        pill.addView(textCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        ImageButton prevBtn = makeMiniIconBtn("music_player_ic_control_prev", android.R.drawable.ic_media_previous);
        prevBtn.setOnClickListener(v -> YtmBridge.sendPlayerAction(this, "PREV"));
        pill.addView(prevBtn, new LinearLayout.LayoutParams(dp(38), dp(38)));

        miniPlayPauseBtn = makeMiniIconBtn("music_player_ic_control_play", android.R.drawable.ic_media_play);
        miniPlayPauseBtn.setOnClickListener(v -> YtmBridge.sendPlayerAction(this, "TOGGLE_PAUSE"));
        pill.addView(miniPlayPauseBtn, new LinearLayout.LayoutParams(dp(40), dp(40)));

        ImageButton nextBtn = makeMiniIconBtn("music_player_ic_control_next", android.R.drawable.ic_media_next);
        nextBtn.setOnClickListener(v -> YtmBridge.sendPlayerAction(this, "NEXT"));
        pill.addView(nextBtn, new LinearLayout.LayoutParams(dp(38), dp(38)));

        ImageButton openBtn = makeMiniIconBtn("music_player_ic_queue", android.R.drawable.ic_menu_sort_by_size);
        openBtn.setOnClickListener(v -> openFullPlayerFromPlaylist());
        pill.addView(openBtn, new LinearLayout.LayoutParams(dp(38), dp(38)));

        pill.setOnClickListener(v -> openFullPlayerFromPlaylist());
        return pill;
    }

    private ImageButton makeMiniIconBtn(String drawableName, int fallbackRes) {
        ImageButton btn = new ImageButton(this);
        btn.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        btn.setPadding(dp(7), dp(7), dp(7), dp(7));
        applyBorderlessRipple(btn);
        Drawable d = loadAppDrawable(drawableName, null);
        if (d != null) {
            d = d.mutate();
            d.setTint(pal.miniText);
            btn.setImageDrawable(d);
        } else {
            btn.setImageResource(fallbackRes);
        }
        return btn;
    }

    private LinearLayout buildHeaderView(boolean ru, String initialTitle, String initialThumb) {
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.VERTICAL);
        header.setGravity(Gravity.CENTER_HORIZONTAL);
        header.setBackgroundColor(pal.windowBg);

        coverArtView = new ImageView(this);
        coverArtView.setScaleType(ImageView.ScaleType.CENTER_CROP);
        coverArtView.setBackground(roundedRect(pal.thumbPlaceholderBg, dp(16)));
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
        headerTitle.setTextColor(pal.primaryText);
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
        subtitleView.setTextColor(pal.secondaryText);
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

        sortBtn = makePill("⇅", pal.secondaryBtnBg, pal.primaryText);
        sortBtn.setVisibility(View.GONE);
        sortBtn.setOnClickListener(v -> showSortDialog());
        LinearLayout.LayoutParams sortLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        );
        sortLp.rightMargin = dp(8);
        actions.addView(sortBtn, sortLp);

        playAllBtn = makePill(ru ? "Слушать" : "Play", Color.parseColor("#FF0033"), Color.WHITE);
        playAllBtn.setVisibility(View.GONE);
        playAllBtn.setOnClickListener(v -> playFromIndex(0));
        LinearLayout.LayoutParams playLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        );
        playLp.rightMargin = dp(8);
        actions.addView(playAllBtn, playLp);

        importBtn = makePill(ru ? "В библиотеку" : "Import", pal.secondaryBtnBg, pal.primaryText);
        importBtn.setVisibility(View.GONE);
        importBtn.setOnClickListener(v -> importIntoSamsungMusic());
        LinearLayout.LayoutParams impLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        );
        impLp.rightMargin = dp(8);
        actions.addView(importBtn, impLp);

        moreBtn = makePill("⋮", pal.secondaryBtnBg, pal.primaryText);
        moreBtn.setVisibility(View.GONE);
        moreBtn.setOnClickListener(v -> showPlaylistOptionsDialog());
        actions.addView(moreBtn);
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
        capBg.setColor(pal.sheetBg);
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

    private void applySystemBarsTheme() {
        Window w = getWindow();
        if (w == null) return;
        w.setStatusBarColor(pal.windowBg);
        w.setNavigationBarColor(pal.sheetBg);
        try {
            w.getDecorView();
            if (Build.VERSION.SDK_INT >= 30) {
                WindowInsetsController ctrl = w.getInsetsController();
            if (ctrl != null) {
                int mask = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                        | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
                ctrl.setSystemBarsAppearance(pal.dark ? 0 : mask, mask);
            }
        } else if (Build.VERSION.SDK_INT >= 26) {
            View decor = w.getDecorView();
            int flags = decor.getSystemUiVisibility();
            int lightFlags = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
            decor.setSystemUiVisibility(pal.dark ? (flags & ~lightFlags) : (flags | lightFlags));
            }
        } catch (Throwable ignored) {
        }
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

    private boolean isRu() {
        return "ru".equalsIgnoreCase(Locale.getDefault().getLanguage());
    }

    private TextView makePill(String label, int bgColor, int textColor) {
        TextView tv = new TextView(this);
        tv.setText(label);
        tv.setTextColor(textColor);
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

    @Override
    public void onBackPressed() {
        YtmBridge.clearReturnPlaylist();
        super.onBackPressed();
    }

    private void openFullPlayerFromPlaylist() {
        String title = currentResult != null ? currentResult.title : "";
        String thumb = (currentResult != null && !currentResult.thumbUrl.isEmpty())
                ? currentResult.thumbUrl
                : currentInitialThumb;
        YtmBridge.setReturnPlaylist(currentBrowseId, title, thumb);
        YtmBridge.openFullPlayer(this);
    }

    private void applyPlaylistResult(YtmApiClient.YtmPlaylistResult res, String initialThumb) {
        boolean ru = isRu();
        progressBar.setVisibility(View.GONE);
        currentResult = res;
        String displayTitle = (!res.title.isEmpty() && !"YouTube Music".equals(res.title)) ? res.title : (!currentInitialTitle.isEmpty() ? currentInitialTitle : res.title);
        headerTitle.setText(displayTitle);
        String cover = !res.thumbUrl.isEmpty() ? res.thumbUrl : (initialThumb != null ? initialThumb : "");
        if (!cover.isEmpty()) {
            loadThumb(coverArtView, cover);
        }
        subtitleView.setText("YouTube Music • " + res.tracks.size() + (ru ? " треков" : " tracks"));
        boolean hasTracks = !res.tracks.isEmpty();
        if (sortBtn != null) sortBtn.setVisibility(hasTracks ? View.VISIBLE : View.GONE);
        playAllBtn.setVisibility(hasTracks ? View.VISIBLE : View.GONE);
        importBtn.setVisibility(hasTracks ? View.VISIBLE : View.GONE);
        if (moreBtn != null) moreBtn.setVisibility(hasTracks ? View.VISIBLE : View.GONE);
        for (int i = 0; i < res.tracks.size(); i++) {
            YtmApiClient.YtmItem t = res.tracks.get(i);
            if (t.thumbUrl.isEmpty()) {
                String fb = !cover.isEmpty() ? cover
                        : (!t.videoId.isEmpty() ? "https://i.ytimg.com/vi/" + t.videoId + "/hqdefault.jpg" : "");
                if (!fb.isEmpty()) {
                    res.tracks.set(i, new YtmApiClient.YtmItem(
                            t.title, t.subtitle, t.browseId, t.playlistId, t.videoId, fb));
                }
            }
        }
        originalTracks.clear();
        originalTracks.addAll(res.tracks);
        applySortAndFilter();
        if (currentBrowseId != null && !currentBrowseId.isEmpty()) {
            int[] sc = SCROLL_CACHE.get(currentBrowseId);
            if (sc != null && sc.length == 2 && sc[0] > 0) {
                listView.post(() -> listView.setSelectionFromTop(sc[0], sc[1]));
            }
        }
        YtmTrackStore.recordPlaylistTracks(this, currentBrowseId, res.tracks);
        if ("LM".equals(currentBrowseId) || "VLLM".equals(currentBrowseId)
                || "FEmusic_liked_videos".equals(currentBrowseId)) {
            YtmTrackStore.mergeLikedVideos(this, res.tracks);
        }
    }

    private void loadPlaylist(String browseId, String initialThumb) {
        boolean ru = isRu();
        YtmApiClient.YtmPlaylistResult cached = browseId != null ? PLAYLIST_CACHE.get(browseId) : null;
        if (cached != null && !cached.tracks.isEmpty()) {
            applyPlaylistResult(cached, initialThumb);
            return;
        }
        executor.execute(() -> {
            try {
                YtmApiClient.YtmPlaylistResult res = YtmApiClient.fetchPlaylistOrAlbum(this, browseId);
                if (browseId != null && !res.tracks.isEmpty()) {
                    PLAYLIST_CACHE.put(browseId, res);
                }
                mainHandler.post(() -> applyPlaylistResult(res, initialThumb));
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

    private void showTrackMenu(YtmApiClient.YtmItem item) {
        if (item == null || item.videoId.isEmpty()) return;
        boolean ru = isRu();
        String[] options = ru
                ? new String[]{
                        "Лайк в YouTube Music",
                        "Дизлайк в YouTube Music",
                        "Убрать оценку в YouTube Music",
                        "Добавить в плейлист YT Music...",
                        "Добавить в Избранные треки",
                        "Добавить в плейлист Samsung Music..."
                }
                : new String[]{
                        "Like on YouTube Music",
                        "Dislike on YouTube Music",
                        "Remove rating on YouTube Music",
                        "Add to YT Music playlist...",
                        "Add to Samsung Music Favorites",
                        "Add to Samsung Music playlist..."
                };
        new AlertDialog.Builder(this, pal.dialogTheme)
                .setTitle(item.title)
                .setItems(options, (d, which) -> {
                    if (which == 0) {
                        sendYtmVote(item.videoId, "LIKE");
                    } else if (which == 1) {
                        sendYtmVote(item.videoId, "DISLIKE");
                    } else if (which == 2) {
                        sendYtmVote(item.videoId, "INDIFFERENT");
                    } else if (which == 3) {
                        pickYtmPlaylistAndAdd(item);
                    } else if (which == 4) {
                        addToSamsungFavorites(item);
                    } else if (which == 5) {
                        pickSamsungPlaylistAndAdd(item);
                    }
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void sendYtmVote(String videoId, String status) {
        boolean ru = isRu();
        executor.execute(() -> {
            try {
                boolean ok = YtmApiClient.likeVideo(this, videoId, status);
                String msg = ok
                        ? (ru ? "Оценка отправлена в YouTube Music" : "Rating saved to YouTube Music")
                        : (ru ? "Не удалось сохранить оценку" : "Failed to save rating");
                mainHandler.post(() -> Toast.makeText(this, msg, Toast.LENGTH_SHORT).show());
            } catch (Exception e) {
                mainHandler.post(() -> Toast.makeText(this, e.getMessage(), Toast.LENGTH_SHORT).show());
            }
        });
    }

    private void pickYtmPlaylistAndAdd(YtmApiClient.YtmItem item) {
        boolean ru = isRu();
        if (!YtmAuthStore.isLoggedIn(this)) {
            Toast.makeText(this, ru ? "Сначала войдите в Google" : "Sign in to Google first", Toast.LENGTH_SHORT).show();
            return;
        }
        executor.execute(() -> {
            try {
                List<YtmApiClient.YtmItem> all = YtmApiClient.fetchMyPlaylists(this);
                List<YtmApiClient.YtmItem> editable = new ArrayList<>();
                for (YtmApiClient.YtmItem pl : all) {
                    String bid = !pl.browseId.isEmpty() ? pl.browseId : pl.playlistId;
                    if (bid.startsWith("VLPL") || bid.startsWith("PL")) {
                        editable.add(pl);
                    }
                }
                if (editable.isEmpty()) {
                    mainHandler.post(() -> Toast.makeText(
                            this,
                            ru ? "Нет доступных плейлистов YT Music" : "No editable YT Music playlists found",
                            Toast.LENGTH_SHORT
                    ).show());
                    return;
                }
                String[] names = new String[editable.size()];
                for (int i = 0; i < editable.size(); i++) {
                    names[i] = editable.get(i).title;
                }
                mainHandler.post(() -> new AlertDialog.Builder(this, pal.dialogTheme)
                        .setTitle(ru ? "Добавить в плейлист YT Music" : "Add to YT Music playlist")
                        .setItems(names, (d, idx) -> executor.execute(() -> {
                            try {
                                YtmApiClient.YtmItem chosen = editable.get(idx);
                                String targetId = !chosen.browseId.isEmpty() ? chosen.browseId : chosen.playlistId;
                                boolean ok = YtmApiClient.addVideoToPlaylist(this, targetId, item.videoId);
                                String msg = ok
                                        ? (ru ? "Добавлено в " : "Added to ") + chosen.title
                                        : (ru ? "Не удалось добавить в плейлист" : "Failed to add to playlist");
                                mainHandler.post(() -> Toast.makeText(this, msg, Toast.LENGTH_SHORT).show());
                            } catch (Exception ex) {
                                mainHandler.post(() -> Toast.makeText(this, ex.getMessage(), Toast.LENGTH_SHORT).show());
                            }
                        }))
                        .setNegativeButton(android.R.string.cancel, null)
                        .show());
            } catch (Exception e) {
                mainHandler.post(() -> Toast.makeText(this, e.getMessage(), Toast.LENGTH_SHORT).show());
            }
        });
    }

    private void addToSamsungFavorites(YtmApiClient.YtmItem item) {
        boolean ru = isRu();
        String album = currentResult != null ? currentResult.title : "YouTube Music";
        executor.execute(() -> {
            long id = YtmTrackStore.ensureTrack(this, item, album);
            int added = id > 0L ? MusicImporter.importFavoriteTracks(this, Collections.singletonList(id)) : 0;
            String msg = added > 0
                    ? (ru ? "Добавлено в Избранные треки" : "Added to Favorite tracks")
                    : (id > 0L ? (ru ? "Трек уже в Избранном" : "Already in Favorites") : (ru ? "Ошибка добавления" : "Failed to add"));
            mainHandler.post(() -> Toast.makeText(this, msg, Toast.LENGTH_SHORT).show());
        });
    }

    private void pickSamsungPlaylistAndAdd(YtmApiClient.YtmItem item) {
        boolean ru = isRu();
        String album = currentResult != null ? currentResult.title : "YouTube Music";
        executor.execute(() -> {
            long trackId = YtmTrackStore.ensureTrack(this, item, album);
            if (trackId <= 0L) {
                mainHandler.post(() -> Toast.makeText(this, ru ? "Ошибка подготовки трека" : "Track error", Toast.LENGTH_SHORT).show());
                return;
            }
            ContentResolver cr = getContentResolver();
            Uri playlistsUri = Uri.parse("content://" + getPackageName() + "/audio/playlists");
            List<Long> plIds = new ArrayList<>();
            List<String> plNames = new ArrayList<>();
            try (Cursor c = cr.query(playlistsUri, new String[]{"_id", "name"}, null, null, "name ASC")) {
                if (c != null) {
                    while (c.moveToNext()) {
                        long pid = c.getLong(0);
                        String pname = c.getString(1);
                        if (pid > 0L && pname != null && !pname.trim().isEmpty()) {
                            plIds.add(pid);
                            plNames.add(pname);
                        }
                    }
                }
            } catch (Throwable ignored) {
            }
            if (plIds.isEmpty()) {
                int cnt = MusicImporter.importPlaylist(this, album, Collections.singletonList(trackId));
                mainHandler.post(() -> Toast.makeText(
                        this,
                        cnt > 0 ? (ru ? "Создан плейлист " : "Created playlist ") + album : (ru ? "Ошибка" : "Failed"),
                        Toast.LENGTH_SHORT
                ).show());
                return;
            }
            String[] names = plNames.toArray(new String[0]);
            mainHandler.post(() -> new AlertDialog.Builder(this, pal.dialogTheme)
                    .setTitle(ru ? "Добавить в плейлист" : "Add to playlist")
                    .setItems(names, (d, idx) -> executor.execute(() -> {
                        Uri membersUri = Uri.parse("content://" + getPackageName() + "/audio/playlists/" + plIds.get(idx) + "/members");
                        ContentValues cv = new ContentValues();
                        cv.put("audio_id", trackId);
                        Uri res = cr.insert(membersUri, cv);
                        mainHandler.post(() -> Toast.makeText(
                                this,
                                res != null ? (ru ? "Добавлено в " : "Added to ") + names[idx] : (ru ? "Ошибка" : "Failed"),
                                Toast.LENGTH_SHORT
                        ).show());
                    }))
                    .setNegativeButton(android.R.string.cancel, null)
                    .show());
        });
    }

    private void importIntoSamsungMusic() {
        if (currentResult == null || currentResult.tracks.isEmpty()) return;
        boolean ru = isRu();
        String[] targets = ru
                ? new String[]{"Новый плейлист", "Избранные треки (Лайки)", "Очередь воспроизведения"}
                : new String[]{"New playlist", "Favorite tracks (Likes)", "Playback queue"};

        new AlertDialog.Builder(this, pal.dialogTheme)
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
            mainHandler.post(() -> new AlertDialog.Builder(this, pal.dialogTheme)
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
                wrapper.setBackgroundColor(pal.sheetBg);

                LinearLayout row = new LinearLayout(YtmPlaylistActivity.this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(dp(16), dp(10), dp(6), dp(10));

                ImageView thumb = new ImageView(YtmPlaylistActivity.this);
                thumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
                thumb.setBackground(roundedRect(pal.secondaryBtnBg, dp(8)));
                thumb.setClipToOutline(true);
                LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(dp(48), dp(48));
                tLp.rightMargin = dp(12);
                row.addView(thumb, tLp);

                LinearLayout col = new LinearLayout(YtmPlaylistActivity.this);
                col.setOrientation(LinearLayout.VERTICAL);

                TextView title = new TextView(YtmPlaylistActivity.this);
                title.setTextColor(pal.primaryText);
                title.setTextSize(15f);
                title.setMaxLines(1);
                title.setEllipsize(TextUtils.TruncateAt.END);
                col.addView(title);

                TextView sub = new TextView(YtmPlaylistActivity.this);
                sub.setTextColor(pal.secondaryText);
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

                TextView moreBtn = new TextView(YtmPlaylistActivity.this);
                moreBtn.setText("\u22EE");
                moreBtn.setTextColor(pal.secondaryText);
                moreBtn.setTextSize(18f);
                moreBtn.setGravity(Gravity.CENTER);
                applyBorderlessRipple(moreBtn);
                row.addView(moreBtn, new LinearLayout.LayoutParams(dp(40), dp(48)));

                wrapper.addView(row, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                ));

                View divider = new View(YtmPlaylistActivity.this);
                divider.setBackgroundColor(pal.divider);
                LinearLayout.LayoutParams divLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        Math.max(2, dp(1))
                );
                divLp.leftMargin = dp(76);
                divLp.rightMargin = dp(16);
                wrapper.addView(divider, divLp);

                holder = new ViewHolder(thumb, title, sub, moreBtn, divider);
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
            holder.moreBtn.setOnClickListener(v -> showTrackMenu(item));
            holder.divider.setVisibility(position == items.size() - 1 ? View.GONE : View.VISIBLE);
            loadThumb(holder.thumb, item.thumbUrl);
            return convertView;
        }
    }

    private static final class ViewHolder {
        final ImageView thumb;
        final TextView title;
        final TextView sub;
        final TextView moreBtn;
        final View divider;

        ViewHolder(ImageView thumb, TextView title, TextView sub, TextView moreBtn, View divider) {
            this.thumb = thumb;
            this.title = title;
            this.sub = sub;
            this.moreBtn = moreBtn;
            this.divider = divider;
        }
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private void applySortAndFilter() {
        List<YtmApiClient.YtmItem> list = new ArrayList<>(originalTracks);
        if (currentSortMode == 1) {
            Collections.reverse(list);
        } else if (currentSortMode == 3) {
            Collections.sort(list, (a, b) -> a.title.compareToIgnoreCase(b.title));
        } else if (currentSortMode == 4) {
            Collections.sort(list, (a, b) -> extractArtist(a.subtitle).compareToIgnoreCase(extractArtist(b.subtitle)));
        } else if (currentSortMode == 5) {
            Collections.sort(list, (a, b) -> extractAlbum(a.subtitle).compareToIgnoreCase(extractAlbum(b.subtitle)));
        }
        String q = currentSearchQuery == null ? "" : currentSearchQuery.trim().toLowerCase(Locale.US);
        if (!q.isEmpty()) {
            List<YtmApiClient.YtmItem> filtered = new ArrayList<>();
            for (YtmApiClient.YtmItem t : list) {
                if (t.title.toLowerCase(Locale.US).contains(q)
                        || t.subtitle.toLowerCase(Locale.US).contains(q)) {
                    filtered.add(t);
                }
            }
            list = filtered;
        }
        if (currentResult != null) {
            currentResult.tracks.clear();
            currentResult.tracks.addAll(list);
        }
        adapter.setItems(list);
    }

    private static String extractArtist(String sub) {
        if (sub == null) return "";
        int idx = sub.indexOf("•");
        return (idx >= 0 ? sub.substring(0, idx) : sub).trim();
    }

    private static String extractAlbum(String sub) {
        if (sub == null) return "";
        String[] parts = sub.split("•");
        return parts.length >= 2 ? parts[1].trim() : sub.trim();
    }

    private void showSortDialog() {
        boolean ru = isRu();
        String[] labels = ru
                ? new String[]{"По умолчанию", "Сначала новые", "Сначала старые", "По названию", "По исполнителю", "По альбому"}
                : new String[]{"Default order", "Newest first", "Oldest first", "By title", "By artist", "By album"};
        new AlertDialog.Builder(this, pal.dialogTheme)
                .setTitle(ru ? "Сортировка" : "Sort")
                .setSingleChoiceItems(labels, currentSortMode, (d, which) -> {
                    currentSortMode = which;
                    applySortAndFilter();
                    d.dismiss();
                })
                .setNegativeButton(ru ? "Отмена" : "Cancel", null)
                .show();
    }

    private void showSearchInPlaylistDialog() {
        boolean ru = isRu();
        EditText input = new EditText(this);
        input.setHint(ru ? "Название или исполнитель..." : "Title or artist...");
        input.setText(currentSearchQuery);
        input.setPadding(dp(20), dp(14), dp(20), dp(14));
        new AlertDialog.Builder(this, pal.dialogTheme)
                .setTitle(ru ? "Найти в плейлисте" : "Find in playlist")
                .setView(input)
                .setNeutralButton(ru ? "Сбросить" : "Reset", (d, w) -> {
                    currentSearchQuery = "";
                    applySortAndFilter();
                })
                .setNegativeButton(ru ? "Отмена" : "Cancel", null)
                .setPositiveButton(ru ? "Найти" : "Search", (d, w) -> {
                    currentSearchQuery = input.getText().toString();
                    applySortAndFilter();
                })
                .show();
    }

    private void showPlaylistOptionsDialog() {
        boolean ru = isRu();
        String title = currentResult != null && !currentResult.title.isEmpty()
                ? currentResult.title : "YouTube Music";
        String[] items = ru
                ? new String[]{
                        "Включить следующим",
                        "Поделиться",
                        "Сортировка",
                        "Найти в плейлисте",
                        "Включить микс",
                        "Добавить в очередь",
                        "Добавить в плейлист",
                        "Скачать (офлайн)"
                }
                : new String[]{
                        "Play next",
                        "Share",
                        "Sort",
                        "Find in playlist",
                        "Start mix",
                        "Add to queue",
                        "Add to playlist",
                        "Download (offline)"
                };
        new AlertDialog.Builder(this, pal.dialogTheme)
                .setTitle(title)
                .setItems(items, (d, which) -> {
                    if (which == 0) {
                        if (currentResult != null && !currentResult.tracks.isEmpty()) {
                            YtmTrackStore.enqueueTracks(this, currentResult.tracks, true);
                        }
                    } else if (which == 1) {
                        String pid = currentBrowseId.startsWith("VL") ? currentBrowseId.substring(2) : currentBrowseId;
                        String url = "https://music.youtube.com/playlist?list=" + pid;
                        Intent share = new Intent(Intent.ACTION_SEND);
                        share.setType("text/plain");
                        share.putExtra(Intent.EXTRA_TEXT, title + "\n" + url);
                        startActivity(Intent.createChooser(share, ru ? "Поделиться" : "Share"));
                    } else if (which == 2) {
                        showSortDialog();
                    } else if (which == 3) {
                        showSearchInPlaylistDialog();
                    } else if (which == 4) {
                        if (currentResult != null && !currentResult.tracks.isEmpty()) {
                            YtmTrackStore.playSingleTrack(this, currentResult.tracks.get(0), true);
                        }
                    } else if (which == 5) {
                        if (currentResult != null && !currentResult.tracks.isEmpty()) {
                            YtmTrackStore.enqueueTracks(this, currentResult.tracks, false);
                        }
                    } else if (which == 6) {
                        importIntoSamsungMusic();
                    } else if (which == 7) {
                        Toast.makeText(this, ru ? "Офлайн-загрузка плейлистов готовится к следующему этапу"
                                : "Offline playlist download is coming next", Toast.LENGTH_SHORT).show();
                    }
                })
                .setNegativeButton(ru ? "Закрыть" : "Close", null)
                .show();
    }

}
