package app.escroll.browser;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.DownloadManager;
import android.app.Dialog;
import android.app.role.RoleManager;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.database.Cursor;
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
import android.provider.Settings;
import android.text.Editable;
import android.text.TextWatcher;
import android.text.InputType;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.Window;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.webkit.CookieManager;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.PopupWindow;
import android.widget.Switch;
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
import androidx.webkit.ProfileStore;
import androidx.webkit.WebViewCompat;
import androidx.webkit.WebViewFeature;
import com.google.android.libraries.identity.googleid.GetGoogleIdOption;
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption;
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential;
import com.google.android.libraries.identity.googleid.GoogleIdTokenParsingException;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

public final class BrowserActivity extends Activity {
    private static final int BACKGROUND = 0xff101318;
    private static final int SURFACE = 0xff20252d;
    private static final int TEXT = 0xfff0f3f6;
    private static final int MUTED = 0xffaeb9c6;
    private static final int DEFAULT_ACCENT_INDEX = 2;
    private static final String PRIVATE_PROFILE_PREFIX = "escroll-private-";
    private static boolean staleProfilesChecked;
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
    private BrowserDownloads browserDownloads;
    private LinearLayout root;
    private LinearLayout toolbar;
    private Dialog profileDrawer;
    private Dialog articleSheet;
    private Dialog assistantSheet;
    private boolean assistantResearchRunning;
    private Button assistantStatus;
    private Runnable pageMonitor;
    private static final String LAST_SMART_USE = "last_smart_use";
    private Runnable cancelSmartUse;
    private Thread assistantResearchWorker;
    private final Handler smartUseHandler = new Handler(Looper.getMainLooper());
    private PopupWindow assistantPopup;
    private FrameLayout contentFrame;
    private Button assistantButton;
    private Button assistantChatButton;
    private final int[] toolbarLocation = new int[2];
    private float drawerDownX;
    private float drawerDownY;
    private boolean drawerSwipeFromEdge;
    private boolean drawerSwipeOnHeader;
    private boolean drawerSwipeConsumed;
    private FrameLayout content;
    private EditText address;
    private ProgressBar progress;
    private Button back;
    private Button forward;
    private Button tabButton;
    private Button homeButton;
    private Button incognitoButton;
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
    private CancellationSignal signInRequest;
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
    private static final long AUTO_UPDATE_INTERVAL_MS = 60 * 60 * 1000L;
    private static final String AUTO_UPDATE_ENABLED = "auto_update_enabled";
    private static final String LAST_AUTO_UPDATE_CHECK = "last_auto_update_check";
    private boolean checkingUpdate;
    private boolean manualUpdateRequested;
    private static final int OTA_INSTALL_PERMISSION_REQUEST = 24;
    private static final int DEFAULT_BROWSER_ROLE_REQUEST = 25;
    private final Handler otaHandler = new Handler(Looper.getMainLooper());
    private final Runnable otaPoll = this::refreshUpdateDownload;
    private LinearLayout otaPanel;
    private TextView otaStatus;
    private ProgressBar otaProgress;
    private Button otaInstall;
    private boolean foreground;
    private String installedVersion = "";

    private static final String[] SEARCH_NAMES = {"Google", "Яндекс", "DuckDuckGo", "Bing"};
    private static final String[] SEARCH_PREFIXES = {
            "https://www.google.com/search?q=", "https://yandex.ru/search/?text=",
            "https://duckduckgo.com/?q=", "https://www.bing.com/search?q="
    };

