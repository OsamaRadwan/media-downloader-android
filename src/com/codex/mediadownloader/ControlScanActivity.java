package com.codex.mediadownloader;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONObject;

import static com.codex.mediadownloader.CalibrationUi.*;

/** Starts a bounded, unattended scan of installed social apps from inside the downloader. */
public final class ControlScanActivity extends Activity {
    static final String EXTRA_COMPLETED = "control_scan_completed";
    static final String EXTRA_START_SUPPORTED = "start_supported_calibration";
    private final Handler handler = new Handler(Looper.getMainLooper());
    private ControlScanStore store;
    private ShareControlProfiles profiles;
    private List<SocialControlCatalog.App> apps;
    private LinearLayout rows;
    private boolean stack;
    private TextView progress;
    private Button start;
    private CalibrationUi ui;
    private Button guide;
    private Button includeAll;
    private Button excludeAll;
    private Button resetAll;
    private Button stop;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        store = new ControlScanStore(this);
        profiles = new ShareControlProfiles(this);
        apps = ApplicationRegistry.get(this).detectionApps();
        ui = new CalibrationUi(this);
        Configuration config = getResources().getConfiguration();
        stack = config.screenWidthDp < 240 * config.fontScale;
        LinearLayout page = ui.scrollBody(ui.shell());
        page.setPadding(0, ui.dp(16), 0, ui.dp(26));

        LinearLayout heading = ui.row();
        Button back = ui.action("Back", false, this::finish);
        heading.addView(back);
        TextView title = ui.text("Detection settings", 24, AppPalette.TEXT, true);
        title.setAccessibilityHeading(true);
        LinearLayout.LayoutParams name = new LinearLayout.LayoutParams(0, WRAP, 1);
        name.setMarginStart(ui.dp(14));
        heading.addView(title, name);
        page.addView(heading, ui.spaced(0));
        page.addView(ui.text("Choose which apps to open and check for Share and Copy link. " +
            "You can check one app again if its buttons change.", 16, AppPalette.MUTED, false), ui.spaced(16));

        guide = ui.action("View calibration guide", false, () ->
            startActivity(new Intent(this, CalibrationIntroActivity.class)));
        page.addView(guide, ui.spaced(16));
        start = ui.action("Recalibrate all apps", true, () -> {
            ArrayList<String> packages = new ArrayList<>();
            for (SocialControlCatalog.App app : apps)
                if (store.included(app.packageName)) packages.add(app.packageName);
            beginScan(packages);
        });
        page.addView(start, ui.spaced(10));
        stop = ui.action("Stop scan", false, () -> {
            store.stop();
            render();
        });
        page.addView(stop, ui.spaced(10));

        LinearLayout selection = stack ? ui.column() : ui.row();
        page.addView(selection, ui.spaced(24));
        progress = ui.text("", 16, MINT, true);
        progress.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        LinearLayout.LayoutParams count = stack ? ui.spaced(0) : new LinearLayout.LayoutParams(0, WRAP, 1);
        if (stack) count.bottomMargin = ui.dp(10);
        else count.setMarginEnd(ui.dp(8));
        selection.addView(progress, count);
        includeAll = ui.action("Select all apps", false, () -> setAllIncluded(true));
        excludeAll = ui.action("Deselect all apps", false, () -> setAllIncluded(false));
        selection.addView(includeAll);
        selection.addView(excludeAll);
        rows = ui.column();
        page.addView(rows, ui.spaced(0));

        resetAll = ui.action("Reset all detection data", false, () -> confirmReset(null));
        resetAll.setTextColor(AppPalette.ERROR);
        page.addView(resetAll, ui.spaced(26));
        page.addView(ui.text("Resetting detection clears saved button details. Your downloads stay on this phone.",
            14, AppPalette.MUTED, false), ui.spaced(10));

