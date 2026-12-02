package app.escroll.browser;

import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

final class Address {
    private Address() {}

    static boolean isWebUrl(String value) {
        try {
            URI uri = URI.create(value);
            String scheme = uri.getScheme();
            return ("https".equalsIgnoreCase(scheme) || "http".equalsIgnoreCase(scheme))
                    && uri.getHost() != null;
        } catch (IllegalArgumentException error) {
            return false;
        }
    }

    static String resolve(String input, String searchPrefix) {
        String value = input.trim();
        if (value.isEmpty()) return "";
        if (isWebUrl(value)) return value;

        String candidate = "https://" + value;
        if (isWebUrl(candidate)) {
            String host = URI.create(candidate).getHost();
            if (host.contains(".") || host.equalsIgnoreCase("localhost") || host.startsWith("[")) {
                return candidate;
            }
        }

        try {
            return searchPrefix
                    + URLEncoder.encode(value, StandardCharsets.UTF_8.name());
        } catch (java.io.UnsupportedEncodingException impossible) {
            throw new AssertionError(impossible);
        }
    }
}
