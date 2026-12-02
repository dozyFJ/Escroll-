package app.escroll.browser;

import org.json.JSONObject;

import java.net.URI;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class SmartUse {
    private static final int WORDS = Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE;
    private static final Pattern PREFIX = Pattern.compile("^smart\\s+use\\s*:?\\s*", WORDS);
    private static final Pattern OPEN = Pattern.compile("^открой\\s+(?:сайт\\s+)?(\\S+)(.*)$", WORDS);
    private static final Pattern SCROLL = Pattern.compile(
            "^(?:прокрути|пролистай)(?:\\s+страницу)?\\s+(вверх|вниз)(?:\\s+.*)?$", WORDS);
    private static final Pattern LINK = Pattern.compile(
            "^(?:(?:открой|найди)(?:\\s+на\\s+странице)?\\s+(?:ссылку|раздел)|(?:перейди|нажми)\\s+по\\s+ссылке)\\s+(.+)$", WORDS);
    private static final Pattern OPEN_SECTION = Pattern.compile(
            "^\\s*[,.;]?\\s*(?:и\\s+)?(?:найди|открой)\\s+раздел\\s+(.+)$", WORDS);
    private static final Pattern REPORT_SUFFIX = Pattern.compile(
            "\\s+и\\s+(?:объясни|расскажи|покажи|сделай|напиши)(?:\\s.*)?$", WORDS);
    private static final String WIKI = "(?:вики|википеди[яиюе])";
    private static final String WIKI_HOME = "https://ru.wikipedia.org/wiki/Заглавная_страница";
    private static final Pattern WIKI_SEARCH = Pattern.compile(
            "^(?:найди|поищи|посмотри)\\s+(?:(?:в|на|по)\\s+)?" + WIKI
                    + "\\s+(?:(?:про|о|об)\\s+)?(.+)$", WORDS);
    private static final Pattern WIKI_BROWSE = Pattern.compile(
            "(?:^|\\s)(?:полазь|походи|погуляй|пройдись)\\s+(?:в|на|по)\\s+" + WIKI
                    + "(?:\\s+(?:(?:про|о|об)\\s+)?(.+?))?[.!?]*$", WORDS);
    private static final Pattern WIKI_OPEN = Pattern.compile(
            "^(?:открой|зайди\\s+на)\\s+" + WIKI + "[.!?]*$", WORDS);
    private static final Pattern SENSITIVE = Pattern.compile(
            "(?:login|logon|logout|sign[-_ ]?(?:in|up|out)|register|account|oauth|checkout|payment|deposit|purchase|place[-_ ]?bet|выход|войти|регистрац|оплат|купить|ставк)",
            WORDS);

    static final String VISIBLE_TEXT = """
            (() => {
                if (!document.body) return '';
                const tree = document.createTreeWalker(document.body, NodeFilter.SHOW_TEXT);
                const range = document.createRange();
                const parts = [];
                let node;
                while ((node = tree.nextNode()) && parts.length < 100) {
                    const text = node.nodeValue.trim();
                    if (!text || node.parentElement.closest('script, style, form, [hidden]')) continue;
                    if (getComputedStyle(node.parentElement).visibility !== 'visible') continue;
                    range.selectNodeContents(node);
                    if (Array.from(range.getClientRects()).some(rect => rect.bottom > 0 &&
                            rect.top < innerHeight && rect.right > 0 && rect.left < innerWidth)) {
                        parts.push(text.slice(0, 800));
                    }
                }
                return parts.join(' ').slice(0, 6000);
            })()
            """;

    enum Action { OPEN, SEARCH, LINK, SCROLL }

    record Command(Action action, String value, String section) {}

    private SmartUse() {}

    static boolean explicitlyRequested(String prompt) {
        return PREFIX.matcher(prompt).find();
    }

    static java.util.List<Command> queue(String prompt) {
        String task = PREFIX.matcher(prompt).replaceFirst("").trim();
        String[] parts = explicitlyRequested(prompt) ? task.split("\\s+→\\s+", -1) : new String[]{task};
        java.util.List<Command> commands = new java.util.ArrayList<>();
        if (parts.length > 4) return commands;
        for (String part : parts) {
            Command command = parse(part);
            if (command == null || command.value().isEmpty()) return java.util.Collections.emptyList();
            commands.add(command);
        }
        return commands;
    }

    static Command parse(String prompt) {
        String task = PREFIX.matcher(prompt).replaceFirst("").trim();
        Matcher wikiSearch = WIKI_SEARCH.matcher(task);
        if (wikiSearch.matches()) return openWiki(section(wikiSearch.group(1)));
        Matcher wikiBrowse = WIKI_BROWSE.matcher(task);
        if (wikiBrowse.find()) return openWiki(wikiBrowse.group(1) == null ? "" : section(wikiBrowse.group(1)));
        if (WIKI_OPEN.matcher(task).matches()) return openWiki("");
        Matcher scroll = SCROLL.matcher(task);
        if (scroll.matches()) {
            return new Command(Action.SCROLL, "вверх".equalsIgnoreCase(scroll.group(1)) ? "up" : "down", "");
        }
        Matcher link = LINK.matcher(task);
        if (link.matches()) return new Command(Action.LINK, section(link.group(1)), "");
        Matcher open = OPEN.matcher(task);
        if (open.matches()) {
            String address = open.group(1).replaceFirst("[,.;]+$", "");
            URI target = AssistantResearch.target(address);
            if (target != null) {
                Matcher next = OPEN_SECTION.matcher(open.group(2));
                return new Command(Action.OPEN, target.toString(), next.matches() ? section(next.group(1)) : "");
            }
        }
        String query = AssistantResearch.searchQuery(task);
        return query.isEmpty() ? null : new Command(Action.SEARCH, query, "");
    }

    private static Command openWiki(String topic) {
        String url = topic.isEmpty() ? android.net.Uri.encode(WIKI_HOME, ":/")
                : "https://ru.wikipedia.org/wiki/Special:Search?search=" + android.net.Uri.encode(topic);
        return new Command(Action.OPEN, url, "");
    }

    private static String section(String value) {
        return REPORT_SUFFIX.matcher(value).replaceFirst("").trim().replaceAll("^[«\"“]+|[»\"”.,]+$", "").trim();
    }

    static String matchingLinkScript(String page, String label) {
        return String.format(java.util.Locale.ROOT, """
                (() => {
                    if (location.href !== %s) return '';
                    const normalize = value => value.toLocaleLowerCase().replace(/ё/g, 'е')
                        .replace(/[^\\p{L}\\p{N}]+/gu, ' ').trim();
                    const query = normalize(%s);
                    const stem = word => word.length > 5 ? word.slice(0, -2) : word;
                    const words = query.split(' ').map(stem);
                    if (!query) return '';
                    let best = null, rank = 0;
                    for (const link of document.querySelectorAll('a[href]')) {
                        if (!link.getClientRects().length || getComputedStyle(link).visibility !== 'visible') continue;
                        let url;
                        try { url = new URL(link.href, location.href); } catch { continue; }
                        if (url.protocol !== 'https:' || url.origin !== location.origin ||
                            url.search || url.username || url.password) continue;
                        const label = normalize(link.innerText || link.getAttribute('aria-label') || '');
                        const score = label === query ? 3 : label.includes(query) ? 2 :
                            words.every(word => label.split(' ').some(item => stem(item) === word)) ? 1 : 0;
                        if (score > rank) {
                            best = link;
                            rank = score;
                        }
                    }
                    if (!best) return '';
                    best.scrollIntoView({block: 'center'});
                    return JSON.stringify({url: best.href, label: best.innerText.trim().slice(0, 100)});
                })()
                """, JSONObject.quote(page), JSONObject.quote(label));
    }

    static boolean sameOrigin(String page, String href) {
        try {
            URI from = URI.create(page);
            URI to = URI.create(href);
            return "https".equalsIgnoreCase(from.getScheme()) && "https".equalsIgnoreCase(to.getScheme())
                    && from.getHost() != null && from.getHost().equalsIgnoreCase(to.getHost())
                    && from.getPort() == to.getPort() && to.getUserInfo() == null;
        } catch (IllegalArgumentException error) {
            return false;
        }
    }

    static boolean canFollow(String page, String href, String label) {
        try {
            URI to = URI.create(href);
            return sameOrigin(page, href) && to.getRawQuery() == null
                    && !SENSITIVE.matcher(to.getPath() + " " + to.getFragment() + " " + label).find();
        } catch (IllegalArgumentException error) {
            return false;
        }
    }
}
