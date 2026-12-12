package dev.vortexnode.samsungmusicx.extension;

import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.LruCache;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.widget.BaseAdapter;
import android.widget.FrameLayout;
import android.widget.Toast;
import android.content.ComponentName;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.view.inputmethod.EditorInfo;
import android.widget.ListView;
import java.util.ArrayList;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class YtmHomeView {

    private static final ExecutorService NET_EXEC = Executors.newFixedThreadPool(4);
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final LruCache<String, Bitmap> THUMB_CACHE = new LruCache<>(80);

    private static final class Palette {
        final boolean dark;
        final int bg;
        final int cardBg;
        final int pillBg;
        final int chipBg;
        final int activeChipBg;
        final int activeChipText;
        final int primaryText;
        final int secondaryText;
        final int signedInText;
        final int dialogTheme;

        Palette(boolean dark) {
            this.dark = dark;
            if (dark) {
                bg = Color.parseColor("#010101");
                cardBg = Color.parseColor("#17171A");
                pillBg = Color.parseColor("#27272D");
                chipBg = Color.parseColor("#232329");
                activeChipBg = Color.WHITE;
                activeChipText = Color.BLACK;
                primaryText = Color.WHITE;
                secondaryText = Color.parseColor("#9A9AA3");
                signedInText = Color.parseColor("#6EE7B7");
                dialogTheme = android.R.style.Theme_DeviceDefault_Dialog_Alert;
            } else {
                bg = Color.parseColor("#F6F6F8");
                cardBg = Color.parseColor("#FFFFFF");
                pillBg = Color.parseColor("#E9E9EE");
                chipBg = Color.parseColor("#E9E9EE");
                activeChipBg = Color.parseColor("#121214");
                activeChipText = Color.WHITE;
                primaryText = Color.parseColor("#121214");
                secondaryText = Color.parseColor("#6E6E77");
                signedInText = Color.parseColor("#059669");
                dialogTheme = android.R.style.Theme_DeviceDefault_Light_Dialog_Alert;
            }
        }
    }

    private YtmHomeView() {
    }

    private static boolean isDarkMode(Context context) {
        if (context == null) return true;
        int mode = context.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        return mode == Configuration.UI_MODE_NIGHT_YES;
    }

    public static View createView(Context context) {
        boolean ru = isRu();
        Palette pal = new Palette(isDarkMode(context));

        ScrollView scroll = new ScrollView(context);
        scroll.setBackgroundColor(pal.bg);
        scroll.setFillViewport(true);

        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(context, 14), dp(context, 12), dp(context, 14), dp(context, 96));

        LinearLayout headerCard = new LinearLayout(context);
        headerCard.setOrientation(LinearLayout.VERTICAL);
        headerCard.setBackground(roundedBg(pal.cardBg, dp(context, 18)));
        headerCard.setPadding(dp(context, 16), dp(context, 14), dp(context, 16), dp(context, 14));

        LinearLayout titleRow = new LinearLayout(context);
        titleRow.setOrientation(LinearLayout.HORIZONTAL);
        titleRow.setGravity(Gravity.CENTER_VERTICAL);

        TextView badge = new TextView(context);
        badge.setText("\u25B6");
        badge.setTextColor(Color.WHITE);
        badge.setTextSize(12f);
        badge.setGravity(Gravity.CENTER);
        badge.setBackground(roundedBg(Color.parseColor("#FF0033"), dp(context, 14)));
        LinearLayout.LayoutParams badgeLp = new LinearLayout.LayoutParams(dp(context, 28), dp(context, 28));
        badgeLp.rightMargin = dp(context, 10);
        titleRow.addView(badge, badgeLp);

        TextView brand = new TextView(context);
        brand.setText("YouTube Music");
        brand.setTextColor(pal.primaryText);
        brand.setTextSize(18f);
        brand.setTypeface(null, Typeface.BOLD);
        titleRow.addView(brand, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView statusView = new TextView(context);
        statusView.setTextSize(12f);
        titleRow.addView(statusView);

        FrameLayout bellBtn = new FrameLayout(context);
        LinearLayout.LayoutParams bellLp = new LinearLayout.LayoutParams(dp(context, 36), dp(context, 36));
        bellLp.leftMargin = dp(context, 8);
        ImageView bellIcon = new ImageView(context);
        bellIcon.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        bellIcon.setImageBitmap(createBellBitmap(dp(context, 22), pal.primaryText));
        FrameLayout.LayoutParams biLp = new FrameLayout.LayoutParams(dp(context, 22), dp(context, 22), Gravity.CENTER);
        bellBtn.addView(bellIcon, biLp);

        TextView bellBadge = new TextView(context);
        bellBadge.setTextColor(Color.WHITE);
        bellBadge.setTextSize(9f);
        bellBadge.setTypeface(null, Typeface.BOLD);
        bellBadge.setGravity(Gravity.CENTER);
        bellBadge.setPadding(dp(context, 4), 0, dp(context, 4), 0);
        bellBadge.setBackground(roundedBg(Color.parseColor("#FF0033"), dp(context, 8)));
        bellBadge.setVisibility(View.GONE);
        FrameLayout.LayoutParams bbLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                dp(context, 15),
                Gravity.TOP | Gravity.END
        );
        bellBtn.addView(bellBadge, bbLp);
        bellBtn.setOnClickListener(v -> showNotificationsDialog(context, pal, bellBadge));
        titleRow.addView(bellBtn, bellLp);

        headerCard.addView(titleRow);

        LinearLayout actionsRow = new LinearLayout(context);
        actionsRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams actLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        );
        actLp.topMargin = dp(context, 12);

        TextView authBtn = makePillButton(context, "", Color.parseColor("#FF0033"), Color.WHITE);
        TextView linkBtn = makePillButton(context, ru ? "По ссылке" : "Open URL", pal.pillBg, pal.primaryText);
        TextView refreshBtn = makePillButton(context, ru ? "Обновить" : "Refresh", pal.pillBg, pal.primaryText);

        LinearLayout.LayoutParams btnLp1 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        btnLp1.rightMargin = dp(context, 8);
        LinearLayout.LayoutParams btnLp2 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        btnLp2.rightMargin = dp(context, 8);
        LinearLayout.LayoutParams btnLp3 = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);

        actionsRow.addView(authBtn, btnLp1);
        actionsRow.addView(linkBtn, btnLp2);
        actionsRow.addView(refreshBtn, btnLp3);
        headerCard.addView(actionsRow, actLp);

        LinearLayout.LayoutParams hcLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        );
        hcLp.bottomMargin = dp(context, 14);
        root.addView(headerCard, hcLp);

        HorizontalScrollView chipScroll = new HorizontalScrollView(context);
        chipScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout chipRow = new LinearLayout(context);
        chipRow.setOrientation(LinearLayout.HORIZONTAL);
        chipScroll.addView(chipRow);
        LinearLayout.LayoutParams csLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        );
        csLp.bottomMargin = dp(context, 12);
        root.addView(chipScroll, csLp);

        ProgressBar loader = new ProgressBar(context);
        LinearLayout.LayoutParams loaderLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        );
        loaderLp.gravity = Gravity.CENTER_HORIZONTAL;
        loaderLp.topMargin = dp(context, 20);
        loaderLp.bottomMargin = dp(context, 12);
        root.addView(loader, loaderLp);

        LinearLayout feedContainer = new LinearLayout(context);
        feedContainer.setOrientation(LinearLayout.VERTICAL);
        root.addView(feedContainer, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        ));

        Runnable updateHeaderState = () -> {
            boolean loggedIn = YtmAuthStore.isLoggedIn(context);
            statusView.setText(loggedIn ? (ru ? "Вход выполнен" : "Signed in") : (ru ? "Гость" : "Guest"));
            statusView.setTextColor(loggedIn ? pal.signedInText : pal.secondaryText);
            authBtn.setText(loggedIn ? (ru ? "Выйти" : "Sign out") : (ru ? "Войти в Google" : "Sign in"));
            authBtn.setTextColor(loggedIn ? pal.primaryText : Color.WHITE);
            authBtn.setBackground(roundedBg(
                    loggedIn ? pal.pillBg : Color.parseColor("#FF0033"),
                    dp(context, 20)
            ));
        };

        final String[] activeChipParams = {null};
        Runnable loadFeed = new Runnable() {
            @Override
            public void run() {
                updateHeaderState.run();
                loader.setVisibility(View.VISIBLE);
                feedContainer.removeAllViews();
                String chipParams = activeChipParams[0];

                NET_EXEC.execute(() -> {
                    YtmApiClient.YtmHomeFeed home = null;
                    List<YtmApiClient.YtmItem> playlists = null;
                    String error = null;
                    try {
                        home = YtmApiClient.fetchHome(context, chipParams);
                        if (YtmAuthStore.isLoggedIn(context) && chipParams == null) {
                            playlists = YtmApiClient.fetchMyPlaylists(context);
                            int unseen = YtmApiClient.fetchUnseenNotificationCount(context);
                            MAIN.post(() -> {
                                if (unseen > 0) {
                                    bellBadge.setText(unseen > 9 ? "9+" : String.valueOf(unseen));
                                    bellBadge.setVisibility(View.VISIBLE);
                                } else {
                                    bellBadge.setVisibility(View.GONE);
                                }
                            });
                        }
                    } catch (Exception e) {
                        error = e.getMessage();
                    }
                    final YtmApiClient.YtmHomeFeed fHome = home;
                    final List<YtmApiClient.YtmItem> fPlaylists = playlists;
                    final String fError = error;

                    MAIN.post(() -> {
                        loader.setVisibility(View.GONE);
                        if (fError != null && (fHome == null || fHome.sections.isEmpty())) {
                            TextView err = new TextView(context);
                            err.setText((ru ? "Не удалось загрузить ленту: " : "Failed to load feed: ") + fError);
                            err.setTextColor(Color.parseColor("#EF4444"));
                            err.setPadding(dp(context, 8), dp(context, 16), dp(context, 8), dp(context, 16));
                            feedContainer.addView(err);
                            return;
                        }

                        if (fHome != null && !fHome.chips.isEmpty()) {
                            renderChips(context, pal, chipRow, fHome.chips, activeChipParams, this);
                        }

                        if (fPlaylists != null && !fPlaylists.isEmpty()) {
                            addCarouselSection(
                                    context,
                                    pal,
                                    feedContainer,
                                    ru ? "Мои плейлисты и избранное" : "My playlists & likes",
                                    fPlaylists
                            );
                        }

                        if (fHome != null) {
                            for (YtmApiClient.YtmSection sec : fHome.sections) {
                                addCarouselSection(context, pal, feedContainer, sec.title, sec.items);
                            }
                        }
                    });
                });
            }
        };

        authBtn.setOnClickListener(v -> {
            if (YtmAuthStore.isLoggedIn(context)) {
                YtmAuthStore.clear(context);
                activeChipParams[0] = null;
                Toast.makeText(context, ru ? "Вышли из YouTube Music" : "Signed out", Toast.LENGTH_SHORT).show();
                loadFeed.run();
            } else {
                Intent i = new Intent(context, YtmAuthActivity.class);
                context.startActivity(i);
            }
        });

        linkBtn.setOnClickListener(v -> showOpenUrlDialog(context, pal));
        refreshBtn.setOnClickListener(v -> loadFeed.run());

        scroll.addView(root);
        final boolean[] lastLogged = {YtmAuthStore.isLoggedIn(context)};
        scroll.getViewTreeObserver().addOnWindowFocusChangeListener(hasFocus -> {
            if (hasFocus) {
                boolean nowLogged = YtmAuthStore.isLoggedIn(context);
                if (nowLogged != lastLogged[0]) {
                    lastLogged[0] = nowLogged;
                    loadFeed.run();
                } else {
                    updateHeaderState.run();
                }
            }
        });

        loadFeed.run();
        return scroll;
    }

    private static void renderChips(
            Context context,
            Palette pal,
            LinearLayout chipRow,
            List<YtmApiClient.YtmChip> chips,
            String[] activeChipParams,
            Runnable reload
    ) {
        boolean ru = isRu();
        chipRow.removeAllViews();

        TextView allChip = makePillButton(
                context,
                ru ? "Главная" : "Home",
                activeChipParams[0] == null ? pal.activeChipBg : pal.chipBg,
                activeChipParams[0] == null ? pal.activeChipText : pal.primaryText
        );
        LinearLayout.LayoutParams allLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        );
        allLp.rightMargin = dp(context, 8);
        allChip.setOnClickListener(v -> {
            activeChipParams[0] = null;
            reload.run();
        });
        chipRow.addView(allChip, allLp);

        for (YtmApiClient.YtmChip chip : chips) {
            boolean selected = chip.params.equals(activeChipParams[0]);
            TextView tv = makePillButton(
                    context,
                    chip.title,
                    selected ? pal.activeChipBg : pal.chipBg,
                    selected ? pal.activeChipText : pal.primaryText
            );
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
            );
            lp.rightMargin = dp(context, 8);
            tv.setOnClickListener(v -> {
                activeChipParams[0] = chip.params;
                reload.run();
            });
            chipRow.addView(tv, lp);
        }
    }

    private static void addCarouselSection(
            Context context,
            Palette pal,
            LinearLayout parent,
            String title,
            List<YtmApiClient.YtmItem> items
    ) {
        if (items == null || items.isEmpty()) return;

        if (title != null && !title.isEmpty()) {
            TextView hdr = new TextView(context);
            hdr.setText(title);
            hdr.setTextColor(pal.primaryText);
            hdr.setTextSize(17f);
            hdr.setTypeface(null, Typeface.BOLD);
            LinearLayout.LayoutParams hLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
            );
            hLp.topMargin = dp(context, 10);
            hLp.bottomMargin = dp(context, 10);
            parent.addView(hdr, hLp);
        }

        HorizontalScrollView hs = new HorizontalScrollView(context);
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        hs.addView(row);

        for (YtmApiClient.YtmItem item : items) {
            LinearLayout card = new LinearLayout(context);
            card.setOrientation(LinearLayout.VERTICAL);
            LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(dp(context, 134), ViewGroup.LayoutParams.WRAP_CONTENT);
            cLp.rightMargin = dp(context, 12);

            ImageView img = new ImageView(context);
            img.setScaleType(ImageView.ScaleType.CENTER_CROP);
            img.setBackground(roundedBg(pal.cardBg, dp(context, 14)));
            img.setClipToOutline(true);
            LinearLayout.LayoutParams imgLp = new LinearLayout.LayoutParams(dp(context, 134), dp(context, 134));
            imgLp.bottomMargin = dp(context, 6);
            card.addView(img, imgLp);

            if (!item.thumbUrl.isEmpty()) {
                loadThumb(img, item.thumbUrl);
            }

            TextView t = new TextView(context);
            t.setText(item.title);
            t.setTextColor(pal.primaryText);
            t.setTextSize(13f);
            t.setTypeface(null, Typeface.BOLD);
            t.setMaxLines(2);
            t.setEllipsize(TextUtils.TruncateAt.END);
            card.addView(t);

            if (!item.subtitle.isEmpty()) {
                TextView sub = new TextView(context);
                sub.setText(item.subtitle);
                sub.setTextColor(pal.secondaryText);
                sub.setTextSize(11f);
                sub.setMaxLines(1);
                sub.setEllipsize(TextUtils.TruncateAt.END);
                card.addView(sub);
            }

            card.setOnClickListener(v -> openItem(context, item));
            row.addView(card, cLp);
        }

        LinearLayout.LayoutParams hsLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        );
        hsLp.bottomMargin = dp(context, 14);
        parent.addView(hs, hsLp);
    }

    private static void openItem(Context context, YtmApiClient.YtmItem item) {
        String target = !item.browseId.isEmpty() ? item.browseId : item.playlistId;
        if (!target.isEmpty()) {
            Intent i = new Intent(context, YtmPlaylistActivity.class);
            i.putExtra(YtmPlaylistActivity.EXTRA_BROWSE_ID, target);
            i.putExtra(YtmPlaylistActivity.EXTRA_TITLE, item.title);
            i.putExtra(YtmPlaylistActivity.EXTRA_THUMB_URL, item.thumbUrl);
            context.startActivity(i);
            return;
        }
        if (!item.videoId.isEmpty()) {
            boolean ru = isRu();
            Toast.makeText(context, (ru ? "Включаю: " : "Playing: ") + item.title, Toast.LENGTH_SHORT).show();
            NET_EXEC.execute(() -> YtmTrackStore.playSingleTrack(context, item));
            return;
        }
        Toast.makeText(context, item.title, Toast.LENGTH_SHORT).show();
    }

    private static void showOpenUrlDialog(Context context, Palette pal) {
        boolean ru = isRu();
        EditText input = new EditText(context);
        input.setHint("https://music.youtube.com/playlist?list=...");
        input.setSingleLine(true);

        LinearLayout box = new LinearLayout(context);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(context, 18);
        box.setPadding(pad, dp(context, 10), pad, 0);
        box.addView(input);

        new AlertDialog.Builder(context, pal.dialogTheme)
                .setTitle(ru ? "Открыть плейлист YT Music" : "Open YT Music playlist")
                .setView(box)
                .setPositiveButton(ru ? "Открыть" : "Open", (d, w) -> {
                    String raw = input.getText().toString().trim();
                    if (!raw.isEmpty()) {
                        Intent i = new Intent(context, YtmPlaylistActivity.class);
                        i.putExtra(YtmPlaylistActivity.EXTRA_BROWSE_ID, raw);
                        i.putExtra(YtmPlaylistActivity.EXTRA_TITLE, "YouTube Music");
                        context.startActivity(i);
                    }
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private static void loadThumb(ImageView img, String url) {
        img.setTag(url);
        Bitmap cached = THUMB_CACHE.get(url);
        if (cached != null) {
            img.setImageBitmap(cached);
            return;
        }
        NET_EXEC.execute(() -> {
            try {
                HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
                conn.setConnectTimeout(10000);
                conn.setReadTimeout(10000);
                try (InputStream is = conn.getInputStream()) {
                    Bitmap bmp = BitmapFactory.decodeStream(is);
                    if (bmp != null) {
                        THUMB_CACHE.put(url, bmp);
                        MAIN.post(() -> {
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

    private static TextView makePillButton(Context context, String text, int bgColor, int textColor) {
        TextView tv = new TextView(context);
        tv.setText(text);
        tv.setTextColor(textColor);
        tv.setTextSize(13f);
        tv.setTypeface(null, Typeface.BOLD);
        tv.setGravity(Gravity.CENTER);
        tv.setBackground(roundedBg(bgColor, dp(context, 20)));
        tv.setPadding(dp(context, 14), dp(context, 8), dp(context, 14), dp(context, 8));
        tv.setSingleLine(true);
        return tv;
    }

    private static GradientDrawable roundedBg(int color, int radiusPx) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(radiusPx);
        return d;
    }

    private static boolean isRu() {
        return "ru".equalsIgnoreCase(Locale.getDefault().getLanguage());
    }

    private static int dp(Context context, int v) {
        return (int) (v * context.getResources().getDisplayMetrics().density);
    }

    private static Bitmap createBellBitmap(int sizePx, int color) {
        int s = Math.max(24, sizePx);
        Bitmap bmp = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(color);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(s * 0.085f);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);

        float cx = s * 0.5f;
        Path bell = new Path();
        bell.moveTo(s * 0.22f, s * 0.68f);
        bell.lineTo(s * 0.26f, s * 0.44f);
        bell.cubicTo(s * 0.26f, s * 0.24f, s * 0.36f, s * 0.16f, cx, s * 0.16f);
        bell.cubicTo(s * 0.64f, s * 0.16f, s * 0.74f, s * 0.24f, s * 0.74f, s * 0.44f);
        bell.lineTo(s * 0.78f, s * 0.68f);
        bell.lineTo(s * 0.84f, s * 0.74f);
        bell.lineTo(s * 0.16f, s * 0.74f);
        bell.close();
        c.drawPath(bell, p);

        // Top knob
        c.drawLine(cx, s * 0.10f, cx, s * 0.16f, p);
        // Bottom clapper arc
        RectF clapper = new RectF(s * 0.40f, s * 0.68f, s * 0.60f, s * 0.86f);
        c.drawArc(clapper, 10f, 160f, false, p);
        return bmp;
    }

    private static final class NotifRow {
        final boolean isHeader;
        final String headerTitle;
        final YtmApiClient.YtmNotification notif;

        NotifRow(String headerTitle) {
            this.isHeader = true;
            this.headerTitle = headerTitle;
            this.notif = null;
        }

        NotifRow(YtmApiClient.YtmNotification notif) {
            this.isHeader = false;
            this.headerTitle = "";
            this.notif = notif;
        }
    }

    private static int classifyNotifBucket(String timeText) {
        if (timeText == null || timeText.trim().isEmpty()) return 0;
        String s = timeText.toLowerCase(Locale.US).trim();
        if (s.contains("только") || s.contains("сейчас") || s.contains("сегодня")
                || s.contains("just") || s.contains("today") || s.contains("now")
                || s.contains("сек") || s.contains("sec")
                || s.contains("мин") || s.contains("min")
                || s.contains("час") || s.contains(" ч ") || s.endsWith(" ч")
                || s.contains("hour") || s.contains(" hr")) {
            return 0;
        }
        if (s.contains("вчера") || s.contains("yesterday")) {
            return 1;
        }
        if (s.contains("нед") || s.contains("week") || s.contains(" wk")
                || s.contains("мес") || s.contains("month") || s.contains(" mo")
                || s.contains("год") || s.contains("лет") || s.contains("year") || s.contains(" yr")) {
            return 2;
        }
        if (s.contains("дн") || s.contains("ден") || s.contains("дня") || s.contains("day") || s.contains(" d ")) {
            Matcher m = Pattern.compile("(\\d+)").matcher(s);
            if (m.find()) {
                try {
                    int days = Integer.parseInt(m.group(1));
                    return days <= 6 ? 1 : 2;
                } catch (NumberFormatException ignored) {
                }
            }
            return 1;
        }
        return 2;
    }

    private static String bucketTitle(int bucket, boolean ru) {
        if (bucket == 0) return ru ? "Сегодня" : "Today";
        if (bucket == 1) return ru ? "Эта неделя" : "This week";
        return ru ? "Ранее" : "Older";
    }

    private static void showNotificationsDialog(Context context, Palette pal, TextView bellBadge) {
        boolean ru = isRu();
        if (!YtmAuthStore.isLoggedIn(context)) {
            Toast.makeText(
                    context,
                    ru ? "Войдите в аккаунт Google, чтобы видеть уведомления" : "Sign in to view notifications",
                    Toast.LENGTH_SHORT
            ).show();
            return;
        }
        bellBadge.setVisibility(View.GONE);
        Toast.makeText(context, ru ? "Загрузка уведомлений..." : "Loading notifications...", Toast.LENGTH_SHORT).show();
        NET_EXEC.execute(() -> {
            List<YtmApiClient.YtmNotification> list = null;
            String err = null;
            try {
                list = YtmApiClient.fetchNotifications(context);
            } catch (Exception e) {
                err = e.getMessage();
            }
            final List<YtmApiClient.YtmNotification> fList = list;
            final String fErr = err;
            MAIN_HANDLER.post(() -> {
                if (fErr != null) {
                    Toast.makeText(context, (ru ? "Ошибка: " : "Error: ") + fErr, Toast.LENGTH_SHORT).show();
                    return;
                }
                if (fList == null || fList.isEmpty()) {
                    Toast.makeText(context, ru ? "Уведомлений пока нет" : "No notifications yet", Toast.LENGTH_SHORT).show();
                    return;
                }
                final List<NotifRow> rows = new ArrayList<>(fList.size() + 4);
                int lastBucket = -1;
                for (YtmApiClient.YtmNotification n : fList) {
                    int b = classifyNotifBucket(n.timeText);
                    if (b < lastBucket) b = lastBucket;
                    if (b > lastBucket) {
                        rows.add(new NotifRow(bucketTitle(b, ru)));
                        lastBucket = b;
                    }
                    rows.add(new NotifRow(n));
                }

                BaseAdapter adapter = new BaseAdapter() {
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
                        NotifRow item = rows.get(position);
                        if (item.isHeader) {
                            TextView hdr;
                            if (convertView instanceof TextView) {
                                hdr = (TextView) convertView;
                            } else {
                                hdr = new TextView(context);
                                hdr.setTextColor(pal.secondaryText);
                                hdr.setTextSize(13f);
                                hdr.setTypeface(null, Typeface.BOLD);
                                hdr.setPadding(dp(context, 16), dp(context, 12), dp(context, 16), dp(context, 4));
                            }
                            hdr.setText(item.headerTitle);
                            return hdr;
                        }

                        LinearLayout row;
                        ImageView thumb;
                        TextView titleTv;
                        TextView timeTv;
                        if (convertView instanceof LinearLayout) {
                            row = (LinearLayout) convertView;
                            thumb = (ImageView) row.getChildAt(0);
                            LinearLayout col = (LinearLayout) row.getChildAt(1);
                            titleTv = (TextView) col.getChildAt(0);
                            timeTv = (TextView) col.getChildAt(1);
                        } else {
                            row = new LinearLayout(context);
                            row.setOrientation(LinearLayout.HORIZONTAL);
                            row.setGravity(Gravity.CENTER_VERTICAL);
                            row.setPadding(dp(context, 16), dp(context, 10), dp(context, 16), dp(context, 10));

                            thumb = new ImageView(context);
                            thumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
                            thumb.setBackground(roundedBg(pal.pillBg, dp(context, 8)));
                            thumb.setClipToOutline(true);
                            LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(dp(context, 48), dp(context, 48));
                            tLp.rightMargin = dp(context, 12);
                            row.addView(thumb, tLp);

                            LinearLayout col = new LinearLayout(context);
                            col.setOrientation(LinearLayout.VERTICAL);

                            titleTv = new TextView(context);
                            titleTv.setTextColor(pal.primaryText);
                            titleTv.setTextSize(14f);
                            titleTv.setMaxLines(2);
                            titleTv.setEllipsize(TextUtils.TruncateAt.END);
                            col.addView(titleTv);

                            timeTv = new TextView(context);
                            timeTv.setTextColor(pal.secondaryText);
                            timeTv.setTextSize(12f);
                            timeTv.setSingleLine(true);
                            col.addView(timeTv);

                            row.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                        }

                        YtmApiClient.YtmNotification n = item.notif;
                        titleTv.setText(n.title);
                        titleTv.setTypeface(null, n.read ? Typeface.NORMAL : Typeface.BOLD);
                        timeTv.setText(n.timeText);
                        loadThumb(thumb, n.thumbUrl);
                        return row;
                    }
                };
                new AlertDialog.Builder(context, pal.dialogTheme)
                        .setTitle(ru ? "Уведомления" : "Notifications")
                        .setAdapter(adapter, (d, which) -> {
                            if (which < 0 || which >= rows.size()) return;
                            NotifRow row = rows.get(which);
                            if (row.isHeader || row.notif == null) return;
                            YtmApiClient.YtmNotification n = row.notif;
                            if (!n.browseId.isEmpty()) {
                                Intent i = new Intent(context, YtmPlaylistActivity.class);
                                i.putExtra(YtmPlaylistActivity.EXTRA_BROWSE_ID, n.browseId);
                                i.putExtra(YtmPlaylistActivity.EXTRA_TITLE, n.title);
                                i.putExtra(YtmPlaylistActivity.EXTRA_THUMB_URL, n.thumbUrl);
                                context.startActivity(i);
                            } else if (!n.videoId.isEmpty()) {
                                YtmApiClient.YtmItem track = new YtmApiClient.YtmItem(
                                        n.title, "YouTube Music", "", "", n.videoId, n.thumbUrl);
                                Toast.makeText(context, ru ? "Запускаю трек..." : "Starting track...", Toast.LENGTH_SHORT).show();
                                NET_EXEC.execute(() -> YtmTrackStore.playSingleTrack(context, track));
                            }
                        })
                        .show();
            });
        });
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

    public static void showUnifiedSearchDialog(Context context) {
        if (context == null) return;
        boolean ru = isRu();
        Palette pal = new Palette(isDarkMode(context));

        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(context, 16), dp(context, 12), dp(context, 16), dp(context, 8));

        LinearLayout searchBar = new LinearLayout(context);
        searchBar.setOrientation(LinearLayout.HORIZONTAL);
        searchBar.setGravity(Gravity.CENTER_VERTICAL);

        EditText queryInput = new EditText(context);
        queryInput.setHint(ru ? "Трек, исполнитель, альбом..." : "Track, artist, album...");
        queryInput.setTextColor(pal.primaryText);
        queryInput.setHintTextColor(pal.secondaryText);
        queryInput.setSingleLine(true);
        queryInput.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        queryInput.setBackground(roundedBg(pal.pillBg, dp(context, 12)));
        queryInput.setPadding(dp(context, 12), dp(context, 10), dp(context, 12), dp(context, 10));
        LinearLayout.LayoutParams qLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        qLp.rightMargin = dp(context, 8);
        searchBar.addView(queryInput, qLp);

        TextView goBtn = makePillButton(context, ru ? "Найти" : "Search", pal.activeChipBg, pal.activeChipText);
        searchBar.addView(goBtn);
        root.addView(searchBar);

        LinearLayout modeRow = new LinearLayout(context);
        modeRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams mLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        mLp.topMargin = dp(context, 10);
        mLp.bottomMargin = dp(context, 8);

        TextView tabYtm = makePillButton(context, "YouTube Music", pal.activeChipBg, pal.activeChipText);
        LinearLayout.LayoutParams t1Lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        t1Lp.rightMargin = dp(context, 8);
        modeRow.addView(tabYtm, t1Lp);

        TextView tabLocal = makePillButton(context, ru ? "Моя музыка" : "My Music", pal.chipBg, pal.primaryText);
        LinearLayout.LayoutParams t2Lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        modeRow.addView(tabLocal, t2Lp);
        root.addView(modeRow, mLp);

        TextView statusTv = new TextView(context);
        statusTv.setTextColor(pal.secondaryText);
        statusTv.setTextSize(13f);
        statusTv.setGravity(Gravity.CENTER);
        statusTv.setPadding(dp(context, 8), dp(context, 16), dp(context, 8), dp(context, 16));
        statusTv.setText(ru ? "Введите запрос для поиска" : "Enter a search query");
        root.addView(statusTv);

        ListView listView = new ListView(context);
        listView.setDividerHeight(0);
        listView.setVisibility(View.GONE);
        root.addView(listView, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(context, 340)));

        final boolean[] useYtm = {true};
        final List<YtmApiClient.YtmItem> ytmResults = new ArrayList<>();
        final List<LocalTrack> localResults = new ArrayList<>();
        final int[] searchSeq = {0};

        BaseAdapter adapter = new BaseAdapter() {
            @Override
            public int getCount() {
                return useYtm[0] ? ytmResults.size() : localResults.size();
            }

            @Override
            public Object getItem(int position) {
                return useYtm[0] ? ytmResults.get(position) : localResults.get(position);
            }

            @Override
            public long getItemId(int position) {
                return position;
            }

            @Override
            public View getView(int position, View convertView, ViewGroup parent) {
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
                    row = new LinearLayout(context);
                    row.setOrientation(LinearLayout.HORIZONTAL);
                    row.setGravity(Gravity.CENTER_VERTICAL);
                    row.setPadding(dp(context, 4), dp(context, 8), dp(context, 4), dp(context, 8));

                    thumb = new ImageView(context);
                    thumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
                    thumb.setBackground(roundedBg(pal.pillBg, dp(context, 8)));
                    thumb.setClipToOutline(true);
                    LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(dp(context, 46), dp(context, 46));
                    tLp.rightMargin = dp(context, 12);
                    row.addView(thumb, tLp);

                    LinearLayout col = new LinearLayout(context);
                    col.setOrientation(LinearLayout.VERTICAL);

                    titleTv = new TextView(context);
                    titleTv.setTextColor(pal.primaryText);
                    titleTv.setTextSize(14f);
                    titleTv.setMaxLines(1);
                    titleTv.setEllipsize(TextUtils.TruncateAt.END);
                    col.addView(titleTv);

                    subTv = new TextView(context);
                    subTv.setTextColor(pal.secondaryText);
                    subTv.setTextSize(12f);
                    subTv.setMaxLines(1);
                    subTv.setEllipsize(TextUtils.TruncateAt.END);
                    col.addView(subTv);

                    row.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                }

                if (useYtm[0]) {
                    YtmApiClient.YtmItem item = ytmResults.get(position);
                    thumb.setVisibility(View.VISIBLE);
                    titleTv.setText(item.title);
                    subTv.setText(item.subtitle);
                    loadThumb(thumb, item.thumbUrl);
                } else {
                    LocalTrack lt = localResults.get(position);
                    thumb.setVisibility(View.GONE);
                    titleTv.setText(lt.title);
                    String sub = lt.artist;
                    if (!lt.album.isEmpty()) {
                        sub = sub.isEmpty() ? lt.album : (sub + " / " + lt.album);
                    }
                    subTv.setText(sub);
                }
                return row;
            }
        };
        listView.setAdapter(adapter);

        Runnable runSearch = () -> {
            final String q = queryInput.getText().toString().trim();
            final boolean isYtmMode = useYtm[0];
            if (isYtmMode && q.isEmpty()) {
                ytmResults.clear();
                adapter.notifyDataSetChanged();
                listView.setVisibility(View.GONE);
                statusTv.setVisibility(View.VISIBLE);
                statusTv.setText(ru ? "Введите запрос для поиска в YouTube Music" : "Enter a query to search YouTube Music");
                return;
            }
            final int seq = ++searchSeq[0];
            statusTv.setVisibility(View.VISIBLE);
            statusTv.setText(ru ? "Поиск..." : "Searching...");
            listView.setVisibility(View.GONE);

            NET_EXEC.execute(() -> {
                if (isYtmMode) {
                    List<YtmApiClient.YtmItem> found = new ArrayList<>();
                    String err = null;
                    try {
                        found = YtmApiClient.search(context, q);
                    } catch (Exception e) {
                        err = e.getMessage();
                    }
                    final List<YtmApiClient.YtmItem> fFound = found;
                    final String fErr = err;
                    MAIN_HANDLER.post(() -> {
                        if (seq != searchSeq[0] || !useYtm[0]) return;
                        ytmResults.clear();
                        if (fFound != null) ytmResults.addAll(fFound);
                        adapter.notifyDataSetChanged();
                        if (fErr != null) {
                            statusTv.setVisibility(View.VISIBLE);
                            statusTv.setText((ru ? "Ошибка: " : "Error: ") + fErr);
                            listView.setVisibility(View.GONE);
                        } else if (ytmResults.isEmpty()) {
                            statusTv.setVisibility(View.VISIBLE);
                            statusTv.setText(ru ? "Ничего не найдено" : "Nothing found");
                            listView.setVisibility(View.GONE);
                        } else {
                            statusTv.setVisibility(View.GONE);
                            listView.setVisibility(View.VISIBLE);
                        }
                    });
                } else {
                    List<LocalTrack> found = queryLocalTracks(context, q);
                    MAIN_HANDLER.post(() -> {
                        if (seq != searchSeq[0] || useYtm[0]) return;
                        localResults.clear();
                        localResults.addAll(found);
                        adapter.notifyDataSetChanged();
                        if (localResults.isEmpty()) {
                            statusTv.setVisibility(View.VISIBLE);
                            statusTv.setText(ru ? "Локальные треки не найдены" : "No local tracks found");
                            listView.setVisibility(View.GONE);
                        } else {
                            statusTv.setVisibility(View.GONE);
                            listView.setVisibility(View.VISIBLE);
                        }
                    });
                }
            });
        };

        Runnable updateTabs = () -> {
            if (useYtm[0]) {
                tabYtm.setBackground(roundedBg(pal.activeChipBg, dp(context, 20)));
                tabYtm.setTextColor(pal.activeChipText);
                tabLocal.setBackground(roundedBg(pal.chipBg, dp(context, 20)));
                tabLocal.setTextColor(pal.primaryText);
            } else {
                tabLocal.setBackground(roundedBg(pal.activeChipBg, dp(context, 20)));
                tabLocal.setTextColor(pal.activeChipText);
                tabYtm.setBackground(roundedBg(pal.chipBg, dp(context, 20)));
                tabYtm.setTextColor(pal.primaryText);
            }
            runSearch.run();
        };

        tabYtm.setOnClickListener(v -> {
            if (!useYtm[0]) {
                useYtm[0] = true;
                updateTabs.run();
            }
        });
        tabLocal.setOnClickListener(v -> {
            if (useYtm[0]) {
                useYtm[0] = false;
                updateTabs.run();
            }
        });
        goBtn.setOnClickListener(v -> runSearch.run());
        queryInput.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEARCH || actionId == EditorInfo.IME_ACTION_DONE) {
                runSearch.run();
                return true;
            }
            return false;
        });

        AlertDialog dlg = new AlertDialog.Builder(context, pal.dialogTheme)
                .setTitle(ru ? "Поиск" : "Search")
                .setView(root)
                .setNegativeButton(android.R.string.cancel, null)
                .create();

        listView.setOnItemClickListener((parent, view, position, id) -> {
            if (useYtm[0]) {
                if (position >= 0 && position < ytmResults.size()) {
                    YtmApiClient.YtmItem item = ytmResults.get(position);
                    dlg.dismiss();
                    openItem(context, item);
                }
            } else {
                if (position >= 0 && position < localResults.size()) {
                    dlg.dismiss();
                    playLocalTracks(context, localResults, position);
                }
            }
        });

        dlg.show();
    }

    private static List<LocalTrack> queryLocalTracks(Context context, String q) {
        List<LocalTrack> out = new ArrayList<>();
        try {
            Uri uri = Uri.parse("content://" + context.getPackageName() + "/audio/media/all");
            String selection = "(source_id IS NULL OR source_id NOT LIKE 'ytm:%')";
            String[] args = null;
            if (q != null && !q.isEmpty()) {
                selection += " AND (title LIKE ? OR artist LIKE ? OR album LIKE ?)";
                String like = "%" + q + "%";
                args = new String[]{like, like, like};
            }
            try (Cursor c = context.getContentResolver().query(
                    uri,
                    new String[]{"_id", "title", "artist", "album"},
                    selection,
                    args,
                    "title COLLATE NOCASE ASC LIMIT 100"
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

    private static void playLocalTracks(Context context, List<LocalTrack> tracks, int startIndex) {
        if (context == null || tracks == null || tracks.isEmpty()) return;
        Context app = context.getApplicationContext();
        long[] ids = new long[tracks.size()];
        for (int i = 0; i < tracks.size(); i++) {
            ids[i] = tracks.get(i).id;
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
}
