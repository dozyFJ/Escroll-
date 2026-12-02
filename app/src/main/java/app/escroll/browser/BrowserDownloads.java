package app.escroll.browser;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.DownloadManager;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.Environment;
import android.webkit.URLUtil;
import android.widget.Toast;

import java.io.IOException;
import java.io.InputStream;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

final class BrowserDownloads {
    private static final String APK = "application/vnd.android.package-archive";
    private final Activity activity;
    private final SharedPreferences preferences;
    private final DownloadManager manager;
    private final Set<String> privateIds = new HashSet<>();

    BrowserDownloads(Activity activity) {
        this.activity = activity;
        preferences = activity.getSharedPreferences("browser_downloads", Activity.MODE_PRIVATE);
        manager = activity.getSystemService(DownloadManager.class);
    }

    void request(String url, String agent, String disposition, String mime, boolean privateTab) {
        Uri source = Uri.parse(url);
        if (manager == null || !Address.isWebUrl(url) || source.getHost() == null) {
            toast("Этот тип загрузки не поддерживается");
            return;
        }
        String title = URLUtil.guessFileName(url, disposition, mime).replaceAll("[\\p{Cntrl}/\\\\]", "_");
        String message = title + "\nИсточник: " + source.getHost();
        if (!"https".equalsIgnoreCase(source.getScheme())) message += "\nСоединение с сайтом не зашифровано.";
        if (privateTab) message += "\nAndroid сохранит файл после закрытия приватной вкладки.";
        new AlertDialog.Builder(activity).setTitle("Скачать файл?")
                .setMessage(message).setNegativeButton("Отмена", null)
                .setPositiveButton("Скачать", (dialog, which) -> enqueue(source, title, agent, mime, privateTab))
                .show();
    }

