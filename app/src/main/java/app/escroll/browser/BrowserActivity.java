package app.escroll.browser;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.CancellationSignal;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.webkit.CookieManager;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.core.graphics.drawable.RoundedBitmapDrawable;
import androidx.core.graphics.drawable.RoundedBitmapDrawableFactory;
import androidx.credentials.CredentialManager;
import androidx.credentials.CredentialManagerCallback;
import androidx.credentials.CustomCredential;
import androidx.credentials.GetCredentialRequest;
import androidx.credentials.GetCredentialResponse;
import androidx.credentials.exceptions.GetCredentialCancellationException;
import androidx.credentials.exceptions.GetCredentialException;
import androidx.credentials.exceptions.NoCredentialException;
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption;
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential;
import com.google.android.libraries.identity.googleid.GoogleIdTokenParsingException;

import java.io.ByteArrayInputStream;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Consumer;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

public final class BrowserActivity extends Activity {
    private static final int BACKGROUND = 0xff101318;
    private static final int SURFACE = 0xff20252d;
    private static final int TEXT = 0xfff0f3f6;
    private static final int MUTED = 0xffaeb9c6;
    private static final Accent[] ACCENTS = {
            new Accent("Салатовый", 0xffb9f47e),
            new Accent("Мятный", 0xff79e6c1),
            new Accent("Голубой", 0xff8bcaff),
            new Accent("Лавандовый", 0xffc7adff),
            new Accent("Персиковый", 0xffffb48e),
            new Accent("Розовый", 0xffffa9d2),
            new Accent("Красный", 0xffff6268)
    };

    private static final class Accent {
        final String label;
        final int color;

        Accent(String label, int color) {
            this.label = label;
            this.color = color;
        }
    }
    private static final int MAX_TABS = 12;
    private static final int MAX_HISTORY = 150;

    private final ArrayList<Tab> tabs = new ArrayList<>();
    private final LinkedHashMap<String, String> history = new LinkedHashMap<>();
    private final LinkedHashMap<String, String> bookmarks = new LinkedHashMap<>();
    private SharedPreferences storage;
    private LinearLayout root;
    private FrameLayout content;
    private EditText address;
    private ProgressBar progress;
    private Button back;
    private Button forward;
    private Button tabButton;
    private Button reload;
    private Button homeButton;
    private Button shieldButton;
    private SharedPreferences filterStats;
    private LinearLayout findBar;
    private EditText findQuery;
    private WebView findWeb;
    private Button previousMatch;
    private Button nextMatch;
    private Button profileButton;
    private String profileEmail;
    private String profileName;
    private String avatarUrl;
    private Bitmap avatar;
    private GoogleSignIn googleSignIn = new GoogleSignIn();

   private int avatarGeneration;
    private int selected;
    private int accentIndex;
    private int searchEngineIndex;
    private boolean globalRecommendations;
    private TextView[] homeStats;
    private ProgressBar historyProgress;
    private ProgressBar tabsProgress;
    private LinearLayout weeklyChart;
    private SharedPreferences dailyLoads;
    private LinearLayout recommendationList;
    private final NewsState ukraineNews = new NewsState();
    private final NewsState worldNews = new NewsState();

    private static final class NewsState {
        List<NewsFeed.Article> articles = java.util.Collections.emptyList();
        long loadedAt;
        boolean loading;
    }
    private final ArrayList<Button> searchChips = new ArrayList<>();
    private boolean checkingUpdate;

    private static final String[] SEARCH_NAMES = {"Google", "Яндекс", "DuckDuckGo", "Bing"};
    private static final String[] SEARCH_PREFIXES = {
            "https://www.google.com/search?q=", "https://yandex.ru/search/?text=",
            "https://duckduckgo.com/?q=", "https://www.bing.com/search?q="
    };

    private static final class Tab {
        WebView web;
        String url = "";
        volatile String pageUrl = "";
        int pageGeneration;
        boolean cosmeticInitialized;
        boolean popup;
        Tab popupOpener;
        String popupSource = "";
        boolean popupBlocked;
        final Set<String> cosmeticSelectors = new HashSet<>();
        String title = "";
        int progress = 100;
    }