        if (store.active() && store.pending().isEmpty()) handler.post(this::launchNext);
        if (getIntent() != null && getIntent().getBooleanExtra(EXTRA_START_SUPPORTED, false)) {
            getIntent().removeExtra(EXTRA_START_SUPPORTED);
            handler.post(this::startSupportedScan);
        }
    }

    private void confirmReset(SocialControlCatalog.App app) {
        String who = app == null ? "all apps" : appName(app);
        String message = app == null ?
            "This clears scan results, app selections and saved Share buttons. Your downloads stay on this phone." :
            "This clears the scan result and saved Share buttons for " + who + ". Your downloads stay on this phone.";
        ui.confirm("Reset detection for " + who + "?", message, "Reset", true, () -> {
            if (store.active()) return;
            if (app == null) {
                store.resetAll();
                profiles.forgetAll();
            } else {
                store.clearResult(app.packageName);
                profiles.forget(app.packageName);
            }
            render();
        });
    }

    private void beginScan(List<String> packages) {
        if (store.active() || packages.isEmpty()) return;
        if (!ui.accessibilityEnabled()) {
            ui.reviewAccess(null);
            return;
        }
        for (String pkg : packages) store.clearResult(pkg);
        store.begin(packages);
        launchNext();
    }

    private void startSupportedScan() {
        ArrayList<String> packages = new ArrayList<>();
        for (SocialControlCatalog.App app : apps)
            if (app.supported) packages.add(app.packageName);
        beginScan(packages);
    }

    private void setAllIncluded(boolean included) {
        if (store.active()) return;
        for (SocialControlCatalog.App app : apps) store.setIncluded(app.packageName, included);
        render();
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        render();
        if (intent != null && intent.getBooleanExtra(EXTRA_START_SUPPORTED, false)) {
            intent.removeExtra(EXTRA_START_SUPPORTED);
            handler.post(this::startSupportedScan);
        }
        if (intent != null && intent.hasExtra(EXTRA_COMPLETED) && store.active() &&
            store.pending().isEmpty()) handler.postDelayed(this::launchNext, 300);
    }

    @Override protected void onDestroy() {
        ui.dismiss();
        super.onDestroy();
    }

    @Override protected void onResume() {
        super.onResume();
        render();
    }

    private void launchNext() {
        if (!store.pending().isEmpty()) return;
        String pkg = store.next();
        if (pkg.isEmpty()) { render(); return; }
        render();
        try {
            Intent launch = getPackageManager().getLaunchIntentForPackage(pkg);
            if (launch != null) {
                launch.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(launch);
                return;
            }
        } catch (RuntimeException unavailable) {
            // Report the failure below and let the next app run.
        }
        // A placeholder version makes the very first result appear stale.
        long version = -1;
        try {
            version = getPackageManager().getPackageInfo(pkg, 0).getLongVersionCode();
        } catch (PackageManager.NameNotFoundException | SecurityException unavailable) {
            // Keep the existing stale-result protection when the version is unknown.
        }
        store.complete(pkg, "not_launchable", null, version);
        handler.post(this::launchNext);
    }

    private void render() {
        boolean active = store.active();
        updateActions(active);
        rows.removeAllViews();
        for (SocialControlCatalog.App app : apps) addApp(app, active);
    }

    private void updateActions(boolean active) {
        int included = 0;
        for (SocialControlCatalog.App app : apps)
            if (store.included(app.packageName)) included++;
        boolean all = included == apps.size();
        String pending = store.pending();
        String status = apps.isEmpty() ? "No apps to check yet" : included + " of " + apps.size() + " selected";
        if (active) status = pending.isEmpty() ? "Preparing next app…" : "Checking " + label(pending) + "…";
        progress.setText(status);
        start.setText(included == 0 ? "Select apps to recalibrate" :
            all ? "Recalibrate all apps" : "Recalibrate selected apps");
        start.setEnabled(!active && included > 0);
        start.setVisibility(active || apps.isEmpty() ? View.GONE : View.VISIBLE);
        includeAll.setVisibility(!active && !all ? View.VISIBLE : View.GONE);
        excludeAll.setVisibility(!active && all && included > 0 ? View.VISIBLE : View.GONE);
        resetAll.setEnabled(!active);
        guide.setEnabled(!active);
        stop.setVisibility(active ? View.VISIBLE : View.GONE);
    }

    private void addApp(SocialControlCatalog.App app, boolean active) {
        String name = appName(app);
        LinearLayout card = ui.column();
        ui.card(card, 16);
        rows.addView(card, ui.spaced(14));

        CheckBox include = new CheckBox(this);
        String support = app.supported ? "Supported source" : "Detection only · No downloads";
        SpannableString label = new SpannableString(name + "  ·  " + support);
        label.setSpan(new RelativeSizeSpan(.75f), name.length(), label.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        label.setSpan(new ForegroundColorSpan(app.supported ? MINT : AppPalette.MUTED),
            name.length(), label.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        include.setText(label);
        include.setContentDescription("Include " + name + " in calibration. " + support);
        include.setMinHeight(ui.dp(48));
        include.setTextSize(19);
        include.setTypeface(Typeface.DEFAULT_BOLD);
        include.setTextColor(AppPalette.TEXT);
        include.setButtonTintList(ColorStateList.valueOf(MINT));
        include.setChecked(store.included(app.packageName));
        include.setEnabled(!active);
        include.setOnCheckedChangeListener((button, checked) -> {
            store.setIncluded(app.packageName, checked);
            updateActions(store.active());
        });
        card.addView(include, ui.spaced(0));
        card.addView(ui.text(detail(store.result(app.packageName)), 15, AppPalette.MUTED, false), ui.spaced(7));

        LinearLayout actions = stack ? ui.column() : ui.row();
        card.addView(actions, ui.spaced(14));
        Button rescan = ui.action("Recalibrate", false, () ->
            beginScan(java.util.Collections.singletonList(app.packageName)));
        rescan.setContentDescription("Recalibrate " + name);
        rescan.setEnabled(!active);
        Button reset = ui.action("Reset", false, () -> confirmReset(app));
        reset.setContentDescription("Reset detection for " + name);
        reset.setEnabled(!active);
        LinearLayout.LayoutParams first = stack ? ui.spaced(0) : new LinearLayout.LayoutParams(0, WRAP, 1);
        if (!stack) first.setMarginEnd(ui.dp(10));
        actions.addView(rescan, first);
        actions.addView(reset, stack ? ui.spaced(8) : new LinearLayout.LayoutParams(WRAP, WRAP));
    }

    private static String detail(JSONObject result) {
        int count = result.optInt("count");
        String status = result.optString("status", "");
        switch (status) {
            case "verified":
                String found = count > 1 ? "Verified " + count + " Share buttons." : "Share button verified.";
                int remaining = result.optInt("unverifiedCount");
                return remaining > 0 ? found + " Couldn’t verify " + remaining + " more." : found;
            case "unlabeled": return "Copy link opened, but Share has no label. No button was saved.";
            case "needs_label_check": return "Recalibrate to check the Share button label.";
            case "share_open": return "Close the Share menu, then try again.";
            case "discovered": return "Found " + count + " possible Share " +
                (count == 1 ? "button" : "buttons") + ". Recalibrate to check.";
            case "verification_timeout": return "The check took over 30 seconds. Try again with a post open.";
            case "not_found": return "Open a post with Share visible, then try again.";
            case "obscured": return "Close the pop-up in the app, then try again.";
            case "stale": return "Check Share again for this phone and app version.";
            case "ambiguous": return "Open a single post so we can identify its Share button.";
            case "disabled": return "Enable this app in Applications to check Share.";
            case "unavailable":
            case "not_visible": return "We couldn’t read this screen. Open a post and try again.";
            case "app_crashed": return "The app closed during setup. Reopen it and try again.";
            case "too_complex": return "Too many items on screen. Open one post and try again.";
            case "not_launchable": return "Couldn’t open this app. Check that it’s installed and enabled.";
            case "": return "Not checked yet";
            default: return "Share couldn’t be verified. Try again with a post open.";
        }
    }

    private String label(String pkg) {
        for (SocialControlCatalog.App app : apps)
            if (app.packageName.equals(pkg)) return appName(app);
        return pkg;
    }
}