    private void enqueue(Uri source, String title, String agent, String mime, boolean privateTab) {
        try {
            DownloadManager.Request request = new DownloadManager.Request(source).setTitle(title)
                    .setDestinationInExternalFilesDir(activity, Environment.DIRECTORY_DOWNLOADS,
                            UUID.randomUUID() + "-" + title)
                    .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE);
            if (mime != null && !mime.isEmpty()) request.setMimeType(mime);
            if (agent != null && !agent.isEmpty()) request.addRequestHeader("User-Agent", agent);
            String id = Long.toString(manager.enqueue(request));
            if (privateTab) privateIds.add(id);
            else {
                Set<String> ids = new HashSet<>(preferences.getStringSet("ids", java.util.Collections.emptySet()));
                ids.add(id);
                preferences.edit().putStringSet("ids", ids).apply();
            }
            toast("Загрузка началась. Статус можно посмотреть в меню «Загрузки».");
        } catch (IllegalArgumentException | IllegalStateException | SecurityException error) {
            toast("Не удалось начать загрузку");
        }
    }

    void show(boolean privateTab) {
        if (manager == null) return;
        Set<String> ids = privateTab ? privateIds
                : preferences.getStringSet("ids", java.util.Collections.emptySet());
        ArrayList<Download> files = new ArrayList<>();
        if (!ids.isEmpty()) {
            long[] filter = ids.stream().mapToLong(Long::parseLong).toArray();
            try (Cursor cursor = manager.query(new DownloadManager.Query().setFilterById(filter))) {
                while (cursor != null && cursor.moveToNext()) {
                    files.add(new Download(cursor.getLong(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_ID)),
                            cursor.getString(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_TITLE)),
                            cursor.getString(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_LOCAL_URI)),
                            cursor.getInt(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))));
                }
            }
        }
        String[] labels = files.stream().map(file -> file.name + " · " + file.statusLabel()).toArray(String[]::new);
        AlertDialog.Builder dialog = new AlertDialog.Builder(activity).setTitle("Загрузки").setNegativeButton("Готово", null);
        if (files.isEmpty()) dialog.setMessage("Скачанных файлов пока нет");
        else dialog.setItems(labels, (ignored, index) -> inspect(files.get(index)));
        dialog.show();
    }

    private void inspect(Download file) {
        if (file.status != DownloadManager.STATUS_SUCCESSFUL) {
            toast(file.statusLabel());
            return;
        }
        Uri uri = manager.getUriForDownloadedFile(file.id);
        if (uri == null) {
            toast("Файл недоступен");
            return;
        }
        String mime = manager.getMimeTypeForDownloadedFile(file.id);
        toast("Проверяю файл…");
        new Thread(() -> {
            try {
                String fingerprint;
                boolean zip;
                boolean elf;
                boolean windows;
                try (InputStream input = activity.getContentResolver().openInputStream(uri)) {
                    if (input == null) throw new IOException("Missing download");
                    MessageDigest hash = MessageDigest.getInstance("SHA-256");
                    try (DigestInputStream stream = new DigestInputStream(input, hash)) {
                        byte[] header = new byte[4];
                        int length = 0;
                        while (length < header.length) {
                            int count = stream.read(header, length, header.length - length);
                            if (count < 0) break;
                            length += count;
                        }
                        if (length == 0) throw new IOException("Empty download");
                        zip = length == 4 && header[0] == 'P' && header[1] == 'K'
                                && ((header[2] == 3 && header[3] == 4)
                                || (header[2] == 5 && header[3] == 6));
                        elf = length == 4 && header[0] == 127 && header[1] == 'E'
                                && header[2] == 'L' && header[3] == 'F';
                        windows = length >= 2 && header[0] == 'M' && header[1] == 'Z';
                        byte[] buffer = new byte[32768];
                        while (stream.read(buffer) != -1) {}
                    }
                    StringBuilder hex = new StringBuilder(64);
                    for (byte value : hash.digest()) hex.append(String.format(Locale.ROOT, "%02x", value & 255));
                    fingerprint = hex.toString();
                }
                boolean apk = file.name.toLowerCase(Locale.ROOT).endsWith(".apk") || APK.equals(mime);
                Uri local = file.localUri == null ? Uri.EMPTY : Uri.parse(file.localUri);
                String path = local.getPath();
                boolean mismatch = apk && (!zip || !"file".equals(local.getScheme()) || path == null
                        || activity.getPackageManager().getPackageArchiveInfo(
                                path, PackageManager.GET_SIGNING_CERTIFICATES) == null);
                boolean risky = apk || zip || elf || windows || file.name.toLowerCase(Locale.ROOT)
                        .matches(".*\\.(exe|msi|bat|cmd|sh|js|jar|scr|rar|7z|zip)");
                activity.runOnUiThread(() -> showInspection(file.name, uri, mime, apk, fingerprint, mismatch, risky));
            } catch (IOException | NoSuchAlgorithmException | SecurityException error) {
                activity.runOnUiThread(() -> toast("Не удалось проверить файл"));
            }
        }, "Escroll download inspection").start();
    }

    private void showInspection(String title, Uri uri, String mime, boolean apk, String hash, boolean mismatch, boolean risky) {
        if (activity.isFinishing() || activity.isDestroyed()) return;
        AlertDialog.Builder result = new AlertDialog.Builder(activity)
                .setTitle(mismatch ? "Android не распознал APK" : risky ? "Проверь источник файла" : "Файл доступен")
                .setMessage(title + "\n\nSHA-256: " + hash
                        + "\n\nЭто локальная проверка формата и контрольной суммы. Проверка на вирусы не выполнялась.")
                .setNegativeButton("Закрыть", null);
        if (!mismatch) result.setPositiveButton(risky ? "Открыть всё равно" : "Открыть", (dialog, which) -> {
            try {
                Intent intent = new Intent(Intent.ACTION_VIEW).setDataAndType(uri,
                        apk ? APK : mime == null ? "application/octet-stream" : mime)
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                activity.startActivity(intent);
            } catch (ActivityNotFoundException | SecurityException error) {
                toast("Android не смог открыть файл");
            }
        });
        result.show();
    }

    private void toast(String message) {
        Toast.makeText(activity, message, Toast.LENGTH_SHORT).show();
    }

    private record Download(long id, String name, String localUri, int status) {
        String statusLabel() {
            return switch (status) {
                case DownloadManager.STATUS_SUCCESSFUL -> "Готово";
                case DownloadManager.STATUS_FAILED -> "Ошибка";
                case DownloadManager.STATUS_PAUSED -> "Ожидает";
                default -> "Скачивается";
            };
        }
    }
}
