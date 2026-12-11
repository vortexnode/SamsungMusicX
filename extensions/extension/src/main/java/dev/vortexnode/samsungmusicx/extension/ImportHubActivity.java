package dev.vortexnode.samsungmusicx.extension;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.OpenableColumns;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Toast;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class ImportHubActivity extends Activity {

    private static final int REQ_OPEN_DOCS = 4107;

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private int selectedTarget = MusicImporter.TARGET_PLAYLIST;
    private AlertDialog activeDialog;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        showTargetDialog();
    }

    @Override
    protected void onDestroy() {
        if (activeDialog != null && activeDialog.isShowing()) {
            activeDialog.dismiss();
        }
        executor.shutdownNow();
        super.onDestroy();
    }

    private boolean isRu() {
        return "ru".equalsIgnoreCase(Locale.getDefault().getLanguage());
    }

    private void showTargetDialog() {
        boolean ru = isRu();
        String title = ru ? "Импорт SamsungMusicX" : "SamsungMusicX Import Hub";
        String[] options = ru
                ? new String[]{
                        "Новый плейлист",
                        "Избранные треки (Лайки)",
                        "Избранные альбомы",
                        "Очередь воспроизведения"
                }
                : new String[]{
                        "New playlist",
                        "Favorite tracks (Likes)",
                        "Favorite albums",
                        "Playback queue"
                };

        AlertDialog.Builder builder = new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert);
        builder.setTitle(title);
        builder.setItems(options, (dialog, which) -> {
            selectedTarget = which;
            launchFilePicker();
        });
        builder.setNegativeButton(android.R.string.cancel, (d, w) -> finish());
        builder.setOnCancelListener(d -> finish());
        activeDialog = builder.show();
    }

    private void launchFilePicker() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
        startActivityForResult(intent, REQ_OPEN_DOCS);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQ_OPEN_DOCS || resultCode != RESULT_OK || data == null) {
            finish();
            return;
        }

        List<Uri> uris = new ArrayList<>();
        ClipData clip = data.getClipData();
        if (clip != null) {
            for (int i = 0; i < clip.getItemCount(); i++) {
                Uri u = clip.getItemAt(i).getUri();
                if (u != null) uris.add(u);
            }
        } else if (data.getData() != null) {
            uris.add(data.getData());
        }

        if (uris.isEmpty()) {
            finish();
            return;
        }

        if (selectedTarget == MusicImporter.TARGET_PLAYLIST && uris.size() == 1) {
            promptPlaylistNameAndRun(uris.get(0));
        } else {
            runImport(uris, null);
        }
    }

    private void promptPlaylistNameAndRun(Uri singleUri) {
        boolean ru = isRu();
        String defaultName = stripExt(queryFileName(singleUri));

        EditText input = new EditText(this);
        input.setText(defaultName);
        input.setSelection(defaultName.length());
        input.setSingleLine(true);

        LinearLayout container = new LinearLayout(this);
        container.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) (20 * getResources().getDisplayMetrics().density);
        container.setPadding(pad, pad / 2, pad, 0);
        container.addView(input);

        AlertDialog.Builder builder = new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert);
        builder.setTitle(ru ? "Название плейлиста" : "Playlist name");
        builder.setView(container);
        builder.setPositiveButton(ru ? "Импортировать" : "Import", (d, w) -> {
            String customName = input.getText().toString().trim();
            List<Uri> list = new ArrayList<>();
            list.add(singleUri);
            runImport(list, customName.isEmpty() ? defaultName : customName);
        });
        builder.setNegativeButton(android.R.string.cancel, (d, w) -> finish());
        builder.setOnCancelListener(d -> finish());
        activeDialog = builder.show();
    }

    private void runImport(List<Uri> uris, String customPlaylistName) {
        boolean ru = isRu();
        AlertDialog progress = new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle(ru ? "Импорт..." : "Importing...")
                .setMessage(ru ? "Читаю файлы и ищу совпадения в медиатеке" : "Parsing files and matching library tracks")
                .setCancelable(false)
                .show();
        activeDialog = progress;

        executor.execute(() -> {
            int totalEntries = 0;
            int matchedCount = 0;
            int importedCount = 0;
            Set<String> unmatched = new LinkedHashSet<>();

            try {
                if (selectedTarget == MusicImporter.TARGET_PLAYLIST) {
                    for (Uri uri : uris) {
                        String fileName = queryFileName(uri);
                        try (InputStream in = getContentResolver().openInputStream(uri)) {
                            if (in == null) continue;
                            ImportParser.ParseResult parsed = ImportParser.parse(in, fileName);
                            totalEntries += parsed.entries.size();
                            TrackMatcher.MatchResult mr = TrackMatcher.matchTracks(this, parsed.entries);
                            matchedCount += mr.matchedTrackIds.size();
                            unmatched.addAll(mr.unmatchedLabels);
                            String plName = (customPlaylistName != null && uris.size() == 1)
                                    ? customPlaylistName
                                    : parsed.suggestedName;
                            importedCount += MusicImporter.importPlaylist(this, plName, mr.matchedTrackIds);
                        }
                    }
                } else {
                    List<ImportParser.ParsedEntry> allEntries = new ArrayList<>();
                    for (Uri uri : uris) {
                        String fileName = queryFileName(uri);
                        try (InputStream in = getContentResolver().openInputStream(uri)) {
                            if (in == null) continue;
                            ImportParser.ParseResult parsed = ImportParser.parse(in, fileName);
                            allEntries.addAll(parsed.entries);
                        }
                    }
                    totalEntries = allEntries.size();

                    if (selectedTarget == MusicImporter.TARGET_FAVORITE_ALBUMS) {
                        TrackMatcher.MatchResult mr = TrackMatcher.matchAlbums(this, allEntries);
                        matchedCount = mr.matchedAlbums.size();
                        unmatched.addAll(mr.unmatchedLabels);
                        importedCount = MusicImporter.importFavoriteAlbums(this, mr.matchedAlbums);
                    } else {
                        TrackMatcher.MatchResult mr = TrackMatcher.matchTracks(this, allEntries);
                        matchedCount = mr.matchedTrackIds.size();
                        unmatched.addAll(mr.unmatchedLabels);
                        if (selectedTarget == MusicImporter.TARGET_FAVORITE_TRACKS) {
                            importedCount = MusicImporter.importFavoriteTracks(this, mr.matchedTrackIds);
                        } else if (selectedTarget == MusicImporter.TARGET_QUEUE) {
                            importedCount = MusicImporter.importQueue(this, mr.matchedTrackIds);
                        }
                    }
                }
            } catch (Exception e) {
                mainHandler.post(() -> {
                    if (progress.isShowing()) progress.dismiss();
                    Toast.makeText(this, "Error: " + e.getMessage(), Toast.LENGTH_LONG).show();
                    finish();
                });
                return;
            }

            final int fTotal = totalEntries;
            final int fMatched = matchedCount;
            final int fImported = importedCount;
            final List<String> fUnmatched = new ArrayList<>(unmatched);

            mainHandler.post(() -> {
                if (progress.isShowing()) progress.dismiss();
                showSummaryDialog(fTotal, fMatched, fImported, fUnmatched);
            });
        });
    }

    private void showSummaryDialog(int total, int matched, int imported, List<String> unmatched) {
        boolean ru = isRu();
        StringBuilder sb = new StringBuilder();
        if (ru) {
            sb.append("Всего записей в файле: ").append(total).append('\n');
            sb.append("Найдено в медиатеке: ").append(matched).append('\n');
            sb.append("Импортировано: ").append(imported).append('\n');
            sb.append("Не найдено: ").append(unmatched.size());
        } else {
            sb.append("Total entries parsed: ").append(total).append('\n');
            sb.append("Matched in library: ").append(matched).append('\n');
            sb.append("Imported: ").append(imported).append('\n');
            sb.append("Unmatched: ").append(unmatched.size());
        }

        if (!unmatched.isEmpty()) {
            sb.append("\n\n");
            sb.append(ru ? "Ненайденные:" : "Unmatched:");
            int limit = Math.min(unmatched.size(), 40);
            for (int i = 0; i < limit; i++) {
                sb.append("\n- ").append(unmatched.get(i));
            }
            if (unmatched.size() > limit) {
                sb.append("\n... (+").append(unmatched.size() - limit).append(')');
            }
        }

        AlertDialog.Builder builder = new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert);
        builder.setTitle(ru ? "Результат импорта" : "Import Summary");
        builder.setMessage(sb.toString());
        builder.setPositiveButton(android.R.string.ok, (d, w) -> finish());
        if (!unmatched.isEmpty()) {
            builder.setNeutralButton(ru ? "Копировать список" : "Copy unmatched", (d, w) -> {
                ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                if (cm != null) {
                    StringBuilder all = new StringBuilder();
                    for (String item : unmatched) {
                        all.append(item).append('\n');
                    }
                    cm.setPrimaryClip(ClipData.newPlainText("Unmatched", all.toString()));
                    Toast.makeText(this, ru ? "Скопировано" : "Copied", Toast.LENGTH_SHORT).show();
                }
                finish();
            });
        }
        builder.setOnCancelListener(d -> finish());
        activeDialog = builder.show();
    }

    private String queryFileName(Uri uri) {
        String name = null;
        try (Cursor c = getContentResolver().query(uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (c != null && c.moveToFirst()) {
                int idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (idx >= 0) name = c.getString(idx);
            }
        } catch (Exception ignored) {
        }
        if (name == null || name.isEmpty()) {
            String last = uri.getLastPathSegment();
            name = last != null ? last : "import.m3u";
        }
        return name;
    }

    private static String stripExt(String name) {
        int dot = name.lastIndexOf('.');
        return dot > 0 ? name.substring(0, dot) : name;
    }
}
