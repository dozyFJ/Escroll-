package app.escroll.browser;

import android.net.Uri;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

final class AdFilter {
    private static final Set<String> AD_HOSTS = new HashSet<>(Arrays.asList(
            "adnxs.com",
            "amazon-adsystem.com",
            "criteo.com",
            "criteo.net",
            "doubleclick.net",
            "googlesyndication.com",
            "googleadservices.com",
            "outbrain.com",
            "pubmatic.com",
            "rubiconproject.com",
            "taboola.com"
    ));

    static final String HIDE_ADS = """
            (() => {
                if (window.__escrollAdFilterApplied) return;
                const css = `
                    .adsbygoogle,
                    iframe[id^="google_ads_iframe_"],
                    div[id^="div-gpt-ad-"],
                    iframe[src^="https://googleads.g.doubleclick.net/"],
                    #ad-interstitial,
                    .ad-interstitial,
                    [data-ad-format="interstitial"],
                    [data-ad-overlay="true"] {
                        display: none !important;
                    }
                `;
                if (typeof CSSStyleSheet !== 'undefined'
                        && typeof CSSStyleSheet.prototype.replaceSync === 'function'
                        && 'adoptedStyleSheets' in document) {
                    const sheet = new CSSStyleSheet();
                    sheet.replaceSync(css);
                    document.adoptedStyleSheets = [...document.adoptedStyleSheets, sheet];
                } else {
                    if (!document.documentElement) return;
                    const style = document.createElement('style');
                    style.textContent = css;
                    (document.head || document.documentElement).appendChild(style);
                }
                window.__escrollAdFilterApplied = true;
            })()
            """;

    private AdFilter() {}

    static String webHost(Uri uri) {
        String scheme = uri.getScheme();
        if (!"https".equalsIgnoreCase(scheme) && !"http".equalsIgnoreCase(scheme)) return "";
        String host = uri.getHost();
        if (host == null) return "";
        host = host.toLowerCase(Locale.ROOT);
        return host.endsWith(".") ? host.substring(0, host.length() - 1) : host;
    }

    static boolean blocks(Uri url) {
        String host = webHost(url);
        while (!host.isEmpty()) {
            if (AD_HOSTS.contains(host)) return true;
            int separator = host.indexOf('.');
            if (separator < 0) break;
            host = host.substring(separator + 1);
        }
        return false;
    }
}
