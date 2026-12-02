package app.escroll.browser;

import android.app.job.JobInfo;
import android.app.job.JobScheduler;
import android.content.ComponentName;
import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import android.util.AtomicFile;
import android.util.Log;
import android.webkit.WebResourceRequest;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

final class AdFilter {
    private static final String TAG = "EscrollAdFilter";
    static final int UPDATE_JOB = 0x455343;
    private static final String SNAPSHOT = "adblock-filters.txt.gz";
    private static final int MAX_LIST_BYTES = 5 * 1024 * 1024;
    private static final String[] LIST_URLS = {
            "https://easylist.to/easylist/easylist.txt",
            "https://easylist.to/easylist/easyprivacy.txt",
            "https://filters.adtidy.org/extension/chromium/filters/2_optimized.txt",
            "https://filters.adtidy.org/extension/chromium/filters/19_optimized.txt"
    };
    private static final String[] LIST_TITLES = {
            "! Title: EasyList", "! Title: EasyPrivacy",
            "! Title: AdGuard Base filter", "! Title: AdGuard Popups filter"
    };
    private static final ExecutorService FILTER_WORKER = Executors.newSingleThreadExecutor();
    private static final boolean NATIVE_AVAILABLE;
    private static boolean started;
    private static volatile boolean ready;
    private static final CountDownLatch INITIAL_LOAD = new CountDownLatch(1);

    static {
        boolean loaded = false;
        try {
            System.loadLibrary("escroll_adblock");
            loaded = true;
        } catch (UnsatisfiedLinkError error) {
            Log.e(TAG, "Ad blocking engine unavailable", error);
        }
        NATIVE_AVAILABLE = loaded;
    }

    private AdFilter() {}

    static synchronized void start(Context context) {
        if (started || !NATIVE_AVAILABLE) return;
        started = true;
        Context app = context.getApplicationContext();
        FILTER_WORKER.execute(() -> {
            try {
                loadSnapshot(app);
            } finally {
                INITIAL_LOAD.countDown();
            }
        });
        JobScheduler scheduler = app.getSystemService(JobScheduler.class);
        if (scheduler != null && scheduler.getPendingJob(UPDATE_JOB) == null) {
            scheduler.schedule(new JobInfo.Builder(UPDATE_JOB,
                    new ComponentName(app, AdFilterUpdateJob.class))
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                    .setPeriodic(TimeUnit.DAYS.toMillis(3))
                    .setPersisted(true)
                    .build());
        }
    }

    static boolean isReady() {
        return ready;
    }

    static String webHost(Uri uri) {
        String scheme = uri.getScheme();
        if (!"https".equalsIgnoreCase(scheme) && !"http".equalsIgnoreCase(scheme)) return "";
        String host = uri.getHost();
        if (host == null) return "";
        host = host.toLowerCase(Locale.ROOT);
        return host.endsWith(".") ? host.substring(0, host.length() - 1) : host;
    }

    static boolean blocks(WebResourceRequest request, String pageUrl) {
        Uri url = request.getUrl();
        if (webHost(url).isEmpty() || !NATIVE_AVAILABLE) return false;
        if (!ready) {
            try {
                INITIAL_LOAD.await(2, TimeUnit.SECONDS);
            } catch (InterruptedException error) {
                Thread.currentThread().interrupt();
                return false;
            }
        }
        return ready && matches(url.toString(), pageUrl, resourceType(request.getRequestHeaders()), request.getMethod());
    }

    static boolean blocksPopup(String target, String source) {
        return ready && matches(target, source, "popup", "GET");
    }

    private static String resourceType(Map<String, String> headers) {
        String accept = "";
        for (Map.Entry<String, String> header : headers.entrySet()) {
            if ("Sec-Fetch-Dest".equalsIgnoreCase(header.getKey())) {
                String type = header.getValue();
                switch (type) {
                    case "iframe": case "frame": return "subdocument";
                    case "style": return "stylesheet";
                    case "audio": case "video": case "track": return "media";
                    case "worker": case "sharedworker": case "serviceworker": return "script";
                    case "empty": return "xmlhttprequest";
                    default: return type;
                }
            }
            if ("Accept".equalsIgnoreCase(header.getKey())) accept = header.getValue();
        }
        if (accept.startsWith("image/")) return "image";
        if (accept.startsWith("text/css")) return "stylesheet";
        if (accept.startsWith("text/html")) return "subdocument";
        return "other";
    }

