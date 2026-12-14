package com.codex.mediadownloader;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.ArrayList;
import java.util.List;

public class MainActivity extends Activity {
    static final String EXTRA_PAGE = "com.codex.mediadownloader.page";
    static final String EXTRA_JOB_ID = "com.codex.mediadownloader.job_id";
    static final String DOWNLOADS_PAGE = "downloads";
    private static final String SETTINGS_PAGE = "settings";
    private static final String SETTINGS_MENU = "menu";
    private static final String SETTINGS_PLACEMENT = "placement";
    private static final String SETTINGS_APPEARANCE = "appearance";
    private static final String SETTINGS_BACKGROUND = "background";
    private static final String SETTINGS_ACCESS = "access";
    private static final String SETTINGS_NETWORK = "network";
    private static final String SETTINGS_VPN = "vpn";
    private static final String SETTINGS_DIAGNOSTICS = "diagnostics";
    private static final String SETTINGS_RESET = "reset";
    private static final int PICK_ICON_REQUEST = 42;
    private static final int EXPORT_DIAGNOSTICS_REQUEST = 43;
    private static final int VPN_PROVISION_REQUEST = 44;
    private static final int VPN_CA_REQUEST = 45;
    private static final int CALIBRATION_INTRO_REQUEST = 46;
    private static final int PAGE = AppPalette.PAGE;
    private static final int CARD = AppPalette.CARD;
    private static final int TEXT = AppPalette.TEXT;
    private static final int MUTED = AppPalette.MUTED;
    private static final int ACCENT = AppPalette.ACCENT;
    private OverlayPreferences prefs;
    private CustomIconStore customIcons;
    private String currentPage = DOWNLOADS_PAGE;
    private String settingsSection = SETTINGS_MENU;
    private int focusJobId;
    private boolean introOutstanding;
    private boolean notificationPromptDeferred;
    private DownloadsPage downloadsPage;
    private DownloadRepository downloadRepository;
    private DiagnosticsRepository diagnosticsRepository;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable refreshDownloads = new Runnable() {
        @Override public void run() {
            if (downloadsPage != null) {
                downloadsPage.refresh();
                handler.postDelayed(this, 750);
            }
        }
    };
    private ImageView preview;
    private FrameLayout liveButtonHost;
    private ImageView liveButton;
    private OverlayPlacement previewPlacement = OverlayPlacement.TIKTOK;
    private ScrollView settingsScroll;
    private RadioGroup iconStyleGroup;
    private final List<CustomIconButton> customIconButtons = new ArrayList<>();
    private Button arrowColorButton;
    private Button backgroundColorButton;
    private TextView overlayStatus;
    private TextView accessibilityStatus;
    private TextView notificationStatus;
    private TextView diagnosticsStatus;
    private TextView networkRouteStatus;
    private TextView vpnStatus;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(PAGE);
        getWindow().setNavigationBarColor(PAGE);
        getWindow().getDecorView().setSystemUiVisibility(0);
        prefs = new SharedPreferencesOverlayPreferences(this);
        customIcons = new CustomIconStore(this);
        downloadRepository = new PreferencesDownloadRepository(this);
        diagnosticsRepository = new FileDiagnosticsRepository(this);
        downloadRepository.importExistingAsync();
        if (state != null) {
            currentPage = state.getString("page", DOWNLOADS_PAGE);
            settingsSection = state.getString("settingsSection", SETTINGS_MENU);
            introOutstanding = state.getBoolean("introOutstanding", false);
            notificationPromptDeferred = state.getBoolean("notificationPromptDeferred", false);
        }
        if (getIntent() != null && DOWNLOADS_PAGE.equals(getIntent().getStringExtra(EXTRA_PAGE))) {
            currentPage = DOWNLOADS_PAGE;
            focusJobId = getIntent().getIntExtra(EXTRA_JOB_ID, 0);
        }
        if (introOutstanding || showIntroIfFirstLauncher(getIntent())) return;
        buildScreen();
        requestNotificationsIfNeeded();
    }

    private boolean showIntroIfFirstLauncher(Intent intent) {
        if (intent == null || !Intent.ACTION_MAIN.equals(intent.getAction()) ||
            !intent.hasCategory(Intent.CATEGORY_LAUNCHER) ||
            !new CalibrationIntroStore(this).shouldShow(new ControlScanStore(this))) return false;
        introOutstanding = true;
        startActivityForResult(new Intent(this, CalibrationIntroActivity.class), CALIBRATION_INTRO_REQUEST);
        return true;
    }

    private void requestNotificationsIfNeeded() {
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission("android.permission.POST_NOTIFICATIONS") != PackageManager.PERMISSION_GRANTED)
            requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 1);
    }

    @Override protected void onResume() {
        super.onResume();
        if (notificationPromptDeferred && !introOutstanding) {
            notificationPromptDeferred = false;
            requestNotificationsIfNeeded();
        }
        prefs.startObserving(() -> runOnUiThread(this::refreshPreview));
        refreshStatus();
        refreshPreview();
        handler.removeCallbacks(refreshDownloads);
        if (downloadsPage != null) handler.post(refreshDownloads);
    }

    @Override protected void onPause() {
        handler.removeCallbacks(refreshDownloads);
        prefs.stopObserving();
        super.onPause();
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (!introOutstanding && showIntroIfFirstLauncher(intent)) return;
        if (DOWNLOADS_PAGE.equals(intent.getStringExtra(EXTRA_PAGE))) {
            currentPage = DOWNLOADS_PAGE;
            focusJobId = intent.getIntExtra(EXTRA_JOB_ID, 0);
            handler.removeCallbacks(refreshDownloads);
            buildScreen();
            handler.post(refreshDownloads);
        }
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        state.putString("page", currentPage);
        state.putString("settingsSection", settingsSection);
        state.putBoolean("introOutstanding", introOutstanding);
        state.putBoolean("notificationPromptDeferred", notificationPromptDeferred);
        super.onSaveInstanceState(state);
    }

    @Override public void onBackPressed() {
        if (SETTINGS_PAGE.equals(currentPage)) {
            if (!SETTINGS_MENU.equals(settingsSection)) {
                settingsSection = settingsSection.startsWith("placement:") ?
                    SETTINGS_PLACEMENT : SETTINGS_MENU;
            } else currentPage = DOWNLOADS_PAGE;
            buildScreen();
            if (downloadsPage != null) handler.post(refreshDownloads);
            return;
        }
        super.onBackPressed();
    }

    @Override public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(requestCode, permissions, results);
        PreferencesDownloadRepository.clearFileChecks();
        refreshStatus();
        if (downloadsPage != null) downloadsPage.refresh();
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == CALIBRATION_INTRO_REQUEST) {
            introOutstanding = false;
            buildScreen();
            if (resultCode == RESULT_OK) notificationPromptDeferred = true;
            else requestNotificationsIfNeeded();
            return;
        }
        if (requestCode == DownloadsPage.RESTORED_FILE_REQUEST) {
            if (downloadsPage != null) downloadsPage.onFilePicked(resultCode, data);
            return;
        }
        if (requestCode == EXPORT_DIAGNOSTICS_REQUEST) {
            if (resultCode == RESULT_OK && data != null && data.getData() != null) writeDiagnostics(data.getData());
            return;
        }
        if (requestCode == VPN_PROVISION_REQUEST) {
            refreshStatus();
            Toast.makeText(this, resultCode == RESULT_OK ? "VPN profile configured. Tap Connect when ready." :
                "VPN setup was canceled", Toast.LENGTH_LONG).show();
            return;
        }
        if (requestCode == VPN_CA_REQUEST) {
            if (resultCode == RESULT_OK && data != null && data.getData() != null) {
                try (java.io.InputStream input = getContentResolver().openInputStream(data.getData())) {
                    if (input == null) throw new Exception("Selected certificate could not be opened");
                    PlatformVpn.importCa(this, input);
                    Toast.makeText(this, "VPN CA certificate imported", Toast.LENGTH_LONG).show();
                    refreshStatus();
                } catch (Exception error) {
                    DiagnosticsStore.record(this, "vpn.ca_import", error);
                    Toast.makeText(this, error.getMessage(), Toast.LENGTH_LONG).show();
                }
            }
            return;
        }
        if (requestCode != PICK_ICON_REQUEST || resultCode != RESULT_OK || data == null || data.getData() == null) return;
        Uri image = data.getData();
        Toast.makeText(this, "Adding icon…", Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            try {
                CustomIconStore.Entry added = customIcons.importIcon(image);
                runOnUiThread(() -> {
                    prefs.selectCustomIcon(added.id);
                    if (SETTINGS_PAGE.equals(currentPage)) rebuildSettingsAtScroll();
                    Toast.makeText(this, "Added " + added.name, Toast.LENGTH_SHORT).show();
                });
            } catch (Exception error) {
                DiagnosticsStore.record(this, "settings.icon_import", error);
                runOnUiThread(() -> Toast.makeText(this, error.getMessage(), Toast.LENGTH_LONG).show());
            }
        }, "custom-icon-import").start();
    }

    private int dp(int value) { return OverlaySettings.dp(this, value); }

    private void buildScreen() {
        FrameLayout host = new FrameLayout(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(PAGE);
        root.setOnApplyWindowInsetsListener((view, insets) -> {
            root.setPadding(0, insets.getSystemWindowInsetTop(), 0, insets.getSystemWindowInsetBottom());
            return insets;
        });
        LinearLayout tabs = new LinearLayout(this);
        tabs.setPadding(dp(12), dp(8), dp(12), dp(8));
        root.addView(tabs, new LinearLayout.LayoutParams(-1, dp(60)));
        tab(tabs, "Downloads", DOWNLOADS_PAGE);
        tab(tabs, "Settings", SETTINGS_PAGE);
        preview = null;
        liveButtonHost = null;
        liveButton = null;
        settingsScroll = null;
        iconStyleGroup = null;
        customIconButtons.clear();
        arrowColorButton = null;
        backgroundColorButton = null;
        overlayStatus = null;
        accessibilityStatus = null;
        notificationStatus = null;
        diagnosticsStatus = null;
        networkRouteStatus = null;
        vpnStatus = null;
        if (DOWNLOADS_PAGE.equals(currentPage)) {
            downloadsPage = new DownloadsPage(this, new DownloadsController(downloadRepository), focusJobId);
            root.addView(downloadsPage.view(), new LinearLayout.LayoutParams(-1, 0, 1));
        } else {
            downloadsPage = null;
            root.addView(buildSettingsView(), new LinearLayout.LayoutParams(-1, 0, 1));
        }
        host.addView(root, new FrameLayout.LayoutParams(-1, -1));
        if (SETTINGS_PAGE.equals(currentPage) && showsButtonPreview()) {
            liveButtonHost = host;
            liveButton = new ImageView(this);
            liveButton.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            liveButton.setClickable(false);
            liveButton.setFocusable(false);
            host.addView(liveButton, new FrameLayout.LayoutParams(0, 0, Gravity.TOP | Gravity.LEFT));
            host.addOnLayoutChangeListener((view, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> {
                if (right - left != oldRight - oldLeft || bottom - top != oldBottom - oldTop)
                    refreshLiveButton();
            });
        }
        setContentView(host);
        if (liveButton != null) host.post(this::refreshLiveButton);
        if (downloadsPage != null) downloadsPage.refresh();
    }

    private void tab(LinearLayout tabs, String title, String page) {
        Button button = new Button(this);
        button.setText(title);
        button.setAllCaps(false);
        boolean selected = page.equals(currentPage);
        button.setTextColor(selected ? PAGE : TEXT);
        button.setBackgroundTintList(android.content.res.ColorStateList.valueOf(selected ? ACCENT : CARD));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, -1, 1);
        params.leftMargin = dp(4);
        params.rightMargin = dp(4);
        tabs.addView(button, params);
        button.setOnClickListener(view -> {
            if (page.equals(currentPage)) return;
            handler.removeCallbacks(refreshDownloads);
            currentPage = page;
            if (SETTINGS_PAGE.equals(page)) settingsSection = SETTINGS_MENU;
            focusJobId = 0;
            buildScreen();
            if (downloadsPage != null) handler.post(refreshDownloads);
        });
    }

    private boolean showsButtonPreview() {
        return settingsSection.startsWith("placement:") ||
            SETTINGS_APPEARANCE.equals(settingsSection) ||
            SETTINGS_BACKGROUND.equals(settingsSection);
    }

    private void openSettingsSection(String section) {
        settingsSection = section;
        buildScreen();
    }

    private View buildSettingsView() {
        ScrollView scroll = new ScrollView(this);
        settingsScroll = scroll;
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(PAGE);
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(20), dp(24), dp(20), dp(32));
        scroll.addView(page);

        if (SETTINGS_MENU.equals(settingsSection)) {
            addText(page, "Settings", 27, TEXT, true, 0);
            addText(page, "Choose a category. Only that category loads when opened.",
                14, MUTED, false, 8);
            settingsMenuItem(page, "ic_settings_placement", "Button placement", () -> openSettingsSection(SETTINGS_PLACEMENT));
            settingsMenuItem(page, "ic_settings_appearance", "Button appearance", () -> openSettingsSection(SETTINGS_APPEARANCE));
            settingsMenuItem(page, "ic_settings_background", "Background", () -> openSettingsSection(SETTINGS_BACKGROUND));
            settingsMenuItem(page, "ic_settings_access", "App access", () -> openSettingsSection(SETTINGS_ACCESS));
            settingsMenuItem(page, "ic_settings_apps", "Applications", () ->
                startActivity(new Intent(this, ApplicationsActivity.class)));
            settingsMenuItem(page, "ic_settings_detection", "Detection", () -> startActivity(new Intent(this, ControlScanActivity.class)));
            settingsMenuItem(page, "ic_settings_network", "Download network", () -> openSettingsSection(SETTINGS_NETWORK));
            settingsMenuItem(page, "ic_settings_vpn", "In-app VPN", () -> openSettingsSection(SETTINGS_VPN));
            settingsMenuItem(page, "ic_settings_diagnostics", "Diagnostics", () -> openSettingsSection(SETTINGS_DIAGNOSTICS));
            settingsMenuItem(page, "ic_settings_reset", "Reset appearance", () -> openSettingsSection(SETTINGS_RESET));
            return scroll;
        }
        if (SETTINGS_PLACEMENT.equals(settingsSection)) {
            addText(page, "Button placement", 27, TEXT, true, 0);
            button(page, "Back to settings", () -> openSettingsSection(SETTINGS_MENU));
            String[] names = {"TikTok", "TikTok full-screen landscape", "Instagram feed posts",
                "Instagram Reels", "RedNote photo posts", "RedNote videos",
                "RedNote full-screen landscape"};
            String[] icons = {"ic_settings_placement", "ic_settings_rotate",
                "ic_settings_feed", "ic_settings_video",
                "ic_settings_photo", "ic_settings_video",
                "ic_settings_rotate"};
            OverlayPlacement[] placements = OverlayPlacement.values();
            for (int i = 0; i < names.length; i++) {
                final int index = i;
                settingsMenuItem(page, icons[i], names[i], () -> {
                    previewPlacement = placements[index];
                    openSettingsSection("placement:" + index);
                });
            }
            return scroll;
        }
        boolean placementDetail = settingsSection.startsWith("placement:");
        if (placementDetail) {
            int index;
            try { index = Integer.parseInt(settingsSection.substring("placement:".length())); }
            catch (NumberFormatException error) { index = 0; }
            OverlayPlacement[] placements = OverlayPlacement.values();
            if (index < 0 || index >= placements.length) index = 0;
            previewPlacement = placements[index];
        }
        addText(page, settingsTitle(), 27, TEXT, true, 0);
        button(page, placementDetail ? "Back to placements" : "Back to settings", () ->
            openSettingsSection(placementDetail ? SETTINGS_PLACEMENT : SETTINGS_MENU));
        if (showsButtonPreview()) {
            addText(page, "The button at the screen border shows its live position and appearance. Changes save automatically.",
                14, MUTED, false, 8);

        FrameLayout previewCard = new FrameLayout(this);
        GradientDrawable previewBackground = new GradientDrawable();
        previewBackground.setColor(CARD);
        previewBackground.setStroke(dp(1), AppPalette.BORDER);
        previewBackground.setCornerRadius(dp(18));
        previewCard.setBackground(previewBackground);
        LinearLayout.LayoutParams previewCardParams = new LinearLayout.LayoutParams(-1, dp(120));
        previewCardParams.topMargin = dp(22);
        page.addView(previewCard, previewCardParams);
        preview = new ImageView(this);
        preview.setContentDescription("Download arrow preview");
        previewCard.addView(preview, new FrameLayout.LayoutParams(dp(48), dp(48), Gravity.CENTER));
        addText(page, "Preview", 12, MUTED, false, 7);
        }

        if ("placement:0".equals(settingsSection)) {
        addText(page, "Screen side", 15, TEXT, true, 12);
        radioGroup(page, new String[]{"Left", "Right"}, OverlayOption.SIDE);
        slider(page, "Vertical position", OverlayOption.HEIGHT, "%");
        slider(page, "Distance from border", OverlayOption.SIDE_GAP, " dp");
        }

        if ("placement:1".equals(settingsSection)) {
        addText(page, "Screen side", 15, TEXT, true, 12);
        radioGroup(page, new String[]{"Left", "Right"}, OverlayOption.TIKTOK_LANDSCAPE_SIDE);
        slider(page, "Vertical position", OverlayOption.TIKTOK_LANDSCAPE_HEIGHT, "%");
        slider(page, "Distance from border", OverlayOption.TIKTOK_LANDSCAPE_GAP, " dp");
        }

        if ("placement:2".equals(settingsSection)) {
        addText(page, "Screen side", 15, TEXT, true, 12);
        radioGroup(page, new String[]{"Left", "Right"}, OverlayOption.INSTAGRAM_FEED_SIDE);
        slider(page, "Vertical position", OverlayOption.INSTAGRAM_FEED_HEIGHT, "%");
        slider(page, "Distance from border", OverlayOption.INSTAGRAM_FEED_GAP, " dp");
        }

        if ("placement:3".equals(settingsSection)) {
        addText(page, "Screen side", 15, TEXT, true, 12);
        radioGroup(page, new String[]{"Left", "Right"}, OverlayOption.INSTAGRAM_REEL_SIDE);
        slider(page, "Vertical position", OverlayOption.INSTAGRAM_REEL_HEIGHT, "%");
        slider(page, "Distance from border", OverlayOption.INSTAGRAM_REEL_GAP, " dp");
        }

        if ("placement:4".equals(settingsSection)) {
        addText(page, "Screen side", 15, TEXT, true, 12);
        radioGroup(page, new String[]{"Left", "Right"}, OverlayOption.REDNOTE_PHOTO_SIDE);
        slider(page, "Vertical position", OverlayOption.REDNOTE_PHOTO_HEIGHT, "%");
        slider(page, "Distance from border", OverlayOption.REDNOTE_PHOTO_GAP, " dp");
        }

        if ("placement:5".equals(settingsSection)) {
        addText(page, "Screen side", 15, TEXT, true, 12);
        radioGroup(page, new String[]{"Left", "Right"}, OverlayOption.REDNOTE_VIDEO_SIDE);
        slider(page, "Vertical position", OverlayOption.REDNOTE_VIDEO_HEIGHT, "%");
        slider(page, "Distance from border", OverlayOption.REDNOTE_VIDEO_GAP, " dp");
        }

        if ("placement:6".equals(settingsSection)) {
        addText(page, "Screen side", 15, TEXT, true, 12);
        radioGroup(page, new String[]{"Left", "Right"}, OverlayOption.REDNOTE_LANDSCAPE_SIDE);
        slider(page, "Vertical position", OverlayOption.REDNOTE_LANDSCAPE_HEIGHT, "%");
        slider(page, "Distance from border", OverlayOption.REDNOTE_LANDSCAPE_GAP, " dp");
        }

        if (SETTINGS_APPEARANCE.equals(settingsSection)) {
        addText(page, "Icon style (transparent image)", 15, TEXT, true, 12);
        radioGroup(page, new String[]{"Solid", "Outline", "Simple", "Tray"}, OverlayOption.ICON_STYLE);
        addText(page, "Custom images", 15, TEXT, true, 14);
        addText(page, "Add a transparent image from your phone. It stays in the app and can be selected or removed later.", 13, MUTED, false, 5);
        button(page, "Add icon image", this::pickCustomIcon);
        for (CustomIconStore.Entry entry : customIcons.list()) customIconRow(page, entry);
        slider(page, "Button size", OverlayOption.SIZE, " dp");
        slider(page, "Padding around arrow", OverlayOption.PADDING, " dp");
        slider(page, "Arrow opacity", OverlayOption.ARROW_OPACITY, "%");
        arrowColorButton = button(page, "Arrow color", () -> colorDialog(OverlayOption.ARROW_COLOR));
        }

        if (SETTINGS_BACKGROUND.equals(settingsSection)) {
        addText(page, "Style", 15, TEXT, true, 12);
        radioGroup(page, new String[]{"None", "Circle", "Rounded"}, OverlayOption.BACKGROUND_STYLE);
        backgroundColorButton = button(page, "Background color", () -> colorDialog(OverlayOption.BACKGROUND_COLOR));
        slider(page, "Background opacity", OverlayOption.BACKGROUND_OPACITY, "%");
        }

        if (SETTINGS_ACCESS.equals(settingsSection)) {
        addText(page, "The arrow appears over TikTok, Instagram, and RedNote posts. Allow these permissions for downloads and progress notifications.", 13, MUTED, false, 7);
        overlayStatus = addText(page, "", 13, MUTED, false, 12);
        button(page, "Display over other apps", () -> startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.parse("package:" + getPackageName()))));
        accessibilityStatus = addText(page, "", 13, MUTED, false, 12);
        button(page, "Accessibility service", () -> startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));
        notificationStatus = addText(page, "", 13, MUTED, false, 12);
        button(page, "Notification settings", () -> {
            Intent intent = new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS);
            intent.putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName());
            startActivity(intent);
        });
        }

        if (SETTINGS_NETWORK.equals(settingsSection)) {
        addText(page, "Use Android's current network and VPN, or route this app's HTTPS requests through your own HTTP or SOCKS proxy. A proxy also travels through an active system VPN. New requests use saved changes immediately.", 13, MUTED, false, 7);
        networkRouteStatus = addText(page, "", 14, TEXT, false, 10);
        button(page, "Choose connection route", this::chooseNetworkRoute);
        button(page, "Test connection route", this::testNetworkRoute);
        }

        if (SETTINGS_VPN.equals(settingsSection)) {
        addText(page, "Configure an IKEv2 server with a pre-shared key or username and password. Import a provider CA certificate when required. Android manages the tunnel and asks for VPN consent. Connecting replaces the phone's current VPN until you disconnect or switch it back.", 13, MUTED, false, 7);
        vpnStatus = addText(page, "", 14, TEXT, false, 10);
        button(page, "Configure IKEv2 VPN", this::configureVpn);
        button(page, "Import VPN CA certificate", this::pickVpnCa);
        button(page, "Remove imported VPN CA", () -> {
            PlatformVpn.clearCa(this);
            refreshStatus();
        });
        button(page, "Connect VPN", () -> vpnAction(true));
        button(page, "Disconnect VPN", () -> vpnAction(false));
        }

        if (SETTINGS_DIAGNOSTICS.equals(settingsSection)) {
        addText(page, "Keeps dated logs for the current UTC day and six prior days, with a size limit for each day. Export device details, failed jobs, and operation traces when a feature fails. Reports can include public post links with tracking details removed.", 13, MUTED, false, 7);
        diagnosticsStatus = addText(page, "", 13, MUTED, false, 10);
        button(page, "Export diagnostic report", this::pickDiagnosticsDestination);
        }

        if (SETTINGS_RESET.equals(settingsSection)) {
        button(page, "Restore default appearance", () -> {
            prefs.reset();
            recreate();
        });
        }
        refreshPreview();
        refreshStatus();
        return scroll;
    }

    private String settingsTitle() {
        switch (settingsSection) {
            case "placement:0": return "TikTok placement";
            case "placement:1": return "TikTok landscape";
            case "placement:2": return "Instagram feed";
            case "placement:3": return "Instagram Reels";
            case "placement:4": return "RedNote photos";
            case "placement:5": return "RedNote videos";
            case "placement:6": return "RedNote landscape";
            case SETTINGS_APPEARANCE: return "Button appearance";
            case SETTINGS_BACKGROUND: return "Background";
            case SETTINGS_ACCESS: return "App access";
            case SETTINGS_NETWORK: return "Download network";
            case SETTINGS_VPN: return "In-app VPN";
            case SETTINGS_DIAGNOSTICS: return "Diagnostics";
            case SETTINGS_RESET: return "Reset appearance";
            default: return "Settings";
        }
    }

    private TextView addText(LinearLayout parent, String value, int size, int color, boolean bold, int topMargin) {
        TextView text = new TextView(this);
        text.setText(value);
        text.setTextSize(size);
        text.setTextColor(color);
        if (bold) text.setTypeface(null, 1);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = dp(topMargin);
        parent.addView(text, params);
        return text;
    }

    private void pickCustomIcon() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("image/*");
        startActivityForResult(intent, PICK_ICON_REQUEST);
    }

    private void pickDiagnosticsDestination() {
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("text/plain");
        String stamp = new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(new Date());
        intent.putExtra(Intent.EXTRA_TITLE, "MediaDownloader-diagnostics-" + stamp + ".txt");
        try { startActivityForResult(intent, EXPORT_DIAGNOSTICS_REQUEST); }
        catch (RuntimeException error) {
            DiagnosticsStore.record(this, "settings.export_picker", error);
            Toast.makeText(this, "Could not open a file picker", Toast.LENGTH_LONG).show();
        }
    }

    private void chooseNetworkRoute() {
        NetworkRoute current = NetworkRouteStore.load(this);
        String[] choices = {"Android system network and VPN", "HTTP proxy", "SOCKS proxy"};
        new AlertDialog.Builder(this).setTitle("Connection route")
            .setSingleChoiceItems(choices, current.mode, (dialog, selected) -> {
                dialog.dismiss();
                if (selected == NetworkRoute.SYSTEM) {
                    NetworkRouteStore.save(this, NetworkRoute.create(NetworkRoute.SYSTEM, "", 0));
                    refreshStatus();
                } else showProxySettings(selected, current);
            }).setNegativeButton("Cancel", null).show();
    }

    private void showProxySettings(int mode, NetworkRoute current) {
        LinearLayout fields = new LinearLayout(this);
        fields.setOrientation(LinearLayout.VERTICAL);
        fields.setPadding(dp(20), dp(8), dp(20), 0);
        EditText host = new EditText(this);
        host.setSingleLine(true);
        host.setHint("Proxy host or IP address");
        host.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        host.setText(current.host);
        fields.addView(host);
        EditText port = new EditText(this);
        port.setSingleLine(true);
        port.setHint("Port");
        port.setInputType(InputType.TYPE_CLASS_NUMBER);
        if (current.port > 0) port.setText(Integer.toString(current.port));
        fields.addView(port);
        AlertDialog dialog = new AlertDialog.Builder(this)
            .setTitle(mode == NetworkRoute.HTTP_PROXY ? "HTTP proxy" : "SOCKS proxy")
            .setView(fields).setNegativeButton("Cancel", null)
            .setPositiveButton("Save", null).create();
        dialog.setOnShowListener(ignored -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
            try {
                int number = Integer.parseInt(port.getText().toString().trim());
                NetworkRouteStore.save(this, NetworkRoute.create(mode, host.getText().toString(), number));
                refreshStatus();
                dialog.dismiss();
            } catch (RuntimeException error) {
                Toast.makeText(this, error.getMessage() == null ? "Enter a valid proxy port" : error.getMessage(), Toast.LENGTH_LONG).show();
            }
        }));
        dialog.show();
    }

    private void testNetworkRoute() {
        NetworkRoute route = NetworkRouteStore.load(this);
        if (networkRouteStatus != null) networkRouteStatus.setText("Testing " + route.label() + "…");
        new Thread(() -> {
            String message = route.label() + "\nHTTPS: " + probeRoute(route, "https://example.com/") +
                "\nTikTok: " + probeRoute(route, "https://www.tiktok.com/");
            runOnUiThread(() -> { if (networkRouteStatus != null) networkRouteStatus.setText(message); });
        }, "network-route-test").start();
    }

    private String probeRoute(NetworkRoute route, String url) {
        HttpURLConnection connection = null;
        try {
            connection = route.open(new URL(url));
            connection.setRequestMethod("HEAD");
            connection.setConnectTimeout(8000);
            connection.setReadTimeout(8000);
            return "HTTP " + connection.getResponseCode();
        } catch (Exception error) {
            DiagnosticsStore.record(this, "network.route_test host=" +
                (url.contains("tiktok") ? "tiktok" : "example"), error);
            return error.getClass().getSimpleName();
        } finally { if (connection != null) connection.disconnect(); }
    }

    private void configureVpn() {
        if (!PlatformVpn.supported(this)) {
            Toast.makeText(this, "IKEv2 VPN is unavailable on this phone", Toast.LENGTH_LONG).show();
            return;
        }
        new AlertDialog.Builder(this).setTitle("VPN authentication")
            .setItems(new String[]{"Pre-shared key", "Username and password"},
                (dialog, mode) -> showVpnConfig(mode)).show();
    }

    private void pickVpnCa() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        startActivityForResult(intent, VPN_CA_REQUEST);
    }

    private void showVpnConfig(int mode) {
        LinearLayout fields = new LinearLayout(this);
        fields.setOrientation(LinearLayout.VERTICAL);
        fields.setPadding(dp(20), dp(8), dp(20), 0);
        EditText server = new EditText(this);
        server.setSingleLine(true);
        server.setHint("Server host or IP");
        server.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        fields.addView(server);
        EditText identity = new EditText(this);
        identity.setSingleLine(true);
        identity.setHint("Server identity");
        fields.addView(identity);
        EditText username = new EditText(this);
        if (mode == PlatformVpn.USER_PASSWORD) {
            username.setSingleLine(true);
            username.setHint("VPN username");
            fields.addView(username);
        }
        EditText key = new EditText(this);
        key.setSingleLine(true);
        key.setHint(mode == PlatformVpn.PSK ? "Pre-shared key" : "VPN password");
        key.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        fields.addView(key);
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle("IKEv2 VPN profile")
            .setView(fields).setNegativeButton("Cancel", null)
            .setPositiveButton("Configure", null).create();
        dialog.setOnShowListener(ignored -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
            try {
                Intent consent = PlatformVpn.provision(this, server.getText().toString(),
                    identity.getText().toString(), mode, username.getText().toString(), key.getText().toString());
                key.setText("");
                dialog.dismiss();
                if (consent != null) startActivityForResult(consent, VPN_PROVISION_REQUEST);
                else {
                    refreshStatus();
                    Toast.makeText(this, "VPN profile configured. Tap Connect when ready.", Toast.LENGTH_LONG).show();
                }
            } catch (RuntimeException error) {
                Toast.makeText(this, error.getMessage() == null ? "Could not configure VPN" : error.getMessage(), Toast.LENGTH_LONG).show();
                DiagnosticsStore.record(this, "vpn.configure", error);
            }
        }));
        dialog.show();
    }

    private void vpnAction(boolean connect) {
        try {
            if (connect) PlatformVpn.connect(this);
            else PlatformVpn.disconnect(this);
            refreshStatus();
        } catch (RuntimeException error) {
            DiagnosticsStore.record(this, connect ? "vpn.connect" : "vpn.disconnect", error);
            Toast.makeText(this, error.getMessage() == null ? "VPN action failed" : error.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private void writeDiagnostics(Uri destination) {
        new Thread(() -> {
            try (OutputStream output = getContentResolver().openOutputStream(destination, "w")) {
                if (output == null) throw new Exception("Selected document could not be opened");
                diagnosticsRepository.exportTo(output);
                runOnUiThread(() -> Toast.makeText(this, "Diagnostic report saved", Toast.LENGTH_LONG).show());
            } catch (Exception error) {
                DiagnosticsStore.record(this, "settings.export_write", error);
                runOnUiThread(() -> Toast.makeText(this, "Could not save diagnostic report", Toast.LENGTH_LONG).show());
            }
        }, "diagnostics-export").start();
    }

    private void customIconRow(LinearLayout page, CustomIconStore.Entry entry) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(-1, dp(50));
        rowParams.topMargin = dp(6);
        page.addView(row, rowParams);

        ImageView image = new ImageView(this);
        image.setScaleType(ImageView.ScaleType.FIT_CENTER);
        image.setContentDescription(entry.name + " icon");
        android.graphics.Bitmap bitmap = customIcons.load(entry.id);
        if (bitmap != null) image.setImageBitmap(bitmap);
        row.addView(image, new LinearLayout.LayoutParams(dp(42), dp(42)));

        Button choose = new Button(this);
        choose.setAllCaps(false);
        choose.setSingleLine(true);
        LinearLayout.LayoutParams chooseParams = new LinearLayout.LayoutParams(0, dp(48), 1);
        chooseParams.leftMargin = dp(8);
        row.addView(choose, chooseParams);
        customIconButtons.add(new CustomIconButton(entry, choose));
        choose.setOnClickListener(view -> {
            prefs.selectCustomIcon(entry.id);
            if (iconStyleGroup != null) iconStyleGroup.clearCheck();
            refreshPreview();
        });

        Button remove = new Button(this);
        remove.setAllCaps(false);
        remove.setText("Remove");
        remove.setTextSize(11);
        remove.setTextColor(TEXT);
        remove.setBackgroundTintList(android.content.res.ColorStateList.valueOf(CARD));
        LinearLayout.LayoutParams removeParams = new LinearLayout.LayoutParams(dp(82), dp(48));
        removeParams.leftMargin = dp(4);
        row.addView(remove, removeParams);
        remove.setOnClickListener(view -> new AlertDialog.Builder(this)
            .setTitle("Remove icon image?")
            .setMessage(entry.name)
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Remove", (dialog, which) -> {
                if (!customIcons.delete(entry.id)) {
                    Toast.makeText(this, "Could not remove icon", Toast.LENGTH_SHORT).show();
                    return;
                }
                if (prefs.get(OverlayOption.ICON_STYLE) == 4 &&
                    entry.id.equals(prefs.selectedCustomIconId())) prefs.clearCustomIconSelection();
                rebuildSettingsAtScroll();
            }).show());
    }

    private void rebuildSettingsAtScroll() {
        int scrollY = settingsScroll == null ? 0 : settingsScroll.getScrollY();
        buildScreen();
        if (settingsScroll != null) settingsScroll.post(() -> settingsScroll.scrollTo(0, scrollY));
    }

    private void refreshCustomChoices() {
        for (CustomIconButton choice : customIconButtons) {
            boolean selected = prefs.get(OverlayOption.ICON_STYLE) == 4 &&
                choice.entry.id.equals(prefs.selectedCustomIconId());
            choice.button.setText(choice.entry.name + (selected ? " ✓" : ""));
            choice.button.setTextColor(selected ? PAGE : TEXT);
            choice.button.setBackgroundTintList(android.content.res.ColorStateList.valueOf(selected ? ACCENT : CARD));
        }
    }

    private static final class CustomIconButton {
        final CustomIconStore.Entry entry;
        final Button button;
        CustomIconButton(CustomIconStore.Entry entry, Button button) {
            this.entry = entry;
            this.button = button;
        }
    }

    private RadioGroup radioGroup(LinearLayout page, String[] labels, OverlayOption option) {
        RadioGroup group = new RadioGroup(this);
        group.setOrientation(option == OverlayOption.ICON_STYLE ? RadioGroup.VERTICAL : RadioGroup.HORIZONTAL);
        group.setSaveEnabled(false);
        for (int i = 0; i < labels.length; i++) {
            RadioButton radio = new RadioButton(this);
            radio.setId(View.generateViewId());
            radio.setSaveEnabled(false);
            radio.setText(labels[i]);
            radio.setTextColor(TEXT);
            radio.setTextSize(13);
            radio.setButtonTintList(android.content.res.ColorStateList.valueOf(ACCENT));
            radio.setPadding(0, 0, dp(10), 0);
            if (option == OverlayOption.ICON_STYLE) {
                radio.setCompoundDrawablesWithIntrinsicBounds(0, 0, OverlaySettings.iconResource(this, i), 0);
                radio.setCompoundDrawableTintList(android.content.res.ColorStateList.valueOf(TEXT));
                radio.setCompoundDrawablePadding(dp(12));
                radio.setMinHeight(dp(44));
            }
            group.addView(radio);
        }
        int selected = prefs.get(option);
        if (selected >= 0 && selected < labels.length) group.check(group.getChildAt(selected).getId());
        if (option == OverlayOption.ICON_STYLE) iconStyleGroup = group;
        group.setOnCheckedChangeListener((changedGroup, checkedId) -> {
            for (int i = 0; i < changedGroup.getChildCount(); i++) {
                if (changedGroup.getChildAt(i).getId() == checkedId) {
                    prefs.set(option, i);
                    break;
                }
            }
        });
        page.addView(group);
        return group;
    }

    private void slider(LinearLayout page, String title, OverlayOption option, String unit) {
        int min = option.min;
        int max = option.max;
        int initial = prefs.get(option);
        TextView label = addText(page, title + ": " + initial + unit, 15, TEXT, false, 18);
        SeekBar seek = new SeekBar(this);
        seek.setSaveEnabled(false);
        seek.setMax(max - min);
        seek.setProgress(initial - min);
        seek.setProgressTintList(android.content.res.ColorStateList.valueOf(ACCENT));
        seek.setThumbTintList(android.content.res.ColorStateList.valueOf(ACCENT));
        page.addView(seek, new LinearLayout.LayoutParams(-1, dp(36)));
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                int value = min + progress;
                label.setText(title + ": " + value + unit);
                if (fromUser) prefs.set(option, value);
            }
            @Override public void onStartTrackingTouch(SeekBar bar) { }
            @Override public void onStopTrackingTouch(SeekBar bar) { }
        });
    }

    private Button button(LinearLayout page, String title, Runnable action) {
        Button button = new Button(this);
        button.setText(title);
        button.setAllCaps(false);
        button.setTextColor(TEXT);
        button.setBackgroundTintList(android.content.res.ColorStateList.valueOf(CARD));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, dp(50));
        params.topMargin = dp(8);
        page.addView(button, params);
        button.setOnClickListener(v -> action.run());
        return button;
    }

    private void settingsMenuItem(LinearLayout page, String iconName, String title, Runnable action) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(16), 0, dp(16), 0);
        GradientDrawable card = new GradientDrawable();
        card.setColor(CARD);
        card.setStroke(dp(1), AppPalette.BORDER);
        card.setCornerRadius(dp(14));
        row.setBackground(new RippleDrawable(
            android.content.res.ColorStateList.valueOf(0x3391baff), card, null));
        row.setClickable(true);
        row.setFocusable(true);
        row.setContentDescription(title);
        LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(-1, dp(56));
        rowParams.topMargin = dp(8);
        page.addView(row, rowParams);

        ImageView icon = new ImageView(this);
        int iconRes = getResources().getIdentifier(iconName, "drawable", getPackageName());
        if (iconRes != 0) icon.setImageResource(iconRes);
        icon.setImageTintList(android.content.res.ColorStateList.valueOf(ACCENT));
        icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        row.addView(icon, new LinearLayout.LayoutParams(dp(24), dp(24)));

        TextView label = new TextView(this);
        label.setText(title);
        label.setTextSize(16);
        label.setTextColor(TEXT);
        label.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams labelParams = new LinearLayout.LayoutParams(0, -2, 1);
        labelParams.leftMargin = dp(14);
        row.addView(label, labelParams);

        TextView chevron = new TextView(this);
        chevron.setText("›");
        chevron.setTextSize(24);
        chevron.setTextColor(MUTED);
        chevron.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        row.addView(chevron, new LinearLayout.LayoutParams(-2, -2));
        row.setOnClickListener(view -> action.run());
    }

    private void colorDialog(OverlayOption option) {
        String[] names = {"White", "Black", "Yellow", "Cyan", "Green", "Red", "Custom hex color…"};
        int[] colors = {Color.WHITE, Color.BLACK, Color.YELLOW, Color.CYAN, 0xff0bb99a, Color.RED};
        new AlertDialog.Builder(this).setTitle(option == OverlayOption.ARROW_COLOR ? "Arrow color" : "Background color")
            .setItems(names, (dialog, which) -> {
                if (which < colors.length) {
                    prefs.set(option, colors[which]);
                } else {
                    EditText input = new EditText(this);
                    input.setInputType(InputType.TYPE_CLASS_TEXT);
                    input.setSingleLine(true);
                    input.setText(String.format(Locale.US, "#%06X", prefs.get(option) & 0x00ffffff));
                    new AlertDialog.Builder(this).setTitle("Enter #RRGGBB")
                        .setView(input)
                        .setNegativeButton("Cancel", null)
                        .setPositiveButton("Apply", (d, w) -> {
                            String value = input.getText().toString().trim();
                            if (!value.matches("#[0-9a-fA-F]{6}")) {
                                Toast.makeText(this, "Use a color such as #FFFFFF", Toast.LENGTH_LONG).show();
                                return;
                            }
                            prefs.set(option, Color.parseColor(value));
                        }).show();
                }
            }).show();
    }

    private void refreshPreview() {
        if (preview == null || prefs == null) return;
        OverlaySettings.style(preview, this, prefs, customIcons);
        int size = dp(prefs.get(OverlayOption.SIZE));
        FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) preview.getLayoutParams();
        params.width = size;
        params.height = size;
        preview.setLayoutParams(params);
        if (arrowColorButton != null) arrowColorButton.setText("Arrow color  " + colorLabel(OverlayOption.ARROW_COLOR));
        if (backgroundColorButton != null) backgroundColorButton.setText("Background color  " + colorLabel(OverlayOption.BACKGROUND_COLOR));
        refreshCustomChoices();
        refreshLiveButton();
    }

    private void refreshLiveButton() {
        if (liveButton == null || liveButtonHost == null || liveButtonHost.getWidth() == 0 || prefs == null) return;
        OverlaySettings.style(liveButton, this, prefs, customIcons);
        WindowManager.LayoutParams screen = new WindowManager.LayoutParams();
        OverlaySettings.place(screen, this, prefs, previewPlacement);
        int x = prefs.get(previewPlacement.side) == 0 ? screen.x : liveButtonHost.getWidth() - screen.x - screen.width;
        WindowInsets insets = liveButtonHost.getRootWindowInsets();
        int y = screen.y + (insets == null ? 0 : insets.getSystemWindowInsetTop());
        x = Math.max(0, Math.min(liveButtonHost.getWidth() - screen.width, x));
        y = Math.max(0, Math.min(liveButtonHost.getHeight() - screen.height, y));
        FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) liveButton.getLayoutParams();
        if (params.width != screen.width || params.height != screen.height ||
            params.leftMargin != x || params.topMargin != y) {
            params.width = screen.width;
            params.height = screen.height;
            params.leftMargin = x;
            params.topMargin = y;
            liveButton.setLayoutParams(params);
        }
    }

    private String colorLabel(OverlayOption option) {
        return String.format(Locale.US, "#%06X", prefs.get(option) & 0x00ffffff);
    }

    private void refreshStatus() {
        if (overlayStatus != null) {
            overlayStatus.setText("Display over other apps: " +
                (Settings.canDrawOverlays(this) ? "Allowed" : "Off"));
            String services = Settings.Secure.getString(getContentResolver(),
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
            boolean enabled = false;
            android.content.ComponentName wanted = new android.content.ComponentName(
                this, OverlayAccessibilityService.class);
            if (services != null) for (String service : services.split(":")) {
                if (wanted.equals(android.content.ComponentName.unflattenFromString(service))) {
                    enabled = true;
                    break;
                }
            }
            accessibilityStatus.setText("Accessibility service: " + (enabled ? "On" : "Off"));
            boolean notifications = Build.VERSION.SDK_INT < 33 ||
                checkSelfPermission("android.permission.POST_NOTIFICATIONS") ==
                    PackageManager.PERMISSION_GRANTED;
            notificationStatus.setText("Notifications: " + (notifications ? "Allowed" : "Off"));
        }
        if (diagnosticsStatus != null)
            diagnosticsStatus.setText("Saved failure events: " + diagnosticsRepository.eventCount());
        if (networkRouteStatus != null) networkRouteStatus.setText("Current route: " + NetworkRouteStore.load(this).label());
        if (vpnStatus != null) vpnStatus.setText(PlatformVpn.status(this) +
            (PlatformVpn.hasCa(this) ? " • CA certificate imported" : " • system CA certificates"));
    }
}