    private static final class Tab {
        WebView web;
        String privateProfile;
        String url = "";
        String title = "";
        int progress = 100;
    }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        storage = getSharedPreferences("browser", MODE_PRIVATE);
        browserDownloads = new BrowserDownloads(this);
        try {
            installedVersion = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (android.content.pm.PackageManager.NameNotFoundException ignored) {
            // The updater can still report a manual check failure.
        }
        accentIndex = Math.max(0, Math.min(storage.getInt("accent", DEFAULT_ACCENT_INDEX), ACCENTS.length - 1));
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

    @Override protected void onStart() {
        super.onStart();
        foreground = true;
        if (assistantSheet != null && !assistantResearchRunning && !assistantSheet.isShowing()) {
            assistantSheet.show();
        }
        refreshUpdateDownload();
        checkForAutomaticUpdate();
    }

    @Override protected void onPostResume() {
        super.onPostResume();
        if (Intent.ACTION_VIEW.equals(getIntent().getAction())
                || storage.getBoolean("default_browser_prompt_seen", false)) return;
        storage.edit().putBoolean("default_browser_prompt_seen", true).apply();
        if (isDefaultBrowser()) return;
        new AlertDialog.Builder(this).setTitle("Сделать Escroll основным браузером?")
                .setMessage("Тогда ссылки из других приложений будут открываться в Escroll.")
                .setNegativeButton("Не сейчас", null)
                .setPositiveButton("Выбрать Escroll", (dialog, which) -> requestDefaultBrowser())
                .show();
    }

    private boolean isDefaultBrowser() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            RoleManager roles = getSystemService(RoleManager.class);
            if (roles != null && roles.isRoleAvailable(RoleManager.ROLE_BROWSER)) {
                return roles.isRoleHeld(RoleManager.ROLE_BROWSER);
            }
        }
        Intent webLink = new Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com/"))
                .addCategory(Intent.CATEGORY_BROWSABLE);
        android.content.pm.ResolveInfo resolved = getPackageManager().resolveActivity(
                webLink, android.content.pm.PackageManager.MATCH_DEFAULT_ONLY);
        return resolved != null && resolved.activityInfo != null
                && getPackageName().equals(resolved.activityInfo.packageName);
    }

    private void requestDefaultBrowser() {
        if (isDefaultBrowser()) return;
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                RoleManager roles = getSystemService(RoleManager.class);
                if (roles != null && roles.isRoleAvailable(RoleManager.ROLE_BROWSER)) {
                    startActivityForResult(roles.createRequestRoleIntent(RoleManager.ROLE_BROWSER),
                            DEFAULT_BROWSER_ROLE_REQUEST);
                    return;
                }
            }
            startActivity(new Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS));
        } catch (android.content.ActivityNotFoundException | SecurityException error) {
            Toast.makeText(this, "Выбери Escroll в настройках приложений по умолчанию.",
                    Toast.LENGTH_LONG).show();
        }
    }

    @Override protected void onStop() {
        foreground = false;
        stopPageMonitor();
        otaHandler.removeCallbacks(otaPoll);
        super.onStop();
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (articleSheet != null) articleSheet.dismiss();
        if (assistantSheet != null) assistantSheet.dismiss();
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

        toolbar = new LinearLayout(this);
        toolbar.setGravity(Gravity.CENTER_VERTICAL);
        toolbar.setPadding(dp(8), dp(6), dp(8), dp(6));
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
        profileButton = button("", "Аккаунт Google", this::showProfile);
        profileButton.setTextSize(17);
        updateProfileButton();
        assistantButton = button("", "Режим ассистента", view -> showAssistantControls(view));
        setAssistantIcon(assistantButton, R.drawable.ic_assistant, accent());
        addToolbarButton(toolbar, assistantButton);
        addToolbarButton(toolbar, profileButton);
        Button menuButton = button("", "Меню", this::showMenu);
        menuButton.setForegroundGravity(Gravity.CENTER);
        menuButton.setForeground(getDrawable(R.drawable.ic_grid_menu));
        addToolbarButton(toolbar, menuButton);
        root.addView(toolbar);

        progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progress.setProgressTintList(ColorStateList.valueOf(accent()));
        root.addView(progress, new LinearLayout.LayoutParams(-1, dp(3)));
        buildUpdatePanel();

        contentFrame = new FrameLayout(this);
        content = new FrameLayout(this);
        contentFrame.addView(content, new FrameLayout.LayoutParams(-1, -1));
        assistantChatButton = button("", "Открыть чат Escroll", this::showAssistantSheet);
        setAssistantIcon(assistantChatButton, R.drawable.ic_assistant_chat, BACKGROUND);
        GradientDrawable chatBackground = new GradientDrawable();
        chatBackground.setColor(accent());
        chatBackground.setCornerRadius(dp(28));
        assistantChatButton.setBackground(chatBackground);
        assistantChatButton.setElevation(dp(6));
        FrameLayout.LayoutParams chatParams = new FrameLayout.LayoutParams(dp(54), dp(54),
                Gravity.BOTTOM | Gravity.END);
        chatParams.setMarginEnd(dp(14));
        chatParams.bottomMargin = dp(14);
        contentFrame.addView(assistantChatButton, chatParams);
        assistantStatus = button("", "Остановить задачу ассистента", () -> {
            if (cancelSmartUse != null) cancelSmartUse.run();
        });
        assistantStatus.setTextColor(TEXT);
        assistantStatus.setBackground(surface(24, true));
        assistantStatus.setElevation(dp(8));
        assistantStatus.setPadding(dp(16), 0, dp(16), 0);
        assistantStatus.setVisibility(View.GONE);
        FrameLayout.LayoutParams statusParams = new FrameLayout.LayoutParams(-2, dp(48),
                Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        statusParams.bottomMargin = dp(12);
        contentFrame.addView(assistantStatus, statusParams);
        root.addView(contentFrame, new LinearLayout.LayoutParams(-1, 0, 1));
        updateAssistantControls();
        LinearLayout navigation = new LinearLayout(this);
        navigation.setGravity(Gravity.CENTER_VERTICAL);
        navigation.setPadding(dp(4), 0, dp(4), 0);
        navigation.setBackgroundColor(SURFACE);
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

        homeButton = button("⌂", "Стартовая", this::goHome);
        homeButton.setTextColor(accent());
        homeButton.setBackground(surface(24, true));
        addNav(navigation, homeButton);

        incognitoButton = button("", "Инкогнито", this::openIncognito);
        incognitoButton.setForegroundGravity(Gravity.CENTER);
        incognitoButton.setForeground(getDrawable(R.drawable.ic_incognito).mutate());
        addNav(navigation, incognitoButton);

        tabButton = button("", "Вкладки", this::showTabs);
        tabButton.setTextSize(15);
        tabButton.setTextColor(accent());
        tabButton.setBackground(surface(24, true));
        addNav(navigation, tabButton);

        Button extensions = button("", "Мои расширения", this::showExtensions);
        extensions.setForegroundGravity(Gravity.CENTER);
        extensions.setForeground(getDrawable(R.drawable.ic_extensions));
        addNav(navigation, extensions);
        root.addView(navigation, new LinearLayout.LayoutParams(-1, dp(52)));
        setContentView(root);
        root.requestFocus();
        if (checkingUpdate) showUpdateProgress("Проверяем обновления…", -1, false);
        else if (foreground) refreshUpdateDownload();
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
        return button(text, description, view -> action.run());
    }

    private Button button(String text, String description, View.OnClickListener listener) {
        Button button = new Button(this, null, android.R.attr.borderlessButtonStyle);
        button.setText(text);
        button.setAllCaps(false);
        button.setTextSize(23);
        button.setTextColor(TEXT);
        button.setContentDescription(description);
        button.setMinWidth(0);
        button.setMinimumWidth(0);
        button.setPadding(0, 0, 0, 0);
        button.setOnClickListener(listener);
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
        if (tab.url.isEmpty()) {
            content.addView(tab.privateProfile == null ? home() : incognitoHome());
        } else {
            if (tab.web == null) {
                tab.web = createWebView(tab, null);
                content.addView(tab.web, new FrameLayout.LayoutParams(-1, -1));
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
        boolean global = globalRecommendations;
        NewsState news = global ? worldNews : ukraineNews;
        long age = android.os.SystemClock.elapsedRealtime() - news.loadedAt;
        if (refresh && !news.loading && (news.loadedAt == 0 || age > 10 * 60 * 1000L)) {
            loadRecommendations(global, news);
        }
        LinearLayout regions = new LinearLayout(this);
        addRegionButton(regions, "Украина", false);
        addRegionButton(regions, "Мир", true);
        Button reloadNews = button("↻", "Обновить ленту", () -> {
            if (news.loading) return;
            loadRecommendations(global, news);
            renderRecommendations(false);
        });
        reloadNews.setBackground(surface(24, false));
        reloadNews.setTextColor(accent());
        reloadNews.setEnabled(!news.loading);
        LinearLayout.LayoutParams reloadParams = new LinearLayout.LayoutParams(dp(48), dp(48));
        reloadParams.setMarginStart(dp(8));
        regions.addView(reloadNews, reloadParams);
        LinearLayout.LayoutParams regionParams = new LinearLayout.LayoutParams(-1, -2);
        regionParams.bottomMargin = dp(10);
        list.addView(regions, regionParams);

        for (NewsFeed.Article article : news.articles) addArticle(list, article);
        if (news.articles.isEmpty()) {
            if (news.loading) {
                addHomeHeading(list, "Загружаем новости…", 0);
            } else {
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
        addArticle(list, article, () -> showArticleSheet(article));
    }

    private void addArticle(LinearLayout list, NewsFeed.Article article, Runnable open) {
        String published = android.text.format.DateUtils.getRelativeTimeSpanString(
                article.published.toEpochMilli(), System.currentTimeMillis(),
                android.text.format.DateUtils.MINUTE_IN_MILLIS).toString();
        String source = article.source + " · " + published;
        Button card = button("", article.title + ", " + source, open);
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

    private void showArticleSheet(NewsFeed.Article article) {
        if (articleSheet != null || isFinishing() || isDestroyed()) return;
        Dialog sheet = new Dialog(this);
        sheet.requestWindowFeature(Window.FEATURE_NO_TITLE);
        sheet.setCanceledOnTouchOutside(true);
        articleSheet = sheet;

        LinearLayout panel = column();
        GradientDrawable background = new GradientDrawable();
        background.setColor(BACKGROUND);
        int corner = dp(24);
        background.setCornerRadii(new float[]{corner, corner, corner, corner, 0, 0, 0, 0});
        panel.setBackground(background);
        panel.setPadding(0, dp(8), 0, 0);

        View grip = new View(this);
        GradientDrawable gripBackground = new GradientDrawable();
        gripBackground.setColor(MUTED);
        gripBackground.setCornerRadius(dp(2));
        grip.setBackground(gripBackground);
        FrameLayout gripArea = new FrameLayout(this);
        gripArea.addView(grip, new FrameLayout.LayoutParams(dp(32), dp(4), Gravity.CENTER));
        panel.addView(gripArea, new LinearLayout.LayoutParams(-1, dp(24)));
        gripArea.setOnTouchListener(new View.OnTouchListener() {
            private float downY;
            @Override public boolean onTouch(View view, MotionEvent event) {
                if (event.getActionMasked() == MotionEvent.ACTION_DOWN) downY = event.getRawY();
                if (event.getActionMasked() == MotionEvent.ACTION_UP && event.getRawY() - downY > dp(44)) {
                    sheet.dismiss();
                }
                return true;
            }
        });

        Tab preview = new Tab();
        preview.url = article.url;
        LinearLayout heading = new LinearLayout(this);
        heading.setGravity(Gravity.CENTER_VERTICAL);
        heading.setPadding(dp(14), 0, dp(8), 0);
        TextView title = new TextView(this);
        title.setText(article.title);
        title.setTextColor(TEXT);
        title.setTextSize(15);
        title.setMaxLines(2);
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        heading.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        addToolbarButton(heading, button("↗", "Открыть статью во вкладке", () -> {
            String url = preview.url;
            sheet.dismiss();
            navigate(url);
        }));
        addToolbarButton(heading, button("⋮", "Действия со статьёй",
                view -> showArticleTools(view, preview.web)));
        addToolbarButton(heading, button("×", "Закрыть статью", sheet::dismiss));
        panel.addView(heading);

        ProgressBar loading = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        loading.setProgressTintList(ColorStateList.valueOf(accent()));
        panel.addView(loading, new LinearLayout.LayoutParams(-1, dp(3)));

        preview.web = createWebView(preview, loading);
        panel.addView(preview.web, new LinearLayout.LayoutParams(-1, 0, 1));
        sheet.setOnDismissListener(dialog -> {
            if (articleSheet == sheet) articleSheet = null;
            destroyWebView(preview);
        });
        sheet.setContentView(panel);
        Window window = sheet.getWindow();
        window.setBackgroundDrawableResource(android.R.color.transparent);
        window.setGravity(Gravity.BOTTOM);
        window.setDimAmount(0.38f);
        window.setWindowAnimations(R.style.ArticleSheetAnimation);
        sheet.show();
        int screenHeight = getResources().getConfiguration().screenHeightDp;
        window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, dp(Math.round(screenHeight * 0.86f)));
        preview.web.loadUrl(article.url);
    }

    private void showArticleTools(View anchor, WebView web) {
        if (web == null) return;
        PopupMenu tools = new PopupMenu(this, anchor, Gravity.END);
        tools.getMenu().add(0, 1, 0, "Скрыть элемент");
        tools.getMenu().add(0, 2, 1, "Вернуть скрытое");
        tools.setOnMenuItemClickListener(item -> {
            if (item.getItemId() == 1) pickPageElement(web);
            else restorePageElement(web);
            return true;
        });
        tools.show();
    }

    private void pickPageElement(WebView web) {
        if (web == null) return;
        PageElements.pick(web);
        Toast.makeText(this, "Нажми на элемент, который нужно скрыть", Toast.LENGTH_SHORT).show();
    }

    private void restorePageElement(WebView web) {
        if (web == null) return;
        PageElements.restoreLast(web, restored -> {
            if (!"true".equals(restored) && !isDestroyed() && !isFinishing()) {
                Toast.makeText(this, "На странице нет скрытых элементов", Toast.LENGTH_SHORT).show();
            }
        });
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
        tab.title = "";
        tab.progress = 0;
        if (tab.web == null) showTab();
        else tab.web.loadUrl(url);
        updateControls();
        saveTabs();
    }

    @SuppressWarnings("SetJavaScriptEnabled")
    private WebView createWebView(Tab tab, ProgressBar sheetProgress) {
        WebView web = new WebView(this);
        if (tab.privateProfile != null) WebViewCompat.setProfile(web, tab.privateProfile);
        web.getSettings().setJavaScriptEnabled(true);
        web.getSettings().setDomStorageEnabled(true);
        web.getSettings().setAllowFileAccess(false);
        web.getSettings().setAllowContentAccess(false);
        web.getSettings().setMixedContentMode(android.webkit.WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        web.getSettings().setBuiltInZoomControls(true);
        web.getSettings().setDisplayZoomControls(false);
        CookieManager.getInstance().setAcceptThirdPartyCookies(web, false);
        web.setDownloadListener((url, agent, disposition, mime, size) ->
                browserDownloads.request(url, agent, disposition, mime, tab.privateProfile != null));
        web.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                Uri uri = request.getUrl();
                String scheme = uri.getScheme();
                if (request.isForMainFrame() && "https".equalsIgnoreCase(scheme)
                        && "accounts.google.com".equalsIgnoreCase(uri.getHost())
                        && !tab.url.isEmpty()) {
                    String path = uri.getPath();
                    if (path != null && (path.contains("/oauth") || path.startsWith("/gsi/"))) {
                        offerExternalSignIn(tab.url);
                        return true;
                    }
                }
                if ("https".equalsIgnoreCase(scheme) || "http".equalsIgnoreCase(scheme)) return false;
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
                if (view != tab.web || !Address.isWebUrl(url)) return;
                if (!url.equals(tab.url)) tab.title = "";
                tab.url = url;
                if (tab == current()) updateControls();
                if (sheetProgress == null) saveTabs();
            }

            @Override public void onPageFinished(WebView view, String url) {
                if (view != tab.web || !url.equals(tab.url)) return;
                String title = view.getTitle();
                tab.title = title == null ? "" : title;
                if (tab.privateProfile != null) {
                    if (tab == current()) updateControls();
                    return;
                }
                history.remove(url);
                history.put(url, tabLabel(tab));
                while (history.size() > MAX_HISTORY) history.remove(history.keySet().iterator().next());
                recordPageLoad();
                writeEntries("history", history);
                if (tab == current()) updateControls();
            }
        });
        web.setWebChromeClient(new WebChromeClient() {
            @Override public void onProgressChanged(WebView view, int value) {
                if (view != tab.web) return;
                tab.progress = value;
                if (sheetProgress != null) {
                    sheetProgress.setProgress(value);
                    sheetProgress.setVisibility(value < 100 ? View.VISIBLE : View.INVISIBLE);
                }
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

    private void offerExternalSignIn(String site) {
        new AlertDialog.Builder(this).setTitle("Вход через Google на сайте")
                .setMessage("Google может отклонить вход в WebView. Открой сайт в другом браузере и начни вход заново. Сессия останется в том браузере.")
                .setNegativeButton("Отмена", null)
                .setPositiveButton("Выбрать браузер", (dialog, which) -> openExternalBrowser(site))
                .show();
    }

    private void openExternalBrowser(String address) {
        if (!Address.isWebUrl(address)) return;
        Intent view = new Intent(Intent.ACTION_VIEW, Uri.parse(address)).addCategory(Intent.CATEGORY_BROWSABLE);
        Intent browser = new Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com/"))
                .addCategory(Intent.CATEGORY_BROWSABLE);
        List<android.content.pm.ResolveInfo> choices = new ArrayList<>();
        for (android.content.pm.ResolveInfo resolved : getPackageManager().queryIntentActivities(browser,
                android.content.pm.PackageManager.MATCH_DEFAULT_ONLY)) {
            if (!getPackageName().equals(resolved.activityInfo.packageName)) choices.add(resolved);
        }
        if (choices.isEmpty()) {
            Toast.makeText(this, "Другой браузер не найден", Toast.LENGTH_SHORT).show();
            return;
        }
        String[] labels = new String[choices.size()];
        for (int i = 0; i < labels.length; i++) labels[i] = choices.get(i).loadLabel(getPackageManager()).toString();
        new AlertDialog.Builder(this).setTitle("Открыть в другом браузере")
                .setItems(labels, (dialog, index) -> {
                    android.content.pm.ActivityInfo target = choices.get(index).activityInfo;
                    try {
                        startActivity(view.setClassName(target.packageName, target.name));
                    } catch (android.content.ActivityNotFoundException | SecurityException error) {
                        Toast.makeText(this, "Не удалось открыть браузер", Toast.LENGTH_SHORT).show();
                    }
                }).setNegativeButton("Отмена", null).show();
    }

    private void updateTabButton() {
        String label = tabLabel(current());
        String text = String.valueOf(tabs.size());
        if (!text.contentEquals(tabButton.getText())) tabButton.setText(text);
        tabButton.setContentDescription("Вкладки, открыто " + tabs.size() + ". " + label);
    }

    private void updateControls() {
        Tab tab = current();
        boolean atHome = tab.url.isEmpty();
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
        boolean privateMode = tab.privateProfile != null;
        incognitoButton.setSelected(privateMode);
        incognitoButton.getForeground().setTint(privateMode ? accent() : TEXT);
        address.setHint(privateMode ? "Инкогнито · " + SEARCH_NAMES[searchEngineIndex]
                : "Поиск · " + SEARCH_NAMES[searchEngineIndex]);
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
        if (current().url.isEmpty()) return;
        Tab old = current();
        Tab home = new Tab();
        home.privateProfile = old.privateProfile;
        tabs.set(selected, home);
        showTab();
        destroyWebView(old);
        saveTabs();
    }

    private View incognitoHome() {
        LinearLayout panel = column();
        panel.setPadding(dp(24), dp(32), dp(24), dp(24));
        addHomeHeading(panel, "Инкогнито", 0);
        TextView message = new TextView(this);
        message.setText("Введи адрес или запрос в строке поиска. Эта вкладка использует отдельный профиль сайтов и не сохраняется в истории Escroll.");
        message.setTextColor(MUTED);
        message.setTextSize(15);
        panel.addView(message);
        return panel;
    }

    private void openIncognito() {
        for (int i = 0; i < tabs.size(); i++) {
            if (tabs.get(i).privateProfile != null) {
                selectTab(i);
                return;
            }
        }
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) {
            new AlertDialog.Builder(this).setTitle("Инкогнито")
                    .setMessage("Для отдельного профиля инкогнито обнови Android System WebView.")
                    .setPositiveButton("Готово", null).show();
            return;
        }
        if (!canAddTab()) return;
        if (!staleProfilesChecked) {
            staleProfilesChecked = true;
            for (String name : ProfileStore.getInstance().getAllProfileNames()) {
                if (name.startsWith(PRIVATE_PROFILE_PREFIX)) deletePrivateProfile(name);
            }
        }
        Tab tab = new Tab();
        tab.privateProfile = PRIVATE_PROFILE_PREFIX + java.util.UUID.randomUUID();
        tabs.add(tab);
        selectTab(tabs.size() - 1);
    }

    private void deletePrivateProfile(String name) {
        if (name == null || !WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) return;
        try {
            ProfileStore.getInstance().deleteProfile(name);
        } catch (IllegalStateException ignored) {
            // A profile still held by WebView is retried in the next process.
        }
    }

    private void showExtensions() {
        new AlertDialog.Builder(this).setTitle("Мои расширения")
                .setMessage("Расширения пока не подключены.")
                .setPositiveButton("Готово", null).show();
    }

    private boolean canAddTab() {
        if (tabs.size() < MAX_TABS) return true;
        Toast.makeText(this, "Можно открыть до " + MAX_TABS + " вкладок", Toast.LENGTH_SHORT).show();
        return false;
    }

    private void addTab() {
        if (!canAddTab()) return;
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
        deletePrivateProfile(removed.privateProfile);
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
        String title = tab.title.isEmpty() ? tab.url : tab.title;
        if (tab.privateProfile != null) return title.isEmpty() ? "Инкогнито" : "Инкогнито · " + title;
        return title.isEmpty() ? "Новая вкладка" : title;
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
            root.addView(findBar, root.indexOfChild(contentFrame));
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

    private record MenuAction(String label, Runnable run) {}

    private void showMenu() {
        Tab tab = current();
        List<MenuAction> browser = java.util.Arrays.asList(
                new MenuAction("Новая вкладка", this::addTab),
                new MenuAction("Закладки", () -> showEntries("Закладки", bookmarks, true)),
                new MenuAction("Загрузки", () -> browserDownloads.show(tab.privateProfile != null)),
                new MenuAction("История", () -> showEntries("История", history, false)));
        ArrayList<MenuAction> page = new ArrayList<>();
        if (!tab.url.isEmpty()) {
            page.add(new MenuAction("Найти на странице", this::showFindBar));
            page.add(new MenuAction("Скрыть элемент", () -> pickPageElement(tab.web)));
            page.add(new MenuAction("Вернуть скрытое", () -> restorePageElement(tab.web)));
            page.add(new MenuAction(tab.progress < 100 ? "Остановить загрузку" : "Обновить страницу", () -> {
                if (tab.web == null) return;
                if (tab.progress < 100) {
                    tab.web.stopLoading();
                    tab.progress = 100;
                    updateControls();
                } else {
                    tab.web.reload();
                }
            }));
            if (tab.privateProfile == null) {
                boolean saved = bookmarks.containsKey(tab.url);
                page.add(new MenuAction(saved ? "Удалить закладку" : "Добавить закладку", () -> {
                    if (saved) bookmarks.remove(tab.url);
                    else bookmarks.put(tab.url, tabLabel(tab));
                    writeEntries("bookmarks", bookmarks);
                    Toast.makeText(this, saved ? "Закладка удалена" : "Закладка добавлена", Toast.LENGTH_SHORT).show();
                }));
            }
            page.add(new MenuAction("Открыть в другом браузере", () -> openExternalBrowser(tab.url)));
            page.add(new MenuAction("Поделиться страницей", () -> startActivity(Intent.createChooser(
                    new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, tab.url), null))));
        }

        ArrayList<MenuAction> settings = new ArrayList<>();
        if (!isDefaultBrowser()) {
            settings.add(new MenuAction("Сделать основным браузером", this::requestDefaultBrowser));
        }
        settings.add(new MenuAction("Проверить обновления", () -> checkForUpdate(true)));
        boolean automatic = storage.getBoolean(AUTO_UPDATE_ENABLED, true);
        settings.add(new MenuAction(automatic ? "Автозагрузка обновлений: вкл." : "Автозагрузка обновлений: выкл.", () -> {
            storage.edit().putBoolean(AUTO_UPDATE_ENABLED, !automatic)
                    .remove(LAST_AUTO_UPDATE_CHECK).apply();
            Toast.makeText(this, automatic ? "Автозагрузка выключена" : "Автозагрузка включена",
                    Toast.LENGTH_SHORT).show();
            if (!automatic) checkForAutomaticUpdate();
        }));
        settings.add(new MenuAction("Настройки ассистента", this::showAssistantSettings));
        settings.add(new MenuAction("Цвет акцента", this::showAccentPalette));

        dismissKeyboard();
        Dialog sheet = new Dialog(this);
        sheet.requestWindowFeature(Window.FEATURE_NO_TITLE);
        sheet.setCanceledOnTouchOutside(true);
        LinearLayout panel = column();
        GradientDrawable background = new GradientDrawable();
        background.setColor(BACKGROUND);
        int corner = dp(26);
        background.setCornerRadii(new float[]{corner, corner, corner, corner, 0, 0, 0, 0});
        panel.setBackground(background);
        panel.setPadding(dp(16), dp(12), dp(16), dp(12));

        LinearLayout heading = new LinearLayout(this);
        heading.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = new TextView(this);
        title.setText("Меню");
        title.setTextColor(TEXT);
        title.setTextSize(20);
        heading.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        addToolbarButton(heading, button("×", "Закрыть меню", sheet::dismiss));
        panel.addView(heading);

        LinearLayout header = new LinearLayout(this);
        header.setPadding(0, dp(6), 0, dp(10));
        panel.addView(header, new LinearLayout.LayoutParams(-1, -2));
        ScrollView scroll = new ScrollView(this);
        LinearLayout items = column();
        scroll.addView(items, new ScrollView.LayoutParams(-1, -2));
        panel.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));

        String[] sections = {"Браузер", "Страница", "Настройки"};
        List<List<MenuAction>> content = java.util.Arrays.asList(browser, page, settings);
        for (int i = 0; i < sections.length; i++) {
            int index = i;
            Button pill = button(sections[i], sections[i], () -> {
                renderMenuSection(sheet, header, items, content.get(index), index);
                scroll.scrollTo(0, 0);
            });
            pill.setTextSize(13);
            pill.setSingleLine(true);
            pill.setPadding(dp(4), 0, dp(4), 0);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, dp(44), 1);
            if (i > 0) params.setMarginStart(dp(6));
            header.addView(pill, params);
        }
        renderMenuSection(sheet, header, items, browser, 0);
        sheet.setContentView(panel);
        Window window = sheet.getWindow();
        window.setBackgroundDrawableResource(android.R.color.transparent);
        window.setGravity(Gravity.BOTTOM);
        window.setDimAmount(0.38f);
        window.setWindowAnimations(R.style.ArticleSheetAnimation);
        sheet.show();
        int screenHeight = getResources().getConfiguration().screenHeightDp;
        window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, dp(Math.min(460, Math.round(screenHeight * 0.72f))));
    }

    private void renderMenuSection(Dialog sheet, LinearLayout header, LinearLayout items,
            List<MenuAction> actions, int selected) {
        for (int i = 0; i < header.getChildCount(); i++) {
            Button pill = (Button) header.getChildAt(i);
            boolean active = i == selected;
            pill.setSelected(active);
            pill.setTextColor(active ? accent() : TEXT);
            pill.setBackground(surface(24, active));
        }
        items.removeAllViews();
        if (actions.isEmpty()) {
            addHomeHeading(items, "Открой сайт, чтобы увидеть действия со страницей", 8);
            return;
        }
        for (MenuAction action : actions) {
            Button row = button(action.label(), action.label(), () -> {
                sheet.dismiss();
                action.run().run();
            });
            row.setTextSize(15);
            row.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
            row.setPadding(dp(16), dp(8), dp(16), dp(8));
            row.setMinHeight(dp(48));
            row.setBackground(surface(18, false));
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
            params.bottomMargin = dp(6);
            items.addView(row, params);
        }
    }

    private void updateProfileButton() {
        String label = profileName.isEmpty() ? profileEmail : profileName;
        profileButton.setContentDescription(label.isEmpty() ? "Профиль Escroll" : "Профиль Escroll, " + label);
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

    @Override public boolean dispatchTouchEvent(MotionEvent event) {
        if (toolbar == null) return super.dispatchTouchEvent(event);
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            drawerSwipeConsumed = false;
            drawerDownX = event.getRawX();
            drawerDownY = event.getRawY();
            toolbar.getLocationOnScreen(toolbarLocation);
            float left = toolbarLocation[0];
            float top = toolbarLocation[1];
            drawerSwipeFromEdge = drawerDownX >= left && drawerDownX <= left + dp(28);
            drawerSwipeOnHeader = drawerDownX >= left && drawerDownX < left + toolbar.getWidth()
                    && drawerDownY >= top && drawerDownY < top + toolbar.getHeight();
        } else if (drawerSwipeConsumed) {
            return true;
        } else if (action == MotionEvent.ACTION_POINTER_DOWN) {
            drawerSwipeOnHeader = false;
            drawerSwipeFromEdge = false;
        } else if (action == MotionEvent.ACTION_MOVE && !address.hasFocus() && findBar == null) {
            float dx = event.getRawX() - drawerDownX;
            float dy = event.getRawY() - drawerDownY;
            if (Math.abs(dy) > dp(22) && Math.abs(dy) >= Math.abs(dx)) {
                drawerSwipeOnHeader = false;
                drawerSwipeFromEdge = false;
            }
            boolean inward = drawerSwipeFromEdge && dx > dp(56);
            boolean leftward = drawerSwipeOnHeader && dx < -dp(56);
            if ((inward || leftward) && Math.abs(dx) > Math.abs(dy) * 1.5f) {
                MotionEvent cancel = MotionEvent.obtain(event);
                cancel.setAction(MotionEvent.ACTION_CANCEL);
                super.dispatchTouchEvent(cancel);
                cancel.recycle();
                drawerSwipeConsumed = true;
                showProfile();
                return true;
            }
        }
        return super.dispatchTouchEvent(event);
    }

    private void showProfile() {
        if (profileDrawer != null || isFinishing() || isDestroyed()) return;
        dismissKeyboard();
        Dialog drawer = new Dialog(this);
        drawer.requestWindowFeature(Window.FEATURE_NO_TITLE);
        drawer.setCanceledOnTouchOutside(true);
        drawer.setOnDismissListener(dialog -> {
            if (profileDrawer == drawer) profileDrawer = null;
        });
        profileDrawer = drawer;

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(BACKGROUND);
        LinearLayout panel = column();
        panel.setPadding(dp(20), dp(16), dp(20), dp(24));
        scroll.addView(panel);

        LinearLayout heading = new LinearLayout(this);
        heading.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = new TextView(this);
        title.setText("Профиль Escroll");
        title.setTextColor(TEXT);
        title.setTextSize(20);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        heading.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        heading.addView(button("×", "Закрыть профиль", drawer::dismiss),
                new LinearLayout.LayoutParams(dp(48), dp(48)));
        panel.addView(heading);

        ImageView portrait = new ImageView(this);
        portrait.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        if (avatar != null) {
            RoundedBitmapDrawable drawable = RoundedBitmapDrawableFactory.create(getResources(), avatar);
            drawable.setCircular(true);
            portrait.setImageDrawable(drawable);
        } else {
            portrait.setBackground(surface(32, true));
            portrait.setImageResource(R.drawable.ic_profile);
            portrait.setScaleType(ImageView.ScaleType.CENTER);
            portrait.setImageTintList(ColorStateList.valueOf(accent()));
        }
        LinearLayout.LayoutParams portraitParams = new LinearLayout.LayoutParams(dp(64), dp(64));
        portraitParams.topMargin = dp(18);
        panel.addView(portrait, portraitParams);

        boolean signedIn = !profileEmail.isEmpty();
        TextView account = new TextView(this);
        account.setText(signedIn && !profileName.isEmpty() ? profileName : "Аккаунт Google");
        account.setTextColor(TEXT);
        account.setTextSize(17);
        account.setPadding(0, dp(12), 0, dp(4));
        panel.addView(account);
        if (signedIn) {
            TextView email = new TextView(this);
            email.setText(profileEmail);
            email.setTextColor(MUTED);
            email.setTextSize(14);
            panel.addView(email);
        }
        addProfileAction(panel, signedIn ? "Сменить аккаунт" : "Войти в Google", () -> {
            drawer.dismiss();
            signInWithGoogle();
        });
        if (signedIn) {
            addProfileAction(panel, "Выйти из Escroll", () -> {
                drawer.dismiss();
                clearProfile();
            });
        }

        drawer.setContentView(scroll);
        Window window = drawer.getWindow();
        window.setBackgroundDrawableResource(android.R.color.transparent);
        window.setGravity(Gravity.LEFT | Gravity.TOP);
        window.setDimAmount(0.42f);
        window.setWindowAnimations(R.style.ProfileDrawerAnimation);
        drawer.show();
        int screenWidth = getResources().getConfiguration().screenWidthDp;
        window.setLayout(dp(Math.min(320, screenWidth - 40)), ViewGroup.LayoutParams.MATCH_PARENT);
    }

    private void addProfileAction(LinearLayout panel, String label, Runnable action) {
        Button item = button(label, label, action);
        item.setTextSize(15);
        item.setTextColor(accent());
        item.setBackground(surface(18, true));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = dp(12);
        item.setMinHeight(dp(48));
        panel.addView(item, params);
    }

    private void signInWithGoogle() {
        signInWithGoogle(false);
    }

    private void signInWithGoogle(boolean alternate) {
        if (signInRequest != null) return;
        String clientId = getString(R.string.google_web_client_id).trim();
        if (clientId.isEmpty()) {
            new AlertDialog.Builder(this).setTitle("Вход в Google")
                    .setMessage("Для этой сборки нужно настроить OAuth Client ID.")
                    .setPositiveButton("Готово", null).show();
            return;
        }
        GetCredentialRequest.Builder requestBuilder = new GetCredentialRequest.Builder();
        if (alternate) {
            requestBuilder.addCredentialOption(new GetGoogleIdOption.Builder()
                    .setServerClientId(clientId)
                    .setFilterByAuthorizedAccounts(false)
                    .setAutoSelectEnabled(false)
                    .build());
        } else {
            requestBuilder.addCredentialOption(new GetSignInWithGoogleOption.Builder(clientId).build());
        }
        GetCredentialRequest request = requestBuilder.build();
        signInRequest = new CancellationSignal();
        CredentialManager.create(this).getCredentialAsync(this, request, signInRequest, this::runOnUiThread,
                new CredentialManagerCallback<GetCredentialResponse, GetCredentialException>() {
                    @Override public void onResult(GetCredentialResponse response) {
                        signInRequest = null;
                        if (isFinishing() || isDestroyed()) return;
                        if (response.getCredential() instanceof CustomCredential credential
                                && GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL.equals(credential.getType())) {
                            try {
                                setProfile(GoogleIdTokenCredential.createFrom(credential.getData()));
                                Toast.makeText(BrowserActivity.this, "Вход выполнен", Toast.LENGTH_SHORT).show();
                                return;
                            } catch (Exception error) {
                                if (!(error instanceof GoogleIdTokenParsingException)) throw error;
                            }
                        }
                        showGoogleSignInError("Google вернул ответ, из которого Escroll не смог получить профиль.",
                                "PROFILE_RESPONSE", !alternate);
                    }

                    @Override public void onError(GetCredentialException error) {
                        signInRequest = null;
                        if (!isFinishing() && !isDestroyed()) showGoogleCredentialError(error, alternate);
                    }
                });
    }

    private void showGoogleCredentialError(GetCredentialException error, boolean alternate) {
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
        showGoogleSignInError(message, code, !alternate);
    }

    private void showGoogleSignInError(String message, String code, boolean offerAlternate) {
        new AlertDialog.Builder(this).setTitle("Вход в Google не завершён")
                .setMessage(message + "\n\nКод: " + code)
                .setNegativeButton("Закрыть", null)
                .setPositiveButton(offerAlternate ? "Другой способ" : "Повторить",
                        (dialog, which) -> signInWithGoogle(offerAlternate))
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

    private void checkForAutomaticUpdate() {
        if (!storage.getBoolean(AUTO_UPDATE_ENABLED, true)) return;
        long now = System.currentTimeMillis();
        long elapsed = now - storage.getLong(LAST_AUTO_UPDATE_CHECK, 0);
        if (elapsed >= 0 && elapsed < AUTO_UPDATE_INTERVAL_MS) return;
        storage.edit().putLong(LAST_AUTO_UPDATE_CHECK, now).apply();
        checkForUpdate(false);
    }

    private void buildUpdatePanel() {
        otaPanel = column();
        otaPanel.setPadding(dp(12), dp(6), dp(12), dp(8));
        otaPanel.setBackgroundColor(SURFACE);
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        otaStatus = new TextView(this);
        otaStatus.setTextColor(TEXT);
        otaStatus.setTextSize(13);
        otaStatus.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        row.addView(otaStatus, new LinearLayout.LayoutParams(0, -2, 1));
        otaInstall = button("Установить", "Установить обновление", this::openUpdateInstaller);
        otaInstall.setTextColor(accent());
        otaInstall.setTextSize(14);
        otaInstall.setPadding(dp(8), 0, dp(8), 0);
        row.addView(otaInstall, new LinearLayout.LayoutParams(-2, dp(48)));
        otaPanel.addView(row);
        otaProgress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        otaProgress.setProgressTintList(ColorStateList.valueOf(accent()));
        otaProgress.setIndeterminateTintList(ColorStateList.valueOf(accent()));
        LinearLayout.LayoutParams progressParams = new LinearLayout.LayoutParams(-1, dp(4));
        progressParams.topMargin = dp(6);
        otaPanel.addView(otaProgress, progressParams);
        otaPanel.setVisibility(View.GONE);
        root.addView(otaPanel);
    }

    private void showUpdateProgress(String text, int percent, boolean ready) {
        otaPanel.setVisibility(View.VISIBLE);
        if (!text.contentEquals(otaStatus.getText())) otaStatus.setText(text);
        otaInstall.setVisibility(ready ? View.VISIBLE : View.GONE);
        otaProgress.setVisibility(ready ? View.GONE : View.VISIBLE);
        if (!ready) {
            otaProgress.setIndeterminate(percent < 0);
            if (percent >= 0) otaProgress.setProgress(percent, true);
        }
    }

    private void checkForUpdate(boolean manual) {
        if (manual) manualUpdateRequested = true;
        if (checkingUpdate) return;
        checkingUpdate = true;
        if (manual || otaPanel.getVisibility() != View.VISIBLE) {
            showUpdateProgress("Проверяем обновления…", -1, false);
        }
        new Thread(() -> {
            try {
                ReleaseUpdate update = installedVersion.isEmpty() ? null : ReleaseUpdate.check(installedVersion);
                runOnUiThread(() -> showUpdate(update));
            } catch (java.io.IOException | JSONException error) {
                runOnUiThread(() -> showUpdate(null));
            }
        }, "Escroll update check").start();
    }

    private void showUpdate(ReleaseUpdate update) {
        checkingUpdate = false;
        boolean manual = manualUpdateRequested;
        manualUpdateRequested = false;
        if (isFinishing() || isDestroyed()) return;
        if (update == null || update.message != null) {
            if (manual) {
                String message = update == null ? "Не удалось проверить обновления" : update.message;
                Toast.makeText(this, message, Toast.LENGTH_LONG).show();
            }
        } else if (manual || storage.getBoolean(AUTO_UPDATE_ENABLED, true)) {
            downloadUpdate(update, manual);
        }
        refreshUpdateDownload();
    }

    private void downloadUpdate(ReleaseUpdate update, boolean manual) {
        DownloadManager manager = getSystemService(DownloadManager.class);
        if (manager == null) {
            if (manual) Toast.makeText(this, "Системные загрузки недоступны", Toast.LENGTH_LONG).show();
            return;
        }
        String idKey = "ota_download_" + update.version;
        try {
            long id = storage.getLong(idKey, -1);
            DownloadState previous = findDownload(manager, id);
            if (previous == null || previous.status == DownloadManager.STATUS_FAILED) {
                if (previous != null) manager.remove(id);
                DownloadManager.Request request = new DownloadManager.Request(Uri.parse(update.apkUrl))
                        .setTitle("Escroll " + update.version)
                        .setMimeType("application/vnd.android.package-archive")
                        .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
                request.setDestinationInExternalFilesDir(this, android.os.Environment.DIRECTORY_DOWNLOADS,
                        "Escroll-" + update.version + ".apk");
                id = manager.enqueue(request);
            }
            storage.edit().putLong(idKey, id).putString("ota_active_version", update.version)
                    .putString("ota_from_version", installedVersion).apply();
        } catch (IllegalArgumentException | IllegalStateException | SecurityException error) {
            if (manual) Toast.makeText(this, "Не удалось начать загрузку APK", Toast.LENGTH_LONG).show();
        }
    }

    private void refreshUpdateDownload() {
        otaHandler.removeCallbacks(otaPoll);
        if (!foreground || checkingUpdate || isFinishing() || isDestroyed()) return;
        String version = activeUpdateVersion();
        if (version.isEmpty()) {
            otaPanel.setVisibility(View.GONE);
            return;
        }
        DownloadManager manager = getSystemService(DownloadManager.class);
        DownloadState download = findDownload(manager, storage.getLong("ota_download_" + version, -1));
        if (download == null || download.status == DownloadManager.STATUS_FAILED) {
            otaPanel.setVisibility(View.GONE);
            if (download != null) {
                storage.edit().remove("ota_active_version").apply();
                Toast.makeText(this, "Загрузка обновления не удалась. Проверь обновления ещё раз.",
                        Toast.LENGTH_LONG).show();
            }
        } else if (download.status == DownloadManager.STATUS_SUCCESSFUL) {
            showUpdateProgress("Escroll " + version + " скачан", 100, true);
        } else {
            int percent = download.total > 0
                    ? Math.max(0, Math.min(100, (int) (download.bytes * 100.0 / download.total))) : -1;
            String detail = percent >= 0 ? " · " + percent + "%" : "";
            String status = download.status == DownloadManager.STATUS_PAUSED
                    ? "Ожидает загрузки" : "Скачиваем Escroll " + version;
            showUpdateProgress(status + detail, percent, false);
            otaHandler.postDelayed(otaPoll, 750);
        }
    }

    private String activeUpdateVersion() {
        if (!installedVersion.equals(storage.getString("ota_from_version", ""))) return "";
        return storage.getString("ota_active_version", "");
    }

    private DownloadState findDownload(DownloadManager manager, long id) {
        if (manager == null || id < 0) return null;
        try (Cursor cursor = manager.query(new DownloadManager.Query().setFilterById(id))) {
            if (cursor == null || !cursor.moveToFirst()) return null;
            return new DownloadState(
                    cursor.getInt(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS)),
                    cursor.getLong(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)),
                    cursor.getLong(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)));
        } catch (IllegalArgumentException | IllegalStateException | SecurityException error) {
            return null;
        }
    }

    private static final class DownloadState {
        final int status;
        final long bytes;
        final long total;

        DownloadState(int status, long bytes, long total) {
            this.status = status;
            this.bytes = bytes;
            this.total = total;
        }
    }

    private void openUpdateInstaller() {
        String version = activeUpdateVersion();
        DownloadManager manager = getSystemService(DownloadManager.class);
        if (version.isEmpty() || manager == null) return;
        Uri apk = manager.getUriForDownloadedFile(storage.getLong("ota_download_" + version, -1));
        if (apk == null) {
            Toast.makeText(this, "APK недоступен. Проверь обновления ещё раз.", Toast.LENGTH_LONG).show();
            return;
        }
        try {
            if (!getPackageManager().canRequestPackageInstalls()) {
                Intent settings = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:" + getPackageName()));
                startActivityForResult(settings, OTA_INSTALL_PERMISSION_REQUEST);
                return;
            }
            Intent install = new Intent(Intent.ACTION_VIEW).setDataAndType(apk, "application/vnd.android.package-archive")
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(install);
        } catch (android.content.ActivityNotFoundException | SecurityException error) {
            Toast.makeText(this, "Android не смог открыть установщик", Toast.LENGTH_LONG).show();
        }
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == OTA_INSTALL_PERMISSION_REQUEST && getPackageManager().canRequestPackageInstalls()) {
            openUpdateInstaller();
        }
    }

    private static final String ASSISTANT_OVERLAY_ENABLED = "assistant_overlay_enabled";

    private void setAssistantIcon(Button button, int resource, int color) {
        android.graphics.drawable.Drawable icon = getDrawable(resource).mutate();
        icon.setTint(color);
        button.setForegroundGravity(Gravity.CENTER);
        button.setForeground(icon);
    }

    private void updateAssistantControls() {
        boolean enabled = storage.getBoolean(ASSISTANT_OVERLAY_ENABLED, false);
        assistantButton.setSelected(enabled);
        assistantButton.setContentDescription(enabled ? "Режим ассистента, включён" : "Режим ассистента, выключен");
        assistantButton.setBackground(surface(24, enabled));
        assistantChatButton.setVisibility(enabled && !assistantResearchRunning ? View.VISIBLE : View.GONE);
        if (!enabled) {
            content.setForeground(null);
            return;
        }
        GradientDrawable outline = new GradientDrawable();
        outline.setColor(android.graphics.Color.TRANSPARENT);
        outline.setStroke(dp(2), accent());
        content.setForeground(outline);
    }

    private void showAssistantControls(View anchor) {
        if (assistantPopup != null) return;
        LinearLayout items = column();
        items.setPadding(dp(14), dp(8), dp(14), dp(8));
        Switch active = new Switch(this);
        active.setText("Режим ассистента");
        active.setTextColor(TEXT);
        active.setTextSize(15);
        active.setMinHeight(dp(48));
        active.setChecked(storage.getBoolean(ASSISTANT_OVERLAY_ENABLED, false));
        items.addView(active, new LinearLayout.LayoutParams(-1, -2));

        int screenWidth = getResources().getConfiguration().screenWidthDp;
        PopupWindow popup = new PopupWindow(items, dp(Math.min(256, screenWidth - 16)), -2, true);
        popup.setBackgroundDrawable(surface(18, true));
        popup.setOutsideTouchable(true);
        popup.setElevation(dp(8));
        popup.setOnDismissListener(() -> {
            if (assistantPopup == popup) assistantPopup = null;
        });
        assistantPopup = popup;
        active.setOnCheckedChangeListener((view, enabled) -> {
            storage.edit().putBoolean(ASSISTANT_OVERLAY_ENABLED, enabled).apply();
            updateAssistantControls();
            popup.dismiss();
        });

        Button settings = button("Настройки", "Настройки ассистента", () -> {
            popup.dismiss();
            showAssistantSettings();
        });
        settings.setTextSize(15);
        settings.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        items.addView(settings, new LinearLayout.LayoutParams(-1, dp(48)));
        popup.showAsDropDown(anchor, 0, dp(4), Gravity.END);
    }

    private static final int OPENROUTER_MODE = 3;
    private static final String[] ASSISTANT_MODES = {
            "Офлайн-помощник", "Свой сервер OpenAI", "Свой сервер Claude", "OpenRouter"
    };

    private int assistantMode() {
        int mode = storage.getInt("assistant_mode", 0);
        return mode >= 0 && mode < ASSISTANT_MODES.length ? mode : 0;
    }

    private void showAssistantSettings() {
        new AlertDialog.Builder(this).setTitle("Настройки ассистента")
                .setSingleChoiceItems(ASSISTANT_MODES, assistantMode(), (dialog, selectedMode) -> {
                    dialog.dismiss();
                    if (selectedMode != 0) configureAssistantGateway(selectedMode);
                    else storage.edit().putInt("assistant_mode", selectedMode).apply();
                })
                .setNegativeButton("Готово", null)
                .show();
    }

    private void configureAssistantGateway(int mode) {
        LinearLayout form = column();
        form.setPadding(dp(20), 0, dp(20), 0);
        boolean openRouter = mode == OPENROUTER_MODE;
        EditText key = new EditText(this);
        String savedKey = openRouter ? AssistantKey.read(storage) : "";
        if (openRouter) {
            key.setSingleLine(true);
            key.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
            key.setHint(savedKey.isEmpty() ? "API-ключ OpenRouter" : "API-ключ сохранён");
            form.addView(key);
        }
        EditText endpoint = new EditText(this);
        endpoint.setSingleLine(true);
        endpoint.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        endpoint.setHint("HTTPS-адрес чат-эндпоинта");
        endpoint.setText(storage.getString("assistant_endpoint_" + mode, ""));
        if (!openRouter) form.addView(endpoint);

        EditText model = new EditText(this);
        model.setSingleLine(true);
        model.setHint(openRouter ? "Модель OpenRouter" : "Идентификатор модели на сервере");
        model.setText(storage.getString("assistant_model_" + mode, ""));
        form.addView(model);
        Button freeModels = new Button(this);
        freeModels.setText("Выбрать бесплатную модель");
        if (openRouter) form.addView(freeModels);

        AlertDialog dialog = new AlertDialog.Builder(this).setTitle(ASSISTANT_MODES[mode])
                .setMessage(openRouter
                        ? "Выбери модель и вставь ключ с openrouter.ai/keys. Сообщения отправляются в OpenRouter."
                        : "Укажи адрес своего сервера Chat Completions и модель, которую он поддерживает.")
                .setView(form).setNegativeButton("Отмена", null)
                .setPositiveButton("Сохранить", null).create();
        dialog.show();
        freeModels.setOnClickListener(view -> {
            freeModels.setEnabled(false);
            freeModels.setText("Загружаю каталог…");
            new Thread(() -> {
                List<String> models;
                try {
                    models = AssistantGateway.freeModels();
                } catch (java.io.IOException | JSONException error) {
                    models = java.util.Collections.emptyList();
                }
                List<String> choices = models;
                runOnUiThread(() -> {
                    if (!dialog.isShowing() || isFinishing() || isDestroyed()) return;
                    freeModels.setEnabled(true);
                    freeModels.setText("Выбрать бесплатную модель");
                    if (choices.isEmpty()) {
                        Toast.makeText(this, "Каталог моделей недоступен", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    new AlertDialog.Builder(this).setTitle("Бесплатные модели OpenRouter")
                            .setItems(choices.toArray(new String[0]), (picker, index) ->
                                    model.setText(choices.get(index)))
                            .setNegativeButton("Отмена", null).show();
                });
            }, "Escroll model catalog").start();
        });

        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
            String addressValue = openRouter ? AssistantGateway.OPENROUTER_ENDPOINT
                    : endpoint.getText().toString().trim();
            String modelValue = model.getText().toString().trim();
            try {
                AssistantGateway.endpoint(addressValue);
            } catch (IllegalArgumentException error) {
                endpoint.setError("Нужен HTTPS-адрес без логина, параметров и фрагмента");
                return;
            }
            if (modelValue.isEmpty() || modelValue.length() > 200) {
                model.setError("Укажи идентификатор модели");
                return;
            }
            if (openRouter) {
                String newKey = key.getText().toString().trim();
                if ((newKey.isEmpty() && savedKey.isEmpty()) || (!newKey.isEmpty()
                        && (newKey.length() > 512 || !newKey.matches("[A-Za-z0-9._-]+")))) {
                    key.setError("Укажи API-ключ OpenRouter");
                    return;
                }
                if (!newKey.isEmpty()) {
                    try {
                        AssistantKey.save(storage, newKey);
                    } catch (java.security.GeneralSecurityException | java.io.IOException error) {
                        key.setError("Android не смог сохранить ключ");
                        return;
                    }
                }
            }
            storage.edit().putInt("assistant_mode", mode)
                    .putString("assistant_endpoint_" + mode, addressValue)
                    .putString("assistant_model_" + mode, modelValue).apply();
            dialog.dismiss();
        });
    }

    private void showAssistantSheet() {
        if (isFinishing() || isDestroyed()) return;
        if (assistantResearchRunning) {
            Toast.makeText(this, "Читаю страницы сайта…", Toast.LENGTH_SHORT).show();
            return;
        }
        if (assistantSheet != null) {
            assistantSheet.show();
            return;
        }
        int mode = current().privateProfile == null ? assistantMode() : 0;
        boolean online = mode != 0;
        boolean openRouter = mode == OPENROUTER_MODE;
        String endpoint = openRouter ? AssistantGateway.OPENROUTER_ENDPOINT
                : storage.getString("assistant_endpoint_" + mode, "");
        String model = storage.getString("assistant_model_" + mode, "");
        String apiKey = openRouter ? AssistantKey.read(storage) : "";
        if (online && (endpoint.isEmpty() || model.isEmpty() || (openRouter && apiKey.isEmpty()))) {
            configureAssistantGateway(mode);
            return;
        }
        dismissKeyboard();
        Dialog sheet = new Dialog(this);
        sheet.requestWindowFeature(Window.FEATURE_NO_TITLE);
        sheet.setCanceledOnTouchOutside(true);
        assistantSheet = sheet;
        sheet.setOnDismissListener(dialog -> {
            if (assistantSheet == sheet) {
                assistantSheet = null;
                cancelSmartUse = null;
                endAssistantTask();
            }
        });

        LinearLayout panel = column();
        GradientDrawable background = new GradientDrawable();
        background.setColor(BACKGROUND);
        int corner = dp(24);
        background.setCornerRadii(new float[]{corner, corner, corner, corner, 0, 0, 0, 0});
        panel.setBackground(background);
        panel.setPadding(dp(14), dp(10), dp(14), dp(12));
        panel.setFocusableInTouchMode(true);

        LinearLayout heading = new LinearLayout(this);
        heading.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = new TextView(this);
        title.setText(online ? "Ассистент Escroll · " + ASSISTANT_MODES[mode] : "Ассистент Escroll · офлайн");
        title.setTextColor(TEXT);
        title.setTextSize(17);
        heading.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        addToolbarButton(heading, button("×", "Закрыть ассистента", sheet::dismiss));
        panel.addView(heading);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        LinearLayout messages = column();
        messages.setPadding(0, dp(8), 0, dp(8));
        scroll.addView(messages);
        panel.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        addAssistantMessage(messages, online ? "Модель " + model + " через настроенный сервер."
                : OfflineAssistant.HELP, false);
        addAssistantMessage(messages, "Пример: «Полазь по example.org и расскажи, что это за сайт». "
                + "Для действий во вкладке напиши «Smart Use: прокрути вниз» "
                + "или «Открой сайт example.org».", false);
        ArrayList<AssistantGateway.Message> conversation = new ArrayList<>();

        LinearLayout composer = new LinearLayout(this);
        composer.setGravity(Gravity.CENTER_VERTICAL);
        EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setTextColor(TEXT);
        input.setHintTextColor(MUTED);
        input.setTextSize(15);
        input.setHint("Сообщение");
        input.setImeOptions(EditorInfo.IME_ACTION_SEND);
        input.setFilters(new android.text.InputFilter[]{ new android.text.InputFilter.LengthFilter(600) });
        input.setPadding(dp(14), 0, dp(12), 0);
        input.setBackground(surface(24, false));
        composer.addView(input, new LinearLayout.LayoutParams(0, dp(48), 1));

        Runnable send = () -> {
            if (!input.isEnabled()) return;
            String prompt = input.getText().toString().trim();
            if (prompt.isEmpty()) return;
            input.setText("");
            addAssistantMessage(messages, prompt, true);
            String normalized = prompt.toLowerCase(java.util.Locale.ROOT);
            if (normalized.equals("smart use: последняя задача")
                    || normalized.equals("smart use: следи за страницей")
                    || normalized.equals("smart use: останови наблюдение")) {
                String status;
                if (normalized.endsWith("последняя задача")) {
                    status = current().privateProfile == null
                            ? storage.getString(LAST_SMART_USE, "Пока нет завершённых задач.")
                            : "В инкогнито память задач выключена.";
                } else if (normalized.endsWith("останови наблюдение")) {
                    stopPageMonitor();
                    status = "Наблюдение остановлено.";
                } else {
                    status = startPageMonitor(current());
                }
                addAssistantMessage(messages, status, false);
                scroll.post(() -> scroll.fullScroll(View.FOCUS_DOWN));
                return;
            }
            if (NewsFeed.isAssistantRequest(prompt)) {
                showAssistantNews(sheet, input, messages, scroll,
                        NewsFeed.assistantRegion(prompt, globalRecommendations));
                return;
            }
            List<SmartUse.Command> commands = SmartUse.queue(prompt);
            if (!commands.isEmpty()) {
                input.setEnabled(false);
                startAssistantTask(sheet, "Smart Use работает · Стоп");
                new SmartUseRun(sheet, current(), commands, result -> {
                    input.setEnabled(true);
                    addAssistantMessage(messages, result, false);
                    scroll.post(() -> scroll.fullScroll(View.FOCUS_DOWN));
                }).run();
                return;
            }
            if (SmartUse.explicitlyRequested(prompt)) {
                addAssistantMessage(messages, "Попробуй «Smart Use: открой example.org», «прокрути вниз», "
                        + "«открой ссылку Правила», «полазь по вики» или «найди в Википедии про космос».", false);
                scroll.post(() -> scroll.fullScroll(View.FOCUS_DOWN));
                return;
            }
            if (AssistantResearch.isCommand(prompt)) {
                java.net.URI target = AssistantResearch.target(prompt);
                if (target != null) {
                    String researchEndpoint = online ? endpoint : "";
                    input.setEnabled(false);
                    startAssistantTask(sheet, "Читаю сайт · Стоп");
                    cancelSmartUse = () -> {
                        endAssistantTask();
                        input.setEnabled(true);
                        addAssistantMessage(messages, "Исследование остановлено.", false);
                        if (foreground) sheet.show();
                    };
                    Runnable cancellation = cancelSmartUse;
                    assistantResearchWorker = new Thread(() -> {
                        String report;
                        try {
                            List<AssistantResearch.Source> sources = AssistantResearch.read(target);
                            if (Thread.currentThread().isInterrupted()) return;
                            report = AssistantResearch.report(prompt, sources, researchEndpoint, model, apiKey);
                        } catch (java.io.IOException error) {
                            report = "Не удалось прочитать " + target.getHost()
                                    + ". Попробуй указать точный HTTPS-адрес публичной страницы.";
                        }
                        String result = report;
                        runOnUiThread(() -> {
                            if (assistantSheet != sheet || cancelSmartUse != cancellation
                                    || isFinishing() || isDestroyed()) return;
                            endAssistantTask();
                            input.setEnabled(true);
                            if (online) {
                                conversation.add(new AssistantGateway.Message(true, prompt));
                                conversation.add(new AssistantGateway.Message(false, result));
                            }
                            addAssistantMessage(messages, result, false);
                            if (foreground) sheet.show();
                            scroll.post(() -> scroll.fullScroll(View.FOCUS_DOWN));
                        });
                    }, "Escroll site research");
                    assistantResearchWorker.start();
                    return;
                }
                if (!OfflineAssistant.wantsPage(prompt) || online) {
                    addAssistantMessage(messages, "Для исследования укажи домен или HTTPS-адрес сайта.", false);
                    scroll.post(() -> scroll.fullScroll(View.FOCUS_DOWN));
                    return;
                }
            }
            if (online) {
                input.setEnabled(false);
                conversation.add(new AssistantGateway.Message(true, prompt));
                scroll.post(() -> scroll.fullScroll(View.FOCUS_DOWN));
                new Thread(() -> {
                    String reply;
                    boolean success;
                    try {
                        reply = AssistantGateway.reply(endpoint, model, apiKey, conversation);
                        success = true;
                    } catch (java.io.IOException | JSONException | IllegalArgumentException error) {
                        String detail = error.getMessage();
                        reply = detail != null && (detail.matches("Сервер вернул код [0-9]{3}")
                                || detail.startsWith("OpenRouter "))
                                ? detail : "Не удалось получить ответ от бэкенда.";
                        success = false;
                    }
                    String answer = reply;
                    boolean received = success;
                    runOnUiThread(() -> {
                        if (assistantSheet != sheet || isFinishing() || isDestroyed()) return;
                        if (received) {
                            conversation.add(new AssistantGateway.Message(false, answer));
                            while (conversation.size() > 12) conversation.remove(0);
                        } else {
                            conversation.remove(conversation.size() - 1);
                            input.setText(prompt);
                        }
                        addAssistantMessage(messages, answer, false);
                        input.setEnabled(true);
                        scroll.post(() -> scroll.fullScroll(View.FOCUS_DOWN));
                    });
                }, "Escroll assistant backend").start();
                return;
            }
            WebView web = current().web;
            if (web == null || !OfflineAssistant.wantsPage(prompt)) {
                addAssistantMessage(messages, OfflineAssistant.reply(prompt, ""), false);
                scroll.post(() -> scroll.fullScroll(View.FOCUS_DOWN));
                return;
            }
            input.setEnabled(false);
            web.evaluateJavascript(OfflineAssistant.PAGE_TEXT, value -> {
                if (assistantSheet != sheet || isFinishing() || isDestroyed()) return;
                String page = "";
                try {
                    Object decoded = new org.json.JSONTokener(value == null ? "null" : value).nextValue();
                    if (decoded instanceof String text) page = text;
                } catch (JSONException ignored) {
                    // The page can become unavailable between reading it and receiving the callback.
                }
                addAssistantMessage(messages, OfflineAssistant.reply(prompt, page), false);
                input.setEnabled(true);
                scroll.post(() -> scroll.fullScroll(View.FOCUS_DOWN));
            });
        };
        Button sendButton = button("↑", "Отправить сообщение", send);
        sendButton.setTextColor(accent());
        addToolbarButton(composer, sendButton);
        input.setOnEditorActionListener((view, action, event) -> {
            if (action != EditorInfo.IME_ACTION_SEND) return false;
            send.run();
            return true;
        });
        panel.addView(composer);
        sheet.setContentView(panel);
        Window window = sheet.getWindow();
        window.setBackgroundDrawableResource(android.R.color.transparent);
        window.setGravity(Gravity.BOTTOM);
        window.setDimAmount(0.38f);
        window.setWindowAnimations(R.style.ArticleSheetAnimation);
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                | WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        sheet.show();
        int screenHeight = getResources().getConfiguration().screenHeightDp;
        window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, dp(Math.round(screenHeight * 0.78f)));
        panel.requestFocus();
    }

    private void stopPageMonitor() {
        if (pageMonitor != null) smartUseHandler.removeCallbacks(pageMonitor);
        pageMonitor = null;
    }

    private String startPageMonitor(Tab tab) {
        WebView web = tab.web;
        String url = web == null ? null : web.getUrl();
        if (url == null || !Address.isWebUrl(url)) return "Сначала открой страницу.";
        stopPageMonitor();
        pageMonitor = new Runnable() {
            private String previous;

            @Override public void run() {
                if (pageMonitor != this) return;
                if (!foreground || current() != tab || web != tab.web || !url.equals(web.getUrl())) {
                    stopPageMonitor();
                    return;
                }
                web.evaluateJavascript(OfflineAssistant.PAGE_TEXT, value -> {
                    if (pageMonitor != this) return;
                    if (foreground && current() == tab && url.equals(web.getUrl())
                            && value != null && !"null".equals(value)) {
                        if (previous != null && !previous.equals(value)) {
                            Toast.makeText(BrowserActivity.this, "Smart Use: текст страницы изменился",
                                    Toast.LENGTH_SHORT).show();
                        }
                        previous = value;
                    }
                    smartUseHandler.postDelayed(this, 15000);
                });
            }
        };
        pageMonitor.run();
        return "Слежу за изменениями текста в текущей вкладке раз в 15 секунд, пока Escroll открыт.";
    }

    private void startAssistantTask(Dialog sheet, String status) {
        assistantResearchRunning = true;
        sheet.hide();
        assistantChatButton.setVisibility(View.GONE);
        assistantStatus.setText(status);
        assistantStatus.setVisibility(View.VISIBLE);
    }

    private void endAssistantTask() {
        if (assistantResearchWorker != null) {
            assistantResearchWorker.interrupt();
            assistantResearchWorker = null;
        }
        assistantResearchRunning = false;
        cancelSmartUse = null;
        if (assistantStatus != null) assistantStatus.setVisibility(View.GONE);
        updateAssistantControls();
    }

    private final class SmartUseRun {
        private final Dialog sheet;
        private final Tab tab;
        private final List<SmartUse.Command> commands;
        private int stepIndex;
        private SmartUse.Command command;
        private final java.util.function.Consumer<String> report;
        private final Runnable cancel = () -> finish("Задача остановлена.");
        private final Runnable timeout = () -> finish("Страница не успела ответить.");
        private final StringBuilder actions = new StringBuilder();

        SmartUseRun(Dialog sheet, Tab tab, List<SmartUse.Command> commands, java.util.function.Consumer<String> report) {
            this.sheet = sheet;
            this.tab = tab;
            this.commands = commands;
            this.report = report;
        }

        void run() {
            cancelSmartUse = cancel;
            smartUseHandler.postDelayed(timeout, 60000);
            runNext();
        }

        private void runNext() {
            if (!canContinue()) return;
            command = commands.get(stepIndex);
            assistantStatus.setText("Smart Use " + (stepIndex + 1) + "/" + commands.size() + " · Стоп");
            switch (command.action()) {
                case OPEN -> load(command.value(), command.section());
                case SEARCH -> {
                    actions.append("Поиск: ").append(command.value()).append("\n");
                    load(SEARCH_PREFIXES[searchEngineIndex] + Uri.encode(command.value()), "");
                }
                case LINK -> later(() -> follow(command.value(), tab.web));
                case SCROLL -> later(this::scroll);
            }
        }

        private boolean active() {
            return assistantSheet == sheet && cancelSmartUse == cancel && !isFinishing() && !isDestroyed();
        }

        private boolean canContinue() {
            if (!active()) return false;
            if (tab == current() && foreground) return true;
            finish("Задача остановлена: вкладка больше не активна.");
            return false;
        }

        private void later(Runnable step) {
            smartUseHandler.postDelayed(() -> {
                if (canContinue()) step.run();
            }, 550);
        }

        private void load(String url, String section) {
            if (!canContinue()) return;
            String previous = tab.web == null ? "" : tab.web.getUrl();
            navigate(url);
            later(() -> waitForPage(previous, url, section));
        }

        private void waitForPage(String previous, String requested, String section) {
            WebView web = tab.web;
            String loaded = web == null ? null : web.getUrl();
            if (loaded == null || web.getProgress() < 100
                    || (loaded.equals(previous) && !loaded.equals(requested))) {
                later(() -> waitForPage(previous, requested, section));
                return;
            }
            if (!SmartUse.sameOrigin(requested, loaded)) {
                finish("Страница перенаправила на другой сайт. Дальше нужен твой выбор.");
                return;
            }
            actions.append("Открыта страница ").append(loaded).append("\n");
            if (section.isEmpty()) read(web);
            else follow(section, web);
        }

        private void scroll() {
            WebView web = tab.web;
            if (web == null || tab.url.isEmpty()) {
                finish("Сначала открой страницу.");
                return;
            }
            boolean down = command.value().equals("down");
            web.evaluateJavascript("window.scrollBy({top: innerHeight * " + (down ? "0.8" : "-0.8")
                    + ", behavior: 'smooth'})", ignored -> {
                if (!canContinue()) return;
                actions.append(down ? "Прокрутка вниз.\n" : "Прокрутка вверх.\n");
                later(() -> read(web));
            });
        }

        private void follow(String label, WebView web) {
            String page = web == null ? null : web.getUrl();
            if (page == null || !SmartUse.sameOrigin(page, page)) {
                finish("Сначала открой страницу по HTTPS.");
                return;
            }
            web.evaluateJavascript(SmartUse.matchingLinkScript(page, label), value -> {
                if (!canContinue()) return;
                if (web != tab.web || !page.equals(web.getUrl())) {
                    finish("Страница изменилась во время поиска ссылки.");
                    return;
                }
                try {
                    Object decoded = new org.json.JSONTokener(value == null ? "null" : value).nextValue();
                    if (decoded instanceof String link && !link.isEmpty()) {
                        JSONObject matched = new JSONObject(link);
                        String url = matched.getString("url");
                        String title = matched.getString("label");
                        if (SmartUse.canFollow(page, url, title)) {
                            if (url.equals(page)) {
                                actions.append("Найдена ссылка «").append(title).append("».\n");
                                later(() -> read(web));
                            } else {
                                actions.append("Переход по ссылке «").append(title).append("».\n");
                                later(() -> {
                                    if (page.equals(web.getUrl())) load(url, "");
                                    else finish("Страница изменилась перед переходом.");
                                });
                            }
                            return;
                        }
                        finish("Эту ссылку нужно открыть вручную.");
                        return;
                    }
                } catch (JSONException ignored) {
                    // A page may disappear before the script returns.
                }
                finish("Не нашёл ссылку «" + label + "» на этой странице.");
            });
        }

        private void read(WebView web) {
            if (!canContinue()) return;
            String page = web.getUrl();
            if (web != tab.web || page == null || !Address.isWebUrl(page)) {
                finish("Страница недоступна для чтения.");
                return;
            }
            web.evaluateJavascript(SmartUse.VISIBLE_TEXT, value -> {
                if (!canContinue()) return;
                if (!page.equals(web.getUrl())) {
                    finish("Страница изменилась во время чтения.");
                    return;
                }
                String text = "";
                try {
                    Object decoded = new org.json.JSONTokener(value == null ? "null" : value).nextValue();
                    if (decoded instanceof String visible) text = visible;
                } catch (JSONException ignored) {
                    // Report that no text was available.
                }
                String summary = text.trim().isEmpty() ? "На экране пока нет читаемого текста."
                        : OfflineAssistant.reply("Кратко", text);
                if (++stepIndex == commands.size()) finish(summary);
                else later(this::runNext);
            });
        }

        private void finish(String message) {
            smartUseHandler.removeCallbacks(timeout);
            if (!active()) return;
            endAssistantTask();
            if (tab.privateProfile == null) {
                storage.edit().putString(LAST_SMART_USE, "Последняя задача Smart Use. Выполнено шагов "
                        + stepIndex + " из " + commands.size() + ".").apply();
            }
            report.accept(actions + message);
            if (foreground) sheet.show();
        }
    }

    private void showAssistantNews(Dialog sheet, EditText input, LinearLayout messages, ScrollView scroll,
            boolean global) {
        Tab tab = current();
        input.setEnabled(false);
        startAssistantTask(sheet, "Загружаю новости · Стоп");
        cancelSmartUse = () -> {
            endAssistantTask();
            input.setEnabled(true);
            addAssistantMessage(messages, "Загрузка новостей остановлена.", false);
            if (foreground) sheet.show();
        };
        Runnable cancellation = cancelSmartUse;
        assistantResearchWorker = new Thread(() -> {
            List<NewsFeed.Article> articles;
            try {
                articles = NewsFeed.fetch(global);
            } catch (java.io.IOException | org.xmlpull.v1.XmlPullParserException error) {
                articles = java.util.Collections.emptyList();
            }
            List<NewsFeed.Article> result = articles;
            runOnUiThread(() -> {
                if (assistantSheet != sheet || cancelSmartUse != cancellation || isFinishing() || isDestroyed()) return;
                endAssistantTask();
                input.setEnabled(true);
                if (result.isEmpty()) {
                    addAssistantMessage(messages, "Не удалось получить заголовки. Попробуй ещё раз.", false);
                } else {
                    addAssistantMessage(messages, (global ? "Мировые новости" : "Новости Украины")
                            + " · Google Новости", false);
                    for (int i = 0; i < Math.min(result.size(), 5); i++) {
                        NewsFeed.Article article = result.get(i);
                        addArticle(messages, article, () -> {
                            if (tab != current()) return;
                            sheet.dismiss();
                            navigate(article.url);
                        });
                    }
                }
                if (foreground) sheet.show();
                scroll.post(() -> scroll.fullScroll(View.FOCUS_DOWN));
            });
        }, "Escroll assistant news");
        assistantResearchWorker.start();
    }

    private void addAssistantMessage(LinearLayout messages, String text, boolean outgoing) {
        TextView message = new TextView(this);
        message.setText(text);
        message.setTextColor(TEXT);
        message.setTextSize(15);
        message.setPadding(dp(14), dp(10), dp(14), dp(10));
        message.setBackground(surface(16, outgoing));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-2, -2);
        params.gravity = outgoing ? Gravity.END : Gravity.START;
        params.bottomMargin = dp(8);
        if (outgoing) params.setMarginStart(dp(32));
        else params.setMarginEnd(dp(32));
        messages.addView(message, params);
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
        int normalSelection = 0;
        for (int i = 0; i < tabs.size(); i++) {
            Tab tab = tabs.get(i);
            if (tab.privateProfile == null) {
                if (i <= selected) normalSelection = urls.length();
                urls.put(tab.url);
            }
        }
        storage.edit().putString("tabs", urls.toString()).putInt("selected", normalSelection).apply();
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
        smartUseHandler.removeCallbacksAndMessages(null);
        if (signInRequest != null) signInRequest.cancel();
        if (profileDrawer != null) profileDrawer.dismiss();
        if (articleSheet != null) articleSheet.dismiss();
        if (assistantSheet != null) assistantSheet.dismiss();
        if (assistantPopup != null) assistantPopup.dismiss();
        closeFindBar();
        for (Tab tab : tabs) {
            destroyWebView(tab);
            deletePrivateProfile(tab.privateProfile);
        }
        super.onDestroy();
    }
}
