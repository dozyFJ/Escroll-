package app.escroll.browser;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Locale;

final class GoogleProfile {
    private static final int MAX_IMAGE_BYTES = 512 * 1024;

    private GoogleProfile() {}

    static Bitmap loadAvatar(String source) throws IOException {
        Uri uri = Uri.parse(source);
        String host = uri.getHost();
        if (!"https".equals(uri.getScheme()) || host == null
                || !host.toLowerCase(Locale.ROOT).endsWith(".googleusercontent.com")
                || uri.getUserInfo() != null || (uri.getPort() != -1 && uri.getPort() != 443)) {
            return null;
        }
        HttpURLConnection connection = (HttpURLConnection) new URL(source).openConnection();
        connection.setConnectTimeout(5000);
        connection.setReadTimeout(5000);
        connection.setInstanceFollowRedirects(false);
        try {
            if (connection.getResponseCode() != 200) return null;
            try (InputStream input = connection.getInputStream()) {
                ByteArrayOutputStream output = new ByteArrayOutputStream();
                byte[] buffer = new byte[4096];
                int count;
                while ((count = input.read(buffer)) != -1) {
                    if (output.size() + count > MAX_IMAGE_BYTES) return null;
                    output.write(buffer, 0, count);
                }
                byte[] data = output.toByteArray();
                BitmapFactory.Options options = new BitmapFactory.Options();
                options.inJustDecodeBounds = true;
                BitmapFactory.decodeByteArray(data, 0, data.length, options);
                if (options.outWidth < 1 || options.outHeight < 1
                        || options.outWidth > 2048 || options.outHeight > 2048) return null;
                options.inSampleSize = Math.max(1, Math.max(options.outWidth, options.outHeight) / 144);
                options.inJustDecodeBounds = false;
                return BitmapFactory.decodeByteArray(data, 0, data.length, options);
            }
        } finally {
            connection.disconnect();
        }
    }
}
