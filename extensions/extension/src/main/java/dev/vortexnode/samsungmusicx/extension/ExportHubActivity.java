package dev.vortexnode.samsungmusicx.extension;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;

import java.io.OutputStream;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class ExportHubActivity extends Activity {

    private static final int REQ_CREATE_DOC = 4208;

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private AlertDialog activeDialog;

    private int selectedSource = MusicExporter.SOURCE_PLAYLIST;
    private int selectedFormat = MusicExporter.FORMAT_M3U8;
    private long selectedPlaylistId = -1L;
    private String selectedExportName = "SamsungMusicX_Export";
    private List<MusicExporter.ExportItem> cachedItems;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        showSourceDialog();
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

    private void showSourceDialog() {
        boolean ru = isRu();
        String title = ru ? "Экспорт SamsungMusicX" : "SamsungMusicX Export Hub";
        String[] options = ru
                ? new String[]{
                        "Плейлист",
                        "Избранные треки (Лайки)",
                        "Избранные альбомы",
                        "Очередь воспроизведения"
                }
                : new String[]{
                        "Playlist",
                        "Favorite tracks (Likes)",
                        "Favorite albums",
                        "Playback queue"
                };

        AlertDialog.Builder builder = new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert);
        builder.setTitle(title);
        builder.setItems(options, (dialog, which) -> {
            selectedSource = which;
            if (which == MusicExporter.SOURCE_PLAYLIST) {
                loadAndPickPlaylist();
            } else {
                if (which == MusicExporter.SOURCE_FAVORITE_TRACKS) {
                    selectedExportName = "SamsungMusicX_Favorites";
                } else if (which == MusicExporter.SOURCE_FAVORITE_ALBUMS) {
                    selectedExportName = "SamsungMusicX_FavoriteAlbums";
                } else {
                    selectedExportName = "SamsungMusicX_Queue";
                }
                showFormatDialog();
            }
        });
        builder.setNegativeButton(android.R.string.cancel, (d, w) -> finish());
        builder.setOnCancelListener(d -> finish());
        activeDialog = builder.show();
    }

    private void loadAndPickPlaylist() {
        boolean ru = isRu();
        executor.execute(() -> {
            List<MusicExporter.PlaylistInfo> playlists = MusicExporter.loadPlaylists(this);
            mainHandler.post(() -> {
                if (playlists.isEmpty()) {
                    Toast.makeText(
                            this,
                            ru ? "Плейлисты не найдены" : "No playlists found",
                            Toast.LENGTH_LONG
                    ).show();
                    finish();
                    return;
                }
                String[] names = new String[playlists.size()];
                for (int i = 0; i < playlists.size(); i++) {
                    names[i] = playlists.get(i).name;
                }
                AlertDialog.Builder builder = new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert);
                builder.setTitle(ru ? "Выберите плейлист" : "Select playlist");
                builder.setItems(names, (d, which) -> {
                    MusicExporter.PlaylistInfo chosen = playlists.get(which);
                    selectedPlaylistId = chosen.id;
                    selectedExportName = sanitizeFileName(chosen.name);
                    showFormatDialog();
                });
                builder.setNegativeButton(android.R.string.cancel, (d, w) -> finish());
                builder.setOnCancelListener(d -> finish());
                activeDialog = builder.show();
            });
        });
    }

    private void showFormatDialog() {
        boolean ru = isRu();
        String[] formats = new String[]{
                "M3U8 (.m3u8)",
                "JSON (.json)",
                "CSV (.csv)",
                "Samsung Music (.smpl)",
                "TXT (.txt)"
        };

        AlertDialog.Builder builder = new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert);
        builder.setTitle(ru ? "Формат файла" : "Export format");
        builder.setItems(formats, (d, which) -> {
            selectedFormat = which;
            prepareItemsAndLaunchSaver();
        });
        builder.setNegativeButton(android.R.string.cancel, (d, w) -> finish());
        builder.setOnCancelListener(d -> finish());
        activeDialog = builder.show();
    }

    private void prepareItemsAndLaunchSaver() {
        boolean ru = isRu();
        AlertDialog progress = new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle(ru ? "Подготовка..." : "Preparing...")
                .setMessage(ru ? "Собираю треки для экспорта" : "Collecting items for export")
                .setCancelable(false)
                .show();
        activeDialog = progress;

        executor.execute(() -> {
            List<MusicExporter.ExportItem> items;
            if (selectedSource == MusicExporter.SOURCE_PLAYLIST) {
                items = MusicExporter.loadPlaylistTracks(this, selectedPlaylistId);
            } else if (selectedSource == MusicExporter.SOURCE_FAVORITE_TRACKS) {
                items = MusicExporter.loadFavoriteTracks(this);
            } else if (selectedSource == MusicExporter.SOURCE_FAVORITE_ALBUMS) {
                boolean expandTracks = selectedFormat == MusicExporter.FORMAT_M3U8
                        || selectedFormat == MusicExporter.FORMAT_SMPL;
                items = MusicExporter.loadFavoriteAlbums(this, expandTracks);
            } else {
                items = MusicExporter.loadQueueTracks(this);
            }

            mainHandler.post(() -> {
                if (progress.isShowing()) progress.dismiss();
                if (items == null || items.isEmpty()) {
                    Toast.makeText(
                            this,
                            ru ? "Нет записей для экспорта" : "Nothing to export",
                            Toast.LENGTH_LONG
                    ).show();
                    finish();
                    return;
                }
                cachedItems = items;
                String fileName = selectedExportName + MusicExporter.extensionForFormat(selectedFormat);
                Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
                intent.addCategory(Intent.CATEGORY_OPENABLE);
                intent.setType("application/octet-stream");
                intent.putExtra(Intent.EXTRA_TITLE, fileName);
                startActivityForResult(intent, REQ_CREATE_DOC);
            });
        });
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQ_CREATE_DOC || resultCode != RESULT_OK || data == null || data.getData() == null) {
            finish();
            return;
        }
        Uri uri = data.getData();
        boolean ru = isRu();
        List<MusicExporter.ExportItem> items = cachedItems;
        if (items == null) {
            finish();
            return;
        }

        executor.execute(() -> {
            try {
                byte[] bytes = MusicExporter.format(selectedExportName, items, selectedFormat);
                try (OutputStream out = getContentResolver().openOutputStream(uri)) {
                    if (out == null) {
                        throw new IllegalStateException("Cannot open output stream");
                    }
                    out.write(bytes);
                    out.flush();
                }
                mainHandler.post(() -> showSuccessDialog(items.size()));
            } catch (Exception e) {
                mainHandler.post(() -> {
                    Toast.makeText(
                            this,
                            (ru ? "Ошибка сохранения: " : "Save error: ") + e.getMessage(),
                            Toast.LENGTH_LONG
                    ).show();
                    finish();
                });
            }
        });
    }

    private void showSuccessDialog(int count) {
        boolean ru = isRu();
        String msg = ru
                ? "Экспортировано записей: " + count + "\nФормат: " + MusicExporter.extensionForFormat(selectedFormat)
                : "Exported items: " + count + "\nFormat: " + MusicExporter.extensionForFormat(selectedFormat);

        AlertDialog.Builder builder = new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert);
        builder.setTitle(ru ? "Экспорт завершён" : "Export complete");
        builder.setMessage(msg);
        builder.setPositiveButton(android.R.string.ok, (d, w) -> finish());
        builder.setOnCancelListener(d -> finish());
        activeDialog = builder.show();
    }

    private static String sanitizeFileName(String raw) {
        if (raw == null || raw.trim().isEmpty()) return "SamsungMusicX_Export";
        String cleaned = raw.trim().replaceAll("[\\\\/:*?\"<>|]+", "_");
        return cleaned.isEmpty() ? "SamsungMusicX_Export" : cleaned;
    }
}
