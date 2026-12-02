package app.escroll.browser;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

final class ReleaseUpdate {
    private static final String API = "https://api.github.com/repos/dozyFJ/Escroll-/releases/latest";
    private static final String ASSET_PREFIX = "https://github.com/dozyFJ/Escroll-/releases/download/";
    private static final int MAX_RESPONSE = 512 * 1024;

    final String version;
    final String apkUrl;
    final String message;

    private ReleaseUpdate(String version, String apkUrl, String message) {
        this.version = version;
        this.apkUrl = apkUrl;
        this.message = message;
    }

    static ReleaseUpdate check(String installed) throws IOException, JSONException {
        HttpURLConnection connection = (HttpURLConnection) new URL(API).openConnection();
        connection.setRequestProperty("Accept", "application/vnd.github+json");
        connection.setRequestProperty("User-Agent", "Escroll-Android");
        connection.setConnectTimeout(8000);
        connection.setReadTimeout(8000);
        connection.setInstanceFollowRedirects(false);
        try {
            int status = connection.getResponseCode();
            if (status == 404) return new ReleaseUpdate(null, null, "Релизы Escroll пока не опубликованы");
            if (status != 200) throw new IOException("GitHub returned " + status);
            try (InputStream input = connection.getInputStream()) {
                ByteArrayOutputStream bytes = new ByteArrayOutputStream();
                byte[] buffer = new byte[4096];
                int read;
                while ((read = input.read(buffer)) != -1) {
                    if (bytes.size() + read > MAX_RESPONSE) throw new IOException("Release response too large");
                    bytes.write(buffer, 0, read);
                }
                return fromRelease(new JSONObject(new String(bytes.toByteArray(), StandardCharsets.UTF_8)), installed);
            }
        } finally {
            connection.disconnect();
        }
    }

    static ReleaseUpdate fromRelease(JSONObject release, String installed) throws JSONException, IOException {
        String tag = release.getString("tag_name");
        String version = tag.startsWith("v") ? tag.substring(1) : tag;
        if (!version.matches("[0-9]{1,8}\\.[0-9]{1,8}\\.[0-9]{1,8}")) {
            throw new IOException("Unsupported release version");
        }
        if (compareVersions(version, installed) <= 0) {
            return new ReleaseUpdate(null, null, "Установлена актуальная версия Escroll");
        }
        JSONArray assets = release.getJSONArray("assets");
        for (int i = 0; i < assets.length(); i++) {
            JSONObject asset = assets.getJSONObject(i);
            String name = asset.optString("name");
            String url = asset.optString("browser_download_url");
            if (name.matches("[A-Za-z0-9._-]+\\.apk") && url.equals(ASSET_PREFIX + tag + "/" + name)) {
                return new ReleaseUpdate(version, url, null);
            }
        }
        return new ReleaseUpdate(null, null, "В новом релизе пока нет APK");
    }

    private static int compareVersions(String left, String right) {
        String[] first = left.split("\\.");
        String[] second = right.split("\\.");
        for (int i = 0; i < first.length; i++) {
            int difference = Integer.compare(Integer.parseInt(first[i]), Integer.parseInt(second[i]));
            if (difference != 0) return difference;
        }
        return 0;
    }
}
