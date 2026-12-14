package com.codex.mediadownloader;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONObject;

/** Starts a bounded, unattended scan of installed social apps from inside the downloader. */
public final class ControlScanActivity extends Activity {
    static final String EXTRA_COMPLETED = "control_scan_completed";
    static final String EXTRA_START_SUPPORTED = "start_supported_calibration";
    private final Handler handler = new Handler(Looper.getMainLooper());
    private ControlScanStore store;
    private ShareControlProfiles profiles;
    private List<SocialControlCatalog.App> apps;
    private LinearLayout rows;
    private TextView progress;
    private Button start;
    private Button selected;
    private Button includeAll;
    private Button excludeAll;
    private Button resetAll;
    private Button stop;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        store = new ControlScanStore(this);
        profiles = new ShareControlProfiles(this);
        apps = ApplicationRegistry.get(this).detectionApps();
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(20), dp(22), dp(20), dp(24));
        page.setBackgroundColor(AppPalette.PAGE);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(page);
        setContentView(scroll);
        addText(page, "Detection settings", 25, AppPalette.TEXT);
        addText(page, "Recalibration opens social apps and checks their visible Share controls. Matching controls are verified when each opens a Copy link action. A verified scan can help the button in a supported app find Share on the current screen. A login prompt, hidden button, or unlabeled icon remains unresolved. This does not enable downloads in unsupported apps.",
            14, AppPalette.MUTED);
        addText(page, "Reset removes saved scan results and learned Share hints. It does not delete downloads. Select which apps to include in a selected-app scan, or recalibrate any app individually.",
            13, AppPalette.MUTED);
        action(page, "View calibration guide", () ->
            startActivity(new Intent(this, CalibrationIntroActivity.class)));
        progress = addText(page, "", 15, AppPalette.TEXT);
        start = new Button(this);
        start.setText("Recalibrate all apps");
        start.setAllCaps(false);
        page.addView(start);
        start.setOnClickListener(view -> {
            ArrayList<String> packages = new ArrayList<>();
            for (SocialControlCatalog.App app : apps) packages.add(app.packageName);
            beginScan(packages);
        });
        selected = action(page, "Recalibrate selected apps", () -> {
            ArrayList<String> packages = new ArrayList<>();
            for (SocialControlCatalog.App app : apps)
                if (store.included(app.packageName)) packages.add(app.packageName);
            beginScan(packages);
        });
        includeAll = action(page, "Select all apps", () -> setAllIncluded(true));
        excludeAll = action(page, "Deselect all apps", () -> setAllIncluded(false));
        resetAll = action(page, "Reset all detection data", () ->
            new AlertDialog.Builder(this)
                .setTitle("Reset detection data for all apps?")
                .setMessage("This clears scan results, app selections, and learned Share hints. Downloads stay saved.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Reset", (dialog, which) -> {
                    store.resetAll();
                    profiles.forgetAll();
                    render();
                }).show());
        stop = new Button(this);
        stop.setText("Stop scan");
        stop.setAllCaps(false);
        page.addView(stop);
        stop.setOnClickListener(view -> {
            store.stop();
            render();
        });
        rows = new LinearLayout(this);
        rows.setOrientation(LinearLayout.VERTICAL);
        page.addView(rows);
        render();
        if (store.active() && store.pending().isEmpty()) handler.post(this::launchNext);
        if (getIntent() != null && getIntent().getBooleanExtra(EXTRA_START_SUPPORTED, false)) {
            getIntent().removeExtra(EXTRA_START_SUPPORTED);
            handler.post(this::startSupportedScan);
        }
    }

    private Button action(LinearLayout parent, String label, Runnable operation) {
        Button button = new Button(this);
        button.setText(label);
        button.setAllCaps(false);
        parent.addView(button);
        button.setOnClickListener(view -> operation.run());
        return button;
    }

    private void beginScan(List<String> packages) {
        if (store.active() || packages.isEmpty()) return;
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

    @Override protected void onResume() {
        super.onResume();
        render();
    }

    private void launchNext() {
        if (!store.pending().isEmpty()) return;
        String pkg = store.next();
        if (pkg.isEmpty()) { render(); return; }
        render();
        Intent launch = getPackageManager().getLaunchIntentForPackage(pkg);
        if (launch == null) {
            store.complete(pkg, "not_launchable", null, 0);
            handler.post(this::launchNext);
            return;
        }
        launch.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            startActivity(launch);
        } catch (Exception error) {
            store.complete(pkg, "not_launchable", null, 0);
            handler.post(this::launchNext);
        }
    }

    private void render() {
        if (rows == null) return;
        String pending = store.pending();
        int included = 0;
        for (SocialControlCatalog.App app : apps)
            if (store.included(app.packageName)) included++;
        progress.setText(pending.isEmpty() ?
            (store.active() ? "Preparing next app…" :
                included + " of " + apps.size() + " apps selected for scans") :
            "Scanning " + label(pending) + "…");
        start.setEnabled(!store.active() && !apps.isEmpty());
        selected.setEnabled(!store.active() && included > 0);
        includeAll.setEnabled(!store.active() && included < apps.size());
        excludeAll.setEnabled(!store.active() && included > 0);
        resetAll.setEnabled(!store.active());
        stop.setVisibility(store.active() ? View.VISIBLE : View.GONE);
        rows.removeAllViews();
        for (SocialControlCatalog.App app : apps) {
            JSONObject result = store.result(app.packageName);
            String status = result.optString("status", "Not scanned");
            String detail;
            if (status.equals("verified")) {
                detail = result.optInt("count") > 1 ?
                    "Confirmed " + result.optInt("count") + " Share actions on the scanned screen" :
                    "Share action confirmed on the scanned screen";
                if (result.optInt("unverifiedCount") > 0)
                    detail += "; " + result.optInt("unverifiedCount") +
                        " other action(s) remain unverified";
            }
            else if (status.equals("unlabeled")) detail =
                "Copy link opened, but a Share control had no accessible label. No verified hint saved.";
            else if (status.equals("needs_label_check")) detail =
                "Rescan to check Share labels from an earlier calibration";
            else if (status.equals("share_open")) detail =
                "Share action opened, but its sheet could not be dismissed";
            else if (status.equals("discovered")) detail = "Found " + result.optInt("count") +
                " Share candidate(s); actions unverified";
            else if (status.equals("verification_timeout")) detail =
                "Share checks exceeded 30 seconds; candidates remain unverified";
            else if (status.equals("not_found")) detail = "No accessible Share control on opening screen";
            else if (status.equals("obscured")) detail = "An app dialog covers the opening screen";
            else if (status.equals("stale")) detail = "App or device changed; rescan needed";
            else if (status.equals("ambiguous")) detail = "Share controls need more context";
            else if (status.equals("not_visible")) detail = "App did not show an accessible screen";
            else if (status.equals("app_crashed")) detail =
                "App crashed during scan; no Share action was verified";
            else if (status.equals("too_complex")) detail = "Screen exceeds scan limit";
            else if (status.equals("not_launchable")) detail = "Could not open app";
            else detail = status;
            addText(rows, app.label + (app.supported ? "  ·  Supported source" :
                "  ·  Discovery only") + "  ·  " + detail, 14, AppPalette.TEXT);
            CheckBox include = new CheckBox(this);
            include.setText("Include in selected-app scan");
            include.setTextColor(AppPalette.MUTED);
            include.setChecked(store.included(app.packageName));
            include.setEnabled(!store.active());
            include.setOnCheckedChangeListener((button, checked) -> {
                store.setIncluded(app.packageName, checked);
                render();
            });
            rows.addView(include);
            LinearLayout actions = new LinearLayout(this);
            rows.addView(actions);
            Button rescan = action(actions, "Recalibrate", () -> {
                ArrayList<String> one = new ArrayList<>();
                one.add(app.packageName);
                beginScan(one);
            });
            Button reset = action(actions, "Reset", () -> {
                store.clearResult(app.packageName);
                profiles.forget(app.packageName);
                render();
            });
            rescan.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1));
            reset.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1));
            rescan.setEnabled(!store.active());
            reset.setEnabled(!store.active());
        }
    }

    private String label(String pkg) {
        for (SocialControlCatalog.App app : apps)
            if (app.packageName.equals(pkg)) return app.label;
        return pkg;
    }

    private TextView addText(LinearLayout parent, String value, int size, int color) {
        TextView text = new TextView(this);
        text.setText(value);
        text.setTextSize(size);
        text.setTextColor(color);
        text.setPadding(0, dp(7), 0, dp(8));
        parent.addView(text);
        return text;
    }

    private int dp(int value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }
}
