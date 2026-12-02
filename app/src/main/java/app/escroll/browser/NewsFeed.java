package app.escroll.browser;

import android.util.Xml;

import org.xmlpull.v1.XmlPullParser;
import org.xmlpull.v1.XmlPullParserException;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URL;
import java.time.Instant;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.regex.Pattern;

final class NewsFeed {
    private static final String UKRAINE = "https://news.google.com/rss?hl=uk&gl=UA&ceid=UA:uk";
    private static final String WORLD = "https://news.google.com/rss/search?q=world%20news%20when%3A1d&hl=en&gl=US&ceid=US:en";
    private static final int MAX_BYTES = 768 * 1024;
    private static final int MAX_ARTICLES = 12;

    private static final Pattern ASSISTANT_REQUEST = Pattern.compile(
            "^(?:(?:чекай|чекни|посмотри|проверь|глянь|покажи|прочитай)\\s+)?"
                    + "(?:свежие\\s+|последние\\s+)?новости(?:\\s+(?:мира|украины))?"
                    + "(?:\\s*[,.:]?\\s+(?:ч[её]|что)\\s+там)?[.!?]*$",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    static boolean isAssistantRequest(String prompt) {
        return ASSISTANT_REQUEST.matcher(prompt.trim()).matches();
    }

    static boolean assistantRegion(String prompt, boolean defaultGlobal) {
        String normalized = prompt.toLowerCase(java.util.Locale.ROOT);
        if (normalized.contains("мира")) return true;
        if (normalized.contains("украины")) return false;
        return defaultGlobal;
    }

    static final class Article {
        final String title;
        final String source;
        final String url;
        final Instant published;

        Article(String title, String source, String url, Instant published) {
            this.title = title;
            this.source = source;
            this.url = url;
            this.published = published;
        }
    }

    private NewsFeed() {}

    static List<Article> fetch(boolean global) throws IOException, XmlPullParserException {
        HttpURLConnection connection = (HttpURLConnection) new URL(global ? WORLD : UKRAINE).openConnection();
        connection.setConnectTimeout(7000);
        connection.setReadTimeout(7000);
        connection.setInstanceFollowRedirects(false);
        connection.setRequestProperty("Accept", "application/rss+xml, application/xml");
        try {
            if (connection.getResponseCode() != 200) throw new IOException("News feed unavailable");
            try (InputStream input = connection.getInputStream()) {
                ByteArrayOutputStream bytes = new ByteArrayOutputStream();
                byte[] buffer = new byte[8192];
                int count;
                while ((count = input.read(buffer)) != -1) {
                    if (bytes.size() + count > MAX_BYTES) throw new IOException("News feed too large");
                    bytes.write(buffer, 0, count);
                }
                return parse(new ByteArrayInputStream(bytes.toByteArray()));
            }
        } finally {
            connection.disconnect();
        }
    }

    private static List<Article> parse(InputStream input) throws IOException, XmlPullParserException {
        XmlPullParser xml = Xml.newPullParser();
        if (xml.getFeature(XmlPullParser.FEATURE_PROCESS_DOCDECL)) {
            xml.setFeature(XmlPullParser.FEATURE_PROCESS_DOCDECL, false);
        }
        xml.setInput(input, null);
        ArrayList<Article> articles = new ArrayList<>();
        HashSet<String> seen = new HashSet<>();
        for (int event = xml.next(); event != XmlPullParser.END_DOCUMENT; event = xml.next()) {
            if (event != XmlPullParser.START_TAG || xml.getDepth() != 3 || !"item".equals(xml.getName())) {
                continue;
            }
            Article article = readArticle(xml);
            if (article != null && seen.add(article.url)) articles.add(article);
        }
        articles.sort(Comparator.comparing((Article article) -> article.published).reversed());
        return new ArrayList<>(articles.subList(0, Math.min(articles.size(), MAX_ARTICLES)));
    }

    private static Article readArticle(XmlPullParser xml) throws IOException, XmlPullParserException {
        int depth = xml.getDepth();
        String title = "";
        String link = "";
        String source = "";
        String date = "";
        for (int event = xml.next(); event != XmlPullParser.END_DOCUMENT; event = xml.next()) {
            if (event == XmlPullParser.END_TAG && xml.getDepth() == depth) break;
            if (event != XmlPullParser.START_TAG || xml.getDepth() != depth + 1) continue;
            switch (xml.getName()) {
                case "title": title = xml.nextText().trim(); break;
                case "link": link = xml.nextText().trim(); break;
                case "source": source = xml.nextText().trim(); break;
                case "pubDate": date = xml.nextText().trim(); break;
                default: break;
            }
        }
        if (title.isEmpty() || !Address.isWebUrl(link)) return null;
        URI uri = URI.create(link);
        if (!"https".equals(uri.getScheme()) || !"news.google.com".equals(uri.getHost())
                || uri.getRawUserInfo() != null || uri.getPort() != -1) return null;
        String suffix = " - " + source;
        if (!source.isEmpty() && title.endsWith(suffix)) {
            title = title.substring(0, title.length() - suffix.length()).trim();
        }
        if (title.isEmpty()) return null;
        try {
            Instant published = ZonedDateTime.parse(date, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant();
            return new Article(title, source.isEmpty() ? "Google Новости" : source, link, published);
        } catch (DateTimeParseException error) {
            return null;
        }
    }
}