    // The account picker can outlive the Activity that launched it.
    private static final class GoogleSignIn
            implements CredentialManagerCallback<GetCredentialResponse, GetCredentialException> {
        private CancellationSignal request;
        private BrowserActivity activity;
        private Consumer<BrowserActivity> result;

        void start(BrowserActivity activity, GetCredentialRequest options) {
            request = new CancellationSignal();
            Handler mainThread = new Handler(Looper.getMainLooper());
            CredentialManager.create(activity).getCredentialAsync(
                    activity, options, request, mainThread::post, this);
        }

        void attach(BrowserActivity activity) {
            this.activity = activity;
            deliverResult();
        }

        void detach() {
            activity = null;
        }

        void cancel() {
            CancellationSignal activeRequest = request;
            request = null;
            result = null;
            if (activeRequest != null) activeRequest.cancel();
        }

        @Override public void onResult(GetCredentialResponse response) {
            complete(activity -> activity.handleGoogleSignInResult(response));
        }

        @Override public void onError(GetCredentialException error) {
            complete(activity -> activity.showGoogleCredentialError(error));
        }

        private void complete(Consumer<BrowserActivity> result) {
            if (request == null) return;
            request = null;
            this.result = result;
            deliverResult();
        }

        private void deliverResult() {
            if (activity == null || activity.isFinishing() || result == null) return;
            Consumer<BrowserActivity> pending = result;
            result = null;
            pending.accept(activity);
        }
    }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        if (getLastNonConfigurationInstance() instanceof GoogleSignIn retainedSignIn) {
            googleSignIn = retainedSignIn;
        }
        storage = getSharedPreferences("browser", MODE_PRIVATE);
        filterStats = getSharedPreferences("ad_filter_stats", MODE_PRIVATE);
        AdFilter.start(this);
        accentIndex = Math.max(0, Math.min(storage.getInt("accent", 0), ACCENTS.length - 1));
        dailyLoads = getSharedPreferences("daily_page_loads", MODE_PRIVATE);
        globalRecommendations = storage.getBoolean("global_recommendations", false);
        searchEngineIndex = Math.max(0, Math.min(storage.getInt("search_engine", 0), SEARCH_NAMES.length - 1));
        readEntries("history", history);
        readEntries("bookmarks", bookmarks);
        profileEmail = storage.getString("google_email", "");
        profileName = storage.getString("google_name", "");
        avatarUrl = storage.getString("google_avatar", "");
        buildLayout();
        loadProfileAvatar();
        restoreTabs();
        showTab();
        if (state == null) openIntent(getIntent());
    }

    @Override protected void onPostResume() {
        super.onPostResume();
        googleSignIn.attach(this);
    }

    @Override protected void onPause() {
        googleSignIn.detach();
        super.onPause();
    }

    @Override public Object onRetainNonConfigurationInstance() {
        return googleSignIn;
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        openIntent(intent);
    }

    private void openIntent(Intent intent) {
        String url = intent.getDataString();
        if (Intent.ACTION_VIEW.equals(intent.getAction()) && url != null && Address.isWebUrl(url)) {
            if (!current().url.isEmpty() && tabs.size() < MAX_TABS) addTab();
            navigate(url);
        }
    }

    private void buildLayout() {
        root = column();
        root.setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{tint(BACKGROUND, accent(), 0.09f), BACKGROUND, 0xff0d1016}));
        root.setFocusableInTouchMode(true);
        if (Build.VERSION.SDK_INT >= 30) {
            getWindow().setDecorFitsSystemWindows(false);
            root.setOnApplyWindowInsetsListener((view, insets) -> {
                android.graphics.Insets bars = insets.getInsets(
                        WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                int keyboard = insets.getInsets(WindowInsets.Type.ime()).bottom;
                view.setPadding(bars.left, bars.top, bars.right, Math.max(bars.bottom, keyboard));
                return insets;
            });
        }
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);

        LinearLayout toolbar = new LinearLayout(this);
        toolbar.setGravity(Gravity.CENTER_VERTICAL);
        toolbar.setPadding(dp(8), dp(6), dp(8), dp(6));
        LinearLayout.LayoutParams homeParams = new LinearLayout.LayoutParams(dp(48), dp(48));
        homeParams.setMarginEnd(dp(4));
        homeButton = button("⌂", "Стартовая", this::goHome);
        homeButton.setTextColor(accent());
        homeButton.setBackground(surface(24, true));
        toolbar.addView(homeButton, homeParams);
        address = new EditText(this);
        address.setTextColor(TEXT);
        address.setHintTextColor(MUTED);
        address.setTextSize(15);
        address.setSingleLine();
        address.setSelectAllOnFocus(true);
        address.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        address.setImeOptions(EditorInfo.IME_ACTION_GO);
        updateSearchHint();
        address.setPadding(dp(16), 0, dp(12), 0);
        address.setBackground(surface(24, false));
        address.setOnEditorActionListener((view, action, event) -> {
            if (action == EditorInfo.IME_ACTION_GO || (event != null
                    && event.getKeyCode() == android.view.KeyEvent.KEYCODE_ENTER
                    && event.getAction() == android.view.KeyEvent.ACTION_DOWN)) {
                navigate(Address.resolve(address.getText().toString(), SEARCH_PREFIXES[searchEngineIndex]));
                return true;
            }
            return false;
        });
        toolbar.addView(address, new LinearLayout.LayoutParams(0, dp(46), 1));
        shieldButton = button("", "Защита сайта", this::showAdProtection);
        shieldButton.setForeground(androidx.core.content.ContextCompat.getDrawable(this, R.drawable.ic_ad_shield));
        LinearLayout.LayoutParams shieldParams = new LinearLayout.LayoutParams(dp(44), dp(44));
        shieldParams.setMarginStart(dp(4));
        toolbar.addView(shieldButton, shieldParams);
        root.addView(toolbar);

        progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progress.setProgressTintList(ColorStateList.valueOf(accent()));
        root.addView(progress, new LinearLayout.LayoutParams(-1, dp(3)));

        content = new FrameLayout(this);
        root.addView(content, new LinearLayout.LayoutParams(-1, 0, 1));
        LinearLayout navigation = new LinearLayout(this);
        navigation.setGravity(Gravity.CENTER_VERTICAL);
        navigation.setPadding(dp(4), 0, dp(4), 0);
        navigation.setBackground(surface(26, true));
        back = button("‹", "Назад", this::goBackInTab);
        addNav(navigation, back);
        forward = button("›", "Вперёд", () -> {
            WebView web = current().web;
            if (web != null && web.canGoForward()) {
                dismissKeyboard();
                web.goForward();
            }
        });
        addNav(navigation, forward);

        tabButton = button("", "Вкладки", this::showTabs);
        tabButton.setTextSize(15);
        tabButton.setTextColor(accent());
        tabButton.setBackground(surface(24, true));
        addNav(navigation, tabButton);
        profileButton = button("", "Аккаунт Google", this::showProfile);
        profileButton.setTextSize(17);
        updateProfileButton();
        addNav(navigation, profileButton);

        Button menu = button("", "Меню", this::showMenu);
        menu.setForegroundGravity(Gravity.CENTER);
        menu.setForeground(getDrawable(R.drawable.ic_grid_menu));
        addNav(navigation, menu);
        reload = button("↻", "Обновить", () -> {
            WebView web = current().web;
            if (web != null) {
                if (current().progress < 100) {
                    web.stopLoading();
                    current().progress = 100;
                    updateControls();
                } else {
                    web.reload();
                }
            }
        });
        addNav(navigation, reload);
        LinearLayout.LayoutParams dockParams = new LinearLayout.LayoutParams(-1, dp(52));
        dockParams.setMargins(dp(12), dp(6), dp(12), dp(8));
        root.addView(navigation, dockParams);
        setContentView(root);
        root.requestFocus();
    }

    private void addToolbarButton(LinearLayout toolbar, Button button) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(dp(48), dp(48));
        params.setMarginStart(dp(4));
        toolbar.addView(button, params);
    }

    private void addNav(LinearLayout row, Button button) {
        row.addView(button, new LinearLayout.LayoutParams(0, dp(48), 1));
    }

    private Button button(String text, String description, Runnable action) {
        Button button = new Button(this, null, android.R.attr.borderlessButtonStyle);
        button.setText(text);
        button.setAllCaps(false);
        button.setTextSize(23);
        button.setTextColor(TEXT);
        button.setContentDescription(description);
        button.setMinWidth(0);
        button.setMinimumWidth(0);
        button.setPadding(0, 0, 0, 0);
        button.setOnClickListener(view -> action.run());
        return button;
    }

    private LinearLayout column() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        return layout;
    }

    private int accent() {
        return ACCENTS[accentIndex].color;
    }

    private int tint(int base, int overlay, float amount) {
        int red = Math.round(android.graphics.Color.red(base) * (1 - amount)
                + android.graphics.Color.red(overlay) * amount);
        int green = Math.round(android.graphics.Color.green(base) * (1 - amount)
                + android.graphics.Color.green(overlay) * amount);
        int blue = Math.round(android.graphics.Color.blue(base) * (1 - amount)
                + android.graphics.Color.blue(overlay) * amount);
        return android.graphics.Color.rgb(red, green, blue);
    }

    private GradientDrawable surface(int radius, boolean highlighted) {
        int top = tint(SURFACE, accent(), highlighted ? 0.11f : 0.04f);
        GradientDrawable drawable = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{(top & 0x00ffffff) | 0xee000000, 0xe918202a});
        drawable.setCornerRadius(dp(radius));
        drawable.setStroke(dp(1), tint(SURFACE, accent(), highlighted ? 0.24f : 0.14f));
        return drawable;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private Tab current() {
        return tabs.get(selected);
    }

    private void showTab() {
        closeFindBar();
        content.removeAllViews();
        searchChips.clear();
        homeStats = null;
        weeklyChart = null;
        historyProgress = null;
        tabsProgress = null;
        recommendationList = null;
        Tab tab = current();
        if (tab.url.isEmpty() && tab.web == null) {
            content.addView(home());
        } else {
            if (tab.web == null) {
                tab.web = createWebView(tab);
                content.addView(tab.web, new FrameLayout.LayoutParams(-1, -1));
                tab.pageUrl = tab.url;
                tab.web.loadUrl(tab.url);
            } else {
                content.addView(tab.web, new FrameLayout.LayoutParams(-1, -1));
            }
        }
        updateControls();
    }

    private View home() {
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        LinearLayout page = column();
        page.setPadding(dp(20), dp(28), dp(20), dp(24));
        scroll.addView(page);

        TextView wordmark = new TextView(this);
        wordmark.setText("Escroll");
        wordmark.setTextSize(52);
        wordmark.setTypeface(Typeface.create("sans-serif-medium", Typeface.ITALIC));
        wordmark.setTextColor(accent());
        page.addView(wordmark);

        recommendationList = column();
        addHomeHeading(page, "Поисковик", 20);
        HorizontalScrollView carousel = new HorizontalScrollView(this);
        carousel.setHorizontalScrollBarEnabled(false);
        LinearLayout row = new LinearLayout(this);
        carousel.addView(row);
        for (int i = 0; i < SEARCH_NAMES.length; i++) {
            int index = i;
            Button chip = button(SEARCH_NAMES[i], SEARCH_NAMES[i], () -> {
                searchEngineIndex = index;
                storage.edit().putInt("search_engine", index).apply();
                updateSearchHint();
                updateSearchChips();

            });
            chip.setTextSize(15);
            chip.setPadding(dp(18), 0, dp(18), 0);
            chip.setMinWidth(dp(96));
            chip.setSingleLine(true);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-2, dp(48));
            params.setMarginEnd(dp(8));
            row.addView(chip, params);
            searchChips.add(chip);
        }
        page.addView(carousel);
        updateSearchChips();
        carousel.post(() -> carousel.scrollTo(row.getChildAt(searchEngineIndex).getLeft() - dp(8), 0));

        addHomeStats(page);
        addHomeHeading(page, "Рекомендации", 24);
        page.addView(recommendationList);
        renderRecommendations(true);
        return scroll;
    }

    private void updateSearchHint() {
        address.setHint("Поиск · " + SEARCH_NAMES[searchEngineIndex]);
    }

    private void updateSearchChips() {
        for (int i = 0; i < searchChips.size(); i++) {
            Button chip = searchChips.get(i);
            boolean active = i == searchEngineIndex;
            chip.setSelected(active);
            chip.setTextColor(active ? accent() : TEXT);
            chip.setContentDescription(SEARCH_NAMES[i] + (active ? ", выбран" : ""));
            chip.setBackground(surface(24, active));
        }
    }

    private void addHomeHeading(LinearLayout page, String title, int topMargin) {
        TextView heading = new TextView(this);
        heading.setText(title);
        heading.setTextColor(TEXT);
        heading.setTextSize(17);
        heading.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = dp(topMargin);
        params.bottomMargin = dp(10);
        page.addView(heading, params);
    }

    private void addHomeStats(LinearLayout page) {
        LinearLayout banner = column();
        banner.setPadding(dp(14), dp(12), dp(14), dp(12));
        banner.setBackground(surface(22, true));

        TextView title = new TextView(this);
        title.setText("Статистика");
        title.setTextColor(TEXT);
        title.setTextSize(15);
        banner.addView(title);

        LinearLayout metrics = new LinearLayout(this);
        metrics.setPadding(0, dp(8), 0, 0);
        metrics.setBaselineAligned(false);
        homeStats = new TextView[3];
        for (int i = 0; i < homeStats.length; i++) {
            TextView value = new TextView(this);
            value.setTextColor(MUTED);
            value.setTextSize(12);
            value.setGravity(Gravity.CENTER_HORIZONTAL);
            value.setPadding(dp(2), 0, dp(2), 0);
            LinearLayout metric = column();
            metric.setPadding(dp(4), 0, dp(4), 0);
            metric.addView(value, new LinearLayout.LayoutParams(-1, -2));
            metrics.addView(metric, new LinearLayout.LayoutParams(0, -2, 1));
            homeStats[i] = value;
        }
        historyProgress = addCapacityBar((LinearLayout) homeStats[0].getParent(), MAX_HISTORY);
        tabsProgress = addCapacityBar((LinearLayout) homeStats[1].getParent(), MAX_TABS);
        banner.addView(metrics);

        TextView chartLabel = new TextView(this);
        chartLabel.setText("Загрузки за 7 дней");
        chartLabel.setTextColor(MUTED);
        chartLabel.setTextSize(12);
        chartLabel.setPadding(0, dp(12), 0, dp(4));
        banner.addView(chartLabel);
        weeklyChart = new LinearLayout(this);
        weeklyChart.setBaselineAligned(false);
        banner.addView(weeklyChart);

        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = dp(16);
        page.addView(banner, params);
        updateHomeStats();
    }

    private void updateHomeStats() {
        if (homeStats == null) return;
        setStat(homeStats[0], history.size(), "В истории");
        setStat(homeStats[1], tabs.size(), "Вкладки");
        setStat(homeStats[2], bookmarks.size(), "Закладки");
        historyProgress.setProgress(history.size());
        historyProgress.setContentDescription("История: " + history.size() + " из " + MAX_HISTORY);
        tabsProgress.setProgress(tabs.size());
        tabsProgress.setContentDescription("Вкладки: " + tabs.size() + " из " + MAX_TABS);
        renderWeeklyChart();
    }

    private ProgressBar addCapacityBar(LinearLayout metric, int max) {
        ProgressBar bar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        bar.setMax(max);
        bar.setProgressTintList(ColorStateList.valueOf(accent()));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, dp(4));
        params.topMargin = dp(5);
        metric.addView(bar, params);
        return bar;
    }

    private void recordPageLoad() {
        long today = LocalDate.now().toEpochDay();
        String key = Long.toString(today);
        SharedPreferences.Editor edit = dailyLoads.edit();
        for (String saved : dailyLoads.getAll().keySet()) {
            if (Long.parseLong(saved) < today - 6) edit.remove(saved);
        }
        edit.putInt(key, dailyLoads.getInt(key, 0) + 1).apply();
    }

    private void renderWeeklyChart() {
        weeklyChart.removeAllViews();
        LocalDate today = LocalDate.now();
        int[] counts = new int[7];
        int max = 1;
        for (int i = 0; i < counts.length; i++) {
            counts[i] = dailyLoads.getInt(Long.toString(today.toEpochDay() - 6 + i), 0);
            max = Math.max(max, counts[i]);
        }
        for (int i = 0; i < counts.length; i++) {
            LocalDate day = today.minusDays(6 - i);
            LinearLayout column = column();
            column.setGravity(Gravity.CENTER_HORIZONTAL);
            FrameLayout track = new FrameLayout(this);
            GradientDrawable trackBackground = new GradientDrawable();
            trackBackground.setColor(SURFACE);
            trackBackground.setCornerRadius(dp(4));
            track.setBackground(trackBackground);

            View bar = new View(this);
            GradientDrawable fill = new GradientDrawable();
            fill.setColor(accent());
            fill.setCornerRadius(dp(4));
            bar.setBackground(fill);
            int height = Math.round(dp(32) * (counts[i] / (float) max));
            track.addView(bar, new FrameLayout.LayoutParams(-1, height, Gravity.BOTTOM));
            column.addView(track, new LinearLayout.LayoutParams(dp(14), dp(32)));

            TextView label = new TextView(this);
            label.setText(String.valueOf(day.getDayOfMonth()));
            label.setTextColor(MUTED);
            label.setTextSize(11);
            column.addView(label);
            column.setContentDescription(day + ", загрузок: " + counts[i]);
            weeklyChart.addView(column, new LinearLayout.LayoutParams(0, -2, 1));
        }
    }

    private void setStat(TextView view, int value, String label) {
        String number = java.text.NumberFormat.getIntegerInstance().format(value);
        android.text.SpannableString text = new android.text.SpannableString(number + "\n" + label);
        text.setSpan(new android.text.style.ForegroundColorSpan(accent()), 0, number.length(), 0);
        text.setSpan(new android.text.style.RelativeSizeSpan(1.9f), 0, number.length(), 0);
        view.setText(text);
        view.setContentDescription(label + ": " + number);
    }

    private void renderRecommendations(boolean refresh) {
        LinearLayout list = recommendationList;
        if (list == null) return;
        list.removeAllViews();
        LinearLayout regions = new LinearLayout(this);
        addRegionButton(regions, "Украина", false);
        addRegionButton(regions, "Мир", true);
        LinearLayout.LayoutParams regionParams = new LinearLayout.LayoutParams(-1, -2);
        regionParams.bottomMargin = dp(10);
        list.addView(regions, regionParams);

        boolean global = globalRecommendations;
        NewsState news = global ? worldNews : ukraineNews;
        long age = android.os.SystemClock.elapsedRealtime() - news.loadedAt;
        if (refresh && !news.loading && (news.loadedAt == 0 || age > 10 * 60 * 1000L)) {
            loadRecommendations(global, news);
        }
        for (NewsFeed.Article article : news.articles) addArticle(list, article);
        if (news.articles.isEmpty()) {
            if (news.loading) {
                addHomeHeading(list, "Загружаем новости…", 0);
            } else {
                Button retry = button("Обновить ленту", "Обновить ленту", () -> renderRecommendations(true));
                retry.setBackground(surface(20, false));
                retry.setTextSize(15);
                list.addView(retry, new LinearLayout.LayoutParams(-1, dp(48)));
                addHomeHeading(list, "Свежие новости пока недоступны", 8);
            }
        }
    }

    private void loadRecommendations(boolean global, NewsState news) {
        news.loading = true;
        new Thread(() -> {
            List<NewsFeed.Article> result;
            try {
                result = NewsFeed.fetch(global);
            } catch (java.io.IOException | org.xmlpull.v1.XmlPullParserException error) {
                result = java.util.Collections.emptyList();
            }
            List<NewsFeed.Article> articles = result;
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                news.loading = false;
                if (!articles.isEmpty()) {
                    news.articles = articles;
                    news.loadedAt = android.os.SystemClock.elapsedRealtime();
                }
                if (global == globalRecommendations) renderRecommendations(false);
            });
        }, "Escroll news feed").start();
    }

    private void addRegionButton(LinearLayout row, String label, boolean global) {
        boolean active = globalRecommendations == global;
        Button chip = button(label, active ? label + ", выбран регион" : label, () -> {
            if (globalRecommendations == global) return;
            globalRecommendations = global;
            storage.edit().putBoolean("global_recommendations", global).apply();
            renderRecommendations(true);
        });
        chip.setTextSize(14);
        chip.setSelected(active);
        chip.setTextColor(active ? accent() : TEXT);
        chip.setBackground(surface(24, active));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, dp(48), 1);
        if (row.getChildCount() > 0) params.setMarginStart(dp(8));
        row.addView(chip, params);
    }

    private void addArticle(LinearLayout list, NewsFeed.Article article) {
        String published = android.text.format.DateUtils.getRelativeTimeSpanString(
                article.published.toEpochMilli(), System.currentTimeMillis(),
                android.text.format.DateUtils.MINUTE_IN_MILLIS).toString();
        String source = article.source + " · " + published;
        Button card = button("", article.title + ", " + source, () -> navigate(article.url));
        android.text.SpannableString label = new android.text.SpannableString(article.title + "\n" + source);
        int start = article.title.length() + 1;
        label.setSpan(new android.text.style.ForegroundColorSpan(MUTED), start, label.length(), 0);
        label.setSpan(new android.text.style.RelativeSizeSpan(0.82f), start, label.length(), 0);
        card.setText(label);
        card.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        card.setTextSize(15);
        card.setPadding(dp(14), dp(12), dp(14), dp(12));
        card.setBackground(surface(22, false));
        card.setMinHeight(dp(68));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.bottomMargin = dp(8);
        list.addView(card, params);
    }

    private void dismissKeyboard() {
        hideKeyboard(address);
        root.requestFocus();
    }

    private void navigate(String url) {
        if (!Address.isWebUrl(url)) return;
        closeFindBar();
        dismissKeyboard();
        Tab tab = current();
        tab.url = url;
        tab.pageUrl = url;
        tab.title = "";
        tab.progress = 0;
        if (tab.web == null) showTab();
        else tab.web.loadUrl(url);
        updateControls();
        saveTabs();
    }

    @SuppressWarnings("SetJavaScriptEnabled")
    private WebView createWebView(Tab tab) {
        WebView web = new WebView(this);
        web.getSettings().setJavaScriptEnabled(true);
        web.getSettings().setDomStorageEnabled(true);
        web.getSettings().setSupportMultipleWindows(true);
        web.getSettings().setJavaScriptCanOpenWindowsAutomatically(true);
        web.getSettings().setAllowFileAccess(false);
        web.getSettings().setAllowContentAccess(false);
        web.getSettings().setMixedContentMode(android.webkit.WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        web.getSettings().setBuiltInZoomControls(true);
        web.getSettings().setDisplayZoomControls(false);
        CookieManager.getInstance().setAcceptThirdPartyCookies(web, false);
        web.setWebViewClient(new WebViewClient() {
            @Override public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                if (request.isForMainFrame()) return null;
                String source = tab.pageUrl;
                String host = AdFilter.webHost(Uri.parse(source));
                if (!adFilterEnabled(host) || !AdFilter.blocks(request, source)) return null;
                AdFilter.recordBlock(filterStats, host);
                return new WebResourceResponse("text/plain", "UTF-8", 204, "No Content",
                        java.util.Collections.emptyMap(), new ByteArrayInputStream(new byte[0]));
            }

            @Override public void onPageStarted(WebView view, String url, Bitmap favicon) {
                if (blockPopupNavigation(tab, view, url)) {
                    view.stopLoading();
                    return;
                }
                tab.pageUrl = url;
                tab.pageGeneration++;
                tab.cosmeticInitialized = false;
                tab.cosmeticSelectors.clear();
            }

            @Override public void onPageCommitVisible(WebView view, String url) {
                if (view == tab.web && !tab.popupBlocked && url.equals(view.getUrl())) {
                    if (Address.isWebUrl(url)) {
                        tab.popupSource = "";
                        tab.popupOpener = null;
                    }
                    hidePageAds(tab, view, url);
                }
            }

            @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                Uri uri = request.getUrl();
                String scheme = uri.getScheme();
                if ("https".equalsIgnoreCase(scheme) || "http".equalsIgnoreCase(scheme)) {
                    if (request.isForMainFrame()) {
                        String url = uri.toString();
                        if (blockPopupNavigation(tab, view, url)) return true;
                        tab.pageUrl = url;
                    }
                    return false;
                }
                if (!request.isForMainFrame()) {
                    return !"about".equals(scheme) && !"blob".equals(scheme) && !"data".equals(scheme);
                }
                if (request.hasGesture() && ("mailto".equalsIgnoreCase(scheme) || "tel".equalsIgnoreCase(scheme))) {
                    try {
                        startActivity(new Intent(Intent.ACTION_VIEW, uri));
                    } catch (android.content.ActivityNotFoundException error) {
                        Toast.makeText(BrowserActivity.this, "Нет приложения для этой ссылки", Toast.LENGTH_SHORT).show();
                    }
                }
                return true;
            }

            @Override public void doUpdateVisitedHistory(WebView view, String url, boolean isReload) {
                if (view != tab.web || tab.popupBlocked || !Address.isWebUrl(url)) return;
                if (!url.equals(tab.url)) tab.title = "";
                tab.url = url;
                if (tab == current()) updateControls();
                saveTabs();
            }

            @Override public void onPageFinished(WebView view, String url) {
                if (view != tab.web || tab.popupBlocked || !url.equals(tab.url)) return;
                if (url.equals(view.getUrl())) {
                    hidePageAds(tab, view, url);
                    int generation = tab.pageGeneration;
                    view.postDelayed(() -> {
                        if (tab.web == view && tab.pageGeneration == generation
                                && url.equals(view.getUrl())) hidePageAds(tab, view, url);
                    }, 1800);
                }
                String title = view.getTitle();
                tab.title = title == null ? "" : title;
                history.remove(url);
                history.put(url, tabLabel(tab));
                while (history.size() > MAX_HISTORY) history.remove(history.keySet().iterator().next());
                recordPageLoad();
                writeEntries("history", history);
                if (tab == current()) updateControls();
            }
        });
        web.setWebChromeClient(new WebChromeClient() {
            @Override public boolean onCreateWindow(WebView view, boolean dialog, boolean userGesture,
                    android.os.Message resultMsg) {
                if (view != tab.web) return false;
                String host = AdFilter.webHost(Uri.parse(tab.pageUrl));
                if (!userGesture && adFilterEnabled(host)) {
                    AdFilter.recordBlock(filterStats, host);
                    return false;
                }
                if (tabs.size() >= MAX_TABS) return false;
                Tab popup = new Tab();
                popup.popup = true;
                popup.popupOpener = tab;
                if (adFilterEnabled(host)) popup.popupSource = tab.pageUrl;
                popup.web = createWebView(popup);
                tabs.add(popup);
                selectTab(tabs.size() - 1);
                ((WebView.WebViewTransport) resultMsg.obj).setWebView(popup.web);
                resultMsg.sendToTarget();
                return true;
            }

            @Override public void onCloseWindow(WebView window) {
                int index = tabs.indexOf(tab);
                if (tab.popup && index >= 0 && tab.web == window) closeTab(index);
            }

            @Override public void onProgressChanged(WebView view, int value) {
                if (view != tab.web) return;
                tab.progress = value;
                if (tab == current()) updateControls();
            }

            @Override public void onReceivedTitle(WebView view, String title) {
                if (view == tab.web && title != null) {
                    tab.title = title;
                    if (tab == current()) updateTabButton();
                }
            }
        });
        return web;
    }

    private boolean blockPopupNavigation(Tab tab, WebView view, String url) {
        if (tab.popupBlocked) return true;
        String host = AdFilter.webHost(Uri.parse(tab.popupSource));
        if (!Address.isWebUrl(url) || !adFilterEnabled(host) || !AdFilter.blocksPopup(url, tab.popupSource)) {
            return false;
        }
        tab.popupBlocked = true;
        AdFilter.recordBlock(filterStats, host);
        view.post(() -> {
            int index = tabs.indexOf(tab);
            if (index < 0) return;
            boolean selectedPopup = tab == current();
            closeTab(index);
            int opener = tabs.indexOf(tab.popupOpener);
            if (selectedPopup && opener >= 0 && selected != opener) selectTab(opener);
        });
        return true;
    }

    private boolean adFilterEnabled(String host) {
        return !host.isEmpty() && !storage.getBoolean("ad_filter_disabled:" + host, false);
    }

    private static final String COSMETIC_TOKENS = """
            (() => {
                const classes = new Set();
                const ids = new Set();
                const elements = document.querySelectorAll('[class], [id]');
                for (let i = 0; i < Math.min(elements.length, 2000); i++) {
                    const element = elements[i];
                    if (element.id && element.id.length <= 120) ids.add(element.id);
                    for (const name of element.classList) {
                        if (name.length <= 120 && classes.size < 2000) classes.add(name);
                    }
                }
                return [[...classes], [...ids]];
            })()
            """;

    private void hidePageAds(Tab tab, WebView web, String url) {
        String host = AdFilter.webHost(Uri.parse(url));
        if (!AdFilter.isReady() || !adFilterEnabled(host)) return;
        int generation = tab.pageGeneration;
        web.evaluateJavascript(COSMETIC_TOKENS, tokens -> {
            if (web != tab.web || generation != tab.pageGeneration || !url.equals(web.getUrl())
                    || !adFilterEnabled(host)) return;
            String rules = AdFilter.pageRules(url, tokens, !tab.cosmeticInitialized);
            if (rules == null) return;
            try {
                JSONObject result = new JSONObject(rules);
                JSONArray ruleset = result.getJSONArray("selectors");
                JSONArray selectors = new JSONArray();
                for (int i = 0; i < ruleset.length(); i++) {
                    String selector = ruleset.getString(i);
                    if (tab.cosmeticSelectors.add(selector)) selectors.put(selector);
                }
                String script = result.getString("script");
                tab.cosmeticInitialized = true;
                if (selectors.length() == 0 && script.isEmpty()) return;
                web.evaluateJavascript(String.format(Locale.ROOT, """
                        ((expectedUrl, selectors) => {
                            if (location.href !== expectedUrl) return;
                            if (selectors.length) {
                                const adopted = typeof CSSStyleSheet !== 'undefined'
                                    && typeof CSSStyleSheet.prototype.replaceSync === 'function'
                                    && 'adoptedStyleSheets' in document;
                                let sheet;
                                if (adopted) {
                                    sheet = new CSSStyleSheet();
                                    document.adoptedStyleSheets = [...document.adoptedStyleSheets, sheet];
                                } else {
                                    const style = document.createElement('style');
                                    (document.head || document.documentElement).appendChild(style);
                                    sheet = style.sheet;
                                }
                                for (const selector of sheet ? selectors : []) {
                                    try {
                                        sheet.insertRule(selector + ' { display: none !important; }', sheet.cssRules.length);
                                    } catch (error) {
                                        // Some selectors require a newer WebView.
                                    }
                                }
                            }
                            %s
                        })(%s, %s);
                        """, script, JSONObject.quote(url), selectors), null);
            } catch (JSONException error) {
                android.util.Log.w("EscrollAdFilter", "Invalid cosmetic rules", error);
            }
        });
    }

    private void showAdProtection() {
        Tab tab = current();
        String host = AdFilter.webHost(Uri.parse(tab.url));
        long total = filterStats.getLong("total", 0);
        AlertDialog.Builder dialog = new AlertDialog.Builder(this).setTitle("Защита от рекламы")
                .setNegativeButton("Готово", null);
        if (host.isEmpty()) {
            dialog.setMessage("Всего заблокировано: " + total).show();
            return;
        }
        boolean enabled = adFilterEnabled(host);
        String status = enabled ? (AdFilter.isReady() ? "Защита включена" : "Фильтры загружаются")
                : "Защита отключена";
        long site = filterStats.getLong("site:" + host, 0);
        dialog.setMessage(host + "\n" + status + "\n\nНа этом сайте: " + site + "\nВсего заблокировано: " + total)
                .setPositiveButton(enabled ? "Отключить на сайте" : "Включить на сайте",
                        (ignored, which) -> setSiteProtection(host, !enabled))
                .show();
    }

    private void setSiteProtection(String host, boolean enabled) {
        storage.edit().putBoolean("ad_filter_disabled:" + host, !enabled).apply();
        for (Tab openTab : tabs) {
            if (openTab.web != null && host.equals(AdFilter.webHost(Uri.parse(openTab.url)))) {
                openTab.web.reload();
            }
        }
        updateControls();
    }

    private void updateTabButton() {
        String label = tabLabel(current());
        String text = String.valueOf(tabs.size());
        if (!text.contentEquals(tabButton.getText())) tabButton.setText(text);
        tabButton.setContentDescription("Вкладки, открыто " + tabs.size() + ". " + label);
    }

    private void updateControls() {
        Tab tab = current();
        boolean atHome = tab.url.isEmpty() && tab.web == null;
        String host = AdFilter.webHost(Uri.parse(tab.url));
        boolean protectionEnabled = host.isEmpty() || adFilterEnabled(host);
        shieldButton.setAlpha(protectionEnabled ? 1f : 0.45f);
        shieldButton.setContentDescription(protectionEnabled ? "Защита сайта" : "Защита сайта отключена");
        if (homeButton.isSelected() != atHome) {
            homeButton.setSelected(atHome);
            if (atHome) {
                GradientDrawable background = new GradientDrawable();
                background.setColor(accent());
                background.setCornerRadius(dp(24));
                homeButton.setBackground(background);
                homeButton.setTextColor(BACKGROUND);
            } else {
                homeButton.setBackground(surface(24, true));
                homeButton.setTextColor(accent());
            }
        }
        if (!address.hasFocus() && !tab.url.contentEquals(address.getText())) {
            address.setText(tab.url);
        }
        progress.setProgress(tab.progress);
        progress.setVisibility(tab.progress < 100 && !tab.url.isEmpty() ? View.VISIBLE : View.INVISIBLE);
        back.setEnabled(tab.web != null && tab.web.canGoBack());
        forward.setEnabled(tab.web != null && tab.web.canGoForward());
        reload.setEnabled(tab.web != null);
        reload.setText(tab.progress < 100 ? "×" : "↻");
        reload.setContentDescription(tab.progress < 100 ? "Остановить загрузку" : "Обновить");
        updateTabButton();
    }

    private boolean goBackInTab() {
        WebView web = current().web;
        if (web == null || !web.canGoBack()) return false;
        dismissKeyboard();
        web.goBack();
        return true;
    }

    @Override public void onBackPressed() {
        if (findBar != null) {
            closeFindBar();
            return;
        }
        if (address.hasFocus()) {
            dismissKeyboard();
            updateControls();
        } else if (!goBackInTab()) {
            if (!current().url.isEmpty()) goHome();
            else super.onBackPressed();
        }
    }

    private void goHome() {
        dismissKeyboard();
        if (current().url.isEmpty() && current().web == null) return;
        Tab old = current();
        tabs.set(selected, new Tab());
        showTab();
        destroyWebView(old);
        saveTabs();
    }

    private void addTab() {
        if (tabs.size() >= MAX_TABS) {
            Toast.makeText(this, "Можно открыть до " + MAX_TABS + " вкладок", Toast.LENGTH_SHORT).show();
            return;
        }
        tabs.add(new Tab());
        selectTab(tabs.size() - 1);
    }

    private void selectTab(int index) {
        dismissKeyboard();
        selected = index;
        showTab();
        saveTabs();
    }

    private void closeTab(int index) {
        Tab removed = tabs.remove(index);
        if (tabs.isEmpty()) tabs.add(new Tab());
        if (index < selected) selected--;
        selectTab(Math.min(selected, tabs.size() - 1));
        destroyWebView(removed);
    }

    private void destroyWebView(Tab tab) {
        WebView web = tab.web;
        tab.web = null;
        if (web == null) return;
        if (web.getParent() instanceof ViewGroup) ((ViewGroup) web.getParent()).removeView(web);
        web.stopLoading();
        web.destroy();
    }

    private String tabLabel(Tab tab) {
        if (!tab.title.isEmpty()) return tab.title;
        return tab.url.isEmpty() ? "Новая вкладка" : tab.url;
    }

    private void showTabs() {
        LinearLayout list = column();
        ScrollView scroll = new ScrollView(this);
        scroll.addView(list);
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle("Вкладки").setView(scroll)
                .setPositiveButton("Новая вкладка", (window, which) -> addTab())
                .setNegativeButton("Готово", null).create();
        for (int i = 0; i < tabs.size(); i++) {
            int index = i;
            LinearLayout row = new LinearLayout(this);
            String label = tabLabel(tabs.get(i));
            Button open = button((i == selected ? "●  " : "") + label, label, () -> {
                dialog.dismiss();
                selectTab(index);
            });
            open.setTextSize(15);
            open.setSingleLine(true);
            open.setEllipsize(android.text.TextUtils.TruncateAt.END);
            open.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
            open.setPadding(dp(20), 0, dp(8), 0);
            row.addView(open, new LinearLayout.LayoutParams(0, dp(50), 1));
            row.addView(button("×", "Закрыть " + label, () -> {
                dialog.dismiss();
                closeTab(index);
                showTabs();
            }), new LinearLayout.LayoutParams(dp(52), dp(50)));
            list.addView(row);
        }
        dialog.show();
    }

    private void showFindBar() {
        WebView web = current().web;
        if (web == null) return;
        if (findBar == null) {
            findWeb = web;
            findBar = new LinearLayout(this);
            findBar.setGravity(Gravity.CENTER_VERTICAL);
            findBar.setPadding(dp(8), dp(4), dp(8), dp(4));
            findQuery = new EditText(this);
            findQuery.setSingleLine(true);
            findQuery.setInputType(InputType.TYPE_CLASS_TEXT);
            findQuery.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
            findQuery.setTextSize(15);
            findQuery.setTextColor(TEXT);
            findQuery.setHintTextColor(MUTED);
            findQuery.setHint("Найти на странице");
            findQuery.setPadding(dp(14), 0, dp(12), 0);
            findQuery.setBackground(surface(20, false));
            findBar.addView(findQuery, new LinearLayout.LayoutParams(0, dp(46), 1));

            TextView matches = new TextView(this);
            matches.setTextColor(MUTED);
            matches.setGravity(Gravity.CENTER);
            matches.setMinWidth(dp(46));
            matches.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
            findBar.addView(matches);

            previousMatch = button("↑", "Предыдущее совпадение", () -> selectMatch(web, false));
            nextMatch = button("↓", "Следующее совпадение", () -> selectMatch(web, true));
            addToolbarButton(findBar, previousMatch);
            addToolbarButton(findBar, nextMatch);
            addToolbarButton(findBar, button("×", "Закрыть поиск", this::closeFindBar));
            previousMatch.setEnabled(false);
            nextMatch.setEnabled(false);

            web.setFindListener((activeMatch, count, complete) -> {
                if (findWeb != web || !complete || findQuery.length() == 0) return;
                matches.setText(count == 0 ? "0" : (activeMatch + 1) + "/" + count);
                previousMatch.setEnabled(count > 1);
                nextMatch.setEnabled(count > 1);
            });
            findQuery.addTextChangedListener(new TextWatcher() {
                @Override public void beforeTextChanged(CharSequence value, int start, int count, int after) {}
                @Override public void onTextChanged(CharSequence value, int start, int before, int count) {
                    matches.setText("");
                    previousMatch.setEnabled(false);
                    nextMatch.setEnabled(false);
                    if (value.length() == 0) web.clearMatches();
                    else web.findAllAsync(value.toString());
                }
                @Override public void afterTextChanged(Editable value) {}
            });
            findQuery.setOnEditorActionListener((view, action, event) -> {
                if (action != EditorInfo.IME_ACTION_SEARCH) return false;
                if (nextMatch.isEnabled()) selectMatch(web, true);
                else hideKeyboard(findQuery);
                return true;
            });
            root.addView(findBar, root.indexOfChild(content));
        }
        EditText query = findQuery;
        query.requestFocus();
        query.post(() -> {
            if (findQuery == query) {
                getSystemService(InputMethodManager.class).showSoftInput(query, InputMethodManager.SHOW_IMPLICIT);
            }
        });
    }

    private void selectMatch(WebView web, boolean forward) {
        hideKeyboard(findQuery);
        web.findNext(forward);
    }

    private void hideKeyboard(View field) {
        getSystemService(InputMethodManager.class).hideSoftInputFromWindow(field.getWindowToken(), 0);
    }

    private void closeFindBar() {
        if (findBar == null) return;
        hideKeyboard(findQuery);
        findWeb.setFindListener(null);
        findWeb.clearMatches();
        if (findBar.getParent() instanceof ViewGroup parent) parent.removeView(findBar);
        findBar = null;
        findQuery = null;
        findWeb = null;
        previousMatch = null;
        nextMatch = null;
        root.requestFocus();
    }

    private void showMenu() {
        Tab tab = current();
        ArrayList<String> labels = new ArrayList<>();
        ArrayList<Runnable> actions = new ArrayList<>();
        labels.add("Новая вкладка");
        actions.add(this::addTab);
        if (!tab.url.isEmpty()) {
            labels.add("Найти на странице");
            actions.add(this::showFindBar);
            String host = AdFilter.webHost(Uri.parse(tab.url));
            if (tab.web != null && !host.isEmpty()) {
                boolean enabled = adFilterEnabled(host);
                labels.add(enabled ? "Отключить блокировку рекламы для сайта"
                        : "Включить блокировку рекламы для сайта");
                actions.add(() -> setSiteProtection(host, !enabled));
            }
            boolean saved = bookmarks.containsKey(tab.url);
            labels.add(saved ? "Удалить закладку" : "Добавить закладку");
            actions.add(() -> {
                if (saved) bookmarks.remove(tab.url);
                else bookmarks.put(tab.url, tabLabel(tab));
                writeEntries("bookmarks", bookmarks);
                Toast.makeText(this, saved ? "Закладка удалена" : "Закладка добавлена", Toast.LENGTH_SHORT).show();
            });
            labels.add("Поделиться страницей");
            actions.add(() -> startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND)
                    .setType("text/plain").putExtra(Intent.EXTRA_TEXT, tab.url), null)));
        }
        labels.add("Закладки");
        actions.add(() -> showEntries("Закладки", bookmarks, true));
        labels.add("История");
        actions.add(() -> showEntries("История", history, false));
        labels.add("Проверить обновления");
        actions.add(this::checkForUpdate);
        labels.add("Цвет акцента");
        actions.add(this::showAccentPalette);
        new AlertDialog.Builder(this).setItems(labels.toArray(new String[0]),
                (dialog, index) -> actions.get(index).run()).show();
    }

    private void updateProfileButton() {
        String label = profileName.isEmpty() ? profileEmail : profileName;
        profileButton.setContentDescription(label.isEmpty() ? "Войти в Google" : "Аккаунт Google, " + label);
        profileButton.setTextColor(accent());
        profileButton.setForeground(null);
        if (avatar != null) {
            RoundedBitmapDrawable portrait = RoundedBitmapDrawableFactory.create(getResources(), avatar);
            portrait.setCircular(true);
            profileButton.setBackground(portrait);
            profileButton.setText("");
            return;
        }
        profileButton.setBackground(surface(24, true));
        if (label.isEmpty()) {
            android.graphics.drawable.Drawable icon = getDrawable(R.drawable.ic_profile).mutate();
            icon.setTint(accent());
            profileButton.setForegroundGravity(Gravity.CENTER);
            profileButton.setForeground(icon);
            profileButton.setText("");
        } else {
            profileButton.setText(new String(Character.toChars(label.codePointAt(0)))
                    .toUpperCase(java.util.Locale.ROOT));
        }
    }

    private void loadProfileAvatar() {
        int generation = ++avatarGeneration;
        String source = avatarUrl;
        if (source.isEmpty()) return;
        new Thread(() -> {
            try {
                Bitmap result = GoogleProfile.loadAvatar(source);
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed() || generation != avatarGeneration || result == null) return;
                    avatar = result;
                    updateProfileButton();
                });
            } catch (java.io.IOException ignored) {
                // Initials are available without the profile image.
            }
        }, "Escroll profile image").start();
    }

    private void showProfile() {
        if (profileEmail.isEmpty()) {
            signInWithGoogle();
            return;
        }
        String account = profileName.isEmpty() ? profileEmail : profileName + "\n" + profileEmail;
        new AlertDialog.Builder(this).setTitle("Аккаунт Google")
                .setMessage(account)
                .setPositiveButton("Сменить аккаунт", (dialog, which) -> signInWithGoogle())
                .setNeutralButton("Выйти из Escroll", (dialog, which) -> clearProfile())
                .setNegativeButton("Готово", null)
                .show();
    }

    private void signInWithGoogle() {
        if (googleSignIn.request != null) return;
        String clientId = getString(R.string.google_web_client_id).trim();
        if (clientId.isEmpty()) {
            new AlertDialog.Builder(this).setTitle("Вход в Google")
                    .setMessage("Для этой сборки нужно настроить OAuth Client ID.")
                    .setPositiveButton("Готово", null).show();
            return;
        }
        GetSignInWithGoogleOption option = new GetSignInWithGoogleOption.Builder(clientId).build();
        GetCredentialRequest request = new GetCredentialRequest.Builder().addCredentialOption(option).build();
        googleSignIn.start(this, request);
    }

    private void handleGoogleSignInResult(GetCredentialResponse response) {
        if (response.getCredential() instanceof CustomCredential credential
                && GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL.equals(credential.getType())) {
            try {
                setProfile(GoogleIdTokenCredential.createFrom(credential.getData()));
                Toast.makeText(this, "Вход выполнен", Toast.LENGTH_SHORT).show();
                return;
            } catch (Exception error) {
                if (!(error instanceof GoogleIdTokenParsingException)) throw error;
            }
        }
        showGoogleSignInError("Google вернул ответ, из которого Escroll не смог получить профиль.",
                "PROFILE_RESPONSE");
    }

    private void showGoogleCredentialError(GetCredentialException error) {
        String providerMessage = error.getMessage() == null ? "" : error.getMessage();
        String normalized = providerMessage.toLowerCase(java.util.Locale.ROOT);
        java.util.regex.Matcher status = java.util.regex.Pattern.compile("\\[([0-9]{2,6})\\]")
                .matcher(providerMessage);
        String code = error.getClass().getSimpleName();
        if (status.find()) code += " / " + status.group(1);

        String message;
        if (normalized.contains("developer console") || normalized.contains("developer_error")) {
            message = "Google отклонил конфигурацию OAuth. Проверь Android-клиент, подпись APK и Web Client ID в том же проекте.";
        } else if (error instanceof NoCredentialException) {
            message = "Google не вернул доступный аккаунт. Проверь аккаунт на телефоне и доступ к приложению в Google Cloud.";
        } else if (error instanceof GetCredentialCancellationException) {
            message = "Google не завершил авторизацию. Если ты не отменял вход, проверь, добавлен ли выбранный аккаунт в тестовые пользователи проекта Google Cloud.";
        } else {
            message = "Сервисы Google вернули ошибку после выбора аккаунта.";
        }
        showGoogleSignInError(message, code);
    }

    private void showGoogleSignInError(String message, String code) {
        new AlertDialog.Builder(this).setTitle("Вход в Google не завершён")
                .setMessage(message + "\n\nКод: " + code)
                .setNegativeButton("Закрыть", null)
                .setPositiveButton("Повторить", (dialog, which) -> signInWithGoogle())
                .show();
    }

    private void setProfile(GoogleIdTokenCredential credential) {
        profileEmail = credential.getId();
        profileName = credential.getDisplayName() == null ? "" : credential.getDisplayName();
        avatarUrl = credential.getProfilePictureUri() == null ? "" : credential.getProfilePictureUri().toString();
        avatar = null;
        storage.edit().putString("google_email", profileEmail).putString("google_name", profileName)
                .putString("google_avatar", avatarUrl).apply();
        updateProfileButton();
        loadProfileAvatar();
    }

    private void clearProfile() {
        profileEmail = "";
        profileName = "";
        avatarUrl = "";
        avatar = null;
        avatarGeneration++;
        storage.edit().remove("google_email").remove("google_name").remove("google_avatar").apply();
        updateProfileButton();
    }

    private void checkForUpdate() {
        if (checkingUpdate) return;
        checkingUpdate = true;
        Toast.makeText(this, "Проверяю обновления…", Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            try {
                String installed = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
                ReleaseUpdate update = ReleaseUpdate.check(installed);
                runOnUiThread(() -> showUpdate(update));
            } catch (java.io.IOException | JSONException | android.content.pm.PackageManager.NameNotFoundException error) {
                runOnUiThread(() -> {
                    checkingUpdate = false;
                    if (!isFinishing() && !isDestroyed()) {
                        Toast.makeText(this, "Не удалось проверить обновления", Toast.LENGTH_LONG).show();
                    }
                });
            }
        }, "Escroll update check").start();
    }

    private void showUpdate(ReleaseUpdate update) {
        checkingUpdate = false;
        if (isFinishing() || isDestroyed()) return;
        if (update.message != null) {
            Toast.makeText(this, update.message, Toast.LENGTH_LONG).show();
            return;
        }
        new AlertDialog.Builder(this).setTitle("Escroll " + update.version)
                .setMessage("Доступна новая версия. Скачать APK через Android?")
                .setNegativeButton("Отмена", null)
                .setPositiveButton("Скачать", (dialog, which) -> downloadUpdate(update))
                .show();
    }

    private void downloadUpdate(ReleaseUpdate update) {
        android.app.DownloadManager manager = getSystemService(android.app.DownloadManager.class);
        android.app.DownloadManager.Request request = new android.app.DownloadManager.Request(Uri.parse(update.apkUrl))
                .setTitle("Escroll " + update.version)
                .setMimeType("application/vnd.android.package-archive")
                .setNotificationVisibility(android.app.DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
        if (Build.VERSION.SDK_INT >= 29) {
            request.setDestinationInExternalPublicDir(android.os.Environment.DIRECTORY_DOWNLOADS,
                    "Escroll-" + update.version + ".apk");
        }
        try {
            manager.enqueue(request);
            Toast.makeText(this, "APK загружается", Toast.LENGTH_SHORT).show();
        } catch (IllegalArgumentException | IllegalStateException | SecurityException error) {
            Toast.makeText(this, "Не удалось начать загрузку APK", Toast.LENGTH_LONG).show();
        }
    }

    private void showAccentPalette() {
        LinearLayout palette = column();
        palette.setPadding(dp(16), 0, dp(16), dp(8));
        ScrollView scroll = new ScrollView(this);
        scroll.addView(palette);
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("Цвет акцента")
                .setView(scroll)
                .setNegativeButton("Готово", null)
                .create();
        for (int i = 0; i < ACCENTS.length; i++) {
            int index = i;
            Accent option = ACCENTS[i];
            boolean active = i == accentIndex;
            Button swatch = button((active ? "✓  " : "●  ") + option.label,
                    option.label + (active ? ", выбран" : ""), () -> {
                        dialog.dismiss();
                        if (index == accentIndex) return;
                        accentIndex = index;
                        storage.edit().putInt("accent", accentIndex).apply();
                        dismissKeyboard();
                        content.removeAllViews();
                        buildLayout();
                        showTab();
                    });
            swatch.setTextColor(option.color);
            swatch.setTextSize(16);
            swatch.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
            swatch.setPadding(dp(12), 0, dp(12), 0);
            palette.addView(swatch, new LinearLayout.LayoutParams(-1, dp(48)));
        }
        dialog.show();
    }

    private void showEntries(String title, LinkedHashMap<String, String> entries, boolean saved) {
        AlertDialog.Builder builder = new AlertDialog.Builder(this).setTitle(title).setNegativeButton("Готово", null);
        ArrayList<String> urls = new ArrayList<>(entries.keySet());
        java.util.Collections.reverse(urls);
        if (urls.isEmpty()) {
            builder.setMessage(saved ? "Здесь появятся сохранённые страницы." : "Здесь появятся посещённые страницы.");
        } else {
            String[] labels = new String[urls.size()];
            for (int i = 0; i < urls.size(); i++) labels[i] = entries.get(urls.get(i));
            builder.setItems(labels, (dialog, index) -> navigate(urls.get(index)));
            if (!saved) builder.setNeutralButton("Очистить", (dialog, index) ->
                    new AlertDialog.Builder(this).setMessage("Очистить список посещённых страниц?")
                            .setNegativeButton("Отмена", null)
                            .setPositiveButton("Очистить", (confirm, which) -> {
                                history.clear();
                                dailyLoads.edit().clear().apply();
                                writeEntries("history", history);
                            }).show());
        }
        builder.show();
    }

    private void restoreTabs() {
        try {
            JSONArray urls = new JSONArray(storage.getString("tabs", "[]"));
            for (int i = 0; i < Math.min(urls.length(), MAX_TABS); i++) {
                String url = urls.optString(i);
                Tab tab = new Tab();
                if (Address.isWebUrl(url)) tab.url = url;
                tabs.add(tab);
            }
        } catch (JSONException ignored) {
            tabs.clear();
        }
        if (tabs.isEmpty()) tabs.add(new Tab());
        selected = Math.max(0, Math.min(storage.getInt("selected", 0), tabs.size() - 1));
    }

    private void saveTabs() {
        JSONArray urls = new JSONArray();
        for (Tab tab : tabs) urls.put(tab.url);
        storage.edit().putString("tabs", urls.toString()).putInt("selected", selected).apply();
    }

    private void readEntries(String key, LinkedHashMap<String, String> entries) {
        try {
            JSONArray array = new JSONArray(storage.getString(key, "[]"));
            for (int i = 0; i < array.length(); i++) {
                JSONObject entry = array.getJSONObject(i);
                String url = entry.getString("url");
                if (Address.isWebUrl(url)) entries.put(url, entry.getString("title"));
            }
        } catch (JSONException ignored) {
            entries.clear();
        }
    }

    private void writeEntries(String key, LinkedHashMap<String, String> entries) {
        JSONArray array = new JSONArray();
        for (Map.Entry<String, String> entry : entries.entrySet()) {
            try {
                array.put(new JSONObject().put("url", entry.getKey()).put("title", entry.getValue()));
            } catch (JSONException impossible) {
                throw new AssertionError(impossible);
            }
        }
        storage.edit().putString(key, array.toString()).apply();
        updateHomeStats();
    }

    @Override protected void onDestroy() {
        if (!isChangingConfigurations()) googleSignIn.cancel();
        closeFindBar();
        for (Tab tab : tabs) destroyWebView(tab);
        super.onDestroy();
    }
}