    static String pageRules(String url, String tokens, boolean initial) {
        return ready ? cosmetics(url, tokens, initial) : null;
    }

    static synchronized void recordBlock(SharedPreferences storage, String host) {
        String key = "site:" + host;
        storage.edit().putLong("total", storage.getLong("total", 0) + 1)
                .putLong(key, storage.getLong(key, 0) + 1).apply();
    }

    static void update(Context context, AtomicBoolean cancelled, Runnable finished) {
        if (!NATIVE_AVAILABLE) {
            finished.run();
            return;
        }
        Context app = context.getApplicationContext();
        FILTER_WORKER.execute(() -> {
            try {
                updateSnapshot(app, cancelled);
            } catch (IOException error) {
                Log.w(TAG, "Could not update filter lists", error);
            } finally {
                finished.run();
            }
        });
    }

    private static AtomicFile cache(Context context) {
        return new AtomicFile(new File(context.getFilesDir(), SNAPSHOT));
    }

    private static void loadSnapshot(Context context) {
        try (InputStream input = cache(context).openRead()) {
            if (loadCompressed(input)) return;
        } catch (IOException error) {
            if (cache(context).getBaseFile().exists()) Log.w(TAG, "Discarding unreadable filter cache", error);
        }
        try (InputStream input = context.getAssets().open(SNAPSHOT)) {
            loadCompressed(input);
        } catch (IOException error) {
            Log.e(TAG, "Could not load bundled filters", error);
        }
    }

    private static boolean loadCompressed(InputStream input) throws IOException {
        try (GZIPInputStream gzip = new GZIPInputStream(input)) {
            ready = installRules(new String(readLimited(gzip, MAX_LIST_BYTES * LIST_URLS.length),
                    StandardCharsets.UTF_8));
            return ready;
        }
    }

    private static void updateSnapshot(Context context, AtomicBoolean cancelled) throws IOException {
        ByteArrayOutputStream rules = new ByteArrayOutputStream();
        for (int i = 0; i < LIST_URLS.length; i++) {
            if (cancelled.get()) return;
            byte[] list = download(LIST_URLS[i]);
            String header = new String(list, 0, Math.min(2048, list.length), StandardCharsets.UTF_8);
            if (list.length < 1024 || !header.contains(LIST_TITLES[i])) {
                throw new IOException("Unexpected filter list");
            }
            rules.write(list);
            rules.write('\n');
        }
        if (cancelled.get()) return;
        if (!installRules(rules.toString("UTF-8"))) throw new IOException("Could not compile filter lists");
        ready = true;

        // Finish the gzip before committing the new snapshot atomically.
        ByteArrayOutputStream compressed = new ByteArrayOutputStream();
        try (GZIPOutputStream gzip = new GZIPOutputStream(compressed)) {
            rules.writeTo(gzip);
        }
        AtomicFile file = cache(context);
        FileOutputStream output = file.startWrite();
        try {
            compressed.writeTo(output);
            file.finishWrite(output);
        } catch (IOException error) {
            file.failWrite(output);
            throw error;
        }
    }

    private static byte[] download(String address) throws IOException {
        HttpURLConnection connection = (HttpURLConnection) new URL(address).openConnection();
        connection.setInstanceFollowRedirects(false);
        connection.setConnectTimeout(15_000);
        connection.setReadTimeout(15_000);
        try {
            if (connection.getResponseCode() != HttpURLConnection.HTTP_OK) {
                throw new IOException("Filter endpoint returned HTTP " + connection.getResponseCode());
            }
            try (InputStream input = connection.getInputStream()) {
                return readLimited(input, MAX_LIST_BYTES);
            }
        } finally {
            connection.disconnect();
        }
    }

    private static byte[] readLimited(InputStream input, int limit) throws IOException {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        int length;
        while ((length = input.read(buffer)) != -1) {
            if (length > limit - output.size()) throw new IOException("Filter list exceeds size limit");
            output.write(buffer, 0, length);
        }
        return output.toByteArray();
    }

    private static native boolean installRules(String rules);
    private static native boolean matches(String url, String source, String kind, String method);
    private static native String cosmetics(String url, String tokens, boolean initial);
}
